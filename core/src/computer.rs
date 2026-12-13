//! Компьютер-агент: CDP (Chrome DevTools Protocol), заглушки VNC/SSH.
//! CDP-транспорт — WebSocket до `ws://host:port/devtools/page/<id>`
//! (или `wss://` с секретом). Скриншоты и входные события идут командами
//! `Page.captureScreenshot`, `Input.dispatchMouseEvent`, `Input.insertText`.

use std::collections::VecDeque;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::Arc;

use futures_util::{SinkExt, StreamExt};
use serde_json::{json, Value};
use tokio::sync::Mutex;
use tokio_tungstenite::connect_async;
use tokio_tungstenite::tungstenite::Message as WsMessage;

use crate::net::{CoreError, CoreResult};

/// Тип транспорта компьютер-агента.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum TransportKind {
    Cdp,
    Vnc,
    Ssh,
}

impl TransportKind {
    pub fn as_str(&self) -> &'static str {
        match self {
            TransportKind::Cdp => "cdp",
            TransportKind::Vnc => "vnc",
            TransportKind::Ssh => "ssh",
        }
    }
    pub fn from_str_opt(s: &str) -> Self {
        match s {
            "vnc" => TransportKind::Vnc,
            "ssh" => TransportKind::Ssh,
            _ => TransportKind::Cdp,
        }
    }
}

/// Цель компьютер-агента.
#[derive(Debug, Clone)]
pub struct ComputerTarget {
    pub kind: TransportKind,
    /// CDP: ws://localhost:9222/devtools/page/XXXX ; VNC: vnc://host:5900 ;
    /// SSH: ssh://user@host:22
    pub url: String,
    pub secret: Option<String>,
}

/// Результат шага компьютер-агента.
#[derive(Debug, Clone)]
pub struct ComputerStepResult {
    pub ok: bool,
    pub message: String,
    pub screenshot_base64: Option<String>,
}

/// Минимальный CDP-клиент (id-matched команды).
pub struct CdpClient {
    ws: Mutex<
        tokio_tungstenite::WebSocketStream<
            tokio_tungstenite::MaybeTlsStream<tokio::net::TcpStream>,
        >,
    >,
    next_id: AtomicU64,
}

impl CdpClient {
    pub async fn connect(url: &str) -> CoreResult<Arc<Self>> {
        let (ws, _resp) = connect_async(url)
            .await
            .map_err(|e| CoreError::Http(format!("cdp connect {url}: {e}")))?;
        Ok(Arc::new(Self {
            ws: Mutex::new(ws),
            next_id: AtomicU64::new(1),
        }))
    }

    async fn command(&self, method: &str, params: Value) -> CoreResult<Value> {
        let id = self.next_id.fetch_add(1, Ordering::SeqCst);
        let frame = json!({ "id": id, "method": method, "params": params });
        {
            let mut ws = self.ws.lock().await;
            ws.send(WsMessage::Text(
                frame.to_string().into(),
            ))
                .await
                .map_err(|e| CoreError::Http(format!("cdp send: {e}")))?;
        }
        // ждём ответ с нашим id (события игнорируем)
        loop {
            let msg = {
                let mut ws = self.ws.lock().await;
                ws.next().await
            };
            let Some(msg) = msg else {
                return Err(CoreError::Http("cdp: поток закрыт".into()));
            };
            match msg.map_err(|e| CoreError::Http(e.to_string()))? {
                WsMessage::Text(t) => {
                    let v: Value = serde_json::from_str(&t)
                        .map_err(|e| CoreError::Json(e.to_string()))?;
                    if v.get("id").and_then(|i| i.as_u64()) == Some(id) {
                        if let Some(err) = v.get("error") {
                            return Err(CoreError::Api(format!("{err}")));
                        }
                        return Ok(v.get("result").cloned().unwrap_or(Value::Null));
                    }
                }
                WsMessage::Close(_) => return Err(CoreError::Http("cdp closed".into())),
                _ => {}
            }
        }
    }

    /// Включить домены перед командами.
    pub async fn enable_page(&self) -> CoreResult<()> {
        self.command("Page.enable", json!({})).await?;
        Ok(())
    }

    pub async fn navigate(&self, url: &str) -> CoreResult<()> {
        self.enable_page().await?;
        self.command("Page.navigate", json!({ "url": url })).await?;
        Ok(())
    }

    /// Скриншот viewport → base64 PNG.
    pub async fn screenshot(&self) -> CoreResult<String> {
        let res = self
            .command("Page.captureScreenshot", json!({ "format": "png" }))
            .await?;
        res.get("data")
            .and_then(|d| d.as_str())
            .map(|s| s.to_string())
            .ok_or_else(|| CoreError::Api("cdp screenshot: нет data".into()))
    }

    pub async fn click(&self, x: f64, y: f64) -> CoreResult<()> {
        for (typ, button) in [("mousePressed", "left"), ("mouseReleased", "left")] {
            self.command(
                "Input.dispatchMouseEvent",
                json!({
                    "type": typ,
                    "x": x,
                    "y": y,
                    "button": button,
                    "clickCount": 1,
                }),
            )
            .await?;
        }
        Ok(())
    }

    pub async fn type_text(&self, text: &str) -> CoreResult<()> {
        self.command("Input.insertText", json!({ "text": text })).await?;
        Ok(())
    }

    pub async fn key(&self, key: &str, code: u32, key_code: u32) -> CoreResult<()> {
        for typ in ["keyDown", "keyUp"] {
            self.command(
                "Input.dispatchKeyEvent",
                json!({
                    "type": typ,
                    "key": key,
                    "code": code,
                    "windowsVirtualKeyCode": key_code,
                    "nativeVirtualKeyCode": key_code,
                }),
            )
            .await?;
        }
        Ok(())
    }
}

/// Состояние сессии компьютер-агента (для FFI).
#[derive(Default)]
pub struct ComputerSessionStore {
    pub cdp: Option<Arc<CdpClient>>,
    pub log: VecDeque<String>,
}

/// VNC: пока только рукопожатие (реализация декодера кадров — T3.6, фаза 2).
pub async fn vnc_hello(url: &str) -> CoreResult<String> {
    use tokio::io::{AsyncReadExt, AsyncWriteExt};
    let stream = tokio::net::TcpStream::connect(url.trim_start_matches("vnc://"))
        .await
        .map_err(|e| CoreError::Http(format!("vnc {url}: {e}")))?;
    let (mut r, mut w) = stream.into_split();
    let mut banner = [0u8; 12];
    r.read_exact(&mut banner)
        .await
        .map_err(|e| CoreError::Http(format!("vnc banner: {e}")))?;
    w.write_all(b"RFB 003.008\n")
        .await
        .map_err(|e| CoreError::Http(e.to_string()))?;
    Ok(String::from_utf8_lossy(&banner).to_string())
}

/// SSH: требует отдельного транспорта (T3.6, фаза 3).
pub async fn ssh_probe(url: &str) -> CoreResult<String> {
    use tokio::io::{AsyncReadExt, AsyncWriteExt};
    let addr = url
        .trim_start_matches("ssh://")
        .split('@')
        .next_back()
        .unwrap_or(url);
    let stream = tokio::net::TcpStream::connect(addr)
        .await
        .map_err(|e| CoreError::Http(format!("ssh {addr}: {e}")))?;
    let (mut r, mut w) = stream.into_split();
    let mut banner = [0u8; 64];
    let n = r.read(&mut banner).await.unwrap_or(0);
    w.write_all(b"SSH-2.0-GrokBot\r\n").await.ok();
    Ok(format!(
        "{}",
        String::from_utf8_lossy(&banner[..n]).trim_end()
    ))
}