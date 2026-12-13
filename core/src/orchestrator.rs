//! Сабагенты: главный агент ставит задачи, субагенты их выполняют
//! на своих моделях/эндпоинтах, UI получает события через [`TaskEvents`].

use std::sync::Arc;

use crate::models::{AgentRole, Message, SubagentTask, TaskStatus};
use crate::net::{Client, CoreError, CoreResult, StreamListener};
use crate::store::Store;

/// Колбэки выполнения задачи в UI.
#[uniffi::export(callback_interface)]
pub trait TaskEvents: Send + Sync {
    fn on_task_delta(&self, task_id: String, text: String);
    fn on_task_done(&self, task_id: String);
    fn on_task_error(&self, task_id: String, message: String);
}

/// Адаптер: превращает поток модели в события задачи.
struct TaskCollector {
    task_id: String,
    events: Box<dyn TaskEvents>,
}

impl StreamListener for TaskCollector {
    fn on_delta(&self, text: String) {
        self.events.on_task_delta(self.task_id.clone(), text);
    }
    fn on_done(&self) {
        self.events.on_task_done(self.task_id.clone());
    }
    fn on_error(&self, message: String) {
        self.events.on_task_error(self.task_id.clone(), message);
    }
}

/// Ставит задачу и немедленно запускает субагента в фоне.
pub fn spawn_task(store: Arc<Store>, task_id: String, events: Box<dyn TaskEvents>) {
    crate::runtime::runtime().spawn(async move {
        let _ = run_task(store, &task_id, events).await;
    });
}

async fn run_task(
    store: Arc<Store>,
    task_id: &str,
    events: Box<dyn TaskEvents>,
) -> CoreResult<()> {
    let state = store.state().await;
    let task: SubagentTask = state
        .tasks
        .iter()
        .find(|t| t.id == task_id)
        .cloned()
        .ok_or_else(|| CoreError::NotFound(format!("task {task_id}")))?;
    let agent = state
        .find_agent(&task.agent_id)
        .cloned()
        .ok_or_else(|| CoreError::NotFound(format!("agent {}", task.agent_id)))?;
    if agent.role == AgentRole::Main {
        return Err(CoreError::Api("только субагенты выполняют задачи".into()));
    }
    let endpoint = state
        .find_endpoint(&agent.model.endpoint_id)
        .cloned()
        .ok_or_else(|| CoreError::NotFound(format!("endpoint {}", agent.model.endpoint_id)))?;
    let client = Client::new(endpoint)?;

    store
        .mutate(|s| {
            if let Some(t) = s.tasks.iter_mut().find(|t| t.id == task_id) {
                t.status = TaskStatus::Running;
                t.error = None;
            }
        })
        .await
        .map_err(|e| CoreError::Io(e.to_string()))?;

    let mut history = vec![];
    if !agent.system_prompt.trim().is_empty() {
        history.push(Message {
            id: "sys".into(),
            role: "system".into(),
            content: agent.system_prompt.clone(),
            agent_id: Some(agent.id.clone()),
            created_at: chrono::Utc::now(),
        });
    }
    // Веб-поиск перед выполнением, если включён у агента.
    let mut prompt = task.prompt.clone();
    if agent.use_web_search {
        if let Some(ep) = state.find_endpoint(&agent.model.endpoint_id) {
            if !ep.search_url.trim().is_empty() {
                if let Ok(res) = crate::tools::turboseek(
                    client.http(),
                    ep.search_url.trim(),
                    &ep.api_key,
                    &task.prompt,
                )
                .await
                {
                    prompt = format!("{}\n\n{}", crate::tools::as_context(&res), task.prompt);
                }
            }
        }
    }
    history.push(Message {
        id: crate::models::new_id(),
        role: "user".into(),
        content: prompt,
        agent_id: None,
        created_at: chrono::Utc::now(),
    });

    let collector = Box::new(TaskCollector {
        task_id: task_id.to_string(),
        events,
    });

    match client
        .chat_stream(&agent.model.model, &history, agent.temperature, collector)
        .await
    {
        Ok(text) => {
            store
                .mutate(|s| {
                    if let Some(t) = s.tasks.iter_mut().find(|t| t.id == task_id) {
                        t.status = TaskStatus::Done;
                        t.result = text;
                        t.error = None;
                    }
                })
                .await
                .map_err(|e| CoreError::Io(e.to_string()))?;
            Ok(())
        }
        Err(e) => {
            let _ = store
                .mutate(|s| {
                    if let Some(t) = s.tasks.iter_mut().find(|t| t.id == task_id) {
                        t.status = TaskStatus::Failed;
                        t.error = Some(e.to_string());
                    }
                })
                .await;
            Err(e)
        }
    }
}