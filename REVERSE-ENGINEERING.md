# Реверс-инжиниринг Grok (Android) — findings

Источник: APK `ai.x.grok` 1.2.63-release.00 (versionCode 11263200), скачан с APKMirror
(бандл `base.apk` + сплиты), minSdk 29 / targetSdk 36 / compileSdk 37 (Android 17),
24 языка, подпись Play. Декомпиляция: jadx 1.5.5 (`--no-res`), 7 dex, ~35k классов.

## Архитектура приложения (из `w6/l.java` и модели)

Приложение — **нативный Kotlin + Jetpack Compose** (не Flutter/RN),Modular monolith:

| Слой | Реализация |
|---|---|
| UI | Compose, корневой `ai.x.grok.main.GrokActivity`, `RootNavState` (Loading → app) |
| Навигация | HomePager: Chat / Imagine (ImageFeed) / Build; HistoryRoot: History / Tasks |
| Сеть (чат) | WebSocket-шлюз `wss://grok.com/ws/mgw/` (protobuf-подобный фрейм) |
| Сеть (боты) | `wss://grok.com/ws/bot/` — ретрансляция ботов (`botrelay`, SearchAnswerWire) |
| Медиа | `wss://grok-v2.x.ai/ws/imagine/listen`, `wss://grok-v2.x.ai/ws/app_chat/stream_audio` |
| Голос | `wss://grok.com/ws/v1/stt` + AIDL-сервис (`IVoiceClient/IVoiceReply`) |
| Computer-use | `https://computer-hub.grok.com/` + VNC-клиент в assets |
| HTTP | `https://grok.com/` (SvelteKit-style `/_data/…`, `/_worker/typeahead`) |
| Ассеты | `assets.x.ai`, `assets.grok.com` |
| Auth | SSO `accounts.x.ai` / `auth.x.ai` (xAI OAuth, id_token) |
| Прочее | Ably (realtime), Firebase, Braze, Mixpanel, Plaid (банк-триггеры), Intercom |

## Фичи (домен, Kotlin-serialization дескрипторы)

- **Chat**: GrokChatComponent, модели (`GrokModelId`), карточки-вложения, стриминг, Think-режим
- **Imagine**: генерация картинок/видео, шаблоны, reference picker, i2v, singlemedia
- **Voice**: голосовые режимы, личности голоса (`VoicePersonality`), захват с камеры
- **Bots** (наши «субагенты»): боты с промптами/аватарами/секретами, MCP-установки,
  group chat read-only, routines/триггеры, phonehost tools (Google Home, Calendar, Contacts)
- **Automations/Tasks**: GrokTaskId, GrokTaskScheduleId, GrokTaskStatus (Completed/Archived),
  триггеры (в т.ч. банковские через Plaid), webhook URL + signing secret
- **Settings**: Memory (память), Customize (пресеты: Socratic/Formal/Concise/Custom),
  Shared links, Recently deleted
- **Projects**: ProjectFormComponent
- **History**: чаты + задачи, workspace state

## Что клонируем (маппинг на GrokBot)

| Grok | GrokBot |
|---|---|
| Home pager: Chat / Imagine / Build | Чаты (+ Агенты) — Imagine/Build в следующей фазе |
| HistoryRoot: History / Tasks | Чаты / Сабагенты-задачи |
| Bots (промпт, модель, аватар) | Агенты (main/sub) с системным промптом + моделью |
| Routines/Automations | Задачи сабагентам (chat-scoped) |
| Веб-поиск в бот-релее | Turboseek через эндпоинт-ключ |
| accounts.x.ai SSO | — (намеренно вырезано, только API-ключи) |
| Model picker (SuperGrokType) | ModelRef из эндпоинта |
| Grok-дизайн (dark, minimal) | Наш MD3 dark-first в той же стилистике |

Отличия нашего клиента: несколько OpenAI-совместимых эндпоинтов одновременно,
отсутствие аккаунтов/платежей, Rust-ядро, открытая модель данных.