//! GrokBot core library.
//!
//! Слои:
//! - [`models`]  — домен: эндпойнты, модели, агенты, чаты, сообщения, задачи сабагентов;
//! - [`store`]   — JSON-персистентность в файлы приложения;
//! - [`net`]     — OpenAI-совместимый клиент со стримингом;
//! - [`runtime`] — tokio-рантайм, живущий внутри нативной библиотеки;
//! - [`orchestrator`] — делегирование задач сабагентам;
//! - [`ffi`]    — экспорт в Kotlin через UniFFI.

uniffi::setup_scaffolding!();

pub mod bot2bot;
pub mod computer;
pub mod models;
pub mod net;
pub mod orchestrator;
pub mod runtime;
pub mod store;
pub mod tools;

mod ffi;

pub use ffi::Core;

use crate::net::CoreError;

pub type CoreResult<T> = Result<T, CoreError>;