//! Доменная модель GrokBot.

use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

use crate::bot2bot::BotRound;

/// Новый идентификатор сущности.
pub fn new_id() -> String {
    // Короткий, читаемый в state.json id.
    let raw = uuid_v4();
    raw[..8].to_string()
}

fn uuid_v4() -> String {
    use std::time::{SystemTime, UNIX_EPOCH};
    let nanos = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_nanos())
        .unwrap_or(0);
    let mut state = nanos as u64 ^ 0x9E3779B97F4A7C15;
    let mut next = || {
        state = state.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407);
        ((state >> 33) as u32).to_string()
    };
    format!("{}-{}-{}-{}", next(), next(), next(), next())
}

/// Тип модели (kind). Один эндпоинт может объявлять несколько kind'ов.
#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Default)]
#[serde(rename_all = "snake_case")]
pub enum ModelKind {
    #[default]
    Text,
    Voice,
    Image,
    Video,
    Embedding,
    Computer,
}

impl ModelKind {
    pub fn as_str(&self) -> &'static str {
        match self {
            ModelKind::Text => "text",
            ModelKind::Voice => "voice",
            ModelKind::Image => "image",
            ModelKind::Video => "video",
            ModelKind::Embedding => "embedding",
            ModelKind::Computer => "computer",
        }
    }

    pub fn from_str_opt(s: &str) -> Self {
        match s {
            "voice" => ModelKind::Voice,
            "image" => ModelKind::Image,
            "video" => ModelKind::Video,
            "embedding" => ModelKind::Embedding,
            "computer" => ModelKind::Computer,
            _ => ModelKind::Text,
        }
    }
}

/// OpenAI-совместимый эндпойнт: базовый URL + API-ключ.
/// Никакой авторизации по логину/паролю — только ключ.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct Endpoint {
    pub id: String,
    pub name: String,
    /// Например `https://api.openai.com/v1`.
    pub base_url: String,
    pub api_key: String,
    /// Ручной список id моделей (если провайдер не отдаёт `/models`).
    #[serde(default)]
    pub models: Vec<String>,
    /// Kind'ы, которые поддерживает эндпоинт.
    #[serde(default)]
    pub kinds: Vec<ModelKind>,
    /// Модель «по умолчанию» на каждый kind (kind → model).
    #[serde(default)]
    pub default_models: std::collections::BTreeMap<String, String>,
    /// URL веб-поиска (PaxSenix Turboseek), опционально.
    #[serde(default)]
    pub search_url: String,
    #[serde(default)]
    pub enabled: bool,
}

impl Endpoint {
    pub fn default_model_for(&self, kind: ModelKind) -> Option<&String> {
        self.default_models.get(kind.as_str())
    }
}

/// Ссылка на модель: конкретный эндпойнт + id модели на нём.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct ModelRef {
    pub endpoint_id: String,
    pub model: String,
    #[serde(default)]
    pub kind: ModelKind,
}

/// Роль агента: главный (общается с пользователем) или субагент (получает задачи).
#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Default)]
#[serde(rename_all = "snake_case")]
pub enum AgentRole {
    #[default]
    Main,
    Sub,
}

impl AgentRole {
    pub fn as_str(&self) -> &'static str {
        match self {
            AgentRole::Main => "main",
            AgentRole::Sub => "sub",
        }
    }

    pub fn from_str_opt(s: &str) -> Self {
        match s {
            "sub" => AgentRole::Sub,
            _ => AgentRole::Main,
        }
    }
}

/// Агент: имя, промпт, модель, роль.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct Agent {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub system_prompt: String,
    pub model: ModelRef,
    #[serde(default)]
    pub temperature: f32,
    #[serde(default)]
    pub role: AgentRole,
    /// Субагент может искать в вебе перед выполнением задачи.
    #[serde(default)]
    pub use_web_search: bool,
}

/// Сообщение в чате.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct Message {
    pub id: String,
    /// "user" | "assistant" | "system"
    pub role: String,
    pub content: String,
    #[serde(default)]
    pub agent_id: Option<String>,
    pub created_at: DateTime<Utc>,
}

/// Чат: главный агент + переписка.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct Chat {
    pub id: String,
    pub title: String,
    pub agent_id: String,
    #[serde(default)]
    pub messages: Vec<Message>,
    pub created_at: DateTime<Utc>,
}

/// Статус задачи, переданной сабагенту.
#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "snake_case")]
pub enum TaskStatus {
    Pending,
    Running,
    Done,
    Failed,
}

impl TaskStatus {
    pub fn as_str(&self) -> &'static str {
        match self {
            TaskStatus::Pending => "pending",
            TaskStatus::Running => "running",
            TaskStatus::Done => "done",
            TaskStatus::Failed => "failed",
        }
    }
}

/// Задача для сабагента: создаётся главным агентом.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct SubagentTask {
    pub id: String,
    pub chat_id: String,
    pub agent_id: String,
    pub prompt: String,
    #[serde(default)]
    pub result: String,
    pub status: TaskStatus,
    #[serde(default)]
    pub error: Option<String>,
    pub created_at: DateTime<Utc>,
}

/// Корневое состояние приложения (сериализуется в `state.json`).
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct AppState {
    #[serde(default)]
    pub endpoints: Vec<Endpoint>,
    #[serde(default)]
    pub agents: Vec<Agent>,
    #[serde(default)]
    pub chats: Vec<Chat>,
    #[serde(default)]
    pub tasks: Vec<SubagentTask>,
    #[serde(default)]
    pub rounds: Vec<BotRound>,
}

impl AppState {
    pub fn find_round(&self, id: &str) -> Option<&BotRound> {
        self.rounds.iter().find(|r| r.id == id)
    }
}

impl AppState {
    pub fn find_endpoint(&self, id: &str) -> Option<&Endpoint> {
        self.endpoints.iter().find(|e| e.id == id)
    }

    pub fn find_agent(&self, id: &str) -> Option<&Agent> {
        self.agents.iter().find(|a| a.id == id)
    }

    pub fn find_chat(&self, id: &str) -> Option<&Chat> {
        self.chats.iter().find(|c| c.id == id)
    }

    pub fn main_agents(&self) -> impl Iterator<Item = &Agent> {
        self.agents.iter().filter(|a| a.role == AgentRole::Main)
    }

    pub fn sub_agents(&self) -> impl Iterator<Item = &Agent> {
        self.agents.iter().filter(|a| a.role == AgentRole::Sub)
    }
}

impl ModelRef {
    pub fn new(endpoint_id: impl Into<String>, model: impl Into<String>) -> Self {
        Self {
            endpoint_id: endpoint_id.into(),
            model: model.into(),
            kind: crate::models::ModelKind::Text,
        }
    }
}