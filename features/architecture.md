# Architecture — архитектура GrokBot

> Задачи: **T6.2** (этот документ). Смежные: T0.1–T0.5 (сборка), T3.x (ядро), T4.x (UI), T8.1 (тесты ядра).
> Этот файл — технический ориентир: как устроены слои, кто за что отвечает, как реализовать новую фичу от `models.rs` до экрана Compose.

---

## 1. Слои системы

```
┌────────────────────────────────────────────────────────────────────┐
│  ANDROID (Kotlin)                                                  │
│                                                                    │
│  MainActivity.kt          GrokBotApp.kt (NavHost + NavigationBar)  │
│       │                         │                                  │
│       ▼                         ▼                                  │
│  ui/screens/*.kt  ◄── StateFlow ── ui/AppViewModel.kt              │
│  (Chats/Chat/Agents/            (единое состояние, listener'ы)     │
│   Endpoints/Settings)                     │                        │
│                                           ▼                        │
│                          data/CoreRepository.kt (тонкая обёртка)   │
└───────────────────────────────────────┬────────────────────────────┘
                                        │  JNI / UniFFI
╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌┼╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌╌
                                        │  libgrokbot_core.so
┌───────────────────────────────────────┴────────────────────────────┐
│  RUST CORE (grokbot-core)                                          │
│                                                                    │
│  ffi.rs            — публичный контракт: #[uniffi::Object] Core,   │
│                     Record'ы (*Info), callback-interface'ы         │
│       │                                                            │
│       ├── orchestrator.rs — сабагенты (spawn_task/TaskEvents)      │
│       ├── (план) bot2bot.rs — раннунды ботов (T3.4)                │
│       ├── (план) scheduler.rs — автоматизации (T3.5)               │
│       │                                                            │
│       ▼                                                            │
│  net.rs     — OpenAI-совместимый клиент: /models, SSE-стриминг     │
│               /chat/completions, StreamListener                    │
│  tools.rs   — инструменты (сейчас: turboseek web_search)           │
│  store.rs   — AppState в filesDir/state.json (RwLock + атомарная   │
│               запись tmp→rename)                                   │
│  models.rs  — домен: Endpoint, ModelRef, Agent, Chat, Message,     │
│               SubagentTask, AppState                              │
│  runtime.rs — глобальный tokio Runtime (OnceLock, 2 worker-thread) │
└───────────────────────────────────────┬────────────────────────────┘
                                        │  HTTPS (reqwest)
                                        ▼
                    OpenAI-совместимые эндпоинты (base_url + api_key)
                    + опц. search_url (PaxSenix Turboseek)
```

**Правило слоёстости:** Kotlin никогда не лезет в домен напрямую — только через `CoreRepository` → `Core` (ffi.rs). Вся бизнес-логика (промпты, история, поиск перед ответом, статусы) — в Rust; Kotlin отвечает только за отображение и ввод. `AppViewModel` — единственный владелец `StateFlow`'ов; экраны (Compose) читают state и зовут методы VM.

---

## 2. Файлы и ответственность

| Файл | Отвечает за |
|---|---|
| `core/src/lib.rs` | Декларация модулей, `uniffi::setup_scaffolding!()`, ре-экспорт `Core` |
| `core/src/models.rs` | Домен: `Endpoint`, `ModelRef`, `Agent`, `AgentRole`, `Message`, `Chat`, `SubagentTask`, `TaskStatus`, `AppState`, `new_id()` |
| `core/src/store.rs` | `Store { dir, RwLock<AppState> }`: `open_sync` (из FFI-конструктора), `state()`, `mutate()` → атомарная запись `state.json.tmp` → rename |
| `core/src/net.rs` | `Client` (reqwest), `list_models()`, `chat_stream()` с SSE-парсингом, `StreamListener`, `CoreError` |
| `core/src/tools.rs` | `turboseek()` (веб-поиск), `as_context()` |
| `core/src/orchestrator.rs` | `spawn_task()` + `TaskEvents`: адаптер `TaskCollector` StreamListener→TaskEvents |
| `core/src/runtime.rs` | `runtime()` — `OnceLock<Runtime>`, multi_thread, 2 воркера, `enable_all()` |
| `core/src/ffi.rs` | `Core` (`#[uniffi::Object]`), `*Info`-рекорды, все `async fn` API, конструктор `Core::new(files_dir)` |
| `android/.../MainActivity.kt` | `Core(filesDir.absolutePath)` → `CoreRepository` → `AppViewModel` → `GrokBotApp` |
| `android/.../data/CoreRepository.kt` | suspend-обёртки над методами `Core`, `toUserMessage()` для ошибок |
| `android/.../ui/AppViewModel.kt` | Единое состояние (`StateFlow`), реализация `StreamListener`/`TaskEvents` inline |
| `android/.../ui/GrokBotApp.kt` | `NavHost` + bottom bar (chats/agents/endpoints/settings) |
| `android/.../ui/screens/ChatScreen.kt` | Чат: пузыри, стрим (`streaming`), `TasksPanel`, `DelegateDialog` |
| `android/.../ui/components/Common.kt` | `GrokCard`, `SectionHeader`, `LabeledText`, `VSpace` |
| `tools/build-rust.sh` | cargo-ndk → `arm64-v8a` `.so` (T0.3) |
| `tools/uniffi-gen/` | Генератор Kotlin-биндингов `uniffi.grokbot_core.*` из `.so` |
| `tools/build-apk.sh`, `tools/push.sh` | release-сборка/apksigner (T0.2), установка на устройство |

---

## 3. Жизненный цикл

### 3.1 Старт процесса
1. Система грузит `libgrokbot_core.so` при первом обращении к сгенерированному Kotlin (`System.loadLibrary` сгенерирован в `uniffi.grokbot_core`).
2. `MainActivity.onCreate` → `Core(filesDir.absolutePath)`:
   - UniFFI вызывает `Core::new` **на JNI-потоке** (синхронно);
   - внутри `Store::open_sync(dir)` читает `state.json` (или `AppState::default()`, если файла нет);
   - `Core` кладёт `Arc<Store>` в `#[uniffi::Object]`.
3. `AppViewModel.init` → `refreshAll()` — первичная загрузка endpoints/agents/chats через `viewModelScope`.

### 3.2 tokio-рантайм внутри .so
- Рантайм создаётся **лениво** при первом `runtime()` (`OnceLock`), а не при загрузке библиотеки — чтобы `Core::new` не платил за него, если ядро не используется.
- Все `async fn` в `ffi.rs` выполняются на этом рантайме: UniFFI генерирует для Kotlin suspend-функции, но suspend происходит внутри Rust — Kotlin-коллбэки `onDelta/onDone` (см. 3.3) прилетают **обратно на JNI-поток вызова**.
- Долгоживущие фоновые задачи (`spawn_task` в `orchestrator.rs:38`) используют `runtime().spawn(async move { ... })` — рантайм переживает любой отдельный FFI-вызов, поэтому стрим сообщения не прерывается при уходе экрана (при этом Kotlin-слушатель остаётся валидным, т.к. удерживается UniFFI-обёрткой коробки `Box<dyn StreamListener>`).

### 3.3 Колбэки (мост «вверх»)
| Колбэк | Объявлен | Реализует | Конвертирует в |
|---|---|---|---|
| `StreamListener` (`on_delta`, `on_done`, `on_error`) | `core/src/net.rs:11-19` | Kotlin: анонимный объект в `AppViewModel.sendToActiveChat` (там же `synchronized` для потокобезопасности накопления `streaming`) | события UI-стрима чата |
| `TaskEvents` (`on_task_delta/done/error`) | `core/src/orchestrator.rs:12-16` | Kotlin: анонимный объект в `AppViewModel.delegateTask` | события задачи субагента |

Внутри Rust адаптеры (`TaskCollector`) реализуют `StreamListener` и пересылают в `TaskEvents` — так сетевой слой (`net.rs`) ничего не знает о сабагентах.

---

## 4. Поток данных: стриминг сообщения в чат

```
Пользователь (ChatScreen)  →  vm.sendToActiveChat(text)
  │
  ├─[Kotlin]─ vm: busy=true; optimistic-сообщение пользователя в messages
  │           (id "local-<ts>", заменится серверным после завершения)
  ├─[Kotlin]─ listener = object : StreamListener { onDelta → streaming += text … }
  │
  ▼ UniFFI suspend
Core::send_message(chat_id, text, listener)                [ffi.rs:421]
  │  store.state() → chat, agent, endpoint (клон под RwLock)
  │  Client::new(endpoint)  — reqwest::Client переиспользуется на вызов
  │  store.mutate: append user Message
  │  history = [system_prompt?] + chat.messages + user_msg
  ▼
Client::chat_stream(model, history, temperature, listener)  [net.rs:68]
  │  POST {base_url}/chat/completions {stream:true}
  │  for chunk in bytes_stream:
  │     парсинг SSE "data: …" по разделителю "\n\n"
  │     delta = /choices/0/delta/content
  │     ├─► listener.on_delta(delta)  ── JNI ──► vm.streaming (StateFlow)
  │     └─► full.push_str(delta)
  └─► listener.on_done()  → vm: streaming=null, busy=false
  │  store.mutate: append assistant Message (id, agent_id, created_at)
  ▼ Kotlin
vm: messages = chat.messages (серверная копия, optimistic убран)
```

Ключевые инварианты:
- **Единственный источник правды** — `store`/`state.json`: после стрима UI перечитывает чат (`repo.chats()`), а не доверяет локальной склейке делта.
- Ошибка HTTP/сети приходит через `on_error` (и в `Err`), VM гасит `streaming/busy` и пишет `error` (`toUserMessage()` в `CoreRepository.kt:9`).
- Полный текст возвращается из `send_message` — он уже сохранён в стор,UI его не пишет повторно.

---

## 5. Поток данных: задача субагенту

```
ChatScreen (TasksPanel → DelegateDialog)  →  vm.delegateTask(agentId, prompt)
  │  events = object : TaskEvents { onTaskDelta → tasks[].result += text … }
  ▼ UniFFI suspend
Core::create_task(chat_id, agent_id, prompt, events)       [ffi.rs:497]
  │  проверки: чат существует; agent.role == Sub (иначе CoreError::Api)
  │  store.mutate: push SubagentTask{status: Pending}
  └─► spawn_task(store, task_id, events)   [orchestrator.rs:37]
          │  runtime().spawn(async { run_task(...) })   ← НЕ блокирует FFI
          ▼
     run_task:
          status → Running (store.mutate)
          history = [system_prompt агента] + [user: prompt]
          if agent.use_web_search && endpoint.search_url:
              tools::turboseek(...) → tools::as_context(res) → prefix в prompt
          Client::chat_stream(..., TaskCollector{events})
              ├─ on_delta   → events.on_task_delta(task_id, text) → VM
              ├─ on_done    → events.on_task_done
              └─ on_error   → events.on_task_error
          store.mutate: status Done+result | Failed+error
```

Важно: задача переживает закрытие экрана (живёт в рантайме), при возврате в чат `refreshTasks()` догружает состояние из стора. Параллельных задач пока не ограничиваем численно, но каждая — один `tokio::spawn`; лимиты на чат — в backlog (T3.15).

---

## 6. Планировщик автоматизаций (T3.5, T4.6)

Пока не реализован; проектные решения, чтобы не ломать слои:

```
scheduler.rs (новый модуль ядра):
  Scheduler { store, jobs: HashMap<job_id, JobHandle> }
  JobHandle { cancel: tokio::sync::watch::Sender<bool>, ... }

  start(store):  runtime().spawn(tick_loop)   — раз в 1 с проверяет
                 «пора ли» (interval/cron на ближайший запуск),
  fire(job):     runtime().spawn(выполнение):
                   either run_task(субагент) | chat_stream(главный агент)
                   → история выполнений в AppState.automation_runs
                   → события в UI через AutomationEvents (on_run_started/delta/done/error)
```

- `models.rs` += `Automation { id, name, trigger: Trigger, action: Action, enabled, last_run_at }`,
  `Trigger::{Interval{secs}, Cron{expr}, Webhook{path, secret}}`, `Action::{Task{agent_id,prompt}, Chat{agent_id,prompt}}`.
- Webhook: отдельная лёгкая задача- acceptor (axum/hyper внутри рантайма) с проверкой HMAC-секрета — только если включён; иначе ввода нет.
- Хранение: `AppState.automations: Vec<Automation>` (T3.12: миграция `#[serde(default)]`).
- UI: список/редактор/лог — T4.6.

---

## 7. Как расширять систему

### 7.1 Новый kind модели (T3.1)
1. `models.rs`: `enum ModelKind { Text, Voice, Image, Video, Embedding, Computer }` + `as_str/from_str_opt`; `Endpoint.kinds: Vec<ModelKind>` (`#[serde(default)]` → пусто = `[Text]` для старых записей).
2. `AppState.default_models: Vec<(ModelKind, ModelRef)>` — дефолт на kind (T5.2).
3. `ffi.rs`: прокинуть `kind` в `EndpointInfo`/`AgentInfo`, методы выбора дефолта.
4. Реализация kind'а: `text` — `net.rs` chat_stream (есть); `image` — POST `/images/generations`; `voice` — STT/TTS WebSocket (T3.7); `video` — job + polling (T3.9); `embedding` — POST `/embeddings`; `computer` — транспорт CDP/VNC/SSH (T3.6).
5. UI: чипсы kind'а на панели модели (T4.3), карточки в онбординге (T1.2), фильтр в настройках (T4.12). Подробности — `features/endpoints.md`.

### 7.2 Новый инструмент (T3.3)
1. `tools.rs` (или новый `tools/`-модуль): чистая async-функция + `#[derive(uniffi::Record)]` на результат — как `turboseek`/`SearchResult`.
2. Реестр: `tools::registry()` → список дескрипторов `ToolSpec { name, description, json_schema }`, включаемых тумблерами у агента (`Agent.enabled_tools: Vec<String>`).
3. Подключение в раннерах: единая функция `build_history(agent, prompt, store)` (сейчас её логика дублируется в `ffi.rs::send_message` и `orchestrator.rs::run_task` — при рефакторе вынести в `orchestrator`/`prompting.rs`) вызывает инструменты по цепочке и вклеивает `as_context`.
4. FFI: метод `Core::run_tool(...)` для ручного теста из UI + событие стрима «инструмент начат/закончен».
5. UI: тумблеры в конструкторе бота (T4.4), статус вызова в чате.

### 7.3 Общий чек-лист «новой фичи ядра → UI»
1. `models.rs`: структуры + `#[serde(default)]` на новые поля (миграция — T3.12).
2. Логика: новый модуль или `orchestrator.rs`; всё async — на `runtime()`.
3. `ffi.rs`: `*Info`-рекорд (без `DateTime` напрямую — `to_rfc3339()`), `async fn` на `Core`, callback-interface для событий.
4. Реген: `tools/uniffi-gen` → `android/app/src/main/java/uniffi/grokbot_core/grokbot_core.kt`.
5. `CoreRepository.kt`: suspend-обёртки.
6. `AppViewModel.kt`: StateFlow + реализация колбэка (с `synchronized`, если накопление строки).
7. Экран в `ui/screens/`, маршрут в `GrokBotApp.kt`.
8. `cargo test` (T8.1) + сквозной прогон (T8.2).

---

## 8. Сборка и поставка (T0.x)

```
tools/build-rust.sh → core/target/<abi>-<profile>/libgrokbot_core.so
        (arm64-v8a обязателен; armeabi-v7a опц.; strip-символы; sizeof)
tools/uniffi-gen   → grokbot_core.kt (единственный сгенерированный Kotlin)
tools/build-apk.sh → app-release.apk (aapt2 → d8 → zipalign → apksigner)
tools/push.sh      → adb install -r (+ logcat-фильтр для стрима)
```
Детали собираемости Termux — `tools/README.md` (T0.1); проверка `.so` — T0.4 (16KB align).

---

## 9. Шаги реализации

| # | Задача | Действие |
|---|---|---|
| 1 | T0.1–T0.4 | Стабилизировать сборку APK и `.so` (предпосылка всего) |
| 2 | T3.5 | `scheduler.rs` + `Automation` в `models.rs`/`ffi.rs` (раздел 6) |
| 3 | T3.4 | `bot2bot.rs` (см. `features/bot2bot.md`) — второй раннер рядом с `orchestrator.rs` |
| 4 | T3.3 | Реестр инструментов + вынести общий `build_history` из `ffi.rs`/`orchestrator.rs` |
| 5 | T8.1 | Unit-тесты: store-миграции, SSE-парсер, порядок ходов раунда, планировщик |
| 6 | T8.2 | Сквозной: endpoint → агент → чат с дельтой → задача субагенту |

## 10. Критерий готовности раздела

- [ ] Документ описывает **фактический** код (файлы/номера строк актуальны), а не только план.
- [ ] Схемы разделов 1, 4, 5 совпадают с кодом на момент последнего коммита.
- [ ] Новая фича (kind/инструмент) проходит чек-лист 7.3 без правок вне указанных файлов.
- [ ] Автоматизации (T3.5) реализованы по разделу 6 и покрыты тестом (T8.1).
- [ ] Сборка: `tools/build-rust.sh` → `uniffi-gen` → `tools/build-apk.sh` → `tools/push.sh` проходятся за один прогон на устройстве (T8.2/T8.3).