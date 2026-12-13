//! Экспорт ядра в Kotlin через UniFFI.

use std::sync::Arc;

use crate::models::{
    Agent, AgentRole, Chat, Endpoint, Message, ModelRef, SubagentTask, TaskStatus,
};
use crate::net::CoreError;
use crate::orchestrator::{spawn_task, TaskEvents};
use crate::store::Store;

// ---------- FFI-записи ----------

#[derive(uniffi::Record, Debug, Clone)]
pub struct EndpointInfo {
    pub id: String,
    pub name: String,
    pub base_url: String,
    pub api_key: String,
    pub models: Vec<String>,
    /// URL веб-поиска (turboseek), опционально.
    pub search_url: String,
    pub enabled: bool,
}

#[derive(uniffi::Record, Debug, Clone)]
pub struct ModelRefInfo {
    pub endpoint_id: String,
    pub model: String,
}

#[derive(uniffi::Record, Debug, Clone)]
pub struct AgentInfo {
    pub id: String,
    pub name: String,
    pub system_prompt: String,
    pub model: ModelRefInfo,
    pub temperature: f32,
    /// "main" | "sub"
    pub role: String,
    pub use_web_search: bool,
}

#[derive(uniffi::Record, Debug, Clone)]
pub struct MessageInfo {
    pub id: String,
    pub role: String,
    pub content: String,
    pub agent_id: Option<String>,
    pub created_at: String,
}

#[derive(uniffi::Record, Debug, Clone)]
pub struct ChatInfo {
    pub id: String,
    pub title: String,
    pub agent_id: String,
    pub messages: Vec<MessageInfo>,
}

#[derive(uniffi::Record, Debug, Clone)]
pub struct TaskInfo {
    pub id: String,
    pub chat_id: String,
    pub agent_id: String,
    pub prompt: String,
    pub result: String,
    /// "pending" | "running" | "done" | "failed"
    pub status: String,
    pub error: Option<String>,
    pub created_at: String,
}

#[derive(uniffi::Record, Debug, Clone)]
pub struct RoundMessageInfo {
    pub id: String,
    pub bot_id: String,
    pub bot_name: String,
    pub content: String,
    pub step: u32,
    pub created_at: String,
}

#[derive(uniffi::Record, Debug, Clone)]
pub struct RoundInfo {
    pub id: String,
    pub chat_id: String,
    pub topic: String,
    pub participants: Vec<String>,
    pub max_steps: u32,
    /// "idle" | "running" | "paused" | "done" | "failed"
    pub status: String,
    pub stop_reason: Option<String>,
    pub messages: Vec<RoundMessageInfo>,
    pub created_at: String,
}

fn endpoint_info(e: &Endpoint) -> EndpointInfo {
    EndpointInfo {
        id: e.id.clone(),
        name: e.name.clone(),
        base_url: e.base_url.clone(),
        api_key: e.api_key.clone(),
        models: e.models.clone(),
        search_url: e.search_url.clone(),
        enabled: e.enabled,
    }
}

fn agent_info(a: &Agent) -> AgentInfo {
    AgentInfo {
        id: a.id.clone(),
        name: a.name.clone(),
        system_prompt: a.system_prompt.clone(),
        model: ModelRefInfo {
            endpoint_id: a.model.endpoint_id.clone(),
            model: a.model.model.clone(),
        },
        temperature: a.temperature,
        role: a.role.as_str().to_string(),
        use_web_search: a.use_web_search,
    }
}

fn message_info(m: &Message) -> MessageInfo {
    MessageInfo {
        id: m.id.clone(),
        role: m.role.clone(),
        content: m.content.clone(),
        agent_id: m.agent_id.clone(),
        created_at: m.created_at.to_rfc3339(),
    }
}

fn chat_info(c: &Chat) -> ChatInfo {
    ChatInfo {
        id: c.id.clone(),
        title: c.title.clone(),
        agent_id: c.agent_id.clone(),
        messages: c.messages.iter().map(message_info).collect(),
    }
}

fn task_info(t: &SubagentTask) -> TaskInfo {
    TaskInfo {
        id: t.id.clone(),
        chat_id: t.chat_id.clone(),
        agent_id: t.agent_id.clone(),
        prompt: t.prompt.clone(),
        result: t.result.clone(),
        status: t.status.as_str().to_string(),
        error: t.error.clone(),
        created_at: t.created_at.to_rfc3339(),
    }
}

fn round_info(r: &crate::bot2bot::BotRound) -> RoundInfo {
    RoundInfo {
        id: r.id.clone(),
        chat_id: r.chat_id.clone(),
        topic: r.topic.clone(),
        participants: r.participants.clone(),
        max_steps: r.max_steps,
        status: r.status.as_str().to_string(),
        stop_reason: r.stop_reason.clone(),
        messages: r
            .messages
            .iter()
            .map(|m| RoundMessageInfo {
                id: m.id.clone(),
                bot_id: m.bot_id.clone(),
                bot_name: m.bot_name.clone(),
                content: m.content.clone(),
                step: m.step,
                created_at: m.created_at.to_rfc3339(),
            })
            .collect(),
        created_at: r.created_at.to_rfc3339(),
    }
}

fn cdp_of(
    computer: &Arc<std::sync::Mutex<crate::computer::ComputerSessionStore>>,
) -> CoreResult<Arc<crate::computer::CdpClient>, CoreError> {
    let guard = computer.lock().unwrap();
    guard
        .cdp
        .clone()
        .ok_or_else(|| CoreError::Api("нет CDP-сессии".into()))
}

fn io_err(e: std::io::Error) -> CoreError {
    CoreError::Io(e.to_string())
}

// ---------- Ядро ----------

#[derive(uniffi::Object)]
pub struct Core {
    store: Arc<Store>,
    rounds: Arc<crate::bot2bot::RoundControls>,
    computer: Arc<std::sync::Mutex<crate::computer::ComputerSessionStore>>,
}

#[uniffi::export]
impl Core {
    /// `files_dir` — каталог файлов приложения (context.filesDir).
    #[uniffi::constructor]
    pub fn new(files_dir: String) -> Arc<Self> {
        let store = Arc::new(Store::open_sync(files_dir).expect("state store"));
        Arc::new(Self {
            store,
            rounds: Arc::new(crate::bot2bot::RoundControls::default()),
            computer: Arc::new(std::sync::Mutex::new(
                crate::computer::ComputerSessionStore::default(),
            )),
        })
    }

    /// Полный дамп состояния (для отладки/экспорта).
    pub async fn state_json(&self) -> String {
        serde_json::to_string_pretty(&self.store.state().await).unwrap_or_default()
    }

    // ----- Эндпойнты -----

    pub async fn list_endpoints(&self) -> Vec<EndpointInfo> {
        self.store
            .state()
            .await
            .endpoints
            .iter()
            .map(endpoint_info)
            .collect()
    }

    pub async fn add_endpoint(
        &self,
        name: String,
        base_url: String,
        api_key: String,
        search_url: String,
    ) -> CoreResult<EndpointInfo, CoreError> {
        let id = crate::models::new_id();
        self.store
            .mutate(|s| {
                s.endpoints.push(Endpoint {
                    id: id.clone(),
                    name: name.clone(),
                    base_url: base_url.clone(),
                    api_key: api_key.clone(),
                    models: vec![],
                    kinds: vec![crate::models::ModelKind::Text],
                    default_models: Default::default(),
                    search_url: search_url.clone(),
                    enabled: true,
                });
            })
            .await
            .map_err(io_err)?;
        Ok(self.store
            .state()
            .await
            .endpoints
            .iter()
            .find(|e| e.id == id)
            .map(endpoint_info)
            .unwrap())
    }

    pub async fn update_endpoint(
        &self,
        id: String,
        name: String,
        base_url: String,
        api_key: String,
        search_url: String,
        enabled: bool,
    ) -> CoreResult<(), CoreError> {
        self.store
            .mutate(|s| {
                if let Some(e) = s.endpoints.iter_mut().find(|e| e.id == id) {
                    e.name = name;
                    e.base_url = base_url;
                    e.api_key = api_key;
                    e.search_url = search_url;
                    e.enabled = enabled;
                }
            })
            .await
            .map_err(io_err)
    }

    pub async fn delete_endpoint(&self, id: String) -> CoreResult<(), CoreError> {
        self.store
            .mutate(|s| {
                s.endpoints.retain(|e| e.id != id);
                s.agents.retain(|a| a.model.endpoint_id != id);
            })
            .await
            .map_err(io_err)
    }

    /// Живой список моделей с эндпоинта (fallback — ручной список).
    pub async fn list_models(&self, endpoint_id: String) -> CoreResult<Vec<String>, CoreError> {
        let state = self.store.state().await;
        let endpoint = state
            .find_endpoint(&endpoint_id)
            .cloned()
            .ok_or_else(|| CoreError::NotFound(format!("endpoint {endpoint_id}")))?;
        let client = crate::net::Client::new(endpoint)?;
        Ok(client.list_models().await)
    }

    /// Веб-поиск через эндпоинт (turboseek).
    pub async fn web_search(
        &self,
        endpoint_id: String,
        query: String,
    ) -> CoreResult<crate::tools::SearchResult, CoreError> {
        let state = self.store.state().await;
        let endpoint = state
            .find_endpoint(&endpoint_id)
            .cloned()
            .ok_or_else(|| CoreError::NotFound(format!("endpoint {endpoint_id}")))?;
        let search_url = endpoint.search_url.clone();
        let api_key = endpoint.api_key.clone();
        if search_url.trim().is_empty() {
            return Err(CoreError::Api(
                "у эндпоинта не задан URL веб-поиска".into(),
            ));
        }
        let http = crate::net::Client::new(endpoint)?;
        crate::tools::turboseek(http.http(), search_url.trim(), &api_key, &query).await
    }

    /// Сохранить модели эндпоинта вручную.
    pub async fn set_models(
        &self,
        endpoint_id: String,
        models: Vec<String>,
    ) -> CoreResult<(), CoreError> {
        self.store
            .mutate(|s| {
                if let Some(e) = s.endpoints.iter_mut().find(|e| e.id == endpoint_id) {
                    e.models = models;
                }
            })
            .await
            .map_err(io_err)
    }

    // ----- Агенты -----

    pub async fn add_agent(
        &self,
        name: String,
        system_prompt: String,
        endpoint_id: String,
        model: String,
        temperature: f32,
        role: String,
        use_web_search: bool,
    ) -> CoreResult<AgentInfo, CoreError> {
        let id = crate::models::new_id();
        let role = AgentRole::from_str_opt(&role);
        self.store
            .mutate(|s| {
                s.agents.push(Agent {
                    id: id.clone(),
                    name: name.clone(),
                    system_prompt: system_prompt.clone(),
                    model: ModelRef::new(endpoint_id.clone(), model.clone()),
                    temperature,
                    role,
                    use_web_search,
                });
            })
            .await
            .map_err(io_err)?;
        Ok(self.store
            .state()
            .await
            .agents
            .iter()
            .find(|a| a.id == id)
            .map(agent_info)
            .unwrap())
    }

    pub async fn update_agent(
        &self,
        id: String,
        name: String,
        system_prompt: String,
        endpoint_id: String,
        model: String,
        temperature: f32,
        role: String,
        use_web_search: bool,
    ) -> CoreResult<(), CoreError> {
        self.store
            .mutate(|s| {
                if let Some(a) = s.agents.iter_mut().find(|a| a.id == id) {
                    a.name = name;
                    a.system_prompt = system_prompt;
                    a.model = ModelRef::new(endpoint_id, model);
                    a.temperature = temperature;
                    a.role = AgentRole::from_str_opt(&role);
                    a.use_web_search = use_web_search;
                }
            })
            .await
            .map_err(io_err)
    }

    pub async fn delete_agent(&self, id: String) -> CoreResult<(), CoreError> {
        self.store
            .mutate(|s| {
                s.agents.retain(|a| a.id != id);
                s.tasks.retain(|t| t.agent_id != id);
            })
            .await
            .map_err(io_err)
    }

    pub async fn list_agents(&self, role: String) -> Vec<AgentInfo> {
        let role = AgentRole::from_str_opt(&role);
        self.store
            .state()
            .await
            .agents
            .iter()
            .filter(|a| a.role == role)
            .map(agent_info)
            .collect()
    }

    // ----- Чаты -----

    pub async fn create_chat(&self, title: String, agent_id: String) -> CoreResult<ChatInfo, CoreError> {
        let id = crate::models::new_id();
        self.store
            .mutate(|s| {
                s.chats.push(Chat {
                    id: id.clone(),
                    title,
                    agent_id: agent_id.clone(),
                    messages: vec![],
                    created_at: chrono::Utc::now(),
                });
            })
            .await
            .map_err(io_err)?;
        Ok(self
            .store
            .state()
            .await
            .chats
            .iter()
            .find(|c| c.id == id)
            .map(chat_info)
            .unwrap())
    }

    pub async fn list_chats(&self) -> Vec<ChatInfo> {
        self.store
            .state()
            .await
            .chats
            .iter()
            .map(chat_info)
            .collect()
    }

    pub async fn delete_chat(&self, id: String) -> CoreResult<(), CoreError> {
        self.store
            .mutate(|s| {
                s.chats.retain(|c| c.id != id);
                s.tasks.retain(|t| t.chat_id != id);
            })
            .await
            .map_err(io_err)
    }

    // ----- Переписка -----

    /// Отправляет сообщение в чат и стримит ответ модели в `listener`.
    /// Возвращает полный текст ответа.
    pub async fn send_message(
        &self,
        chat_id: String,
        text: String,
        listener: Box<dyn crate::net::StreamListener>,
    ) -> CoreResult<String, CoreError> {
        let state = self.store.state().await;
        let chat = state
            .find_chat(&chat_id)
            .cloned()
            .ok_or_else(|| CoreError::NotFound(format!("chat {chat_id}")))?;
        let agent = state
            .find_agent(&chat.agent_id)
            .cloned()
            .ok_or_else(|| CoreError::NotFound(format!("agent {}", chat.agent_id)))?;
        let endpoint = state
            .find_endpoint(&agent.model.endpoint_id)
            .cloned()
            .ok_or_else(|| CoreError::NotFound(format!("endpoint {}", agent.model.endpoint_id)))?;
        let client = crate::net::Client::new(endpoint)?;

        let now = chrono::Utc::now();
        let user_msg = Message {
            id: crate::models::new_id(),
            role: "user".into(),
            content: text,
            agent_id: None,
            created_at: now,
        };
        self.store
            .mutate(|s| {
                if let Some(c) = s.chats.iter_mut().find(|c| c.id == chat_id) {
                    c.messages.push(user_msg.clone());
                }
            })
            .await
            .map_err(io_err)?;

        let mut history: Vec<Message> = vec![];
        if !agent.system_prompt.trim().is_empty() {
            history.push(Message {
                id: "sys".into(),
                role: "system".into(),
                content: agent.system_prompt.clone(),
                agent_id: Some(agent.id.clone()),
                created_at: now,
            });
        }
        history.extend(chat.messages.iter().cloned());
        history.push(user_msg);

        let full = client
            .chat_stream(&agent.model.model, &history, agent.temperature, listener)
            .await?;

        let reply = Message {
            id: crate::models::new_id(),
            role: "assistant".into(),
            content: full.clone(),
            agent_id: Some(agent.id.clone()),
            created_at: chrono::Utc::now(),
        };
        self.store
            .mutate(|s| {
                if let Some(c) = s.chats.iter_mut().find(|c| c.id == chat_id) {
                    c.messages.push(reply);
                }
            })
            .await
            .map_err(io_err)?;
        Ok(full)
    }

    // ----- Сабагенты -----

    /// Создаёт задачу для субагента и запускает её в фоне.
    pub async fn create_task(
        &self,
        chat_id: String,
        agent_id: String,
        prompt: String,
        events: Box<dyn TaskEvents>,
    ) -> CoreResult<TaskInfo, CoreError> {
        let state = self.store.state().await;
        if state.find_chat(&chat_id).is_none() {
            return Err(CoreError::NotFound(format!("chat {chat_id}")));
        }
        let agent = state
            .find_agent(&agent_id)
            .cloned()
            .ok_or_else(|| CoreError::NotFound(format!("agent {agent_id}")))?;
        if agent.role == AgentRole::Main {
            return Err(CoreError::Api("задачи выполняют только субагенты".into()));
        }
        let id = crate::models::new_id();
        self.store
            .mutate(|s| {
                s.tasks.push(SubagentTask {
                    id: id.clone(),
                    chat_id: chat_id.clone(),
                    agent_id: agent_id.clone(),
                    prompt,
                    result: String::new(),
                    status: TaskStatus::Pending,
                    error: None,
                    created_at: chrono::Utc::now(),
                });
            })
            .await
            .map_err(io_err)?;
        spawn_task(self.store.clone(), id.clone(), events);
        Ok(self
            .store
            .state()
            .await
            .tasks
            .iter()
            .find(|t| t.id == id)
            .map(task_info)
            .unwrap())
    }

    pub async fn list_tasks(&self, chat_id: Option<String>) -> Vec<TaskInfo> {
        let state = self.store.state().await;
        state
            .tasks
            .iter()
            .filter(|t| chat_id.as_ref().map(|c| &t.chat_id == c).unwrap_or(true))
            .map(task_info)
            .collect()
    }

    // ---------- Бот2бот (раннунды) ----------

    pub async fn create_round(
        &self,
        chat_id: String,
        topic: String,
        bot_ids: Vec<String>,
        max_steps: u32,
        events: Box<dyn crate::bot2bot::RoundEvents>,
    ) -> CoreResult<RoundInfo, CoreError> {
        let state = self.store.state().await;
        if state.find_chat(&chat_id).is_none() {
            return Err(CoreError::NotFound(format!("chat {chat_id}")));
        }
        let ids: Vec<String> = bot_ids
            .iter()
            .filter(|id| state.find_agent(id).is_some())
            .cloned()
            .collect();
        if ids.is_empty() {
            return Err(CoreError::Api("нужно выбрать хотя бы одного бота".into()));
        }
        let id = crate::models::new_id();
        let now = chrono::Utc::now();
        self.store
            .mutate(|s| {
                s.rounds.push(crate::bot2bot::BotRound {
                    id: id.clone(),
                    chat_id: chat_id.clone(),
                    topic: topic.clone(),
                    participants: ids.clone(),
                    max_steps,
                    status: crate::bot2bot::RoundStatus::Idle,
                    stop_reason: None,
                    messages: vec![],
                    created_at: now,
                });
            })
            .await
            .map_err(io_err)?;
        crate::bot2bot::spawn_round(
            self.store.clone(),
            self.rounds.clone(),
            id.clone(),
            std::sync::Arc::from(events),
        );
        Ok(self
            .store
            .state()
            .await
            .rounds
            .iter()
            .find(|r| r.id == id)
            .map(round_info)
            .unwrap())
    }

    pub async fn pause_round(&self, round_id: String) -> CoreResult<(), CoreError> {
        self.rounds.send(&round_id, crate::bot2bot::RoundCommand::Pause).await;
        Ok(())
    }

    pub async fn resume_round(&self, round_id: String) -> CoreResult<(), CoreError> {
        self.rounds.send(&round_id, crate::bot2bot::RoundCommand::Run).await;
        Ok(())
    }

    pub async fn stop_round(&self, round_id: String) -> CoreResult<(), CoreError> {
        self.rounds.send(&round_id, crate::bot2bot::RoundCommand::Stop).await;
        Ok(())
    }

    pub async fn list_rounds(&self, chat_id: Option<String>) -> Vec<RoundInfo> {
        self.store
            .state()
            .await
            .rounds
            .iter()
            .filter(|r| chat_id.as_ref().map(|c| &r.chat_id == c).unwrap_or(true))
            .map(round_info)
            .collect()
    }

    // ---------- Компьютер-агент (CDP/VNC/SSH) ----------

    /// Подключение к CDP-цели (ws://…). Возвращает статус-строку.
    pub async fn computer_connect(&self, cdp_url: String) -> CoreResult<String, CoreError> {
        let client = crate::computer::CdpClient::connect(&cdp_url).await?;
        client.enable_page().await?;
        {
            let mut guard = self.computer.lock().unwrap();
            guard.cdp = Some(client);
        }
        Ok(format!("cdp connected: {cdp_url}"))
    }


    pub async fn computer_navigate(&self, url: String) -> CoreResult<String, CoreError> {
        let cdp = cdp_of(&self.computer)?;
        cdp.navigate(&url).await?;
        Ok(format!("navigated: {url}"))
    }

    pub async fn computer_screenshot(&self) -> CoreResult<String, CoreError> {
        let cdp = cdp_of(&self.computer)?;
        cdp.screenshot().await
    }

    pub async fn computer_click(&self, x: f64, y: f64) -> CoreResult<(), CoreError> {
        let cdp = cdp_of(&self.computer)?;
        cdp.click(x, y).await
    }

    pub async fn computer_type(&self, text: String) -> CoreResult<(), CoreError> {
        let cdp = cdp_of(&self.computer)?;
        cdp.type_text(&text).await
    }

    pub async fn computer_vnc_hello(&self, vnc_url: String) -> CoreResult<String, CoreError> {
        crate::computer::vnc_hello(&vnc_url).await
    }

    pub async fn computer_ssh_probe(&self, ssh_url: String) -> CoreResult<String, CoreError> {
        crate::computer::ssh_probe(&ssh_url).await
    }
}

pub type CoreResult<T, E> = Result<T, E>;