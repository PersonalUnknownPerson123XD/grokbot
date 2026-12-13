//! Бот2бот: раннуды — главный агент ставит тему, боты по очереди отвечают,
//! модератор (опц.) суммирует. Управление: пауза/стоп через watch-канал.

use std::collections::HashMap;
use std::sync::Arc;

use chrono::Utc;
use serde::{Deserialize, Serialize};
use tokio::sync::watch;

use crate::models::{Agent, AgentRole, Chat, Message};
use crate::net::{Client, CoreError, CoreResult, StreamListener};
use crate::store::Store;

/// Статус раннунда.
#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "snake_case")]
pub enum RoundStatus {
    Idle,
    Running,
    Paused,
    Done,
    Failed,
}

impl RoundStatus {
    pub fn as_str(&self) -> &'static str {
        match self {
            RoundStatus::Idle => "idle",
            RoundStatus::Running => "running",
            RoundStatus::Paused => "paused",
            RoundStatus::Done => "done",
            RoundStatus::Failed => "failed",
        }
    }
}

/// Сообщение в раннунде.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct RoundMessage {
    pub id: String,
    pub bot_id: String,
    pub bot_name: String,
    pub content: String,
    pub step: u32,
    pub created_at: DateTime<Utc>,
}

use chrono::DateTime;

/// Раннунд бот2бот.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct BotRound {
    pub id: String,
    pub chat_id: String,
    pub topic: String,
    pub participants: Vec<String>,
    pub max_steps: u32,
    pub status: RoundStatus,
    #[serde(default)]
    pub stop_reason: Option<String>,
    #[serde(default)]
    pub messages: Vec<RoundMessage>,
    pub created_at: DateTime<Utc>,
}

/// Колбэки раннунда в UI.
#[uniffi::export(callback_interface)]
pub trait RoundEvents: Send + Sync {
    fn on_round_delta(&self, round_id: String, bot_id: String, text: String);
    fn on_round_done(&self, round_id: String);
    fn on_round_error(&self, round_id: String, message: String);
}

/// Активные управляющие каналы паузы/остановки.
pub struct RoundControls {
    channels: Arc<tokio::sync::RwLock<HashMap<String, watch::Sender<RoundCommand>>>>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum RoundCommand {
    Run,
    Pause,
    Stop,
}

impl Default for RoundControls {
    fn default() -> Self {
        Self {
            channels: Arc::new(tokio::sync::RwLock::new(HashMap::new())),
        }
    }
}

impl RoundControls {
    pub async fn register(&self, id: &str) -> watch::Receiver<RoundCommand> {
        let (tx, rx) = watch::channel(RoundCommand::Run);
        self.channels.write().await.insert(id.to_string(), tx);
        rx
    }

    pub async fn send(&self, id: &str, cmd: RoundCommand) {
        if let Some(tx) = self.channels.read().await.get(id) {
            let _ = tx.send(cmd);
        }
    }

    pub async fn unregister(&self, id: &str) {
        self.channels.write().await.remove(id);
    }
}

/// Запуск раннунда в фоне.
pub fn spawn_round(
    store: Arc<Store>,
    controls: Arc<RoundControls>,
    round_id: String,
    events: Arc<dyn RoundEvents>,
) {
    crate::runtime::runtime().spawn(async move {
        let _ = run_round(store.clone(), controls.clone(), &round_id, events.clone()).await;
        controls.unregister(&round_id).await;
    });
}

async fn run_round(
    store: Arc<Store>,
    controls: Arc<RoundControls>,
    round_id: &str,
    events: Arc<dyn RoundEvents>,
) -> CoreResult<()> {
    let state = store.state().await;
    let round = state
        .rounds
        .iter()
        .find(|r| r.id == round_id)
        .cloned()
        .ok_or_else(|| CoreError::NotFound(format!("round {round_id}")))?;
    let _chat: Chat = state
        .find_chat(&round.chat_id)
        .cloned()
        .ok_or_else(|| CoreError::NotFound(format!("chat {}", round.chat_id)))?;

    let mut rx = controls.register(round_id).await;
    store
        .mutate(|s| {
            if let Some(r) = s.rounds.iter_mut().find(|r| r.id == round_id) {
                r.status = RoundStatus::Running;
            }
        })
        .await
        .map_err(|e| CoreError::Io(e.to_string()))?;

    let agents: HashMap<String, Agent> = state
        .agents
        .iter()
        .filter(|a| round.participants.contains(&a.id) && a.role == AgentRole::Sub || round.participants.contains(&a.id) && a.role == AgentRole::Main)
        .map(|a| (a.id.clone(), a.clone()))
        .collect();

    for (i, bot_id) in round.participants.iter().cycle().enumerate() {
        if i as u32 >= round.max_steps {
            break;
        }
        // проверка команд
        loop {
            let cmd = *rx.borrow();
            match cmd {
                RoundCommand::Stop => {
                    finish(store.clone(), round_id, RoundStatus::Done, Some("остановлен"), &events).await;
                    return Ok(());
                }
                RoundCommand::Pause => {
                    store
                        .mutate(|s| {
                            if let Some(r) = s.rounds.iter_mut().find(|r| r.id == round_id) {
                                r.status = RoundStatus::Paused;
                            }
                        })
                        .await
                        .map_err(|e| CoreError::Io(e.to_string()))?;
                    while *rx.borrow() == RoundCommand::Pause {
                        if rx.changed().await.is_err() {
                            break;
                        }
                    }
                    if *rx.borrow() == RoundCommand::Stop {
                        finish(store.clone(), round_id, RoundStatus::Done, Some("остановлен"), &events).await;
                        return Ok(());
                    }
                }
                RoundCommand::Run => break,
            }
        }

        let Some(agent) = agents.get(bot_id).cloned() else {
            continue;
        };
        let Some(endpoint) = state.find_endpoint(&agent.model.endpoint_id).cloned() else {
            continue;
        };
        let client = Client::new(endpoint)?;

        // история: тема + предыдущие сообщения
        let mut history: Vec<Message> = vec![Message {
            id: "sys".into(),
            role: "system".into(),
            content: format!(
                "Тема обсуждения: {}\nТы участвуешь в обсуждении с другими ботами. Отвечай кратко и по делу.",
                round.topic
            ),
            agent_id: Some(agent.id.clone()),
            created_at: Utc::now(),
        }];
        for m in &round.messages {
            history.push(Message {
                id: m.id.clone(),
                role: "user".into(),
                content: format!("{}: {}", m.bot_name, m.content),
                agent_id: None,
                created_at: m.created_at,
            });
        }
        let msg_id = crate::models::new_id();
        history.push(Message {
            id: msg_id.clone(),
            role: "user".into(),
            content: "Твой ход — ответи на последнее сообщение.".into(),
            agent_id: None,
            created_at: Utc::now(),
        });

        let round_id_owned = round_id.to_string();
        let events_clone = events.clone();
        let bot_id_owned = bot_id.clone();
        struct Collector {
            round_id: String,
            bot_id: String,
            events: Arc<dyn RoundEvents>,
            buffer: String,
        }
        let collector = Box::new(Collector {
            round_id: round_id_owned.clone(),
            bot_id: bot_id_owned.clone(),
            events: events_clone,
            buffer: String::new(),
        });
        impl StreamListener for Collector {
            fn on_delta(&self, text: String) {
                self.events
                    .on_round_delta(self.round_id.clone(), self.bot_id.clone(), text);
            }
            fn on_done(&self) {}
            fn on_error(&self, message: String) {
                self.events.on_round_error(self.round_id.clone(), message);
            }
        }

        let text = client
            .chat_stream(&agent.model.model, &history, agent.temperature, collector)
            .await?;
        // пишем сообщение в стор
        let _ = store
            .mutate(|s| {
                if let Some(r) = s.rounds.iter_mut().find(|r| r.id == round_id_owned) {
                    r.messages.push(RoundMessage {
                        id: crate::models::new_id(),
                        bot_id: bot_id_owned.clone(),
                        bot_name: agent.name.clone(),
                        content: text.clone(),
                        step: r.messages.len() as u32 + 1,
                        created_at: Utc::now(),
                    });
                }
            })
            .await;
    }

    finish(store, round_id, RoundStatus::Done, Some("лимит шагов"), &events).await;
    Ok(())
}

async fn finish(
    store: Arc<Store>,
    round_id: &str,
    status: RoundStatus,
    reason: Option<&str>,
    events: &Arc<dyn RoundEvents>,
) {
    let _ = store
        .mutate(|s| {
            if let Some(r) = s.rounds.iter_mut().find(|r| r.id == round_id) {
                r.status = status;
                r.stop_reason = reason.map(|s| s.to_string());
            }
        })
        .await;
    events.on_round_done(round_id.to_string());
}

