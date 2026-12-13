# Эндпоинты и типы моделей

> Задачи: **T6.11** (этот документ). Смежные: **T3.1** (ModelKind), T1.2 (онбординг), T4.3/T4.12 (UI), T5.1–T5.4 (health/каталог/фолбэк), T12 (хранение ключей — см. `features/security.md`).

---

## 1. Зачем

GrokBot работает не с одним сервером, а с набором **OpenAI-совместимых эндпоинтов** (PaxSenix, OpenAI, локальные llama.cpp/vLLM, Grok-совместимые прокси). Каждый эндпоинт — это `base_url + api_key (+ опц. search_url)` и набор **kind'ов** моделей, которые на нём доступны. Агент (или фича: чат/imagine/voice) ссылается на конкретную модель через `ModelRef = { endpoint_id, model }`, а kind определяет, **чем** модель является.

---

## 2. Kind'ы моделей (T3.1)

| kind | Что делает | Транспорт (план) | Задача реализации |
|---|---|---|---|
| `text` | обычный LLM-чат (`/chat/completions`, SSE) | `net.rs::Client::chat_stream` | **готово** |
| `voice` | STT (WebSocket PCM) + TTS (SSE-аудио) | новые ws-клиенты в `net.rs` | T3.7 |
| `image` | генерация/редактирование (`/images/generations`) | `net.rs` POST + polling | T3.8 |
| `video` | генерация видео (job + прогресс + отмена) | async job-runner | T3.9 |
| `embedding` | `/embeddings` (память T3.10, поиск) | `net.rs` POST | T3.10 |
| `computer` | агент железом: CDP/VNC/SSH-шлюз | `ComputerTransport` | T3.6 |

```rust
// core/src/models.rs
#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Hash)]
#[serde(rename_all = "snake_case")]
pub enum ModelKind { Text, Voice, Image, Video, Embedding, Computer }
// + as_str()/from_str_opt() по образцу AgentRole (models.rs:62-76)
```

Endpoint объявляет, какие kind'ы на нём есть (`kinds: Vec<ModelKind>`, `#[serde(default)]` → пусто трактуем как `[Text]`, чтобы старые `state.json` не ломались — см. T3.12). Модель привязана к kind'у не глобально, а **в контексте использования**: агент выбирает `ModelRef` из списка моделей эндпоинта данного kind'а.

---

## 3. Модель данных

```
Endpoint                          ModelRef                       Agent
┌───────────────────────┐         ┌──────────────────────┐        ┌─────────────────────┐
│ id, name              │◄────────│ endpoint_id          │────────│ model: ModelRef     │
│ base_url              │         │ model                │        │ (kind берётся из   │
│ api_key               │         └──────────────────────┘        │  эндпоинта + выбор │
│ search_url (опц.)     │                                    фичи) │  UI)                │
│ kinds: [text, image]  │──псевдо-фильтр──┐                     └─────────────────────┘
│ models: [id…] (ручной)│                │
│ order: u32  (фолбэк)  │        AppState.default_models:
│ enabled: bool         │        Vec<{ kind: ModelKind, model: ModelRef }>
│ health: опц. кэш      │        — «модель по умолчанию на kind»
└───────────────────────┘
```

- **Несколько моделей одного kind'а на один эндпоинт** — это просто разные записи в каталоге (kind, id цены/контекста — T5.2), выбор через `default_models` + панель модели в чате (T4.3).
- **Несколько эндпоинтов одного kind'а** — отдельные `Endpoint` с общим kind'ом; приоритет/фолбэк идёт по полю `order` (меньше — выше) среди `enabled == true` (T5.4).

---

## 4. Дефолты на kind

- При создании агента/чата/imagine/voice выбирается kind, затем модель: `default_models[kind]` если задан, иначе первая модель первого (по `order`) эндпоинта с этим kind'ом.
- `AppState.default_models: Vec<DefaultModel>` (`kind` + `model: ModelRef`), `#[serde(default)]`.
- UI-ивент «сменить модель по умолчанию» — T4.12 (настройки → «Модели по kind'ам») и T4.3 (быстрый выбор в чате).

---

## 5. Фолбэк между эндпоинтами (T5.4)

```
resolve(kind, preferred: Option<ModelRef>) -> Client:
  1. если задан preferred и эндпоинт enabled → он;
  2. иначе кандидаты = endpoints.filter(enabled && kinds.contains(kind))
                 .sorted_by(order);
  3. для кандидата: health == Ok (или health ещё не проверялся) → Client::new;
  4. при ошибке (HTTP 5xx/429/сеть): ретраи с backoff (T3.15) на том же,
     затем переход к следующему кандидату (round-robin по order),
     подмена видна пользователю («модель сменилась на <имя>», StatusChip).
```

- Реализация: `net.rs::resolve_client(store, kind, preferred) -> CoreResult<(Client, Endpoint)>`; используется в `send_message`, `run_task`, `spawn_round` (features/bot2bot.md), imagine/video-фичах.
- 429/5xx классифицируются в `CoreError` (добавить `RateLimited(String)`), иначе фолбэк «по любому ERROR» будет маскировать конфиг-ошибки.

---

## 6. Health-check (T5.1)

- `Core::healthcheck(endpoint_id) -> EndpointHealthInfo { ok: bool, latency_ms: u64, models: Vec<String>, error: Option<String> }`:
  `GET {base_url}/models` с `bearer_auth` (уже есть в `net.rs::list_models`), замер времени;
  ошибка → `ok=false`, текст ошибки (без ключа! см. security.md — резать `authorization` из сообщений).
- Авто-проверка: при старте приложения (в `AppViewModel.refreshAll` или фоново тикером) + кнопка «Проверить» в списке; результат кэшируется в UI (не в state.json, чтобы не шуметь персистентными мутациями).
- UI-статусы: `StatusChip`: `online` (tertiary) / `degraded` (вторичный: есть модели, но медленно > N мс) / `offline` (error) / `не проверен` (onSurfaceVariant).

---

## 7. Каталог моделей (T5.2, T5.3)

- `ModelCatalogEntry { endpoint_id, kind, model, context: Option<u32>, price_in/out: Option<f32>, limits }`.
- Источник: `/models` эндпоинта (`list_models`), плюс **ручное добавление** (kind + id), если провайдер не отдаёт список (T5.3) — сейчас это `Endpoint.models` + `Core::set_models` (ffi.rs:269).
- Онбординг-пресеты (T1.4): кнопки-шаблоны «PaxSenix», «OpenAI», «Локальный сервер», «Grok-совместимый прокси» — подставляют `base_url`/`search_url`/предполагаемые `kinds`.

---

## 8. UI

### 8.1 Онбординг (T1.1, T1.2)
Шаг «Эндпоинты» — 6 карточек-kind'ов (text/voice/image/video/embedding/computer). Каждая карточка: поля `base_url`, `api_key` (маскированный ввод — security.md), «модель по умолчанию» + кнопка «Проверить связь» (health-check). Одна карточка-эндпоинт = **один kind** (простые случаи одинаковы: endpoint с kinds=[text]); для продвинутых — мульти-kind после онбординга в T4.12.
- Порядок шагов: приветствие → эндпоинты → первый агент (T1.3, модель из только что добавленного text-эндпоинта) → готово. Скип: T1.6.

### 8.2 Настройки (T4.12) и экран эндпоинтов
- Существующий `ui/screens/EndpointsScreen.kt` (301 строка) расширяется:
  - в `EndpointCard` — `StatusChip` health + чипсы `kinds`;
  - в `EndpointDialog` — секция «kind'ы» (FilterChip'ы), поле `order`;
  - в `ModelsDialog` — колонка kind для каждого id + дефолт.
- Новый экран настроек моделей: выбор `default_models` на kind (T5.2), тест-вызов, экспорт/импорт (T1.5, с маскированием ключей — security.md).

---

## 9. Хранение ключей (T12 → security.md)

Сейчас `api_key` — открытым полем в `state.json` (`store.rs::persist`). Целевая схема (детали и угрозы — `features/security.md`):
1. Kotlin-сторона: `EncryptedFile` + `MasterKey` (androidx.security-crypto), ключ Keystore (неэкспортируемый).
2. Мост: ключи **не** сериализуются в state.json в открытом виде — `AppState.endpoints[].api_key` шифруется перед записью, или выносится в отдельный `keys.json` через `KeyProvider` callback в `Core::new`.

---

## 10. Шаги реализации

| # | Задача | Действие |
|---|---|---|
| 1 | T3.1 | `ModelKind` + `Endpoint.kinds` + `AppState.default_models` в `models.rs` |
| 2 | T5.3/T5.2 | kind у ручных моделей, каталог с ценами/контекстом |
| 3 | T5.1 | `Core::healthcheck` + `EndpointHealthInfo` + статусы в `EndpointsScreen` |
| 4 | T5.4 | `net::resolve_client` (order + фолбэк + `CoreError::RateLimited`) |
| 5 | T1.2/T1.4 | Онбординг 6 карточек + пресеты-коннекторы |
| 6 | T4.3/T4.12 | Панель kind'ов в чате; настройки моделей по умолчанию |
| 7 | T12 | Шифрование ключей (см. security.md) |

## 11. Критерий готовности

- [ ] `ModelKind` с сериализацией snake_case; старые `state.json` (без kind'ов/order/default_models) открываются (T3.12).
- [ ] Эндпоинт с несколькими kind'ами; выбор модели фильтруется по kind'у в UI.
- [ ] Два эндпоинта одного kind'а: при отключении/ошибке первого запрос уходит на второй (фолбэк), пользователь видит подмену.
- [ ] Health-check: кнопка/авто, три статуса, сообщения об ошибках без ключей.
- [ ] Онбординг: все 6 карточек создают эндпоинт нужного kind'а с проверкой связи.
- [ ] Настройки: дефолты на kind изменяются и применяются к новым чатам.
- [ ] Ключи не пишутся в открытом виде (T12; проверка: grep по `state.json` после сохранения — ноль совпадений по ключу).