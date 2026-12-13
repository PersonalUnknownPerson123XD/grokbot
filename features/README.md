# Фичи GrokBot — индекс

Документы фич: для каждой — «Что в Grok» (по реверсу `ai.x.grok` 1.2.63) →
«Как реализуем у себя» (Rust-ядро + Compose MD3) → «Как отображается у
пользователя» → задачи из `../todo.md`.

| Файл | Содержание | Задачи |
|---|---|---|
| [architecture.md](architecture.md) | Слои UI⇄UniFFI⇄Rust↔сеть, потоки данных, планировщик, расширение | T6.2 |
| [chat.md](chat.md) | Чат: транспорт, стриминг, markdown/артефакты, think, вложения, правки, лимиты | T4.2, T6.3 |
| [bots.md](bots.md) | **Каталог фич ботов Grok (23 раздела)** — промпт, аватар, MCP-инструменты, vault, group chat, routines, шаблоны, отказы, phonehost | T7.1–T7.13 |
| [bot2bot.md](bot2bot.md) | Раннуды бот2бот: RoundRunner, модератор, стоп-условия, UI-лента | T3.4, T4.5, T6.5 |
| [automations.md](automations.md) | Автоматизации: триггеры, расписания, webhook+HMAC, история, уведомления | T3.5, T4.6, T6.6 |
| [voice.md](voice.md) | Голос: STT/TTS, личности голоса, режим разговора, субтитры | T3.7, T4.8, T6.7 |
| [imagine.md](imagine.md) | Изображения/видео: режимы генерации, шаблоны, референсы, правки, шеринг | T3.8, T3.9, T4.9, T4.10 |
| [memory.md](memory.md) | Память ассистента: факты, области, инъекция в промпт, UI | T3.10, T4.11 |
| [customize.md](customize.md) | Кастомизация: пресеты, черты, никнейм, инструкции | T3.11 |
| [projects.md](projects.md) | Проекты: группировка чатов/файлов/ботов | T3.13 |
| [endpoints.md](endpoints.md) | Эндпоинты и типы моделей (text/voice/image/video/embedding/computer) | T1.2, T5.x |
| [security.md](security.md) | Ключи (Keystore/EncryptedFile), маскирование, что вырезано | T6.12 |

Легенда статусов в чеклистах: ❌ нет → ⚠️ частично → ✅ есть.
Ориентиры дизайна — `../design/DESIGN.md` (токены 1:1 из APK Grok).