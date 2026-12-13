# Bot2Bot — «общение бот2бот» (раннунды)

> Задачи: **T3.4** (ядро: раннунды), **T4.5** (UI), **T6.5** (этот документ).
> Зависимости: T3.2 (`AgentKind` с `bot`), T2.1/T2.2 (шейпы аватаров, `AgentAvatar`), T3.12 (миграции state.json), T4.1 (навигация), T3.3 (инструменты), T3.15 (лимиты/ретраи).

---

## 1. Что это

Пользователь создаёт **раунд**: выбирает 2+ ботов, задаёт **тему**, **число ходов**, опционально **модератора** и **стоп-условия**. Боты по очереди отвечают друг другу, видя весь предыдущий транскрипт. Весь процесс стримится в UI в реальном времени; пользователь может остановить/поставить на паузу. По завершении раунд сохраняется (транскрипт + итог модератора, если был).

Отличие от `SubagentTask` (`orchestrator.rs`): там один исполнитель и одна задача. Здесь — **цикл с несколькими участниками**, общей историей и управляющим циклом компонентом (`RoundRunner`).

---

## 2. Дизайн подсистемы: RoundRunner

```
              ┌──────────────────────────────────────────────┐
              │  Bot2BotRunner (новый модуль core/src/bot2bot.rs) │
              │                                              │
  участники ──┤  participants: Vec<RoundParticipant>         │
  тема     ──┤  history: Vec<RoundMessage>  (общий на раунд) │
  ходы     ──┤  current_turn: u32 / speaker: Agent           │
  модератор──┤  moderator: Option<Agent>                     │
  стоп     ──┤  stop: RoundStop + watch-канал отмены/паузы   │
              └───────┬───────────────────────┬──────────────┘
                      │ per-turn              │ per-turn
                      ▼                       ▼
              net::Client::chat_stream   (tools::… при use_web_search)
                      │
                      ▼
              RoundEvents (uniFFI callback) ──► AppViewModel ──► Bot2BotScreen
```

### 2.1 Участники
- Участник = агент с ролью `bot` (T3.2: `AgentRole` расширяется `Main | Sub | Bot`; старые значения десериализуются как сегодня, `bot` — новое).
- Бот несёт: `system_prompt` (личность), `model: ModelRef`, `use_web_search`.
- Порядок participants задаёт очередь («кто следующий»): после последнего — снова первый, пока не выработаны стоп-условия.
- Пользователь (не бот) не участвует в ходах — только управление.

### 2.2 Тема, число ходов, модератор
- **Тема** (`topic`) — вставляется как system-сообщение раунда: «Тема обсуждения: …. Отвечай по существу, кратко, оппонируй».
- **Число ходов** (`max_turns`) — общий счётчик реплик по раунду; ход = одна генерация одного бота. 0/пусто = без ограничения (но всегда есть `max_turns_total_ceiling` на случай зацикливания).
- **Модератор** (`moderator_id`, опц.) — агент (обычно text-модель), который:
  - в начале переформулирует тему в инструкцию для ботов (1 короткая генерация, тоже стримится);
  - в конце пишет **итог** («Итог модератора», `RoundMessage{kind: Summary}`),
  - может принудительно завершить раунд: если его служебный вердикт начинается с `STOP` (см. 2.4).
- Модератор видит весь транскрипт; боты — транскрипт с прошлого хода.

### 2.3 Формат сообщения раннунда (JSON в state.json)

```json
// AppState.rounds: Vec<BotRound>, AppState.round_messages: Vec<RoundMessage>
{
  "id": "a1b2c3d4",
  "topic": "Земля плоская? Разберём аргументы",
  "status": "running",                    // see 2.4
  "participants": [
    { "agent_id": "e5f6g7h8", "order": 0 },
    { "agent_id": "i9j0k1l2", "order": 1 }
  ],
  "moderator_id": null,
  "max_turns": 8,
  "current_turn": 3,
  "current_speaker": "e5f6g7h8",
  "stop": { "stop_words": [], "max_words_total": 4000, "moderator_veto": true },
  "error": null,
  "created_at": "2026-12-13T10:00:00Z",
  "finished_at": null
}
```

```json
// RoundMessage
{
  "id": "m1n2o3p4",
  "round_id": "a1b2c3d4",
  "agent_id": "e5f6g7h8",       // чья реплика
  "turn": 3,                     // номер хода
  "kind": "turn",                // "turn" | "summary" (модераторский итог)
  "content": "Аргумент 1: …",
  "created_at": "2026-12-13T10:01:12.345Z"
}
```

### 2.4 Статусы раунда и стоп-условия

```
draft ──start()──► running ──pause()──► paused ──resume()──► running
                     │                    │
   достигнуто:      ├─ max_turns исчерпан ─────────► summarizing (если модератор) ─► done
   (любой из):      ├─ stop_word в тексте реплики
                    ├─ max_words_total превышен
                    ├─ вердикт модератора "STOP…" (moderator_veto)
                    ├─ stop() из UI
                    └─ ошибка модели (HTTP/сеть)                ─► failed
```

| Статус | Значение для UI |
|---|---|
| `draft` | Создан, ещё не запущен (можно редактировать состав/тему) |
| `running` | Идёт генерация реплики; стрим пишется в «текущую» реплику |
| `paused` | Пауза из UI; генерация текущего стрима **не** прерывается на середине SSE — добивается ход, затем цикл замирает |
| `summarizing` | Все ходы исчерпаны, модератор пишет итог |
| `done` | Успешно завершён (включая остановку по стоп-условиям — это нормальное завершение) |
| `failed` | Ошибка: сообщение в `error`, `finished_at` проставлен |
| `stopped` | Остановлен пользователем (UI показывает «остановлен вручную») |

Пауза реализуется через `tokio::sync::watch` — раннер между ходами ждёт флага; отмена — через тот же канал (`cancel`), запись в стор происходит **после** каждого хода (долгий раунд не теряется при падении).

---

## 3. Перевод в модели ядра

### 3.1 `core/src/models.rs` — новые структуры

```rust
/// Роль агента расширяется (T3.2):
pub enum AgentRole { Main, Sub, Bot }   // #[serde(rename_all="snake_case")]

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "snake_case")]
pub enum RoundStatus { Draft, Running, Paused, Summarizing, Done, Stopped, Failed }

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct RoundParticipant { pub agent_id: String, pub order: u32 }

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct RoundStop {
    #[serde(default)] pub stop_words: Vec<String>,
    #[serde(default)] pub max_words_total: u32,   // 0 = без лимита
    #[serde(default)] pub moderator_veto: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct BotRound {
    pub id: String,
    pub topic: String,
    pub status: RoundStatus,
    pub participants: Vec<RoundParticipant>,
    #[serde(default)] pub moderator_id: Option<String>,
    #[serde(default)] pub max_turns: u32,          // 0 = только стоп-условия
    #[serde(default)] pub current_turn: u32,
    #[serde(default)] pub current_speaker: Option<String>,
    #[serde(default)] pub stop: RoundStop,
    #[serde(default)] pub error: Option<String>,
    pub created_at: DateTime<Utc>,
    #[serde(default)] pub finished_at: Option<DateTime<Utc>>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct RoundMessage {
    pub id: String,
    pub round_id: String,
    pub agent_id: String,
    pub turn: u32,
    /// "turn" | "summary"
    pub kind: String,
    pub content: String,
    pub created_at: DateTime<Utc>,
}

// AppState:
    #[serde(default)] pub rounds: Vec<BotRound>,
    #[serde(default)] pub round_messages: Vec<RoundMessage>,
```

Все новые поля — с `#[serde(default)]` (T3.12): старый `state.json` без раундов читается как `vec![]`.

### 3.2 `core/src/bot2bot.rs` — раннер (по образцу `orchestrator.rs`)

```rust
/// Колбэки раунда в UI (аналог TaskEvents).
#[uniffi::export(callback_interface)]
pub trait RoundEvents: Send + Sync {
    /// Ход начался: speaker сменился (UI подсвечивает говорящего).
    fn on_round_turn(&self, round_id: String, agent_id: String, turn: u32);
    /// Дельта текста текущей реплики.
    fn on_round_delta(&self, round_id: String, agent_id: String, text: String);
    /// Реплика завершена (можно сохранить скролл/обновить ленту).
    fn on_round_message_done(&self, round_id: String, message_id: String);
    /// Итог модератора (kind = summary).
    fn on_round_summary(&self, round_id: String, text: String);
    /// Раунд завершён любым терминальным статусом.
    fn on_round_done(&self, round_id: String, status: String);
    /// Ошибка (сеть/HTTP/количество попыток исчерпано).
    fn on_round_error(&self, round_id: String, message: String);
}

// адаптер: StreamListener → RoundEvents (как TaskCollector)
struct RoundCollector { round_id: String, agent_id: String, events: Box<dyn RoundEvents> }

/// Запускает цикл раунда в фоне (runtime().spawn).
pub fn spawn_round(store: Arc<Store>, round_id: String, events: Box<dyn RoundEvents>,
                   control: Arc<RoundControl>)      // control: watch-канал pause/cancel
```

Алгоритм `run_round` (пошагово):
1. Загрузить стор: `round`, `participants` → агенты → эндпоинты каждого (`Client` кэшировать в `HashMap<agent_id, Client>`).
2. `status = Running`; `on_round_turn(speaker, 1)`.
3. Цикл ходов (`turn` от `current_turn+1` до `max_turns`):
   a. Пауза: ждём `control.resume` (если `paused`).
   b. Отмена: `control.cancel` → `status = Stopped`, `on_round_done("stopped")`, выход.
   c. `history` для говорящего: `[system: промпт бота]` + `[system: тема+правила]` + транскрипт предыдущих реплик (`role: user/assistant` — реплики оппонентов подаём как `user`, свои — не нужны, т.к. история одна) + служебная подсказка «Твой ход N.»;
      если `agent.use_web_search` — `tools::turboseek(topic + последняя реплика)` → `as_context`.
   d. `Client::chat_stream(...)` с `RoundCollector`; SSE-дельта → `on_round_delta`, накопление в `content`.
   e. Проверка стоп-условий по `content`: stop_word (case-insensitive contains), `max_words_total` (суммарно по раунду), `moderator_veto` → прервать цикл.
   f. `store.mutate`: `RoundMessage{kind:"turn"}` + `current_turn = turn` + переключить `current_speaker`.
   g. Ошибка: 3 ретрая с backoff (T3.15) → иначе `status = Failed`, `error = message`, `on_round_error`, `on_round_done("failed")`, выход.
4. Если модератор есть и стоп-условие не сорвало цикл: `status = Summarizing`, генерация итога (`on_round_summary`), сохранить как `RoundMessage{kind:"summary"}`.
5. Финальный `store.mutate`: `status = Done|Stopped`, `finished_at = now`; `on_round_done(status)`.

### 3.3 `core/src/ffi.rs` — методы `Core`

```rust
pub async fn create_round(&self,
    topic: String,
    participants: Vec<String>,            // agent_id'ы в порядке ходов
    moderator_id: Option<String>,
    max_turns: u32,
    stop: RoundStopInfo,
) -> CoreResult<RoundInfo, CoreError>;

pub async fn start_round(&self, round_id: String,
    events: Box<dyn RoundEvents>) -> CoreResult<(), CoreError>;

pub async fn pause_round(&self, round_id: String) -> CoreResult<(), CoreError>;
pub async fn stop_round(&self, round_id: String) -> CoreResult<(), CoreError>;
pub async fn list_rounds(&self) -> Vec<RoundInfo>;
pub async fn round_messages(&self, round_id: String) -> Vec<RoundMessageInfo>;
pub async fn delete_round(&self, round_id: String) -> CoreResult<(), CoreError>;
```

`RoundInfo`/`RoundMessageInfo` — `#[derive(uniffi::Record)]` с полями, зеркалящими `models.rs` (даты — `to_rfc3339()`, как `message_info`). `start_round` идемпотентен по `status != Running`; повторный вызов с живым раундом → `CoreError::Api("round already running")`. `RoundControl` (watch-канал) хранится в реестре раннера `HashMap<String, Arc<RoundControl>>` внутри `Core` — при потере процесса раунд в статусе `running` при следующем старте помечается `failed("interrupted")` (T3.12: санация при открытии стора).

Также нужен помощник `AgentInfo.bots` в `list_agents` — фильтр по роли `bot` для UI выбора участников.

---

## 4. UI: `ui/screens/Bot2BotScreen.kt`

### 4.1 Навигация и вход
- Маршрут `bot2bot` + `bot2bot/{roundId}` в `GrokBotApp.kt`; вход — таб «Боты» (T4.1/T4.4) → карточка «+ Раннунд ботов», или из профиля бота («Сразить с другим ботом»).
- Состояние в `AppViewModel`: `rounds`, `roundMessages: StateFlow<List<RoundMessageInfo>>`, `activeRoundId`, `roundStreaming: StateFlow<Pair<String, String>?>` (agent_id → накопленный текст), `roundStatus`.

### 4.2 Создание раннунда (диалог)
`CreateRoundDialog`: выбор ботов (`FilterChip`'ы списка `agents("bot")`, минимум 2, порядок = порядок выбора), тема (`OutlinedTextField`), число ходов (`Slider` 2–30), опц. модератор (`FilterChip` + «нет»), стоп-условия (стоп-слова + лимит слов — в «расширенных»), кнопка «Запустить».

### 4.3 Лента раунда
```
┌─ TopAppBar: «Раннунд: <тема обрезанная>» + StatusChip(running/paused/done…)
├─ Карточка темы (GrokCard, 1-2 строки) + состав (аватар-чипы участников по порядку)
├─ LazyColumn reverseLayout=false, автопрокрутка к последней реплике:
│   RoundMessageRow:
│     ┌ avatar-agent (шейп по роли, цвет по хэшу имени — T2.1/T2.2 AgentAvatar)
│     │ имя агента (labelLarge, цвет агента) + «ход 3/8» (labelSmall, onSurfaceVariant)
│     └─ MarkdownText(content) в bubble формы:
│         bot  = RoundedCornerShape(18.dp) с «хвостиком» влево/вправо по позиции в списке
│         system/moderator = RoundedCornerShape(«капля») + иконка Balance
│     если это текущий говорящий и стрим идёт — StreamingIndicator (пульс) + курсор ▍
│   Итог модератора — отдельная карточка в конце (иконка Balance, tertiary-цвет)
└─ Панель управления (bottomBar): [Пауза/Продолжить] [Стоп] [ИТог…]
```

- **Живой стрим**: `vm.startRound(roundId)` реализует `RoundEvents`: `on_round_delta` дописывает в `roundStreaming[agentId]`, при смене `on_round_turn` — сбрасывает в `roundMessages` (сохранённая реплика уже в сторе) и начинает новый буфер; `on_round_summary` пишет карточку итога; `on_round_done` обновляет статус и гасит `busy`.
- Закрытие экрана не останавливает раунд (жизнь в `runtime()`); при возврате `vm.selectRound(id)` догружает `round_messages` из стора, а стрим продолжает дописываться в ленту.
- Пустые состояния: нет ботов роли `bot` → подсказка «Сначала создайте бота в конструкторе (T4.4)».
- Ошибки: `on_round_error` → Snackbar/диалог «Раунд остановлен: <сообщение>», кнопка «Перезапустить ход» (запуск с `current_turn`).

### 4.4 Стейппинг по задачам
- **T3.4** — ядро (раздел 3): создать раунд, прогнать цикл, стоп-условия, сохранить, тест `round_turns()` (T8.1).
- **T4.5** — UI: `Bot2BotScreen.kt` + `CreateRoundDialog` + колбэки в `AppViewModel`.
- **T6.5** — этот файл: дизайн ↔ код (обновлять по мере реализации).
- **T3.2** — роль `bot` в `AgentRole` + поле `enabled`/аватар-описание (T7.1).
- **T3.15** — ретраи/отмена хода; **T4.13** — уведомление «раннунд завершён».

---

## 5. Как это видит пользователь

1. Таб «Боты» → «+ Раннунд»: выбирает двух ботов (например, «Скептик» и «Оптимист»), тему «ИИ заменят врачей?» → «Запустить».
2. Открывается лента: сверху тема и аватар-чипы участников; первый бот «печатает» (пульс + шейммер), реплика растёт в реальном времени; затем ход переходит второму (подсветка активного аватара, `on_round_turn`).
3. Нижняя панель: «Пауза» замораживает цикл между ходами (индикация `paused`), «Стоп» завершает раунд (`stopped`).
4. По исчерпании ходов (или стоп-слову) модератор пишет «Итог» — выделенная карточка; статус → `done`.
5. Любая ошибка (модель 429/сеть) — Snackbar с текстом, лента сохраняет всё, что успело сгенерироваться; раунд можно продолжить с того же хода («Перезапустить ход»).
6. Все раунды видны в истории (список `list_rounds` со статусом и тематикой), транскрипты открываются повторно.

---

## 6. Критерий готовности

- [ ] `models.rs`: структуры раздела 3.1, старый `state.json` открывается без миграционных ошибок (T3.12).
- [ ] `bot2bot.rs`: цикл ходов, стоп-условия (все 5), пауза/стоп, ретраи (T3.15), сохранение после каждого хода; interruped-санация при открытии.
- [ ] `ffi.rs`: методы раздела 3.3 сгенерированы `tools/uniffi-gen` в `grokbot_core.kt`.
- [ ] `AppViewModel` + `Bot2BotScreen.kt`: создание, живой стрим, статусы, ошибки (раздел 4).
- [ ] Тест (T8.1): 2 бота, `max_turns=4`, stop_word → раунд заканчивается на нужном ходе, транскрипт = 4+1 сообщения.
- [ ] Сквозной прогон (T8.2): раунд с реальным endpoint'ом виден на устройстве, дельта появляется < 500 мс после первой дельты модели.