//! Инструменты: веб-поиск через PaxSenix Turboseek
//! (`GET /ai-search/turboseek?text=...`, Bearer-ключ эндпоинта).

use serde_json::Value;

use crate::net::{CoreError, CoreResult};

#[derive(Debug, Clone, uniffi::Record)]
pub struct SearchSource {
    pub title: String,
    pub url: String,
    pub content: String,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct SearchResult {
    pub answer: String,
    pub sources: Vec<SearchSource>,
}

/// Выполняет поиск. `url` — полный URL turboseek-эндпоинта.
pub async fn turboseek(
    http: &reqwest::Client,
    url: &str,
    api_key: &str,
    query: &str,
) -> CoreResult<SearchResult> {
    let resp = http
        .get(url)
        .query(&[("text", query)])
        .bearer_auth(api_key)
        .send()
        .await
        .map_err(|e| CoreError::Http(e.to_string()))?;
    let status = resp.status();
    let body: Value = resp
        .json()
        .await
        .map_err(|e| CoreError::Http(e.to_string()))?;
    if !status.is_success() {
        return Err(CoreError::Api(format!(
            "search HTTP {}",
            status.as_u16()
        )));
    }
    let answer = body
        .get("answer")
        .and_then(|a| a.as_str())
        .unwrap_or_default()
        .to_string();
    let sources = body
        .get("sources")
        .and_then(|s| s.as_array())
        .map(|arr| {
            arr.iter()
                .map(|s| SearchSource {
                    title: s.get("title").and_then(|v| v.as_str()).unwrap_or("").into(),
                    url: s.get("url").and_then(|v| v.as_str()).unwrap_or("").into(),
                    content: s
                        .get("content")
                        .and_then(|v| v.as_str())
                        .unwrap_or("")
                        .chars()
                        .take(2000)
                        .collect(),
                })
                .collect()
        })
        .unwrap_or_default();
    Ok(SearchResult { answer, sources })
}

/// Форматирует результат поиска как контекст для модели.
pub fn as_context(result: &SearchResult) -> String {
    use std::fmt::Write;
    let mut out = String::new();
    if !result.answer.is_empty() {
        let _ = writeln!(out, "Веб-поиск (сводка): {}", result.answer);
    }
    for (i, s) in result.sources.iter().take(5).enumerate() {
        let _ = writeln!(out, "[{}] {} — {}\n{}", i + 1, s.title, s.url, s.content);
    }
    out
}