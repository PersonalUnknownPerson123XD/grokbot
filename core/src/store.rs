//! Персистентность: состояние приложения в `state.json` внутри files dir.

use std::path::PathBuf;

use tokio::sync::RwLock;

use crate::models::AppState;

#[derive(Debug)]
pub struct Store {
    dir: PathBuf,
    state: RwLock<AppState>,
}

impl Store {
    /// Синхронное открытие (вызывается из FFI-конструктора на JNI-потоке).
    pub fn open_sync(dir: impl Into<PathBuf>) -> std::io::Result<Self> {
        let dir = dir.into();
        std::fs::create_dir_all(&dir)?;
        let path = dir.join("state.json");
        let state = if path.exists() {
            let raw = std::fs::read_to_string(&path)?;
            serde_json::from_str(&raw).unwrap_or_default()
        } else {
            AppState::default()
        };
        Ok(Self {
            dir,
            state: RwLock::new(state),
        })
    }

    /// Открывает (или создаёт) стор в `dir`.
    pub async fn open(dir: impl Into<PathBuf>) -> std::io::Result<Self> {
        let dir = dir.into();
        tokio::fs::create_dir_all(&dir).await?;
        let path = dir.join("state.json");
        let state = if path.exists() {
            let raw = tokio::fs::read_to_string(&path).await?;
            serde_json::from_str(&raw).unwrap_or_default()
        } else {
            AppState::default()
        };
        Ok(Self {
            dir,
            state: RwLock::new(state),
        })
    }

    pub async fn state(&self) -> AppState {
        self.state.read().await.clone()
    }

    /// Мутация состояния + атомарная запись на диск.
    pub async fn mutate<T>(&self, f: impl FnOnce(&mut AppState) -> T) -> std::io::Result<T> {
        let mut guard = self.state.write().await;
        let out = f(&mut guard);
        self.persist(&guard).await?;
        Ok(out)
    }

    async fn persist(&self, state: &AppState) -> std::io::Result<()> {
        let tmp = self.dir.join("state.json.tmp");
        let raw = serde_json::to_vec_pretty(state)
            .map_err(|e| std::io::Error::new(std::io::ErrorKind::InvalidData, e))?;
        tokio::fs::write(&tmp, raw).await?;
        tokio::fs::rename(&tmp, self.dir.join("state.json")).await?;
        Ok(())
    }
}