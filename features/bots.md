# Боты (Grok Bot) — полный каталог фич из реверса Grok → GrokBot

> Задачи: **T6.4** (этот документ) и весь блок **T7.x** (каталог фич ботов), плюс
> **T3.2** (`AgentKind` с `bot`), **T3.14** (шаблоны/публикация), **T3.5** (автоматизации),
> **T3.10** (память), **T3.11** (кастомизация), **T4.4** (UI ботов), **T4.11** (UI памяти),
> **T4.13** (уведомления).
>
> Зависимости: T2.1/T2.2 (токены, `AgentAvatar`, `ModelChip`, `StatusChip`, `StreamingIndicator`),
> T3.12 (миграции `state.json`), T3.3 (tool-calling), T3.15 (лимиты/ретраи/отмена).
>
> Источники: декомпиляция `ai.x.grok` 1.2.63 (`rev/jadx-out/sources/ai/x/grok/bots/**`,
> `ai/x/grok/botrelay/**`), пул строк ресурсов (`grok_strings_all.txt`), строки кода/полей
> (`all_strings.txt`). Ниже — **только описания фич и наблюдаемое поведение/строки UI**,
> без переноса кода.

---

## 0. Терминология Grok → наша

| Grok | Что это | Наш аналог |
|---|---|---|
| **Bot** («Grok Bot») | автономный агент: имя, аватар, личность/промпт, модель, инструменты, секреты, routines, память | `Agent` с `AgentRole::Bot` (T3.2) |
| **Primary Bot / main agent** | «главный» бот пользователя, точка входа, проверяет проактивно | главный агент чата (`AgentRole::Main`) |
| **Roster** | список ботов пользователя (+ скрытые, + пины) | список агентов в `AppState.agents` |
| **Sidebar** | боковая панель со списком ботов, unread-бейджами, секциями, «hidden» | таб «Боты» (`AgentsScreen.kt`) |
| **Room / Group chat** | чат с несколькими ботами (скоро убирают, read-only) | групповой чат / bot2bot-раунд (T3.4, T7.3) |
| **Transcript** | журнал ходов бота (страницы, «окна», снапшоты) | история сообщений + лог задач |
| **Turn / block** | один ход бота; внутри — «блоки» (рассуждение, тулы, карточки) | сообщение + `SubagentTask`/события |
| **Machine / Box / Bot's computer** | общий «компьютер ботов» (VNC/sandbox), «одна машина на все боты» | computer-agent (CDP/VNC/SSH, T3.6, T7.8) |
| **Phone host / Phone machine** | сам телефон как хост инструментов бота | локальные инструменты (T7.8) |
| **Plugin / Connector** | внешний инструмент бота (MCP-сервер или OAuth-коннектор) | наши тулы (T3.3, T7.5) |
| **Skill** | «повторяемый способ работы»: инструкция, которую бот исполняет | наш тул / шаблонный сценарий (T7.5) |
| **Routine / Automation** | расписание или событийный триггер + действие бота | планировщик в ядре (T3.5, T7.6) |
| **Vault** | защищённое хранилище бота: логины, карты, адреса, контакты | наш secret-store (T7.2) |
| **Secret / App secret** | именованный ключ (API-токен), который бот использует | секреты бота (T7.2) |
| **Draft** | подготовленное ботом письмо/сообщение/пост для отправки человеком | черновик (T7.4) |
| **Widget (SandWidget)** | интерактивный шаг в транскрипте: вопрос/форма/квиз/заказ | виджет-шаги (T7.13) |
| **User form** | «безопасная форма» для сбора чувствительных данных | guided-prompt (T7.10) |
| **Template** | share-link на «копию настроек бота» | шаблон бота (T3.14, T7.7) |
| **Team Bot** | бот, опубликованный для команды; shared skills/secrets | (частично вырезано, T7.8) |
| **Approval mode** | «Ask first» / «Always allow» / «Privacy» — правило подтверждений | политика тулов (T3.3) |
| **Auto-review** | набор правил «продолжать автоматически, если…» | правила авто-одобрения тулов (T7.5) |

---

## 1. Модель «бота» в Grok: что вообще считается фичей

Из протокола `ai.x.grok.botrelay.protocol` (869 сериализуемых типов) и обёртки
`ai.x.grok.botrelay.client` бот — это **живая сущность с постоянным состоянием**, а не «пресет чата».
Ключевые наблюдаемые блоки:

1. **Профиль и внешность** — имя, описание, `avatarColor`, `avatarShape`, `avatarType`,
   `avatarUrl/avatarDataUrl/avatarPngBase64`, «mark» (монограмма-заглушка), цвет/форма/эмодзи,
   `agentVoice` (голос бота), `skills`, `plugins`, `routines`, `memories`.
2. **Модель** — `SandAgentModelParameter`, `SandModelSelection`, `BotMachine*` (где исполняется).
3. **Инструменты** — плагины/коннекторы (MCP-серверы, OAuth), per-tool права (`Reads`/`Writes`),
   «skills» как инструкции, `mcpCustomInstructions`, `mcpDisabledToolsByServerId`.
4. **Секреты и Vault** — `ArgsListAgentSecrets`, `ArgsPutAgentSecret`, `VaultItem`, `VaultLogin`,
   `VaultCard`, `VaultContact`, `VaultAddress`, secure-формы, `SandSecretRequest/SaveClaim/Target`.
5. **Взаимодействие** — чат 1:1, group chat, «rooms», упоминания (`Mention`), реакции (`Reaction`),
   ответы (`Reply`), транскрипты («open transcript», «copy transcript», «share transcript»).
6. **Автономность** — routines (расписание + триггеры), `ArgsRunAgentAutomationNow`,
   webhook URL + signing secret, история запусков, «paused while you were away».
7. **Публикация** — шаблоны (`BotTemplate*`), маркетплейс (`PublicGrokBotMarketplaceListing`),
   team-публикация, share-link.
8. **Вычислитель** — «Bot's computer» (машина), VNC-вид, «Take control», скриншоты, буфер обмена.
9. **Телефон-хост** — `GrokBotPhoneHost*`, `GrokBotPhoneTool*`: события, скриншоты, камера,
   буфер обмена, location, calendar, contacts, health, home (Google Home), alarms/timers,
   flashlight, messaging.
10. **Коммерция** — заказы/корзина/карты/возвраты/«try-on» (у нас вырезано, T7.9).
11. **Данные и приватность** — training opt-in, privacy mode, team policies, usage limits.

Транспорт ботов: `wss://grok.com/ws/bot/` — релей (`BotRelayRequestFrame`, `BotRelayEventEnvelope`,
`BotCommand`, `BotCommandParams`, `SearchAnswerWire`, `BotRelayError*`, `BotRelayCursorError*`,
`BotRelaySiblingAccount`). Приложение — **клиент**, «hub/server-side box» — исполнитель;
исключения вида `GrokBot*RefusedException` / `*UnansweredException` — это **UX-семантика отказов**,
которую надо воспроизвести у себя (см. §17).

---

## 2. Персональность, промпт и предустановки (T7.1)

### Что в Grok
- Пресеты личности: **Concise / Formal / Socratic** + **New Custom Personality** /
  **Edit Personality** (`«editingPersonalityInstructions=»`, `«forcePersonalityOverrideDisabled=»`,
  `«personality=null, disableMemory=»`), сохраняемые/удаляемые (`save personality`, `delete personality`,
  `selectPersonality`).
- «Новый пользовательский бот» создаётся не через форму, а через **диалог**:
  `OnNewBot`, `OnCreateBotClicked`, «Create Bot», плюс ассистент, который задаёт вопросы.
- Есть **дети/подростковая** политика (`«has no personality; »`, `isKidsPersonality`), запреты возраста.
- Промпт бота формируется на стороне сервера («box»): в APK видны system-prompt'ы инструментов
  с многоязычными «триггерами» (`English triggers: "send an email to …"`), правилами
  «ONE DRAFT AT A TIME», «never claim …», «AskFirst / AskFirstAsWritten» и т.п.
- Поле `personality_ids` — наборов пресетов; `BotCommandParams` — команды боту.

### Как реализуем у себя
- `core/src/models.rs`: в `Agent` добавить `personality_preset: Option<String>`
  (`concise|formal|socratic|custom`), `traits: Vec<String>` («черты»), `nickname: Option<String>`,
  `instructions: String` (доп. инструкции поверх `system_prompt`).
- Пресеты — **композиция**, а не хранение готового текста: `personality::build_system_prompt(&agent)`
  в `core/src/personality.rs` собирает итоговый system-промпт из
  `preset_base + traits + instructions` (как в T3.11). Для `custom` берётся только `instructions`.
- В `core/src/ffi.rs` — `set_agent_personality(agent_id, preset, traits, instructions)` +
  `list_personalities()`, экспорт через `AgentInfo` (новые поля).
- История/совместимость: `#[serde(default)]` на все новые поля (T3.12).
- Черты как чипсы (`traits`), пресет как `FilterChip`-группа; свободный текст — многострочное поле.
- Превью итогового промпта: диалог «Показать системный промпт» (только чтение, `MarkdownText`).

### Как отображается у пользователя
`AgentsScreen.kt` → `AgentDialog` (сейчас: имя, промпт, эндпоинт, модель, температура, веб-поиск):
- новый блок «Персонажность» — ряд `FilterChip` (Сжатый / Формальный / Сократический / Свой);
- блок «Черты» — `AssistChip`-список с `InputChip` + «+ добавить» (`Row` + `FlowRow`);
- «Инструкции боту» — `OutlinedTextField(minLines=4)`;
- кнопка «Превью промпта» → `AlertDialog` с `MarkdownText`.
- В карточке агента (`AgentCard`) — строка `LabeledText("Персона", preset_label)`.
- Никнейм: отдельное поле, отражается в шапке чата как «обращение».

---

## 3. Аватар, цвет, форма, «mark» и эмодзи (T7.1)

### Что в Grok
- Аватар бота можно: сгенерировать картинкой (`ArgsGenerateAgentAvatarImage`,
  «Describe an avatar and Grok draws it for this Bot»), загрузить фото с телефона
  («Use an image from your phone as this Bot's avatar»), либо оставить «mark» (монограмму).
- Признаки: `avatarColor` (`{color} avatar color`), `avatarShape` (`{shape} avatar shape`),
  `avatarType`, `avatarVersion`, `avatarDataUrl/PngBase64`, `defaultAvatar`,
  «How this Bot's mark looks everywhere», `Show avatar` / `Shows avatar`.
- Недавние эмодзи для бота (`bot_emoji_recents`), `Bot` + эмодзи-реакции.
- Провайдер картинок может **отклонить** описание: `GrokBotAvatarDescriptionDeclinedException`
  («The image provider declined the avatar description»), таймаут
  («Bot avatar timed out; keeping the mark»), ошибка («Bot avatar failed; keeping the mark»).
- Групповой аватар: «Edit group avatar», «Reset to the members' avatars».
- Инициалы-аватар как фолбэк: «Failed to generate initials avatar».

### Как реализуем у себя
- `models.rs`: `avatar: BotAvatar { kind: Mark|Initials|Photo|Generated, color_index: u8, shape: Circle|Squircle|Teardrop, data_url: Option<String>, description: Option<String> }`.
- `core/src/tools.rs`: `imagine_avatar(endpoint_kind=image, prompt, size)` — генерация через
  image-эндпоинт (T3.8); результат кладётся в галерею приложения + кэш байтов аватара.
- `core/src/ffi.rs`: `set_agent_avatar(agent_id, bytes_b64/path)`, `generate_agent_avatar(agent_id, prompt)`,
  `reset_agent_avatar(agent_id)`.
- Палитра цветов — 8 фиксированных (как `botColor` в Grok); форма — из T2.1 (main=круг, sub=скруглённый
  квадрат, bot=«капля»).
- Генерация аватара — **неблокирующая**: ошибка провайдера не должна ломать сохранение бота
  (сохраняем «mark», показываем Snackbar «Не удалось сгенерировать аватар — оставлена монограмма»).

### Как отображается у пользователя
`ui/components/Common.kt` + новый `ui/components/AgentAvatar.kt` (T2.2):
- аватар в `AgentCard` (список ботов), в шапке `ChatScreen` («Чат с {bot}»), в ленте bot2bot,
  в выпадающем меню «@упоминание»;
- экран/диалог «Аватар бота» (`BotAvatarSheet`): превью 96.dp, выбор цвета (8 кружков),
  выбор формы (3 `FilterChip`), «Очистить до монограммы», «Загрузить фото» (photo picker),
  «Описать аватар» (`OutlinedTextField`) → «Нарисовать».
- Групповой чат: `Edit group avatar` → сетка аватаров участников («Reset to the members' avatars»).

---

## 4. Модель, параметры и «где исполняется» (T7.1, T3.1)

### Что в Grok
- У бота — своя модель (`SandModelSelection`, `SandAgentModelParameter`: температура, лимиты и т.п.).
- У бота — **вычислитель**: `BotMachine`, «The one computer your Bots share», «Bot computer»,
  «Runs on the Bot's computer», `BotMachineRegister/Submit/Watch/Poll`, `BotMachineTool`,
  `GrokBotMachineHandoff`, «Open machine screen», `GrokBotMachineScreen`, VNC-дескриптор
  (`BotVncDescriptorParams/Result`), «Take control», «Move the pointer», скриншоты, буфер обмена.
- Бот может быть **недоступен** по разным причинам: «Bots aren't available for this account»,
  «Bots aren't available for Enterprise accounts», «Your organization manages this account»,
  «This Bot is out of usage for now», «Grok Bot is busy right now», «Your Bot's model isn't offered
  in your region».

### Как реализуем у себя
- `models.rs`: у бота — `model: ModelRef` + `temperature` (уже есть у `Agent`) и
  `executor: Executor { Local | Computer(ComputerRef) }`, где `ComputerRef` — ссылка на
  транспорт computer-agent (T3.6).
- Боты используют **те же эндпоинты**, что и остальные агенты (kind `text`/`computer`),
  т.е. `ModelRef` + `ModelKind::Computer` из T3.1.
- Новая ошибка ядра `CoreError::Api("bot unavailable: …")` + маппинг в человеческий текст
  (`data/CoreRepository.kt::toUserMessage`).

### Как отображается у пользователя
- `AgentDialog`: секция «Модель» — уже есть (эндпоинт-чипсы + список моделей); добавить
  `FilterChip` «kind» и поле «Вычислитель: это устройство / компьютер-агент».
- `AgentCard`: `LabeledText("Модель", a.model.model)` (уже есть) + `StatusChip` доступности.
- Карточка «Компьютер бота» в `SettingsScreen` → кнопка «Открыть рабочий стол» →
  `ComputerAgentScreen` (T4.7) с «Take control» и логом шагов.

---

## 5. Голос бота (T7.1)

### Что в Grok
- Боту можно выставить голос: `ArgsSetAgentVoice`, «Saving the voice of bot …»,
  «Keeping the shown voice of bot …», `GrokBotProfileVoiceChatComponent`, «Voice chat»,
  «Voice memo», «Voice chat failed», скорость воспроизведения (`0.50x–2.00x`, `mode=delta/set`),
  `VoicePersonality`.

### Как реализуем у себя
- `models.rs`: `bot_voice: Option<String>` (id голоса TTS из voice-эндпоинта, T3.7).
- `ffi.rs`: `set_agent_voice(agent_id, voice_id)`; в `net.rs` — TTS-клиент (SSE-аудио, T3.7).
- Скорость memo — параметр плеера, не модели.

### Как отображается у пользователя
- `AgentDialog` → секция «Голос»: `FilterChip`-список голосов voice-эндпоинта, «без голоса».
- В `ChatScreen` — иконка «Озвучить» у сообщений бота (T4.8), ползунок скорости в voice-режиме.

---

## 6. Инструменты бота: плагины, коннекторы, MCP (T7.5)

### Что в Grok
Это самая богатая часть. Наблюдаемое:

- **Каталог плагинов/коннекторов** бота: `ArgsGetAgentPlugins`, `ArgsSetAgentPlugins`,
  `ArgsListOwnerPlugins`, `ArgsListBoxMcpServers`, `SandMcpServerSummary`,
  `SandMcpCatalogEntryView` (+ `Marketplace`, `Publisher`), «Plugins», «Link plugin»,
  «No plugins linked yet», «Your plugins», «Couldn't load your plugins».
- **MCP как транспорт тулов**: `SandMcpServerSummaryStatusDetail`, `ArgsListMcpServerTools`,
  `SandMcpServerTool`, `SandMcpState`, `McpAuth`, `ArgsCompleteMcpOAuth`, `ArgsRefreshMcp`,
  «Add your own custom connector», «My MCP server», `https://example.com/mcp`,
  «Locally hosted servers aren't supported», «Client secret (optional)»,
  «This server requires OAuth client credentials…», `validateMcpServerUrl failed`,
  «Add Connector», «Custom Connector», «Search connectors…», «Manage Connectors».
- **Per-tool разрешения**: «Tool permissions», «Reads»/«Writes», «Show {count} tools»,
  «{name} permission», «Auto-review is off.», `SandToolPermissions`, `SandToolPermissionPolicy`,
  `SandToggleMcpToolDisabledRequest`, `SandMobileToolPermission`, `SandLocalToolPermissionAsk`,
  `ArgsResolveLocalToolPermission`, `BotMachineSetLocalToolPermissionParams`.
- **Режимы одобрения**: «Ask first», «Always allow», «Always allowed», «Auto-approved by your rule»,
  «Always allow next time», «Grok Bot always asks before making changes»,
  «Grok Bot runs reads and blocks anything that would make changes»,
  «Grok Bot runs actions without checking them», «Continue automatically when an action matches
  these rules», «Approvals», «Allow automatically», `GrokBotApprovalMode`,
  `SandAutoReview*` (набор правил + «Applied rule»).
- **Elicitation**: MCP-сервер может попросить дополнительные данные формой —
  `SandMcpElicitationSchema`, `McpElicitationForm`, `OnMcpElicitationSubmitted`,
  «rendersMcpElicitationForms».
- **MCP Apps**: `GrokBotMcpApp*`, «The box sent no readable MCP App», «MCP app host page failed»,
  `grok_bot_mcp_app_openai_globals` — встроенные веб-приложения как UI тула.
- **Отказы**: `GrokBotMcpInstallRefusedException` («The host refused the connector install»),
  `installMcpEntry failed`, «connectors read failed for …», «Failed to load connector»,
  «This install has no machine id, so it serves no phone tools».
- Ошибочные/неупорядоченные состояния: «MCP error -32603», «MCP sign-in denied»,
  «MCP resource is not HTML», «MCP app did not finish its handshake within 15000ms».

### Как реализуем у себя
- `core/src/tools.rs` — реестр тулов: `web_search` (turboseek, уже есть), `fetch_url`,
  `calculator`, `imagine` (kind=image), `video`, `computer_*` (T3.6), `files`.
- **Наш «MCP-аналог»** = OpenAI tool-calling (`/chat/completions` с `tools[]`) + кастомные
  локальные тулы (T3.3). Плагины/коннекторы = **именованные наборы тулов с областью доступа**:
  `struct ToolPack { id, name, kind: Builtin|Mcp, tools: Vec<ToolDef>, permissions: Permissions }`.
- `models.rs`: `Agent.tools: Vec<String>` (id включённых тулов), `Agent.tool_permissions:
  HashMap<tool_id, ToolPermission { reads: bool, writes: bool, mode: AskFirst|AlwaysAllow|Auto } }`.
- `core/src/tools.rs` + `orchestrator.rs`: цикл tool-calling (модель просит тул → ядро выполняет →
  отдаёт результат → модель продолжает), с политикой:
  `AskFirst` → в UI прилетает событие `ToolApprovalRequested` и генерация **ставится на паузу**
  до ответа пользователя (наш аналог `SandLocalToolPermissionAsk`);
  `AlwaysAllow` → выполняется молча; `Auto` (auto-review) → правило-предикат
  («если тул X и аргументы match Y → продолжать»).
- Внешний MCP: опционально `McpClient` (HTTP JSON-RPC 2.0 + OAuth-DeviceCode) в
  `core/src/mcp.rs`, т.к. MCP — открытый протокол; custom-коннектор = «URL MCP-сервера + OAuth».
  Минимальный MVP: builtin-тулы + один кастомный MCP-сервер.
- Ограничения, как в Grok: запрет локальных (`localhost`/`127.0.0.1`) адресов, только HTTPS.

### Как отображается у пользователя
- `AgentDialog` → секция «Инструменты»: список тулов чек-боксами (`Switch` + название +
  подпись Reads/Writes), значок «каталог» → `ToolsCatalogScreen` (группировка: встроенные /
  MCP / свои), поиск.
- Экран бота → «Инструменты» (`BotToolsScreen`): список с бейджем «reads»/«writes»,
  тап по тулу → `ToolPermissionSheet` (`Ask first` / `Always allow` / `Auto-review` + превью правила).
- Диалог «Одобрение» (`ToolApprovalDialog`): «Разрешить {bot_name} {action}?» +
  «Всегда разрешать» + «Запретить» — показывается **поверх чата** во время стрима
  (`ChatScreen` → `ModalBottomSheet`), генерация стоит на `StreamingIndicator` с текстом
  «Ожидаю вашего решения…».
- Ошибки: Snackbar «Не удалось подключить инструмент: <причина>» + повтор.

---

## 7. Skills — «повторяемые способы работы» (T7.5)

### Что в Grok
- Навык = именованная инструкция с описанием и многоязычными «триггерами»
  («Skills teach this Bot how to handle tasks your team repeats», «Skill», «Add skill»,
  «Create skill», «Edit skill», «Delete skill?», «My Skills», «Manage Skills»,
  «No custom skills yet», «Write the skill name, description, and instructions yourself»,
  «Let Grok ask questions and help build the skill», `skill_creator`,
  «You've reached the maximum number of skills»).
- Навыки могут быть **личными** и **на-boте** («Saved on this Bot», «Saved on this Bot, for everyone
  with access», «Your own skills are also used by this Bot, only in your chats»).
- Упомоминание навыка в чате: `@skill`, `mediaSkillMentionQuery`, `slashSkillCommands`,
  «Use {skill}», `SandSkillTrigger`.
- Перенос при создании team-копии: «Next, skills. I'd bring {skills}».

### Как реализуем у себя
- `models.rs`: `Skill { id, name, description, instructions, triggers: Vec<String>, enabled, scope: Personal|Bot(bot_id) }`,
  `Agent.skills: Vec<String>`.
- Навык = **дополнительное system-сообщение**, активируемое при совпадении `triggers`
  (простая эвристика по словам) или явном выборе в UI (`@`-меню).
- `core/src/skills.rs`: `match_skills(&state, &user_text) -> Vec<Skill>`, инъекция в промпт;
  `ffi.rs`: `create_skill/update_skill/delete_skill/list_skills/set_agent_skills`.
- Лимит: максимум N навыков (как в Grok) — ошибка «достигнут лимит навыков».

### Как отображается у пользователя
- `SettingsScreen` → «Навыки» (`SkillsScreen`): список `My Skills`, `FloatingActionButton` «+»,
  диалог создания (имя / описание / инструкции / «помочь составить» — вызов модели с
  `skill_creator`-промптом).
- В `ChatScreen` — `@`-меню: выбор бота или навыка (`MentionChip`), выбранный навык =
  чипс над полем ввода.

---

## 8. Секреты бота и Vault (T7.2)

### Что в Grok
- **Секреты**: `ArgsListAgentSecrets`, `ArgsPutAgentSecret`, `GrokBotAppSecret`,
  `GrokBotAppSecretsFolder/Read/Write`, `ArgsGetCloudAgentAppSecrets`,
  `ArgsSetCloudAgentAppSecrets`, «Secret Name», «Secret Value», «Add Secret», «Secrets»,
  «Secrets saved», «Couldn't save secrets», «A row with an existing name replaces that secret on save»,
  «Saved securely for all users of this bot and exposed as {name}»,
  «This name is reserved by the platform and cannot be used», `Names containing CURSOR_SANDBOX
  are reserved by the box`, «Could not store the secret», `GrokBotAppSecretsUnansweredException`,
  `GrokBotTeamSecretFormDraft`, `secretForms`, `secretDrafts`, «Needs a secret: {label}».
- **Vault** — защищённое хранилище разных сущностей: `VaultItem` c `vaultKind`
  (`login`/`card`/`contact`/`address`), `ArgsListVaultItems`, `ArgsPutVaultLogin`,
  `ArgsPutVaultContact`, `ArgsPutVaultCard`, `ArgsCreateVaultCard`, `ArgsUpdateVaultCard`,
  `ArgsDeleteVaultItem`, `ArgsListGrokBotVaultCredentials`, «Your Vault», «Search Vault»,
  «Logins, cards and contact info Grok Bot can use», «Import logins from a CSV file exported by
  1Password, Chrome, Edge, …», «Import from CSV», «Importing {done} of {total}…»,
  «Already in your Vault», «Skipped {count} item already in your vault», «No saved cards yet»,
  «This item is no longer in your Vault», «Couldn't load your Vault», «Vault isn't available for
  your account yet», `GrokBotVaultCardEditDraft`, «Tell Bot when to use this entry».
- **1Password** как провайдер: `ArgsStartOnePasswordOAuth`, `ArgsCompleteOnePasswordOAuth`,
  `ArgsDeleteOnePasswordConnection`, `ArgsGetOnePasswordState`, `SandCredentialRequest`,
  `ArgsRequestCredentialAutofill`, «Fill saved logins on Grok Bot's computer with your approval»,
  `ReplyRequestCredentialAutofill`, «Login request for {host}», «This login is no longer in your
  connected vault».
- Плагин-переменные: `ArgsSetAgentPluginVariables`, «Add your AWS keys in Grok Bot on your
  computer: open this plugin, then Setup → Edit values».
- Отображение значений: `redactedSecret`, «never shown here», «Values are stored on the Bot's
  computer and never shown here».

### Как реализуем у себя
- `models.rs`: `BotSecret { id, name, value_enc: Vec<u8>, created_at, scope: Personal|Team }`,
  `VaultItem { id, kind: Login|Card|Contact|Address, payload: serde_json::Value, note }`,
  `Agent.secrets: Vec<String>` (id доступных), `Agent.vault_items: Vec<String>`.
- Хранение: `core/src/vault.rs` — значения шифруются **мастер-паролем/ключом устройства**
  (Android Keystore через FFI, T6.12), в `state.json` — только `name` + зашифрованный блоб,
  **никогда** не открытый текст; `redacted` в API (`AgentInfo.secret_names: Vec<String>`).
- `ffi.rs`: `put_secret/remove_secret/list_secrets`, `add_vault_item/update/delete/list`,
  `import_vault_csv(text) -> ImportResult { imported, skipped_duplicates }`.
- «Резервные имена» — наш чёрный список (`password`, `token`, …) → ошибка
  `CoreError::Api("name reserved")`.
- 1Password/менеджер паролей — **не реализуем** (вне облака ключей); импорт из CSV — реализуем
  как локальный импорт (KeePassCSV/Chrome CSV-формат), файл читается на устройстве.

### Как отображается у пользователя
- Экран бота → «Секреты» (`BotSecretsScreen`): список «имя — скрыто» (`••••`),
  `FloatingActionButton` «+ Секрет», диалог «Имя / Значение» +
  подпись «Значение хранится в зашифрованном виде и никогда не показывается».
  Предупреждение при дубле имени: «Строка с существующим именем заменит секрет при сохранении».
- Экран «Vault» (`VaultScreen`) в `SettingsScreen`: поиск, группы (Логины / Карты / Контакты /
  Адреса), «Импорт из CSV» → диалог прогресса «Импортировано 12 из 30», «Пропущено 3 — уже есть».
- В `ChatScreen` — карточка-запрос: «Боту нужен секрет: API_KEY» → кнопка «Добавить»
  (ведёт в экран секретов), затем продолжить ход.


---

## 9. Формы и «secure forms» (T7.10)

### Что в Grok
- **User form** — диалоговый сценарий с полями, который бот «открывает» в чате:
  `SandUserFormField`, `SandUserFormOption`, `SandUserFormRequest`, `SandUserFormTarget`,
  `ArgsSubmitUserForm`, `ArgsDismissUserForm`, `OnUserFormOpened`, `OnUserFormResolved`,
  «Form», «Secure form», «This form wasn't accepted», «Submitted form»,
  `GrokBotUserFormRefusedException`, `GrokBotUserFormStaleException`,
  «{form}» — типы полей + `SandUserFormFieldOutcome`.
- **Secure form** — форма для чувствительных данных, связанная с Vault:
  «Vault · Secure form», «Vault · Opens a secure form», «Securely save to Bot's Vault»,
  «Saved to your Grok Bot Vault», «Updates this contact info in your Grok Bot Vault»,
  «Removes this contact info from your Grok Bot Vault», «Photos are read on this device to fill
  the form. They are never sent or saved», «Use a saved address», «Upon input, we will verify your
  card details are valid and active», `SandSecretSaveClaim`, `SandVaultItemWrite`,
  «Bot can use it at checkout. Only the card details are saved, not the photo».
- Форма = виджет транскрипта: «Form widget», «Widget is read only and cannot be changed».
- После отправки: «Bot failed to resume after form submission», «Submitted form».

### Как реализуем у себя
- `models.rs`: `UserForm { id, title, fields: Vec<FormField>, state: Draft|Submitted|Dismissed,
  stale_after: Option<DateTime> }`, `FormField { key, label, kind: Text|Email|Number|Choice|
  MultiChoice|Date|Boolean|Secret, options: Vec<String>, required, value }`.
- Форма **не хранит** значения секретов в открытом виде: поле `kind: Secret` пишется сразу
  в vault (`core/src/vault.rs`), в форме остаётся `••••`.
- «Stale» — при повторной отправке, если бот успел сменить форму, отклоняем:
  `CoreError::Api("form stale")` → UI перерисовывает актуальную форму.
- Реализация в UI: `FormCard` — Compose-компонент с валидацией (обязательные поля, email-регекс),
  кнопками «Отправить» / «Отклонить»; состояние диалога живёт в
  `AppViewModel.activeForm: StateFlow<FormCardState?>`.

### Как отображается у пользователя
- В `ChatScreen` внутри ленты — карточка-форма (`FormCard`): заголовок, поля
  (`OutlinedTextField` / `FilterChip`-радио / `DatePicker`), «Отправить».
- Для secure-формы — иконка замка, подпись «Значения сохранятся в Vault бота»,
  фотографии для карт читаются **локально** и не уходят в лог.
- Ошибки: «Форма устарела — показана актуальная», «Форма отклонена».

---

## 10. Черновики: бот готовит, человек отправляет (T7.4)

### Что в Grok
Это отдельная, очень продуманная фича: бот **никогда не отправляет сам**, а открывает черновик
в приложении человека.

- Типы: `SandEmailDraft`, `SandDraftEmailAttachment`, `SandIMessageDraft`,
  `SandMacMailDraftRoute`, `SandXDraft`, `SandSlackDraft`, `SandMeetingChatDraft`,
  `SandTranscriptEntryDraftRoute` (+ `AuthoredHtml`, `Verified`), «Email draft to {to}»,
  «iMessage draft to {to}», «Slack draft to {target}», «Meeting chat draft for {meeting}»,
  «Draft X Chat message to {name}», «Draft X post», «Draft reply to @{username}».
- Состояния: `draftSaveState`, `draftSendState`, `draftSendRetry`, `draftSendRefused`,
  `draftSendRefusedReason`, `draftDiscardReason`, `draftBccDropped`, `draftMarksInternal`,
  `draftProposedRule`, `draftReplaces`, `draftSentUnder`, `draftStacks`,
  `ArgsDiscardDraft`, `ArgsSendDraft`, `OnDraftSignatureRemoved`, `OnRenamingDraft`,
  «Saved draft», «Saving draft», «Couldn't send this draft», «Draft created», «Next draft»,
  «Previous draft», «Copy draft», «Discarded Email Draft», «Post my X draft»,
  «Discard this X draft», «Post my X draft without photo {photos}».
- Предложенные правила из черновика: «ДAllow rule save failed», `SandDraftProposedRule`,
  «Правила публикации/отклонения».
- Ограничение «одна за раз»: «ONE DRAFT AT A TIME: each call opens exactly ONE draft…»,
  «Never claim the remaining emails were drafted or sent».
- Проверка: «We couldn't verify this information. Please check it looks right before sending»,
  «Opened in Mail because Grok Bot couldn't check the Bcc».
- Ошибки: `GrokBotDraftRefusedException` («The host refused the draft answer»),
  «Draft send refused by the host», «{connector} is rate limiting, retrying in {seconds} s»,
  «{connector} is still rate limiting, so nothing was sent», «Bot failed to resume after draft send».
- Диктовка сохраняется как черновик: «Dictation paused and saved as a draft».
- Хранилище черновиков композера: `GrokBotComposerDrafts`, `bot_composer_drafts`,
  `stashedComposerDraft`, `seededDraft`.

### Как реализуем у себя
- `models.rs`: `Draft { id, chat_id, bot_id, kind: Email|Sms|Chat|Post|Note, to: Vec<String>,
  subject: String, body: String, attachments: Vec<String>, state: Draft|Saving|Saved|Sending|
  Sent|Failed|Discarded, error: Option<String>, proposed_rule: Option<String>, created_at }`.
- `core/src/drafts.rs`: CRUD + `send_draft` (для `Email`/`Post` — через внешний коннектор,
  у нас MVP: только «открыть в приложении-хендлере» + «скопировать») и
  `discard_draft`; запрет на «отправлено» без явного подтверждения человека — на уровне ядра.
- `ffi.rs`: `list_drafts(chat_id)`, `create_draft`, `update_draft`, `send_draft(id)`,
  `discard_draft(id)`, `next_draft/prev_draft`.
- Ограничение «одна за раз» — в оркестраторе: если есть `Draft` в `Sending`, новый не создаётся,
  бот получает tool-error «only one draft at a time» (как `ONE DRAFT AT A TIME` в Grok).
- Предложенное правило («отклонять такие черновики впредь») — строка в UI + сохраняемая
  настройка `draft_rules: Vec<String>`.

### Как отображается у пользователя
- `ChatScreen` — карточка черновика (`DraftCard`) в ленте: заголовок («Email draft to X»),
  preview body (2–3 строки), кнопки «Копировать» / «Открыть в Mail» / «Отправить» /
  «Изменить» / «Отклонить»; состояние (`Saved draft` / `Saving draft` / «Не удалось отправить»).
- Навигация «Next draft / Previous draft» в `TopAppBar` карточки.
- Snackbar после действия: «Черновик удалён», «Скопировано».
- Ошибка rate-limit: «{коннектор} ограничивает частоту, повтор через {N} с» + таймер.

---

## 11. Виджеты транскрипта (интерактивные шаги) (T7.13)

### Что в Grok
- В транскрипте бота есть **интерактивные шаги**: `SandWidget`, `SandWidgetStep`,
  `SandWidgetAnswerResult`, `ArgsRespondToWidget`, `ArgsDismissWidget`,
  `GrokBotWidgetAnswerRefusedException`, `GrokBotWidgetDismissalRefusedException`,
  «Widget answer», «Widget dismissal», «Form widget», «Widget is read only and cannot be changed»,
  `heldWidgetValues`, `impliedWidgetAnswers`, `optimisticWidgetAnswers`, `staleWidgetIds`,
  `widgetSkipped`, `widgetDismissed`, «Unknown widget type».
- Из системных промптов видно правило: «…ask about all of them together with ONE question widget
  (multiSelect: true, one option per missing plugin)», «no question widget … whether to turn all
  of them on now», «Never AddMcpServer or InstallPlugin … without a question widget first».
  То есть **виджет-вопрос — способ получить решение пользователя**, а не просто UI.
- Вид «виджеты» — это **не** Android App Widgets, а шаги диалога. (Отдельно есть `Add Widget`
  в конструкторе приложений Grok Build — мы это не клонируем.)
- Для заказов — `GrokBotOrderWidget` (вырезано, T7.9).

### Как реализуем у себя
- `models.rs`: `TranscriptWidget { id, kind: Question|Form|Choice|Approval|Progress|Readonly,
  title, body, options: Vec<WidgetOption>, multi_select, answer: Option<WidgetAnswer>,
  state: Open|Answered|Dismissed|Skipped|Stale }`.
- `core/src/widgets.rs`: создание ботом (`emit_widget`) как часть tool-calling:
  инструмент `ask_user(options)` → ядро создаёт виджет и **приостанавливает** цикл;
  `respond_to_widget(id, answer)` → цикл продолжается с ответом как tool-result.
- Отказ: `CoreError::Api("widget refused")` при попытке ответить на закрытый/чужой виджет
  (аналог `WidgetAnswerRefused`), «stale» — если бот уже ушёл дальше.
- Домашние виджеты ОС (App Widget) — **откладываем** (T7.13, опционально): только
  «быстрый запт к боту» на лаунчере.

### Как отображается у пользователя
- В `ChatScreen` — `WidgetCard`:
  - вопрос с вариантами (`FilterChip`/`RadioButton`-список или мультиселект с чекбоксами);
  - кнопки «Ответить» / «Пропустить» / «Отклонить»;
  - read-only виджет — подпись «Только для чтения, изменение невозможно» + иконка замка;
  - после ответа — выбранное значение зафиксировано серым чипом.
- Во время ожидания ответа — `StreamingIndicator` с текстом «Ожидаю ваш ответ…».
- Проброс в уведомление: `Bot needs you` / «Бот ждёт вашего ответа» (T4.13).

---

## 12. Групповые чаты и «rooms» (T7.3)

### Что в Grok
- **Group chat** — чат с несколькими ботами + людьми: `SandGroupChatBot`, `SandGroupChatPerson`,
  `SandRoomPerson` (с `avatarDataUrl`), `ArgsCreateGroup`, `ArgsSetGroupMembers`,
  `ArgsGetMessagingGroupChatLog`, «Group chat», «Group chats can have up to {count} members»,
  «Create group avatar», «Remove {bot}?», «They'll leave this group chat. The Bot itself is kept»,
  «Add {bot}», «Search Bots», «No matching Bots», «No other Bots to choose from yet»,
  «Choose a bot to open its chat».
- **Read-only режим**: `GrokBotGroupChatReadOnlyException` («The group chat is read-only»),
  «This group chat is now read-only», `isReadOnlyGroupChat`, «Group chats are going away.
  You can keep going with any Bot from this chat».
- **Расход**: «Group chats use more of your usage: every Bot reads each message»,
  `GROK_BOT_GROUP_CHAT_USAGE_NOTICE`, `bot_group_chat_usage_notice_dismissals`,
  «Dismiss group chat usage notice».
- **Упоминания**: `Mention {bot}`, «Couldn't reach a mentioned Bot», `botMentions`,
  `teamsMentions`, «Mention all the members of my team».
- **Реакции**: `SandReaction`, `ReactionChange`, `ReactionCall`, `bot_message_reaction_toggled`,
  `On {emoji} {scope}`, «When you react {emoji} {scope}».
- **Сообщения людей**: `SandTranscriptEntryPersonMessage`, `SandMessageAuthor(Envelope)`,
  `SandMessageSurface`, «Teammate», «Message from {bot}: {message}», «Messaged {bot}: {message}».
- Удаление: «This permanently deletes the group chat and its chat history. The Bots in it are not
  deleted and remain available individually».
- Роли в комнате: `indexInGroup`, `groupRank`, `groupTurns`, `teammateUserTurns`,
  `groupConversationParticipantIds`, «Suppressing bot turn for the room on screen».

### Как реализуем у себя
- `models.rs`: `GroupChat { id, title, bot_ids: Vec<String>, avatar: Option<…>,
  read_only: bool, members: Vec<Participant> }`, `Participant { Bot(agent_id) | Human(name) }`.
- Разделение с bot2bot: групповой чат — это **общий чат с историей**, где участники делят
  контекст; bot2bot — отложенный раунд без участия человека (T3.4). У нас группа = чат с
  `participants`, а `GroupChatRunner` берёт функционал `bot2bot.rs` как библиотеку ходов.
- Read-only: `GroupChat.read_only` → `send_message` возвращает
  `CoreError::Api("group chat is read-only")`; UI показывает баннер.
- Расход: каждый ход бота читает всю историю — предупреждение в диалоге создания
  («Каждый бот читает каждое сообщение — расход растёт»).
- Упоминания `@bot` — в `ChatScreen` при вводе; обращение к конкретному боту выбирает
  «говорящего» на следующий ход.

### Как отображается у пользователя
- Таб «Боты» → карточка «Групповой чат» (`CreateGroupDialog`): выбор ботов (чипсы, лимит N),
  имя группы, групповой аватар (или аватары участников).
- `ChatScreen` с режимом «группа»: в ленте у каждого сообщения — аватар автора
  (`AgentAvatar` + цвет по хэшу), человек vs бот различается формы/цветом;
  над полем ввода — чипы выбранных ботов; `@`-меню для упоминания.
- Read-only: баннер «Это групповое чат только для чтения» + отключённое поле ввода.
- Реакции: тап по сообщению → строка эмодзи (последние использованные).
- Уведомления: «Bot updates — A Bot finished a turn or posted in a room».


---

## 13. Routines / Автоматизации бота (T7.6, T3.5)

### Что в Grok
У бота есть **свои** автоматизации (в отличие от проектных «Automations» Grok-chat).

- **Создание через чат**, а не через форму: «New routine», «Create a routine»,
  «What's a routine and how do I set one up?», «Ask in chat to create a routine»,
  «To add a routine, ask this Bot in the chat», «To change or run this routine, ask this Bot in
  the chat», `GrokBotRoutineCreateComponent`, `ArgsCreateAgentAutomation`,
  `ArgsUpdateAgentAutomation`, `ArgsSetAgentAutomationEnabled`, `ArgsDeleteAgentAutomation`,
  `ArgsRunAgentAutomationNow`, `OnAddRoutineClicked`, `OnOpenRoutine`, `Show routine actions`,
  «Pause routine», «Resume routine», «Suggested routine», `routineSuggestionAdd(s)`,
  `AcceptGrokBotAutomationSuggestion`, `Routine suggestion Add refused`.
- **Расписания** (человекочитаемые): «Every second / minute / hour / hour at {past_the_hour} /
  day at {clock} / week / weekdays / month on day {day} / on the first|second|third|fourth
  {weekday} at {clock} / {weekday} at {clock} / {weekdays} at {clock} / Once {date} at {clock}»,
  `SandCronWindow`, «Next run», «due now», «today at {clock}», «tomorrow at {clock}»,
  «{weekday} at {clock}», `humanSchedule`, «Edit schedule», «Repeats», «Unit», «Days»,
  «Minutes», `lockInvalidSchedule`, «Schedule can't be parsed — this won't run until it's fixed».
- **Событийные триггеры** (огромный список, наблюдаемый в строках):
  - почта: «When email arrives at {inbox}», «When email from {senders} arrives at {inbox}»,
    «When new mail reaches a connected Gmail account», «{trigger}, including unauthenticated
    senders», `Email search`, «Gmail»;
  - webhook: «When a webhook fires», `SandAutomationWebhookCredential`, `rotate_automation_webhook_secret`,
    «Webhook URL», «Signing secret», «The signing secret can't be viewed again after closing.
    Copy it now, or rotate a new one later», «Rotate signing secret», «The current secret stops
    working immediately», «POST to», «Senders include an Authorization: Bearer <key> header»,
    «Hide key / Show key»;
  - GitHub/Git: «a PR opens/merges/closes/is updated/comment lands», «CI fails / CI passes»,
    «a review approves a PR / requests changes / comments on a PR / is requested»,
    «a review thread is resolved/reopened», «an issue is assigned», «{event} on {branch}»,
    «{trigger} (by {authors})», `TRIGGER_TYPE_PR_REVIEW_SUBMITTED`, «Open a pull request»,
    «Link {platform} so your Bot can wake on PRs, comments, issues, and CI»;
  - Slack: «On any message {scope}», «in {channel}», «in a direct message», «in a Slack channel»,
    «anywhere on Slack», «On a reaction {scope}», «On {emoji} {scope}», «When @mentioned {scope}»,
    «When “{keyword}” is mentioned {scope}», «When you react {scope}»;
  - Microsoft Teams: «On a Microsoft Teams message», «When a Microsoft Teams message matches
    “{keyword}”», `teamsConnected`;
  - Linear: «a Linear issue is created / changes status», «a Linear cycle ends»;
  - PagerDuty: «a PagerDuty incident is triggered / changes / is escalated / is acknowledged /
    is resolved», `Incident search`;
  - Sentry: «a Sentry issue is created / changes / is assigned / is resolved / is archived /
    becomes unresolved», `Issue search`, `Event search`, `Log search`, `Monitor search`,
    `RUM event search`, `Span search`;
  - «When {events} in {repo}», «On event {event} from {server}», «When Origin activity occurs
    in {repo}», «When {event}»;
  - общие: «On event {event} from {server}», `SandEventSource{Classifier,Connector,Field,
    Predicate,Source,SourceResult,SourceWeb,StateOp}`, `SandEventFilter`, «Only when»,
    «Add at least one filter to the trigger», «Too many values in a trigger filter»,
    «Trigger filter values must be {limit} characters or fewer», «{field} is {value} /
    is set / isn't {value} / over {value} / at least {value} / under {value} / at most {value} /
    is one of {value} / matching {value} / containing {value}», «Keeps items it's at least
    {percent}% sure match», «Checks».
- **Инструкция routines**: «What should this routine do each time it runs?», «Edit instruction»,
  «No instruction», `SandAutomationSpec`, `GrokBotRoutineInstructionComponent`.
- **История**: `SandAutomationRun`, `SandAutomationRunOutcome`, `SandAutomationRunPage`,
  `GrokBotRoutineRunHistoryComponent`, «Last run failed», «No runs yet»,
  `RerunAutomationFromCard`, «Rerun automation», `SandAutomationRerun`, `runAutomationNow failed
  for …`, «Routines can't run from a page yet».
- **Состояния**: «Active: {name}», «Paused», «Paused — won't run until resumed», «Watching»,
  `setAutomationEnabled failed`, «{trigger} · {state}», «Deleted routine»,
  «Enabled/Disabled routine», «Created/Updated routine», «Routine changed», «{count} routine changed».
- **Пауза «пока вас нет»**: «Routines paused while you were away», «I paused all your routines
  while you were away to avoid wasted spend», «Resume routines»,
  «This Bot's routines kept running without anyone reading the results, so they were paused to
  avoid wasted spend», «Routine sync failed», «{count} routine couldn't move».
- **Покупки в routines** (вырезано, T7.9): `GrokBotRoutinePurchases`,
  `GrokBotRoutinePurchaseUnreadableException`, «This routine can buy», «Let this routine buy»,
  «Purchase permission ended because this routine changed», «Only a routine that runs on a
  schedule alone can buy items immediately».
- **Доступ**: `SandAutomationViewerCapabilities`, `TeamBotAutomationPolicy`,
  «This Bot's routines can't be managed from here», «This routine isn't on this Bot anymore»,
  «This routine can't be re-run from here», «This routine is already starting»,
  «Couldn't start the routine», «Routines» / «Your routines stay on your personal {bot_name}» /
  «Moved your routines here and stopped them on your personal {bot_name}».

### Как реализуем у себя
- `core/src/models.rs`: `Routine { id, bot_id: String, name: String, instruction: String,
  schedule: Schedule, trigger: Option<Trigger>, enabled: bool, state: Active|Paused,
  webhook: Option<WebhookCredential>, last_run: Option<DateTime>, next_run: Option<DateTime>,
  created_at }`.
- `core/src/schedule.rs` + `core/src/automations.rs` (T3.5):
  - cron-подобный планировщик на `tokio` (`cron` crate или свой парсер человекочитаемых строк:
    «every day at 09:00», «every monday at 8», «every 15 minutes», «once at <date>»);
    неразобранное расписание → `Routine.state = Invalid` + строка «Расписание не разобрано —
    не будет запускаться, пока не исправлено».
  - триггеры MVP: **schedule** + **webhook** (URL + HMAC signing secret, ротация),
    + **email** (IMAP IDLE опц.).
  - `run_routine_now(routine_id)` — ручной запуск; история `RoutineRun { started_at, finished_at,
    outcome: Ok|Failed(msg), output }`.
  - webhook: `POST /hook/<id>` с заголовком `Authorization: Bearer <secret>`, секрет
    показывается **один раз** при создании и только при ротации.
  - «Пауза пока вас нет» — эвристика: если последние N запусков не открывались > M дней → auto-pause
    с уведомлением.
  - Создание рутины из чата: бот вызывает тул `create_routine(name, schedule|trigger, instruction)`
    — аналог `ArgsCreateAgentAutomation`.
- `ffi.rs`: `create_routine/update_routine/delete_routine/set_routine_enabled/run_routine_now/
  list_routines(bot_id)/routine_runs(routine_id)/rotate_webhook_secret(routine_id)`.
- `AppState.routines`, `AppState.routine_runs`; миграции T3.12.

### Как отображается у пользователя
- Экран бота → «Рутины» (`BotRoutinesScreen`): список карточек
  (`RoutineCard`: имя, «{trigger} · {state}», «Next run …», `Switch` вкл/выкл,
  иконки «запустить сейчас», «история», «удалить»).
- `RoutineEditorScreen` (`RoutineCreateComponent` + `RoutineScheduleComponent`):
  - имя; «Что делать при каждом запуске» (многострочный промпт);
  - «Расписание или триггер»: пресеты-чипсы («каждый день в …», «по будням», «каждые N минут»,
    «разово») + кастомная строка + превью «Следующий запуск: …»;
  - «Триггер» (выбор типа: webhook / email / …) + поля фильтров (`{field} {op} {value}` строки);
  - после сохранения webhook — одноразовый диалог: «Webhook URL» + «Signing secret» +
    «Скопируйте сейчас — повторно он не показывается» + «Ротировать».
- `RoutineHistorySheet` — список запусков с outcome.
- В `ChatScreen` — предложение рутины (`Suggested routine`) — карточка «Принять / Отклонить»,
  и действия «Pause routine / Resume routine» в контекстном меню бота.
- Уведомления (T4.13): «Routine “{name}” failed», «Routine sync failed», «Routines paused while you
  were away» + «Resume routines».

---

## 14. Шаблоны и публикация бота (T7.7, T3.14)

### Что в Grok
- **Шаблон** = share-link на копию настроек бота: `ArgsGetPublicBotTemplate`,
  `ArgsListBotTemplates`, `SandBotTemplateView` (`MemoryItem`, `PluginsItem`, `RoutinesItem`,
  `SkillsItem`), `SandBotTemplatePublishArgs`, `SandBotTemplateVersionArgs`,
  `SandBotTemplateVisibilityArgs`, `SandBotTemplateExportPolicyReply`,
  `SandBotTemplateDeleteArgs`, `SandBotTemplateForSourceAgentArgs`, `BotTemplateImport`,
  `ShareAsTemplate`, `PublishBotTemplate`, `TemplateDeleteRequested(shareId=`,
  `OnShareAsTemplateClicked/Confirmed/Dismissed`, `OnSidebarBotShareTemplateClicked`,
  `OnViewSharedTemplateClicked`, `agent_template_share_link_copied`.
- Строки: «Share as template…», «Share as template?», «This creates a shareable link to a copy of
  your Bot's setup. Deleting the template later turns the link off», «Create a template of yourself
  that I can share with somebody else», «Update the shared template of yourself»,
  «Your Bot will build the template in chat from its instructions, memories, skills, and routines»,
  «Your templates», «Bot template», «Template», «Content», «Memories», «By {name} · Last updated
  {date}», «Delete template», «This deletes the template and turns off its link. This can't be
  undone. Your Bot stays as it is», «Delete this template?», «This template was deleted. Its link
  no longer works», «Template sharing is turned off», «Your team doesn't allow public templates»,
  `canShareTemplates`.
- **Импорт**: `ArgsCreateAgentFromTemplate`, `SandCreateAgentFromTemplateArgs/Result/Setup`
  (`AutomationsItem`, `MemoriesItem`, `PluginsItem`, `SkillsItem`), `OnAgentTemplateClicked`,
  `OnOpenTemplateDetails`, «Add Bot», «Use This Template», «Try the template»,
  «Couldn't load Bot», «This shared Bot may have expired or been removed», «Couldn't load the
  Bot's setup», «The shared Bot was updated. Review the new details and try again»,
  «This Bot isn't shared with you», «This Bot is managed by a team and isn't available to you»,
  `GrokBotTemplateImportException`, `GrokBotTemplateNotFoundException`.
- **Маркетплейс**: `ArgsGetPublicGrokBotMarketplaceListing`,
  `ArgsListPublicGrokBotMarketplaceListings`, `PublicGrokBotMarketplaceListing/Creator/Avatar`,
  «Ready-made Bots you can add with a tap», `GrokBotMarketplaceListing(s)`,
  «New Team Bot», «Teammates can find this Bot in their Bots list, or share the link with them».
- **Публикация приложений** (Grok Build, мы не клонируем): `ArgsPublishAgent`,
  `ArgsUnpublishAgent`, `SandCloudAgentPublish*`, «Publish app», «Choose who can view your
  published app», «Serve your published app from a domain you own», «App is too large to publish»,
  «Before you publish», «Unpublish app?», «Publishing is temporarily unavailable», «Security review
  blocked publishing», «App secrets», `GrokBotCloudAgentPublishRefusedException`.
- Ошибки UX: «Couldn't publish this template. Try again», «Couldn't publish. Try again»,
  «Sidebar share-as-template failed», «Share-as-template prompt failed».

### Как реализуем у себя
- `core/src/templates.rs` (T3.14): `BotTemplate { id, bot_id, name, description, visibility:
  Private|Unlisted|Public, share_id, version, snapshot: BotSnapshot, created_at, updated_at }`,
  где `BotSnapshot` = сериализуемый слепок бота: `{ name, personality_preset, traits,
  instructions, system_prompt, tools, skills, vault_secret_names (без значений!),
  routine_specs, memories_refs, avatar(color/shape/description) }`.
- Секреты **никогда** не входят в шаблон — только имена (как в Grok: «Only bring keys you're
  happy for the whole team to use» — и через отдельную форму).
- `export_bot(bot_id) -> Json` / `import_bot(json) -> Result<agent_id>`: локальный файл
  (share-«ссылка» у нас = `grokbot://bot/<share_id>` + вставка JSON), валидация схемы,
  ошибка `CoreError::Api("template not supported in this version")` (аналог
  «This template isn't supported in this version of the app. Please update»).
- `delete_template` → share-ссылка перестаёт работать.
- Версионирование: `version: u32`, при импорте «шаблон обновлён — проверьте новые данные».
- Маркетплейс/publish to team — **не реализуем** (T7.8, вырезано как требующее облака),
  но `visibility: Private|Unlisted` + копирование файла — реализуем.

### Как отображается у пользователя
- Экран бота → «Поделиться как шаблон» (`ShareTemplateSheet`): имя, описание, область
  (Приватный / По ссылке), список что войдёт (личность, инструменты, навыки, рутины, память —
  с галочками), «Создать ссылку» → диалог с `share_id` + «Копировать» + QR (опц.).
- Таб «Боты» → «Ваши шаблоны» (`TemplatesScreen`): список с «Last updated {date}»,
  действия «Открыть», «Обновить», «Удалить» (подтверждение «Это удалит шаблон и отключит ссылку»).
- Импорт: `ImportBotScreen` — вставка JSON/ссылки → превью («Инструкции, память, навыки,
  рутины, плагины») → «Добавить бота».
- Ошибки: «Не удалось загрузить бота — ссылка могла истечь», «Шаблон обновлён —
  проверьте новые данные», «Этот шаблон не поддерживается вашей версией».

---

## 15. Team, совместный доступ и приватность (T7.8)

### Что в Grok
- **Team Bot**: `ArgsPublishAgent`, `TeamBot`, `TeamBotLineCopy/Sentence`, `TeamBotAutomationPolicy`,
  `SandSelectedTeamBinding`, `SandTeamBotLineCopy`, `TeamGroup`, `TeamMember`,
  `GrokBotTeamBotNotPrimaryException` («A team Bot can't be the primary Bot»),
  «Team Bot can't be a primary Bot», «A Team Bot can't be your main Bot».
- Пошаговый сетап команды: `SandTeamSetupSlot`, `SandTeamSetupSkillDraft`,
  `SandTeamSetupAutomationRow`, `TeamSetupSkillDraft`, `Step {index} of {total}`, «Team setup»,
  «Capabilities», `GrokBotTeamSetupStepKey`, `OnTeamSetup*`, `GrokBotTeamSetupRefusedException`.
- Сценарий диалога: «First, plugins», «Next, secrets», «Next, skills», «Next, routines»,
  «No skills to bring», «I couldn't check skills just now, so we'll skip them»,
  «We'll go through plugins, secrets, skills, memories, and routines, then any files»,
  «Only bring keys you're happy for the whole team to use».
- Доступ: «Who can chat with this Bot, and who can change how it works»,
  «Everyone on your team», «Limit this Bot to the people listed?», «Teammates who are not listed
  lose access», «Share {name} with your team?», «Turn on access for the whole team or add someone
  else first», «Publish to team», «{name} is published», «Teammates can find this Bot in their
  Bots list, or share the link with them», «Published, but hidden until you finish setting up this
  Bot in chat», `GetAgentAccess`, `UpdateAgentAccess`, `AgentAccess`, `AgentAccessPrincipal
  (User/Group/Team)`, `SandAgentAccess`.
- Роли: менеджер бота («I'm here because you were added as a manager of this Bot. That lets you
  change what's saved on me for everyone»), владелец («Only the Bot's owner can …»).
- Общие ресурсы: «Shared connectors», «Skills, team memory, and plugins are shared with everyone
  who uses it», «This is a Team Bot», «Shared Bot template: {name}», «Team copy created»,
  «Make a team copy», «Shared with your team».
- Privacy Mode: `SandHostSettings`, `GetUserPrivacyMode`, `SetUserPrivacyMode`,
  `Privacy Mode (Legacy)`, «Switch your Grok Build account from Privacy Mode (Legacy) to Privacy
  Mode to start using Bots», `enablePrivacyModeButton`, `dismissedPrivacyNotice`, «Blocked by team
  admin», «This page isn't available for this bot», `isEnforcedByTeam`.
- Админ-политики: «Your team admin sets this limit», «Your team's admin turned off …»,
  «Image uploads are turned off for this team», «Uploads are turned off for this team»,
  «Public sharing is off for Enterprise teams», «Your team admin turned off team sharing»,
  `teamShareBlockedByAdmin`, `teamShareRequiresAccessList`, `crossTeamSharingEnabled`,
  `blockUnauthenticatedTeamsUsers`, `isCaptureDisabledByTeam`, `isVoiceDisabledByTeam`,
  `vncDisabledByTeam`, `isFileUploadDisabledByTeam`, `isEventTriggersLocked`,
  `managedByTeamPluginPolicy`, `teamIpAllowlistRefusal`, `teamAdminInstallBlocked`.
- Расход/лимиты: «Weekly Grok Bot Limit», «Grok Bot uses a separate weekly limit with its own
  reset schedule», «You've reached this week's Grok Bot limit», «This Bot is out of usage for
  now», «Your plan now includes more Bot usage», «Get a reset or buy credits to keep your Bots
  working», `{percent} used`, `BotFreeTier`, `BotFreeTierStanding`, `AdditionalUsageLimit`,
  `SandBotResourceRemoval`.

### Как реализуем у себя
- **Team-функции не реализуем** (T7.8 → «вырезано»): у нас один пользователь, нет организаций.
  Что берём: **принцип грануляции доступа** как «кому видно/кто может менять» на уровне
  локальных сущностей: `Agent.access: Access { visibility: Private|Shared, managers: Vec<String>,
  allowed_users: Vec<String> }` — но без сервера это декоративно, поэтому MVP = только `Private`.
- Privacy Mode → наш аналог: `BotPolicy { read_only: bool, deny_tools: Vec<String>,
  deny_file_write: bool, network_allowlist: Vec<String> }` — политика бота, применяемая ядром
  (аналог `isEnforcedByTeam` → «политика включена принудительно»).
- Usage limits → `core/src/limits.rs`: per-bot недельный счётчик токенов/вызовов
  (`BotUsage { period, used, limit, resets_at }`), предупреждение при 80%/100%,
  ошибка `CoreError::Api("bot out of usage")`.
- «Blocked by team admin» → наше «Заблокировано политикой» (единая строка ошибок T3.15).

### Как отображается у пользователя
- `SettingsScreen` → «Политика ботов» (`BotPolicyScreen`): read-only переключатель,
  список запрещённых тулов, allowlist хостов, «Лимиты» (недельный лимит + «сбрасывается {time}»).
- В `AgentCard` — бейдж «Только для чтения» / «Лимит: 68%».
- Баннер в `ChatScreen` при исчерпании: «Вы достигли недельного лимита Grok Bot» +
  «Сбрасывается {time}» + «Увеличить лимит» (ведёт в настройки).

---

## 16. Память бота (T7.11, T3.10)

### Что в Grok
- Память бота отделена от памяти пользователя: `SandBotTemplateViewMemoryItem`, `Memories`,
  «Shared {count} memory. The rest stay private», «I'm shared with your teammates now. From now
  on, I can share knowledge and tools across the team. Private information like sensitive files
  won't be shared», «Add to memory», «Memory export», «Import memory», «Create a Bot to import
  memory», «Paste your memory details here», «Memory update queued», «Memory is updating»,
  «No memory yet», «Delete all memory?», «All of your memory will be permanently deleted»,
  `isMemoryEnabled`, `disableMemory`, `editMemory`, `newMemorySubstring`, `memoryReferences`,
  `memoryUpdates`, `chat.EditMemoryTool`, `editMemory` skill («Help me edit my memory using …
  skill»), «what's blocked may be in the bot's memory or files».
- Сброс диалога vs память: «The conversation history starts over. The Bot's memory, files,
  routines, and settings are kept», «Send a different message, or choose Reset to clear this
  conversation. The bot won't see earlier messages; its memory, files, routines, and settings
  are kept».
- Импорт из других провайдеров: «Get memory from AI Provider», «Share Memory with Grok»,
  «Export all of my stored memories and any context you've learned about me…», `MemoryV3`,
  `GetImportedMemoryStatus`.

### Как реализуем у себя
- `core/src/models.rs`: `MemoryFact { id, scope: Chat(chat_id)|Bot(bot_id)|Global, text,
  created_at, source: User|Bot, pinned: bool }`; `Agent.memory_enabled: bool`.
- `core/src/memory.rs`: инъекция релевантных фактов в system-промпт (T3.10), лимит по числу
  и символам (скользящее окно + «припинненные» всегда), удаление/экспорт/импорт
  (`export_memories(scope) -> Json`, `import_memories(Json)`).
- Разделение: память бота ↔ память чата ↔ глобальная (T7.11); при создании бота из шаблона
  переносятся `memory refs`, не значения чужих секретов.
- «Reset conversation» — чистит `Chat.messages`, но **не** память/файлы/рутины (как в Grok).

### Как отображается у пользователя
- Настройки → «Память» (`MemoryScreen`, T4.11): список фактов с областью (чипы
  Чат / Бот / Общая), поиск, «Добавить», «Экспорт», «Импорт», «Удалить всё» (подтверждение).
- В `ChatScreen` — длинное нажатие на сообщение → «Добавить в память»; бейдж
  «Память: 12 фактов» в `AgentCard`.

---

## 17. Исключения и отказы как UX (T7.x, T3.15)

### Что в Grok
Grok имеет **типизированную семантику отказов** — десятки исключений `GrokBot*`, превращающихся
в понятные человеку сообщения. Наблюдаемый полный список (из `ai/x/grok/bots/data/**`):

| Исключение | Смысл | Что видит пользователь |
|---|---|---|
| `GrokBotAppSecretsUnansweredException` | секрет не ответлен | «Could not store the secret» |
| `GrokBotAvatarDescriptionDeclinedException` | провайдер картинок отклонил описание | «Couldn't save your Bot's look. Try again.» |
| `GrokBotDeleteFailedException` / `GrokBotDeleteRefusedException` | хаб не смог/отказал удалить | «The server refused to delete this Bot, so it is still here.» |
| `GrokBotDevicesNotEnabledException` | устройства выключены для аккаунта | «Devices are not enabled for this account» |
| `GrokBotGroupChatReadOnlyException` | групповой чат только для чтения | «This group chat is now read-only» |
| `GrokBotDraftRefusedException` | хост отклонил черновик | «Couldn't send this draft» |
| `GrokBotPromptRejectedException` | шлюз отклонил промпт | «Your Bot couldn't answer your text because the model blocked the request…» |
| `GrokBotMcpInstallRefusedException` | хост отклонил установку коннектора | «The host refused the connector install» |
| `GrokBotStaleAutoReviewEditException` | правка авто-ревью устарела | «The box's Auto-review settings no longer take this edit» |
| `GrokBotRoutinePurchaseUnreadableException` | непрочитаемая покупка рутины | (вырезано) |
| `GrokBotTeamBotNotPrimaryException` | team-бот не может быть primary | «Team Bots can't be a primary Bot» |
| `GrokBotTemplateNotFoundException` | шаблон удалён | «This template was deleted. Its link no longer works.» |
| `GrokBotWidgetAnswerRefusedException` | отказ ответа на виджет | «Widget answer refused» |
| `GrokBotUserFormRefusedException` / `GrokBotUserFormStaleException` | форма отклонена/устарела | «This form wasn't accepted» |
| `GrokBotWidgetDismissalRefusedException` | нельзя отклонить виджет | «The host refused the widget dismissal» |
| `GrokBotSharedValueUnansweredWriteException` | запись общего значения | «Couldn't save this secret.» |
| `GrokBotCloudAgentPublishRefusedException` | публикация отклонена | «Publish refused: …» |
| `GrokBotTryOnRefusedException` | try-on отклонён | «This try-on couldn't be made.» |
| `GrokBotTeamSetupRefusedException` | team-сетап отклонён | «Team setup refused: …» |
| `GrokBotTemplateImportException` | импорт шаблона | «Bot template import failed: …» |
| `GrokBotTemplatePublishRefusedException` | публикация шаблона | «Bot template publish refused: …» |
| `GrokBotTrainingOptInException` | opt-in | (вырезано) |
| `GrokBotCartRefusedException` | корзина | (вырезано) |

Плюс отдельная категория «**resume**» — бот сообщает, после чего продолжить:
«Bot failed to resume after computer hand-off / draft send / host update / connecting a service /
MCP authentication / reaction / secret submission / form submission».

И «висящие» состояния, которые надо различать в UI: «Bot relay socket gave up reconnecting»,
«Timed out opening bot relay socket», «Bot relay presence report failed», «Roster load failed
code=», «Roster read failed», «Transcript snapshot unreadable; opening without one»,
«Dropping malformed bot relay frame», «Bot turn already in the shade; not posting again».

Важные UX-паттерны:
- **Отказ + совет**: «The server refused to delete this Bot, so it is still here. Try deleting it
  again», «Grok Bot's computer couldn't connect to the Grok Build backend, so the request was never
  sent. Try again in a moment», «The Bot's computer is still starting up. Try again in a moment».
- **Различение повторяемости**: «Sending it again won't help» (модель заблокировала),
  «Try again in a few minutes» (rate limit), «Try sending it again» (таймаут).
- **Сброс вместо бесконечной истории**: «This conversation is too large to continue. Start a new
  conversation with this Bot», «This conversation's saved history is out of sync, so the Bot can't
  reply here. Start a new conversation to continue», «what's blocked may be in the bot's memory or
  files. Remove it there, or ask your admin for help».
- **Безопасность**: «Only the owner of this bot can answer this», «Only this Bot's owner can
  authorize this card hold», «Only this Bot's owner can pay this order», «Allow is off until it
  can be checked».

### Как реализуем у себя
- `core/src/net.rs`: расширить `CoreError` **типизированными отказами**:
  `Refused(kind, retryable: bool)`, `Stale { entity }`, `ReadOnly { entity }`,
  `Unavailable { reason }`, `Blocked { by_policy }`, `TooLarge`, `OutOfSync`, `PermissionDenied`,
  `ResumeAfter { step }`. Каждый несёт `retryable` + `hint: String` — это прямой аналог
  `GrokBot*RefusedException`.
- `core/src/errors.rs`: маппинг `CoreError` → RU-строка (единый источник, чтобы UI не дублировал).
- `orchestrator.rs`/`tools.rs`: при `Refused` цикла tool-calling — **не** ретраить, а вернуть
  модели tool-error с человекочитаемым текстом (бот сам скажет пользователю, как в Grok:
  «I couldn't move your routine, so it's still running on your personal {bot_name}»).
- `AppViewModel`/`CoreRepository.toUserMessage` — использовать `errors.rs`, а не ad-hoc строки.

### Как отображается у пользователя
- `ChatScreen` — карточка-ошибка в ленте (`ErrorCard`) с иконкой по типу, текстом и кнопками
  «Повторить» / «Сбросить диалог» / «Новый чат» (в зависимости от `retryable`/`TooLarge`/`OutOfSync`).
- Snackbar для сетевых отказов с таймером повтора.
- `Dialog` для `PermissionDenied` («Только владелец бота может это сделать»).
- `StatusChip` для «read-only»/«выключено политикой».


---

## 18. Phone host tools — телефон как хост инструментов бота (T7.8)

### Что в Grok
Мобильное приложение Grok выступает **хостом** инструментов для бота: бот на «компьютере»/
в облаке обращается к телефону пользователя, и Android-приложение исполняет локальные действия.
Пакет `ai.x.grok.bots.phonehost.impl.tools.*` содержит исключения по категориям:
`calendar`, `contacts`, `health`, `home` (+ `home.google`), и, по строкам, `location`,
`alarms`, `flashlight`, `messaging`, `photos`, `clipboard`, `screenshot`.

Наблюдаемые группы:
- **Permissions / Phone Connectors**: «Phone Connectors», «Let Grok Bot use this device»,
  «Grok Bot needs permission», «Grok Bot uses this permission only when one of your Bots needs
  it, and only on this device», «Permission given on {device}», «Permission has to be given on
  {device}», «Permission given», `GrokBotDevicePermission`, `GrokBotPhoneToolConsent`,
  `GrokBotPhoneToolGrant`, `GrokBotPhoneToolPermissionCardState/Rationale`,
  `SandLocalToolPermissionAsk`, `BotMachineSetLocalToolPermissionParams`.
- **Что бот может на телефоне** (строки разрешений):
  - «Lets a Bot set alarms and timers while this app is open»;
  - «Lets a Bot see your schedule, and add, move, or delete events when you ask it to»
    (календарь: `GrokBotCalendar*`, `WriteCalendarRefusal`, «Schedule {meeting}»,
    «No times Grok Bot can book near {time}», `SandCalendarGuest/Person/Event/Location`);
  - «Lets a Bot look up people you know when it needs to»
    (`GrokBotContactsReadException`, «Couldn't read this phone's contacts»);
  - «Lets a Bot read the Health Connect data you allow, like heart rate, steps, and sleep.
    It never changes your data» (`GrokBotHealth*`, `GrokBotHealthSleepRead`);
  - «Lets a Bot see your smart home devices, like lights, locks, and thermostats, and change them
    when you ask it to» (`ControlHomeRefusal`, `GoogleHomeCommandRefusal`, `GrokBotHomeException`,
    `GrokBotNamedHomeService`, `GoogleGrokBotHomeSource`);
  - «Lets a Bot see where you are when it needs to» (`GrokBotLocationSource`);
  - фонарик/камера: «Turn the phone's built-in flashlight (torch) on or off…»,
    `GrokBotPhonePhotoSource`, `ArgsReadCardPhoto`;
  - messaging: `GrokBotLinkedPhone`, «Link your phone to text your Bot from Google Messages,
    wherever you are», `ArgsSendMessagingPhoneCode`, `ArgsConfirmMessagingPhoneCode`,
    «Your Bot only answers texts from these phones»;
  - экран телефона как «машина»: `GrokBotPhoneMachine`, `GrokBotPhoneMachineTiming`,
    «Phone machine …», «Phone machine waits …», «Phone machine is watching, announcing …»,
    «This install has no machine id, so it serves no phone tools».
- **Отказ как поток**: `GrokBotDevicesNotEnabledException`, «A computer or phone shows up here once
  it connects to your Bots», «Grok Bot can no longer run tasks on this phone. Opening Grok Bot on it
  adds it back», «{name} is provided by your team and can't be disconnected here».

### Как реализуем у себя
- `core/src/phonehost.rs` + Kotlin-сторона (`PhoneHostService` foreground, мост в Rust по FFI):
  реестр локальных инструментов с **runtime-разрешениями Android** (Runtime permission dialog →
  `GrokBotDevicePermission`-аналог:Pending/Granted/Denied/OnAnotherDevice).
- Реализуемые тулы (MVP+): `calendar_read`, `calendar_write`, `contacts_lookup`,
  `alarms_set`, `location_get`, `flashlight_toggle`, `photos_pick`, `sms_send` (через
  `SmsManager` с подтверждением), `health_read` (Health Connect, опц.), `home_devices_list` —
  только если подключён собственный хаб умного дома (иначе «недоступно»).
- «Отказ» — типизированный: `Refused { kind: PermissionDenied|DeviceDisabled, retryable: true }`.
- Каждый вызов тула пишется в лог (`ToolLog`) — как «Show {count} tools» / «Reads»/«Writes».
- Всё исполняется **только при явном разрешении** и с подтверждением для «write»-операций
  (`Ask first`).

### Как отображается у пользователя
- `SettingsScreen` → «Телефон как хост ботов» (`PhoneHostScreen`):
  - статус («Телефон подключен / не подключен»),
  - список инструментов с `Switch` + подписи разрешений (точно как строки Grok:
    «Позволяет боту видеть расписание и добавлять/переносить/удалять события по вашей просьбе»),
  - кнопка «Запросить разрешение Android» при `Pending`,
  - журнал последних вызовов («что бот делал на этом устройстве»).
- В чате — карточка запроса разрешения (`PhoneToolPermissionCard`): «Grok Bot просит доступ к
  {X}» + «Разрешить» / «Только сейчас» / «Запретить».
- Ошибки: «Бот больше не может выполнять задачи на этом телефоне. Откройте GrokBot, чтобы вернуть.»

---

## 19. Банковские/платёжные связки (T7.9 — вырезано)

### Что в Grok
- `ArgsGetDefaultPaymentMethod`, `ArgsSetDefaultPaymentMethod`, `StripeLinkPaymentMethod`,
  `ArgsListStripeLinkPaymentMethods`, `VaultCard`, `SandOrderPayment`, `SandVirtualCard*`,
  `CartCheckout/Item/Store`, `ArgsStartCartCheckout`, `ArgsCancelCartCheckout`,
  `GrokBotCartRefusedException`, `sand*Order*/Shipment*/Purchase*/Refund*/Credit*`,
  «Add a card in your Vault», «Securely save this card to your Vault?», «Card # saved»,
  «Grok Bot pays with this first», «Auto-approve purchases», «Confirm purchases»,
  «Grok Bot asks you to tap Pay before every purchase», «Link a bank account to use this trigger»
  (Plaid), «Only this Bot's owner can pay this order», «Confirm the {amount} payment in Link».
- Также `Plaid` для банк-триггеров автомаций и `getAutomatedMicrodepositsEnabled`.

### Как реализуем у себя
- **Не реализуем.** Явно фиксируем в `features/security.md` (T6.12): никаких платежей, карт,
  банковских коннекторов, Plaid, Stripe. Vault у нас — только логины/контакты/адреса/заметки.
- Единственное, что остаётся: тип `VaultItemKind::Card` **не поддерживается** (импорт CSV
  пропускает карточные строки с предупреждением) — чтобы UX был честным, а не молчаливым.

### Как отображается у пользователя
- В `VaultScreen` группы: «Логины», «Контакты», «Адреса», «Заметки» — **без** группы «Карты».
- При импорте CSV с картами: «Пропущено 3 карточные записи — оплата не поддерживается».

---

## 20. Training opt-in (T7.12 — вырезано)

### Что в Grok
`GrokBotTrainingOptIn*`: «Would you like to allow your data and interactions to be used to train
and improve Grok Bot?», «Access more usage and get the most out of Bot when you share data to help
us improve», «You can reset your limit by allowing your data…», «Help improve Grok Bot»,
«Thanks for helping us improve Grok Bot», «Your choice is saved», `ArgsMarkGrokBotTrainingOptIn
PromptSeen`, `ArgsShouldShowGrokBotTrainingOptInPopup`, `TrainingOptInUpgradeOption`,
`GrokBotTrainingOptInOffer`, `ANDROID_GROK_BOT_TRAINING_OPTIN_*`, `bot_training_opt_in`,
`GrokBotTrainingOptInException`.

### Как реализуем у себя
- **Не реализуем**: нет телеметрии, нет аккаунтов, нет сервера. Все вычисления локальные,
  данные уходят только к выбранным пользователем эндпоинтам (T6.12).
- Единственный аналог — честная настройка: `SettingsScreen` → «Диагностика» с явным
  выключенным по умолчанию сбором логов (T6.12).

### Как отображается у пользователя
- Экрана opt-in нет. Вместо него — `SettingsScreen` → «Приватность» со списком
  «Какие данные уходят и куда» (эндпоинты + модели + факт отсутствия телеметрии).

---

## 21. «Компьютер бота» / машина / VNC (T7.8)

### Что в Grok
- «Bot computer», «The one computer your Bots share», «Runs on the Bot's computer»,
  «Update your Bots' computer?», «Reset your Bots' computer?», «Recover your Bots' computer?»,
  «Stop Bots and update?», «Recreates the computer your Bots share and reconnects»,
  `GrokBotMachine*` (Session/State/Descriptor/Screenshots/Clipboard/Handoff/UsageOffer),
  `BotMachineRegister/Submit/Watch/Poll`, `BotMachineTool`, `BotVncDescriptor*`,
  «Open machine screen», `GrokBotMachineScreen`, «Take control», «Move the pointer»,
  «You start out watching. Tap Take control in the bottom bar to click and type. When the Bot asks
  for help, you start in control», «Machine actions», «Getting a machine», «Can't show the Bot's
  computer», «The view of this Bot's computer didn't load», «All screens on the shared computer are
  in use. Try again in a moment», `BotRelayHostSettingsEvent`, `forceRecreateSandBox`.

### Как реализуем у себя
- `core/src/computer.rs` (T3.6): `ComputerTransport` — трейт с реализациями `Cdp` (WebSocket),
  `Vnc` (RFB), `Ssh`; `ComputerSession { id, transport, status, last_screenshot }`;
  команда → скриншот/результат; поток статуса через события.
- «Take control» = переключение режима `Watch | Control` (вообще без подтверждений тулов →
  тулы требуют `Ask first`). Реализация: `set_session_mode(id, Watch|Control)`.
- Обновление/сброс «машины» у нас = переподключение транспорта + очистка кэша скриншотов.
- «Все экраны заняты» → `Refused { kind: Busy, retryable: true }`.

### Как отображается у пользователя
- `ComputerAgentScreen` (T4.7): подключение (URL CDP / VNC хост / SSH), «рабочий стол»
  (покадровый поток скриншотов + `StreamingIndicator`), ввод действий (тап/клавиши/скролл),
  лог шагов, «Остановить», режим «Наблюдать / Управлять».

---

## 22. Мессенджер-платформы (Slack, Microsoft Teams, SMS/iMessage) (T7.8 — частично)

### Что в Grok
- `ArgsConnectChannel`, `ArgsDisconnectChannel`, `ArgsGetSlackInstallUrl`, `ArgsInstallAgentSlackApp`,
  `AgentSlackWorkspace/ApprovalDenied/InstallDeferred`, «Messaging platforms», «Connect {platform}»,
  «Teammates can message the Bot in Slack and mention it in channels», «A Slack admin declined
  the Bot's app», «The Bot already has a Slack app in another workspace», «Publish the Bot to your
  team before adding it to Slack», «Connect this Bot to a messaging platform so it can talk to people
  there. You can also just ask it in chat, like «connect me to a messaging platform»»,
  «This permanently deletes the Bot for your whole team…», «This also removes it from Microsoft
  Teams», `GrokBotTeamsAdminApprovalAsk`, `GrokBotMicrosoftAdminApproval`,
  `SandMacMailDraftRoute`, «Send it from Grok Bot, or tell me what to change».

### Как реализуем у себя
- **Не реализуем** серверные интеграции (Slack/Teams требуют облака и OAuth-админа).
  Что реализуем: **исходящие «шары»** — бот формирует текст, Android-приложение открывает
  `Intent.ACTION_SEND` в выбранное пользователем приложение (`sms/intent`-инструмент),
  без автопубликации.
- Локальный аналог «connect me to a messaging platform» — тул `share_intent(text)`.

### Как отображается у пользователя
- Экран бота → «Каналы» (`BotChannelsScreen`): список с состоянием «не подключено» +
  подпись «Внешние каналы не поддерживаются; бот может подготовить сообщение, а отправите вы».
- В чате — карточка «Готово к отправке» → «Поделиться» (системный share-sheet).

---

## 23. Магазин/маркетплейс, try-on, «воронка» онбординга (T7.13 — опционально/вырезано)

### Что в Grok
- **Маркетплейс ботов**: `PublicGrokBotMarketplaceListing/Creator/Avatar`,
  `ArgsListPublicGrokBotMarketplaceListings`, «Ready-made Bots you can add with a tap»,
  `SETTINGS_BOT_MARKETPLACE_OPENED`, «Categories».
- **Онбординг ботов**: `TryGrokBotPresetVisibility`, `tryGrokBotPresetTitle`,
  `pinTryGrokBotPresetFirst`, «Try Grok Bot», «Give Bot a task and it handles the rest»,
  `bot_first_run_*`, `BOT_FIRST_RUN_*`, `GROK_BOT_UPSELL*`, `showGrokBotNewBadge`,
  `grok_bot_needs_you`, «Meet Grok Bot, your personal assistant for life and work»,
  «Bots run on their own machines and keep working after you leave. Connect your account once to
  start one», «Introducing your primary Bot», «Your main point of contact. It checks in proactively
  and coordinates work with your other Bots».
- **Try-on / коммерция** (вырезано): `GrokBotTryOn*`, `ArgsGenerateTryOnImage`,
  `ArgsPutTryOnSelfie`, «Styling…», «Update try-on», «Try on», «This product can't be tried on».
- **Голосовые звонки бота** (вырезано): `SandVoiceCall*`, `ArgsControlOutboundCall`,
  «I agree to use Grok Bot to only call US businesses…», «Audio and transcripts are kept for
  30 days after a call».

### Как реализуем у себя
- Онбординг ботов — **реализуем** в рамках T1.1/T1.3 (приветствие → агенты), с локальными
  пресетами («Скептик», «Помощник по коду», «Socratic» и т.п.) — без «upsell» и аккаунтов.
- Маркетплейс — **не реализуем** (нет облака), но «Каталог пресетов ботов» (встроенный JSON в
  приложении) реализуем как `bots/presets.json` + `BotPresetsScreen`.
- Try-on, звонки, коммерция — **вырезано**.

### Как отображается у пользователя
- `OnboardingScreen` (T1.1) → шаг «Агенты» с пресет-карточками;
- таб «Боты» → секция «Готовые боты» (пресеты) + «Мои боты» + «Скрытые» (`Show hidden Bots`,
  «Hidden Bots», `bot_sidebar_sections`, `StoredSidebarSection`).
- Сайдбар-паттерны Grok (секции, пины, unread, hide/unhide, «Open Bot actions»,
  `OnSidebarBotMenuRequested`, `OnSidebarBotUnreadToggled`, `OnSidebarBotsRefreshClicked`,
  `OnHiddenBotsOpened/Dismissed`) — реализуем как `BotSidebarSheet` с секциями
  («Закреплённые», «Все», «Скрытые»), свайп-действия и unread-бейджами.


---

## 24. Уведомления, бейджи, «Bot needs you» (T4.13)

### Что в Grok
- Категории уведомлений: **«Bot needs you»** («A Bot is waiting on your answer or approval»),
  **«Bot updates»** («A Bot finished a turn or posted in a room»),
  «Grok Bot needs permission», «Notifications are off for Grok Bot. Turn them on in Settings»,
  `ArgsSetAgentNotificationsEnabled`, `bot_notifications_toggled`,
  «Get notified when this Bot finishes or is waiting for you», «Allow notifications so this Bot
  can tell you when it finishes or is waiting for you», `Bot needs you`, `Bot updates`.
- Состояния присутствия: «Waiting for you», «Waiting for you: {reason}», «Needs your input:
  {title}», «Needs your approval», «Waiting on {name} to allow their app», «Waiting on {name} to
  review an action», «Message from another Bot failed», «Checking with another Bot»,
  «Waited for a bot to respond», «Turn finished — the agent didn't reply with text. Open Grok Bot
  to see the full reply».
- Unread/скрытие: `bot_pinned_agent_ids`, «Pinned Bots», «Unhide», «No hidden Bots»,
  «Couldn't hide this Bot», «{name} hidden», «Show in sidebar», «Hide from sidebar»,
  `SetAgentHiddenFromSidebar`, `SetAgentUnread`, `Bot last roster`, `keepsLoadedRoster`.
- Быстрые действия/шорткаты: `BotCallCapsuleState`, «Bot conversation shortcut was rejected»,
  «Shortcut rate limit active; keeping the published bot shortcut», `Grok Bot as Assistant»
  («Talk to your primary Bot when you open Grok as your device's assistant»),
  `bot_assistant_enabled`, `SETTINGS_BOT_ASSISTANT_TOGGLED`.
- «These conversations will be automatically deleted after 30 days» (retention).
- Бейдж «New»: `showGrokBotNewBadge`, `HAS_DISMISSED_GROK_BOT_SIDEBAR_BADGE`.

### Как реализуем у себя
- `core/src/notify.rs` + Kotlin `NotifyManager`: категории `NEEDS_YOU` (ответ/одобрение/
  разрешение) и `BOT_UPDATE` (завершён ход/пост в комнате/рутина выполнена);
  `NotificationChannel` с разными приоритетами (T4.13).
- `ffi.rs`: `set_agent_notifications_enabled(agent_id, bool)`,
  `set_agent_hidden_from_sidebar(agent_id, bool)`, `set_agent_pinned(agent_id, bool)`,
  `set_agent_unread(agent_id, bool)`.
- `AppState`: `agent_pins: Vec<String>`, `agent_hidden: Vec<String>`, `agent_unread: Vec<String>`,
  `agent_notifications: HashMap<String, bool>`.
- Presence-строки бота (`Waiting for you`, `Needs your approval`) → `AgentPresence` в ядре,
  который считает «ждущие» задачи/формы/разрешения и показывает бейдж в списке ботов.

### Как отображается у пользователя
- `AgentsScreen`: секции «Закреплённые» / «Все» / «Скрытые», `Badge` с числом unread,
  чип presence («Ждёт вас»), долгое нажатие → меню «Скрыть», «Закрепить», «Уведомления».
- Push/локальное уведомление: заголовок «Бот {name} ждёт вас» + текст причины + тап →
  глубоко в чат (`GrokBotApp` deep-link `chat/{id}`).
- «Bot updates»: «{name} закончил ход» → тап в чат.
- `SettingsScreen` → «Уведомления»: переключатели по категориям + «системные настройки Android».

---

## 25. Прочее наблюдаемое (мелочи, которые стоит перенести как UX)

- **Скорость произношения memo**: `0.50x–2.00x`, `mode=delta|set`, «The tool reads the actual
  current speed itself» → ползунок в voice-режиме (T4.8).
- **Копирование**: «Copy transcript», «Share transcript», «Copy draft», «Bot ID copied»,
  `bot_message_request_id_copied`, «Copy link copied» — действие в контекстном меню сообщения.
- **Диктовка**: «Dictation failed. Your recording is saved. Tap the mic to continue»,
  «Dictation paused and saved as a draft», `transcription_stalls`, `voiceTranscriptionState` →
  наш STT-режим с автосохранением черновика (T3.7).
- **Retention**: «These conversations will be automatically deleted after 30 days» → в настройках
  «Хранить историю чатов: 30/90/бессрочно».
- **Сортировка/фильтр ботов**: «Search Bots», «No matching Bots», «More bots», «No bots match your
  search», «All Bots are hidden», `bot_count`, `bot_message_count`.
- **Проактивный primary bot**: «Your main point of contact. It checks in proactively and
  coordinates work with your other Bots» → главный агент, который может инициировать
  задачу субагенту (T3.4).
- **Ссылки/диплинки**: `grok-bot-deep-links`, `grok_bot_default_link`, `grok-bot-openai-globals`,
  `FirstBotLink`, `Bot ID copied`, `bot_page_link_copied` → наши схемы `grokbot://`.
- **Переносимость ботов**: «Carried over from {bot_name}», «Continue with a Bot»,
  «Picking up from our "{chat_name}" group chat» → при создании бота из другого — превью переноса.

---

## 26. Таблица-чеклист: фича → статус у нас → следующий шаг

Легенда: **нет** — не начиналось; **частично** — есть база, надо развивать; **есть** — реализовано.

| # | Фича | todo | Статус у нас | Следующий шаг |
|---|---|---|---|---|
| 1 | Пресеты личности (Concise/Formal/Socratic/Custom) + черты + никнейм | T7.1 / T3.11 | нет | `core/src/personality.rs` + поля `Agent` (preset/traits/instructions) |
| 2 | Системный промпт бота (композиция + превью) | T7.1 / T3.11 | частично (`Agent.system_prompt` как есть) | ввести композицию из пресета/черт/инструкций + кнопка «Превью» |
| 3 | Аватар: mark/инициалы/фото/генерация, цвет, форма | T7.1 / T2.2 | нет | `AgentAvatar.kt` + `avatar` в `models.rs` + `generate_agent_avatar` |
| 4 | Голос бота | T7.1 / T3.7 | нет | `bot_voice` в `Agent` + TTS-клиент |
| 5 | Модель/параметры/температура бота | T7.1 / T3.1 | частично (`model`, `temperature` есть) | добавить kind-привязку и `executor` |
| 6 | Вычислитель: «компьютер бота» (CDP/VNC/SSH), Take control | T7.8 / T3.6, T4.7 | нет | `core/src/computer.rs` + `ComputerAgentScreen` |
| 7 | Реестр инструментов (web, fetch, calculator, imagine, video, files) | T7.5 / T3.3 | частично (`turboseek` есть) | `tools.rs` реестр + tool-calling цикл в `orchestrator.rs` |
| 8 | Per-tool права (Reads/Writes) + Ask first / Always allow / Auto-review | T7.5 / T3.3 | нет | `ToolPermission` в модели + `ToolApprovalDialog` в `ChatScreen` |
| 9 | MCP-коннекторы (custom server, OAuth, elicitation, MCP Apps) | T7.5 | нет | `core/src/mcp.rs` (MVP: 1 custom сервер) |
| 10 | Skills (навыки с триггерами, @-упоминание, лимит) | T7.5 | нет | `core/src/skills.rs` + `SkillsScreen` |
| 11 | Секреты бота (шифрование, резервные имена, «не показываем») | T7.2 / T6.12 | нет | `core/src/vault.rs` + Keystore через FFI |
| 12 | Vault: логины/контакты/адреса/заметки + импорт CSV | T7.2 | нет | `VaultScreen` + `import_vault_csv` |
| 13 | 1Password-интеграция | T7.2 | нет | **не реализуем** (внешний провайдер) — импорт CSV вместо этого |
| 14 | Secure forms (поля, Vault, локальное чтение фото) | T7.10 | нет | `FormCard` + `UserForm` в модели |
| 15 | User forms (сценарии с полями, stale/refused) | T7.10 | нет | guided-prompt + `FormCard` |
| 16 | Черновики (email/sms/chat/post) + отправка/отклонение + «одна за раз» | T7.4 | нет | `core/src/drafts.rs` + `DraftCard` |
| 17 | Предложенные правила из черновиков | T7.4 | нет | `draft_rules` в настройках бота |
| 18 | Виджеты транскрипта (вопрос/выбор/квиз/read-only) | T7.13 | нет | `core/src/widgets.rs` + `WidgetCard` + тул `ask_user` |
| 19 | Домашние виджеты ОС (App Widget) | T7.13 | нет | отложено (опционально) |
| 20 | Групповой чат (2+ бота, аватар группы, удаление) | T7.3 | частично (`bot2bot` план есть) | `GroupChat` + `ChatScreen` в режиме группы |
| 21 | Read-only групповой чат | T7.3 | нет | `GroupChat.read_only` + `CoreError::ReadOnly` |
| 22 | Предупреждение о расходе group chat | T7.3 | нет | баннер в `CreateGroupDialog` |
| 23 | Упоминания `@bot` / `@skill` | T7.3 / T7.5 | нет | `@`-меню в `ChatScreen` + `Mention` в модели |
| 24 | Реакции на сообщения (эмодзи, последние) | T7.3 | нет | `Reaction` + тап по сообщению |
| 25 | Routines: расписания (человекочитаемые + cron) | T7.6 / T3.5 | нет | `core/src/schedule.rs` + `BotRoutinesScreen` |
| 26 | Routines: ручной запуск + история | T7.6 / T3.5 | нет | `routine_runs` + `RoutineHistorySheet` |
| 27 | Routines: webhook + signing secret + ротация | T7.6 / T3.5 | нет | `WebhookCredential` + HMAC + одноразовый показ |
| 28 | Routines: событийные триггеры (email/Git/Slack/…) | T7.6 / T3.5 | нет | MVP: schedule + webhook + email; остальное — заглушки |
| 29 | Routines: авто-пауза «пока вас нет» + «Resume routines» | T7.6 / T3.5 | нет | эвристика в `automations.rs` + уведомление |
| 30 | Routines: создание ботом из чата (`create_routine` тул) | T7.6 / T3.5 | нет | тул + `RoutineCreateComponent` |
| 31 | Шаблоны бота (экспорт/импорт JSON, share-link) | T7.7 / T3.14 | частично (экспорт `state.json` есть) | `core/src/templates.rs` + `ShareTemplateSheet` |
| 32 | Шаблоны: версионирование + «шаблон обновлён» | T7.7 / T3.14 | нет | `version` в `BotTemplate` |
| 33 | Публикация бота в команду | T7.8 | нет | **не реализуем** (нет облака/команд) |
| 34 | Маркетплейс ботов | T7.13 | нет | **не реализуем**; вместо него — встроенные пресеты |
| 35 | Privacy-режим / политика бота (read-only, deny-тулы, allowlist) | T7.8 | нет | `BotPolicy` в модели + `BotPolicyScreen` |
| 36 | Лимиты использования бота (недельный счётчик + баннер) | T7.8 | нет | `core/src/limits.rs` + баннер в `ChatScreen` |
| 37 | Память бота / чата / глобальная | T7.11 / T3.10, T4.11 | нет | `core/src/memory.rs` + `MemoryScreen` |
| 38 | Экспорт/импорт памяти | T7.11 / T3.10 | нет | `export_memories` / `import_memories` |
| 39 | «Сбросить диалог» без потери памяти/рутин | T7.11 | нет | кнопка в `ChatScreen` + чистка `Chat.messages` |
| 40 | Типизированные отказы (Refused/Stale/ReadOnly/…) + тексты | T7.x / T3.15 | частично (`CoreError` есть, `toUserMessage` есть) | расширить `CoreError` + `core/src/errors.rs` |
| 41 | «Resume after …» сообщения | T7.x | нет | `ResumeAfter { step }` в `CoreError` |
| 42 | Карточка ошибки в чате с кнопками «Повторить/Сбросить» | T7.x / T4.2 | нет | `ErrorCard` в `ChatScreen` |
| 43 | Phone host: разрешения Android + реестр тулов | T7.8 | нет | `PhoneHostService` + `core/src/phonehost.rs` |
| 44 | Phone host: календарь / контакты / будильники / фонарик / гео | T7.8 | нет | конкретные тулы + runtime permissions |
| 45 | Phone host: Health Connect / Google Home | T7.8 | нет | опц.; иначе «недоступно» |
| 46 | Журнал вызовов тулов («Reads/Writes») | T7.5 / T7.8 | нет | `ToolLog` + экран журнала |
| 47 | Банк/Plaid/Stripe/карты/корзина/try-on/звонки | T7.9 | нет | **вырезано** (зафиксировать в `features/security.md`) |
| 48 | Training opt-in | T7.12 | нет | **вырезано** (нет телеметрии) |
| 49 | Slack/Teams как канал бота | T7.8 | нет | **не реализуем**; только `share_intent` тул |
| 50 | Уведомления «Bot needs you» / «Bot updates» | T4.13 | нет | `NotifyManager` + категории + deep-link |
| 51 | Presence бота («Ждёт вас», «Ждёт одобрения») | T7.x / T4.13 | нет | `AgentPresence` в ядре + чип в `AgentsScreen` |
| 52 | Сайдбар-паттерны: секции, пины, скрытие, unread | T7.x / T4.1 | нет | `BotSidebarSheet` + поля в `AppState` |
| 53 | Скорость воспроизведения memo | T7.1 / T4.8 | нет | ползунок в voice-режиме |
| 54 | Копирование/шаринг транскрипта и сообщений | T7.x / T4.2 | частично (копирование сообщений есть) | «Копировать/Поделиться транскриптом» |
| 55 | Retention истории (30/90/бессрочно) | T7.x | нет | настройка + авто-очистка в `store.rs` |
| 56 | Каталог встроенных пресетов ботов | T7.13 / T1.3 | нет | `assets/bots/presets.json` + `BotPresetsScreen` |
| 57 | Обращения к боту как к ассистенту устройства | T7.13 | нет | отложено (опционально) |
| 58 | Глубокие ссылки `grokbot://` | T7.x | нет | deep-links в `GrokBotApp.kt` |

---

## 27. Порядок внедрения (рекомендация)

1. **База профиля** (#1–#5): пресеты, черты, аватар, голос, модель — без этого «бот» не отличается
   от агента. Файлы: `models.rs`, `personality.rs`, `ffi.rs`, `AgentsScreen.kt`.
2. **Инструменты и разрешения** (#7–#10, #46): реестр тулов + tool-calling + Ask first —
   это ядро «автономности». Файлы: `tools.rs`, `orchestrator.rs`, `errors.rs`.
3. **Секреты/Vault** (#11–#13): обязательно вместе с `features/security.md` (T6.12).
4. **Routines** (#25–#30): планировщик + webhook — самый заметный «агентский» навык.
5. **Формы/виджеты/черновики** (#14–#18): интерактивность в чате.
6. **Групповые чаты и реакции** (#20–#24).
7. **Шаблоны/публикация** (#31–#32, #56).
8. **Уведомления/presence/сайдбар** (#50–#52, #54, #55).
9. **Phone host и computer-agent** (#6, #43–#45) — отдельный крупный блок.

---

## 28. Источники

- `rev/jadx-out/sources/ai/x/grok/bots/data/**` — типизированные отказы ботов
  (полный список §17).
- `rev/jadx-out/sources/ai/x/grok/bots/phonehost/impl/tools/{calendar,contacts,health,home}/**`
  — исключения телефонных инструментов (§18).
- `rev/jadx-out/sources/ai/x/grok/botrelay/**` — транспорт ботов (релей, кадры, ошибки).
- `grok_strings_all.txt` — пул строк ресурсов APK (UI-строки, локализация, шаблоны с `{}`).
- `all_strings.txt` — строки кода: имена протокольных типов `ai.x.grok.botrelay.protocol.*`
  (869 типов), Compose-коллбэки `On*Bot*`/`On*Routine*`/`On*Vault*`, аналитические события
  `bot_*`/`BOT_*`, полей UI-состояния, фрагменты системных промптов инструментов.
- Наши файлы: `core/src/{models,orchestrator,tools,net,ffi,store}.rs`,
  `android/app/src/main/java/ai/grokbot/app/{data/CoreRepository.kt,ui/AppViewModel.kt,
  ui/GrokBotApp.kt,ui/screens/*}`, `REVERSE-ENGINEERING.md`, `todo.md`.
