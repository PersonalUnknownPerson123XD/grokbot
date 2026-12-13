# GrokBot — план разработки

Клон клиента Grok (чистая комната): нативный Android, Material Design 3, дизайн вдохновлён Grok,
логика на Rust, UI на Jetpack Compose.

## Стек

| Слой | Технология |
|---|---|
| UI | Kotlin + Jetpack Compose + Material 3 (dark-first) |
| Ядро | Rust (`grokbot-core`): эндпойнты, модели, сеть, сабагенты, стор |
| Мост | UniFFI (Rust <-> Kotlin/JNI), `.so` от `cargo-ndk` |
| Сеть | OpenAI-совместимый API (`/chat/completions`, SSE-стриминг) |
| Билд | Gradle + AGP, `aapt2`/`d8`/`apksigner` из Termux |

## Модель данных

- **Endpoint**: имя, base_url, api_key (без логина/пароля — только ключ), флаг активности.
- **ModelRef**: эндпойнт + id модели; список моделей тянется с эндпойнта (`/models`) или задаётся вручную.
- **Agent**: имя, системный промпт, модель (ModelRef), температура, роль (`Main` / `Sub`).
- **Chat**: выбранный главный агент, список сообщений.
- **SubagentTask**: задача, созданная главным агентом; у сабагента свой ModelRef + свой промпт;
  параллельный запуск нескольких задач, стрим статусов в UI.

## Этапы

- [ ] **0. Окружение** — Rust+Gradle+SDK-заглушка (android.jar из Robolectric + symlink на Termux-бинари), проверка hello-world APK.
- [ ] **1. Скелет приложения** — Compose MD3, навигация, тема в стиле Grok (тёмная, крупные скругления), пустые экраны.
- [ ] **2. Rust-ядро: стор + эндпойнты + чат со стримингом** — CRUD эндпойнтов/моделей, чат с потоковым выводом.
- [ ] **3. Сабагенты** — создание агентов, делегирование задач главным агентом, параллельные запуски, UI панель сабагентов.
- [ ] **4. Полировка** анимаций, тёмная/светлая темы, настройки, экспорт/импорт конфигов, иконка.
- [ ] **5. Релиз** — подписанный APK (debug + release keystore), инструкция по установки.

## Структура

```
grokbot/
  core/      Rust crate grokbot-core
  android/   Gradle-проект (Compose MD3)
  tools/     setup-sdk.sh, build-rust.sh, build-apk.sh
```

## Ограничения среды

- Termux/aarch64: NDK 29 (Termux `ndk-multilib`), rust-std-aarch64-linux-android, cargo-ndk.
- RAM ~1.5 ГБ свободно: Gradle запускать с `-Xmx1g`, без daemon.
- Диск ~14 ГБ: после сборки `pkg clean` и `~/.gradle/caches` периодически чистить.