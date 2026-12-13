# Автоматизации (Automations / Routines / Tasks) — Grok → GrokBot

Документ фичи **T6.6**. В Grok это под-система «поручи и забудь»: бот/агент по
триггеру сам запускается, выполняет сценарий («routine»), воздействует на внешние
сервисы и доставляет результат. Протокол — `ai.x.grok.botrelay.protocol.Sand*`
(команды агентам), исполнение — WebView-«canvas»-песочница + коннекторы.

Улики — `all_strings.txt` (ссылки `:NNNN`).

**Ссылки на наш код:** `core/src/models.rs` (`SubagentTask`, `TaskStatus`) ·
`core/src/orchestrator.rs` (`spawn_task`, `TaskEvents`) · `core/src/runtime.rs`
(глобальный tokio) · `core/src/store.rs` (`AppState`, атомарная запись) ·
`core/src/ffi.rs` (`create_task`, `list_tasks`) · `core/src/tools.rs` ·
`android/.../ui/screens/ChatScreen.kt` (`TasksPanel`, `DelegateDialog`).

---

## 0. Модель Grok: что из чего состоит

| Слой Grok | Что это | Наш аналог |
|---|---|---|
| `Automations(automationId=…)`, `SandAutomation(automationId=…)` | Сущность автоматизации агента | `Automation` в `AppState` |
| `SandAutomationSpec(delivery=…)`, `AutomationContent{}` | Тело: инструкция + что делать | `prompt` + `action` |
| `SandTrigger.*` (Cron/Email/Webhook/…) | Триггер | `AutomationTrigger` |
| `AutomationScheduleArgs(cadence=…)`, `Recurring(cadence=…)`, `SandCronWindow(earlyMinutes=…)` | Расписание | `Schedule` |
| `SandAutomationRun(coalescedRunIds=…)`, `SandAutomationRunOutcome(kind=…)` | Исполнение | `AutomationRun` |
| `SandAutomationDelivery(targets=…)` | Доставка результата | `Delivery` |
| `SandAutomationWebhookCredential(key=…)` | Входящий webhook | `WebhookCredential` |
| `chat/AutomationsTool` | Вызов автоматизации из чата-инструментом | tools (T3.3) |

---

## 1. Триггеры

**Что в Grok.** Enum типов триггеров (составлено по классам протокола,
`all_strings.txt:257537-257551`, `:258182-258196`):

`SandAutomationTrigger.Cron`, `.Email`, `.EventSource`, `.Github`, `.Gmail`,
`.Group`, `.Linear`, `.McpEvent`, `.MicrosoftTeams`, `.Origin`, `.Pagerduty`,
`.Sentry`, `.Slack`, `.Webhook`, `.Unknown`
(и параллельный набор `SandTrigger.*` для задач без привязки к агенту).

Плюс события жизненного цикла триггеров: `SandAutomationTriggerEvent(case=…)`,
`SandAutomationTriggerPresentation(trigger=…)`, `SandSkillTrigger(isEnabled=…)`,
`TriggerScopeIssue(kind=…)`, `android_automation_trigger_added/removed/upsell`,
`ANDROID_AUTOMATION_MODE_CHANGED`, `ANDROID_AUTOMATION_MENU_OPENED`,
`ANDROID_AUTOMATION_SAVED`, `ANDROID_AUTOMATION_UPSERT_ERROR`,
`ANDROID_AUTOMATIONS_LIST_OPENED`, `CreateAgentAutomation(agentId=…)`,
`UpdateAgentAutomation(agentId=…)`, `ListAllAutomations(agentId=…)`,
`getTriggerActionMinimumTimeIntervalInSeconds`, «A weekly cadence fires on at least
one day» (`:222656`).

**Как реализуем у себя.**
- `core/src/models.rs`:
  ```rust
  enum Trigger {
      Cron { expression: String },
      Webhook { secret: String },          // входящий HTTP
      Interval { every_secs: u64 },
      Manual,
  }
  struct Automation {
      id, agent_id, name, prompt,
      trigger: Trigger,
      enabled: bool,
      last_run_at: Option<DateTime<Utc>>,
      next_run_at: Option<DateTime<Utc>>,
  }
  ```
- Почтовые/Slack/GitHub/Linear/Sentry/PagerDuty/Teams-триггеры **не реализуем** как
  нативные: все они сводятся к `Webhook` (провайдер → наш URL) либо к `Interval`
  (опрос), см. §9 «Границы».

**Как отображается у пользователя.** Редактор автоматизации — секция «Когда»:
радио-группа «По расписанию / По webhook / По интервалу / Вручную», для расписания —
читаемая строка «Каждый день в 09:00» (разбор cron) и пресеты
«Каждый час / Ежедневно / По будням / Еженедельно».
Для webhook — сгенерированный URL + «Показать секрет» (копирование).

**Задача todo.md.** T3.5, T4.6, T6.6 (этот файл).

---

## 2. Расписания: cron, cadence, «окна»

**Что в Grok.**
- Расписание как cadence, а не сырой cron: `AutomationScheduleArgs(cadence=…)`
  (`:349746`), `Recurring(cadence=…)` (`:250830`), `cadenceHours` (`:61444`),
  `cadence_hours` (`:96679`), `task_cadence=` (`:617162`).
- Строка-инструкция для LLM, из которой виден полный набор каденций
  (`all_strings.txt:90028`): «Repeat cadence; use exactly one of the listed values.
  Map: 'every day'=daily; 'every week'/'every Monday'=weekly; 'every other week'/
  'every two weeks'/'fortnightly'=biweekly; 'every month'/'the 1st of each month'=monthly;
  'every year'/'annually'=yearly; single occurrence=once (default). The pattern anchors
  to `date` … for 'every Monday', the next Monday. If the requested cadence fits none
  of these (e.g. 'every weekday'), don't guess … tell the user which cadences are supported.»
- «Окно» запуска (допуск/ранний старт): `SandCronWindow(earlyMinutes=…)`
  (`:251366`) — задание может запуститься на N минут раньше окна.
- UI-строки: «Every day at 9:00 AM» (`:351313`).
- Ограничение частоты: `getTriggerActionMinimumTimeIntervalInSeconds`
  (`:100800`) — минимальный интервал между срабатываниями.
- Привязка к проекту/агенту: `ProjectAutomationsArgs(projectId=…)`,
  `SandScheduledAutomation(agentId=…)`, `android_automation_project_linked/unlinked`,
  `android_automation_pause_toggled`.

**Как реализуем у себя.**
- Поддержать **две** формы: (а) человекочитаемые каденции
  `daily|weekly|biweekly|monthly|yearly|once` +anchor (дата первого запуска) —
  ровно как в Grok; (б) полный cron через крейт `cron` для продвинутых.
- Ядро: scheduler на tokio в `core/src/runtime.rs` (глобальный рантайм уже есть) —
  тик раз в 30 c, выбор `Automation` с `next_run_at <= now`, атомарный «захват»
  через `store.mutate` (защита от двойного запуска, T3.15).
- «Окно»: `early_minutes` + дедупликация по `(automation_id, bucket)` —
  coalescing, аналог `SandAutomationRun(coalescedRunIds=…)`.
- Минимальный интервал: `min_interval_secs` в `Automation`.

**Как отображается у пользователя.** В списке автоматизаций — строки вида
«☕ Ежедневная сводка новостей · каждый день в 09:00 · след. запуск через 3 ч 12 м».
В редакторе — пресеты каденции + «первый запуск: <дата>», тумблер «Включена»,
кнопка «Запустить сейчас». При нестандартном запросе («каждую среду и пятницу») —
подсказка «Поддерживаются: ежедневно/еженедельно/…; для сложного — cron».

**Задача todo.md.** T3.5 (scheduler в ядре), T4.6 (UI), T8.1 (тесты планировщика).

---

## 3. Действия: что делает автоматизация

**Что в Grok.**
- Тело автоматизации — prose-сценарий: `Routine(automationId=…)` (`:251087`),
  «For every routine, recreate the prose in name, description, and content with
  UpdateRoutine action "create" (the underlying createAutomation path). Set
  enabled=false so it starts paused, and keep its provenance untrusted.» (`:224955`)
  — то есть routine = имя + описание + содержание (инструкция).
- Создание/update/удаление/запуск: `ArgsCreateAgentAutomation(id=…)`,
  `ArgsUpdateAgentAutomation(automationId=…)`, `ArgsDeleteAgentAutomation(automationId=…)`,
  `ArgsSetAgentAutomationEnabled(automationId=…)`,
  `ArgsRunAgentAutomationNow(automationId=…)`, `ArgsRerunAutomationFromCard(automationId=…)`,
  `ArgsRunAutomationWebhook(automationId=…)`, `GetAgentAutomations(agentId=…)`,
  `listAllAutomations`, `AutomationsChanged(agentId=…)`, `BotRelayAutomationsEvent(agentId=…)`,
  `AutomationChanged(type=…)`, `AutomationDenied`, `AutomationSuggestion(type=…)`,
  `AcceptAutomationSuggestion`, `AcceptGrokBotAutomationSuggestion`.
- Вызов из чата: `chat/AutomationsTool`, `AutomationToolCardClicked(taskId=…)`.
- Песочница исполнения: `window.sandRunRoutine=function(automationId,context,sources)`
  (`:218600`), `window.sandRunConnectorTool=…` (`:218601`), `.grok-sandbox.com`
  (`:222320`), «Sandbox not ready within 90000ms after …» (`:90543`),
  `SandAutomationRunPage(canvasId=…)`, `SandAutomationWebhookPage(canvasId=…)`.

**Как реализуем у себя.** Действие всегда = «задача нашему агенту»:
`Automation.action` — промпт (+опционально tool-цепочка). Исполнение переиспользует
`core/src/orchestrator.rs::spawn_task` (субагент выполняет задачи), но с
`AutomationRun`-обёрткой:

```
trigger fires → create AutomationRun{automation_id, status: Running}
              → build history (system prompt агента + инструкция routine)
              → (опц.) web_search через tools.rs
              → chat_stream → результат
              → status Done/Failed + save delivery
```

**Как отображается у пользователя.** Карточка автоматизации в списке: имя,
«что делает» (2 строки), агент-исполнитель, последний/следующий запуск, тумблер и
меню (⋯). Внутри чата — «карточка задачи» с прогрессом и результатом
(аналог `AutomationToolCardClicked`), тап → экран запуска с полным логом.

**Задача todo.md.** T3.5, T4.6, T3.3 (tools), T3.4 (модератор/лимиты ходов).

---

## 4. История выполнения, рераны, дедупликация

**Что в Grok.**
- Сущности: `SandAutomationRun(coalescedRunIds=…)`, `SandAutomationRunOutcome(kind=…)`,
  `SandAutomationRerun(result=…)`, `SandAutomationRunPage(canvasId=…)`,
  `RerunAutomationFromCard(agentId=…)`, `RunAgentAutomationNow(agentId=…)`.
- Навигация/аналитика: `android_automation_history_opened`,
  `android_automation_run_now_clicked`, `android_automation_saved`,
  `android_automation_upsert_opened`.
- Логи ошибок серверной части: «createAutomation failed for …», «deleteAutomation
  failed for …», «getAgentAutomations failed for …», «listAllAutomations failed: …»,
  «runAutomationNow failed for …», «setAutomationEnabled failed for …»,
  «updateAutomation failed for …», «rerunAutomationFromCard failed: …»,
  «Could not load projects for the automation editor: » (`:224177`),
  «Automation with blank task_id» (`:349744`), «Could not load automation …» (`:350670`).
- Возможности зрителя: `SandAutomationViewerCapabilities(canDelete=…)`,
  «left_during_age_gate», `android_automation_delete_confirmed`,
  `android_automation_link_owner_switch_disabled`.

**Как реализуем у себя.**
- `core/src/models.rs`:
  ```rust
  struct AutomationRun { id, automation_id, started_at, finished_at,
                         status: Pending|Running|Done|Failed, output, error,
                         coalesced_ids: Vec<String>, trigger: String }
  ```
  (переиспользуем `TaskStatus`-паттерн).
- Хранение: `AppState.automation_runs` (ретеншен: последние 200 запусков,
  авто-очистка, T3.12), запись атомарная (`store.mutate`).
- Рераun: `Core::rerun_automation(run_id)` — копирует входные параметры запуска в новый.
- Дедупликация: ключ `(automation_id, time_bucket)`; повторный триггер в том же
  бакете не создаёт новый запуск, а добавляет `coalesced_ids`.

**Как отображается у пользователя.** Кнопка «История» на карточке автоматизации →
экран запусков (сгруппировано по дню): время, статус-чип
(`выполнено`/`ошибка`/`пропущено`), длительность, первые 2 строки результата,
кнопки «Повторить» и «Подробнее» (полный вывод + лог шагов).

**Задача todo.md.** T3.5, T4.6, T8.1 (тесты дедупликации/ретеншена).

---

## 5. Доставка результата и уведомления

**Что в Grok.** `SandAutomationDelivery(targets=…)` (`:251272`),
`SandAutomationSpec(delivery=…)` (`:251279`), `SandAutomationSlackWorkspace(neededSince=…)`,
`NotifyMe` (`:249483`), `OnNotifyMeClicked(feature=…)`, `requestNotifyMe`-family,
`Automation purchase suggestion…` (`SandAutomationPurchaseSuggestion(maxPrice=…)`),
`GrokBotRoutinePurchase(automationId=…)`, `SandAutomationPurchaseSuggestion`,
`ANDROID_IMAGINE_QUOTA_RESET_NOTIFICATION`, `IMAGINE_QUOTA_NOTIFY_ME_TAPPED`,
`ANDROID_IMAGINE_VIDEO_READY_LOCAL_NOTIFICATION`,
«NotifyTask[packageName= …», `GrokFcmService`, `wakeDelivery`, `willWake`,
`SandCloudAgentWake(atMs=…)`, `cloudAgentWake`, `OnUsageLimitContinue`.

**Как реализуем у себя.**
- Доставка: `enum Delivery { InApp, Notification, Webhook{url, secret}, File }`.
  - `InApp` — результат попадает в чат (сообщение от агента) + лента «Задачи».
  - `Notification` — локальное уведомление Android (`NotificationManager`,
    канал «Автоматизации», T4.13) с текстом результата; тап → чат/запуск.
  - `Webhook{url}` — POST JSON результата (наш аналог «Slack-доставки»),
    подпись `X-GrokBot-Signature = HMAC_SHA256(secret, body)`.
  - `File` — Markdown/JSON-отчёт в `filesDir/automations/reports/`.
- «Разбудить агента»: `SandCloudAgentWake(atMs=…)` ≈ отложенный запуск
  (`next_run_at`) — у нас это и есть планировщик §2.

**Как отображается у пользователя.** В редакторе — секция «Куда доставить»:
чекбоксы «В чат», «Уведомление», «Webhook (URL + секрет)», «Сохранить отчёт».
После выполнения — уведомление «☕ Сводка готова · Открыть» (с ответом в
раскрытой группе, если короткий).

**Задача todo.md.** T3.5, T4.6, T4.13.

---

## 6. Webhook'и (входящие и исходящие)

**Что в Grok.**
- Входящий: `ArgRunAutomationWebhook(automationId=…)`, `RunAutomationWebhook(agentId=…)`,
  `SandAutomationWebhookCredential(key=…)`, `SandAutomationWebhookPage(canvasId=…)`,
  `OnWebhookUrlClicked`, `OnWebhookKeyClicked`, `OnWebhookHeaderClicked`,
  `getAutomationWebhookCredential`, `automationWebhookCredential…`,
  `android_automation_link_owner_switch_disabled`.
- Надёжность/безопасность: `tasks/repo/WebhookSecretMissingException`
  (в нашем реверсе — класс именно с таким именем),
  «passed trigger evaluation …» (`:217984`), «Automation with blank task_id»,
  «… ' is not an allowlisted trigger; deferring» (`:345827`).
- Исходящий/коннекторы: коннектор-инструменты (`FirstPartyConnectorToolArgs(toolName=…)`),
  `window.sandRunConnectorTool(connector,tool,args,onDone)` (`:218601`).

**Как реализуем у себя.**
- Локальный HTTP-сервер на устройстве — **нет**. Вместо него: «webhook» =
  deep-link/`ACTION_VIEW` (`grokbot://run/<automation_id>?token=…`) + отдельный
  «pull»-механизм: `Core::poll_trigger(automation_id)` (вызывается по нажатию
  «Проверить» или по выставленному интервалу), при желании — опциональный
  foreground-сервер с `NanoHTTPD`-подобным мини-сервером на localhost.
- Для внешних интеграций (GitHub Actions, IFTTT, n8n) — **исходящий** webhook
  с HMAC-подписью (§5) + «секрет» хранится в зашифрованном виде (T6.12).
- Всегда проверять `secret`: при пустом/неверном — `WebhookSecretMissingException`-
  аналог и отказ.

**Как отображается у пользователя.** В карточке автоматизации с триггером
«По webhook» — строка URL (`grokbot://run/abc123`) с кнопками «Копировать»,
«Секрет: •••• (показать/копировать)», «Открыть настройки deep-link».
В «Состоянии» (debug) — последние входящие триггеры.

**Задача todo.md.** T3.5, T4.6, T6.12 (хранение секретов).

---

## 7. Связь с агентом/ботом, проекты, команды

**Что в Grok.**
- Автоматизация принадлежит агенту: `CreateAgentAutomation(agentId=…)`,
  `UpdateAgentAutomation`, `DeleteAgentAutomation`, `GetAgentAutomations`,
  `AutomationsChanged(agentId=…)`, `BotRelayAutomationsEvent(agentId=…)`,
  `GrokBotRoutineRef(automationId=…)`, `GrokBotRoutinePurchases`,
  `ProjectAutomationsArgs(projectId=…)`, `AutomationProjectSection`,
  `Held(automations=…)`, `returnToAutomations`, `GrokConversationReturnTarget.Automations`.
- Политики команды: `TeamBotAutomationPolicy(allowCollaboratorCreation=…)`,
  `SandTeamSetupAutomationRow(id=…)`, `TeamBotLineSentence.CarryOverDone/InProgress`,
  `ConversionAutomations*` (`FailedAll/FailedSome/Kept/Moved/MovedSome`,
  `ConversionChatsAndAutomationsYours`) — миграция/конвертация автоматизаций
  при переносе между ботами/командами.
- Предложения: `AutomationSuggestion(type=…)`, `AcceptAutomationSuggestion`,
  `AcceptGrokBotAutomationSuggestion`, `SandSkillTrigger(isEnabled=…)`.
- Модерация/allowlist: «… is not an allowlisted trigger; deferring».

**Как реализуем у себя.**
- `Automation.agent_id` (main или sub — субагент-исполнитель; основной агент
  создаёт автоматизации, T3.2). Права: главный агент может включать/выключать и
  запускать; sub — только исполнять.
- Проекты: `Automation.project_id: Option<String>` — группировка вместе с чатами
  и файлами (T3.13).
- Миграция/импорт: JSON-экспорт автомаций вместе с состоянием (T3.12/T3.14).
- «Предложения» — подсказки вида «Сделать эту задачу регулярной?» после 2–3
  повторов одной и той же команды в чате (клиентская эвристика).

**Как отображается у пользователя.** В списке агентов/ботов — счётчик
«Автоматизации: 3»; в экране автоматизаций — группировка по проекту
(аналог `AutomationProjectSection`). После того как пользователь дважды попросил
одно и то же — снекбар «Сделать регулярным?» → переход в редактор с
предзаполненным промптом.

**Задача todo.md.** T3.5, T3.13, T4.6, T3.14.

---

## 8. UI автоматизаций (экраны)

**Что в Grok.** Компоненты: `Automations(kind=…)` (`:223257`), `Automations` (`:65206`),
`AutomationMenuOpened`, `OnAutomationMenuOpened`, `AutomationEditor…`,
`android_automations_list_opened`, `android_automation_menu_opened`,
`android_automation_upsert_opened`, `AutomationHistory…`,
«Could not load projects for the automation editor: » (`:224177`),
`ArgsCreateAgentAutomation/…` (deep-link'и), `ProjectAutomationsArgs`.

**Как реализуем у себя.** `AutomationsScreen` (T4.6):
1. **Список** — карточки: имя, агент, расписание/триггер, статус (тумблер),
   последний результат, «⋯» → «История / Дублировать / Удалить».
2. **Редактор** — 4 секции: «Что делать» (имя, промпт-инструкция),
   «Когда» (триггер+расписание), «Кто выполняет» (агент),
   «Куда доставить» (delivery) + кнопка «Тестовый запуск».
3. **Лог запуска** — таймлайн шагов (триггер → подготовка промпта → вызов модели →
   доставка), вывод, ошибки, кнопка «Повторить».
4. Пустое состояние — «Пока нет автоматизаций. Попробуйте: „Каждое утро —
   сводка новостей по теме X“».

**Как отображается у пользователя.** Вкладка «Задачи» в Home (T4.1) ведёт на этот
экран; в чате — плашка «Автоматизация отработала» с результатом.

**Задача todo.md.** T4.6, T4.1, T2.2 (компоненты `GrokCard`, `StatusChip`).

---

## 9. Границы: что мы НЕ переносим

| Grok | Почему не реализуем | Наш заменитель |
|---|---|---|
| Почтовые/Slack/Teams/GitHub/Linear/Sentry/Pagerduty/Gmail-триггеры | Нужен сервер Grok + OAuth-коннекторы аккаунтов | `Webhook` + `Interval` (опрос) + исходящий webhook с HMAC |
| Банковские/платёжные триггеры (Plaid, `FinancePlaidLinkInput`, `AutomationPurchase*`, `setAutomationPurchase`) | Платежи/PII — вырезано намеренно (T7.9) | Нет |
| Исполнение в WebView-песочнице (`sandRunRoutine`, `.grok-sandbox.com`) | Сложная безопасность; не нужен для MVP | Rust-раннер + tool-calling |
| `chat/AutomationsTool` с серверным релеем | Нужен gateway | Локальный tools-роутер |
| Облачная доставка, push от сервера (`GrokFcmService`, `wakeDelivery`) | Нет бэкенда | Локальные уведомления + webhook |
| «Покупки по автоматизации» (`AutomationPurchase`, `ShipTo`) | Вырезано (T7.9) | Нет |

---

## Чеклист: статус у нас → следующий шаг

- [ ] **Модель `Automation` + `AutomationRun`** — ❌. **Шаг:** структуры в
      `core/src/models.rs`, миграция `state.json` (T3.12).
- [ ] **Планировщик (Scheduler)** — ❌. **Шаг:** тик-цикл на глобальном
      `runtime::runtime()`, каденсы `daily/weekly/biweekly/monthly/yearly/once` +
      cron, `next_run_at`, защита от двойного запуска (T3.5, T8.1).
- [ ] **Исполнитель (раннер)** — ⚠️ частично есть (`orchestrator::spawn_task`).
      **Шаг:** обёртка `AutomationRun`, вход из `Automation.prompt`,
      опциональный web_search через `tools.rs`.
- [ ] **Триггер Cron/Interval/Manual** — ❌. **Шаг:** enum `Trigger` + парсер
      человекочитаемой строки («каждый день в 9:00»).
- [ ] **Триггер Webhook** — ❌. **Шаг:** deep-link `grokbot://run/<id>?token=…`
      + HMAC-проверка; «секрет» в encrypted storage (T6.12).
- [ ] **История запусков + повторный запуск + дедупликация** — ❌. **Шаг:** список
      `automation_runs` с ретеншеном, ключ `(id, bucket)`, `coalesced_ids`.
- [ ] **Доставка: InApp/Notification/Webhook/File** — ❌. **Шаг:** enum `Delivery`,
      канал уведомлений «Автоматизации» (T4.13), Markdown-отчёт.
- [ ] **UI список/редактор/лог** — ❌. **Шаг:** `AutomationsScreen` (T4.6) с
      секциями Что/Когда/Кто/Куда + тестовый запуск + пустое состояние.
- [ ] **Связь с агентами/проектами** — ⚠️ (есть `SubagentTask`). **Шаг:**
      `Automation.agent_id`, `project_id`, счётчики в UI агентов.
- [ ] **Подсказка «сделать регулярным»** — ❌. **Шаг:** эвристика 2–3 повторов
      одной команды в чате → снекбар → редактор.
- [ ] **Вырезано:** Plaid/банки, покупки, email/Slack/GitHub-коннекторы,
      WebView-песочница. **Шаг:** зафиксировать в `features/security.md` (T6.12).

**Итог по фиче:** критический путь — T3.5 (планировщик + модель) → T4.6 (UI) →
T4.13 (уведомления). Триггеры сводим к Cron/Interval/Webhook/Manual: этого хватает,
чтобы закрыть 90% сценариев Grok без серверной части.