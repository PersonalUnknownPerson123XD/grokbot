//! OpenAI-совместимый клиент: `/models` + стриминг `/chat/completions`.

use std::time::Duration;

use futures_util::StreamExt;
use serde_json::{json, Value};

use crate::models::{Endpoint, Message};

/// Колбэк стриминга в UI (Kotlin).
#[uniffi::export(callback_interface)]
pub trait StreamListener: Send + Sync {
    /// Дельта текста от модели.
    fn on_delta(&self, text: String);
    /// Генерация завершена.
    fn on_done(&self);
    /// Ошибка (сеть/HTTP/парсинг).
    fn on_error(&self, message: String);
}

#[derive(Debug, Clone)]
pub struct Client {
    http: reqwest::Client,
    endpoint: Endpoint,
}

impl Client {
    /// HTTP-клиент (переиспользуется инструментами, напр. веб-поиском).
    pub fn http(&self) -> &reqwest::Client {
        &self.http
    }

    pub fn new(endpoint: Endpoint) -> CoreResult<Self> {
        let http = reqwest::Client::builder()
            .timeout(Duration::from_secs(600))
            .connect_timeout(Duration::from_secs(20))
            .build()
            .map_err(|e| CoreError::Http(e.to_string()))?;
        Ok(Self { http, endpoint })
    }

    /// Список моделей: сначала пытаемся `/models`, иначе ручной список эндпоинта.
    pub async fn list_models(&self) -> Vec<String> {
        let url = format!("{}/models", self.endpoint.base_url.trim_end_matches('/'));
        let resp = self
            .http
            .get(&url)
            .bearer_auth(&self.endpoint.api_key)
            .send()
            .await;
        if let Ok(resp) = resp {
            if let Ok(body) = resp.json::<Value>().await {
                if let Some(arr) = body.get("data").and_then(|d| d.as_array()) {
                    let ids: Vec<String> = arr
                        .iter()
                        .filter_map(|m| m.get("id").and_then(|i| i.as_str()).map(String::from))
                        .collect();
                    if !ids.is_empty() {
                        return ids;
                    }
                }
            }
        }
        self.endpoint.models.clone()
    }

    /// Стриминг ответа модели; текст callback'ами отдаётся в `listener`.
    pub async fn chat_stream(
        &self,
        model: &str,
        history: &[Message],
        temperature: f32,
        listener: Box<dyn StreamListener>,
    ) -> CoreResult<String> {
        let messages: Vec<Value> = history
            .iter()
            .map(|m| json!({ "role": m.role, "content": m.content }))
            .collect();
        let body = json!({
            "model": model,
            "messages": messages,
            "temperature": temperature,
            "stream": true,
        });
        let url = format!(
            "{}/chat/completions",
            self.endpoint.base_url.trim_end_matches('/')
        );
        let resp = self
            .http
            .post(&url)
            .bearer_auth(&self.endpoint.api_key)
            .json(&body)
            .send()
            .await
            .map_err(|e| CoreError::Http(e.to_string()))?;

        let status = resp.status();
        if !status.is_success() {
            let text = resp.text().await.unwrap_or_default();
            let text = truncate(&text, 600);
            listener.on_error(format!("HTTP {}: {}", status.as_u16(), text));
            return Err(CoreError::Api(format!("HTTP {}", status.as_u16())));
        }

        let mut full = String::new();
        let mut stream = resp.bytes_stream();
        let mut buf = String::new();
        while let Some(chunk) = stream.next().await {
            let chunk = match chunk {
                Ok(c) => c,
                Err(e) => {
                    let msg = e.to_string();
                    listener.on_error(msg.clone());
                    return Err(CoreError::Http(msg));
                }
            };
            buf.push_str(&String::from_utf8_lossy(&chunk));
            // SSE: события разделены пустой строкой.
            while let Some(pos) = buf.find("\n\n") {
                let event: String = buf.drain(..=pos).collect();
                for line in event.lines() {
                    let Some(data) = line.strip_prefix("data:") else {
                        continue;
                    };
                    let data = data.trim();
                    if data.is_empty() || data == "[DONE]" {
                        continue;
                    }
                    if let Ok(v) = serde_json::from_str::<Value>(data) {
                        if let Some(delta) = v
                            .pointer("/choices/0/delta/content")
                            .and_then(|d| d.as_str())
                        {
                            if !delta.is_empty() {
                                full.push_str(delta);
                                listener.on_delta(delta.to_string());
                            }
                        }
                    }
                }
            }
        }
        listener.on_done();
        Ok(full)
    }
}

pub type CoreResult<T> = Result<T, CoreError>;

#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum CoreError {
    #[error("network error: {0}")]
    Http(String),
    #[error("api error: {0}")]
    Api(String),
    #[error("not found: {0}")]
    NotFound(String),
    #[error("io error: {0}")]
    Io(String),
    #[error("json error: {0}")]
    Json(String),
}

fn truncate(s: &str, max: usize) -> String {
    if s.chars().count() <= max {
        s.to_string()
    } else {
        s.chars().take(max).collect()
    }
}