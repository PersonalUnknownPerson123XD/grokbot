# Чат (Chat) — Grok → GrokBot

Документ фичи **T6.3**. Описание возможностей чата в декомпилированном `ai.x.grok`
(1.2.63-release.00, `all_strings.txt` — пул строк 7 dex + ресурсы, номера строк указаны
в виде `all_strings.txt:NNNN`) и способ их переноса в GrokBot.

**Условные обозначения ссылок на наш код:**
`core/src/models.rs` · `core/src/net.rs` · `core/src/orchestrator.rs` · `core/src/tools.rs` ·
`core/src/ffi.rs` · `android/app/src/main/java/ai/grokbot/app/ui/AppViewModel.kt` ·
`.../ui/screens/ChatScreen.kt` · `.../ui/components/MarkdownText.kt` ·
`.../ui/components/Common.kt`.

**Формат каждой фичи:** *Что в Grok* → *Как реализуем у себя* → *Как отображается у
пользователя* → *Задача todo.md*.

> Примечание по уликам: строки из `all_strings.txt` процитированы как есть; иногда в начале
> строки присутствует 1 «мусорный» символ пула стрингов (байт длины/типа), он опущен.

---

## 0. Транспорт ответа (база всего остального)

| Grok | GrokBot |
|---|---|
| WebSocket-шлюз `wss://grok.com/ws/mgw/` (protobuf-подобный фрейм) + события `Chat/StartChat…`, `ServerEnvelope`, `GatewayServerEvent.*`, `chat_ws_*` (`CHAT_WS_RESUME_RECOVERY`, `CHAT_WS_PARENT_ROLLBACK`, `CHAT_RECONNECT_ON_TIMEOUT`) | OpenAI-совместимый SSE `POST {base_url}/chat/completions`, `stream: true`, разбор `data:`-событий до `[DONE]` |

**Что в Grok.** Ответ приходит потоком «серверных событий» (`ServerEnvelope`), клиент
умеет восстанавливать поток после обрыва (`CHAT_RECONNECT_ON_TIMEOUT`,
`chat_ws_resume_recovery`, `GrokChatResumeCoordinator`, `GrokChatTurnLifecycle`), откатывать
родительский turn (`chat_ws_parent_rollback`) и получать «долгие» ответы
(`CHAT_MESSAGE_SENT_LINGERED`). Есть keep-alive/throttle-кадры (`throttle=`, `keep_alive`).

**Как реализуем у себя.** `core/src/net.rs::Client::chat_stream()` уже реализует SSE-читатель:
буфер строк, разбор `data:`-чанков, `choices/0/delta/content` → `listener.on_delta(...)`,
финал → `on_done()`. `core/src/ffi.rs::Core::send_message()` оборачивает это в
сценарий «добавить user-сообщение в store → собрать history (system + предыдущие) → стрим →
сохранить ответ».

**Как отображается у пользователя.** Текст ответа «набирается» в реальном времени в
`MessageBubble`; в `ChatScreen.kt` стримящийся ответ рисуется отдельным элементом
`MarkdownText(streaming + "\n\n▍")`, а кнопка отправки заменяется на
`CircularProgressIndicator`, пока `vm.busy.value == true`.

**Задача todo.md.** T4.2 (экран чата), T3.15 (отмена/ретраи).

**Следующий шаг для нас:** добавить в `StreamListener` события `on_cancel()` /
`on_retry()` и полноценную обработку обрыва соединения (сейчас `on_error` просто
сбрасывает `streaming`/`busy`).

---

## 1. Стриминг ответа

**Что в Grok.** События `CHAT_MESSAGE_SENT`, `CHAT_MESSAGE_COMPLETE`, `CHAT_MESSAGE_ERROR`,
`CHAT_MESSAGE_AUTO_RETRY`, `CHAT_MESSAGE_CANCELLED`, `CHAT_MESSAGE_TEXT_LOADED`,
`CHAT_MESSAGE_SHOW_STILL_LOADING`, `CHAT_STREAM_ERROR_NON_FATAL`. Токенная отдача
(`token=` в `user_response`), финальная метадата (`final_metadata`, `llm_info`),
замер «долгих» ответов. Авто-ретрай на нефатальные ошибки потока.

**Как реализуем у себя.** `core/src/net.rs` (`StreamListener::on_delta/on_done/on_error`,
возврат полного текста из `chat_stream`) + `AppViewModel.sendToActiveChat()` (StateFlow
`streaming: String?` и `busy: Boolean`, оптимистичное сообщение пользователя
`local-…`, затем перечитывание сохранённого чата).

**Как отображается у пользователя.** Пузырь растёт по мере генерации, внизу списка
автоскролл (`LaunchedEffect(messages.size, streaming)` → `animateScrollToItem`), «мигающий»
курсор `▍`, спиннер вместо кнопки отправки.

**Задача todo.md.** T4.2, T3.15, T8.4 (jank при длинных стримах — сейчас
`MarkdownText` парсит весь текст на каждую дельту: `remember(markdown)` +
`parseBlocks`, нужен дебаунс/инкрементальный рендер).

---

## 2. Очередь промптов (отправка во время генерации)

**Что в Grok.** `canQueuePrompts`, `hasQueuedPrompts`, `maxQueueLimit`, `promptQueue`,
`isOpeningChatTemplate`, события `CHAT_QUEUE_EXPANDED`, `CHAT_QUEUE_MOVE_UP_TAPPED`,
`CHAT_QUEUE_REMOVE_TAPPED`, `CHAT_QUEUE_SEND_NOW_TAPPED`, `Defaulting to QUEUE`.

**Как реализуем у себя.** Новая сущность в `core/src/models.rs`
(`QueuedPrompt { id, chat_id, text, created_at }` внутри `Chat`), FFI-очередь
`Core::enqueue_message/send_now/remove_queued`, раннер в `core/src/runtime.rs`
(tokio) — отправляет следующий промпт после `on_done()` текущего.

**Как отображается у пользователя.** Сворачиваемая панель «В очереди: N» над полем ввода
(чипы с текстом, стрелки «вверх», «отправить сейчас», «удалить»). Сейчас в
`ChatScreen.kt` поле ввода просто блокируется спиннером — очередь нужна, чтобы не терять
мысли.

**Задача todo.md.** T4.2, T3.15.

---

## 3. Markdown: заголовки, код, таблицы, LaTeX

**Что в Grok.** Собственный рендерер `MarkdownRichText` (commonmark-опции
`CommonMarkParseOptions(autolink=…)`, `AstLatexBlock(latex=…)`,
`AstLatexInline(latex=…)`, `isMarkdown`), поддержка таблиц
(`MarkdownRichText: Unexpected Table node while traversing the Abstract Syntax Tree.`,
`SportsMarkdownTable(headers=…)`), LaTeX через `org.scilab.forge.jlatexmath`
(`JLatexMathAndroid`, «Please call `#init(Context)` method to initialize jLatexMath»),
подсветка синтаксиса TextMate (`TextMate highlighting failed for language=…`,
ассеты `assets/syntax/grammars/`, `assets/syntax/themes/`), mime `text/markdown`.

**Как реализуем у себя.** `android/.../ui/components/MarkdownText.kt` — компактный
парсер `parseBlocks()` (заголовки `#/##/###`, блоки ```` ``` ````, маркер-списки `- ` / `* `)
и инлайн-оформление `inline()` (`**bold**`, `` `code` ``, `[label](url)` → подчёркнутая
ссылка, `_italic_`). Монospace-блоки кода с фоном `surfaceVariant`.

**Как отображается у пользователя.** Заголовки полужирным 17sp, списки с «•», инлайн-код
моноширинным 13sp, блоки кода в скруглённой плашке, ссылки синие с подчёркиванием.

**Задача todo.md.** T4.2. **Не хватает:** таблиц (в Grok: `| a | b |`), LaTeX-формул,
цветной подсветки синтаксиса по языку, чекбоксов, цитат `>`.

---

## 4. Артефакты: mermaid, графики, canvas/веб-превью

**Что в Grok.** Отдельный под-режим «артефактов»:
- **Mermaid**: ассет `assets/mermaid/renderer.html`, мост `GrokMermaidBridge`,
  вызов `window.grokMermaid.render(...)`, URL `https://appassets.androidplatform.net/assets/mermaid/renderer.html`,
  плейсхолдер `grok_mermaid_placeholder`, диаграмма `grok_mermaid_diagram`,
  палитра `GrokMermaidPalette(background=…)`, флаги `ANDROID_CHAT_MERMAID_DIAGRAMS_DISABLED`
  и `isMermaidEnabled`.
- **Графики/chart.js**: `https://artifacts.grokusercontent.com/chartjs`, `ChartCard`,
  `ChartCardRaw`, `ChartJs`, `card_type="chart_card"`, `render_chart`,
  `chartCardsEnabled`, `isChartJsEnabled`, `chartData`.
- **Визуализации/canvas**: ассеты `visualization/d3.min.js`, `visualization/three.min.js`,
  холст `canvasId`/`canvases`, `open_canvas`, «Sandbox not ready within 90000ms after …»,
  домен `.grok-sandbox.com` (WebView-песочница для интерактивных артефактов и
  автоматизаций).
- Инлайн-рендеры карточек: `<grok:render card_type="…">` для
  `sports_card|finance_card|places_card|weather_card|chart_card|images_card|generated_image_card|image_card_group|x_posts_card|mcp_app_card|rendered_file_card`
  и `citation_card`.

**Как реализуем у себя.** `MarkdownText` нужно расширить детектором
` ```mermaid ` → отдельный composable `MermaidBlock` с `WebView` (asset
`assets/mermaid/mermaid.min.js`, официальный `mermaid.render`, fallback — текст
исходника); ` ```chart `/ JSON-блок → `ChartCard` (Compose Canvas или WebView+Chart.js);
прочие fenced-блоки с `type` — «сырые» артефакты в модальном листе
(`ArtifactSheet`). Песочницу интерактивных артефактов на первом этапе **не** тащить:
достаточно модального WebView с `file:///android_asset` и запрещённой навигацией.

**Как отображается у пользователя.** Внутри пузыря ответа появляется карточка-артефакт:
диаграмма/график с рамкой, по тапу — фулскрин с зумом и кнопкой «Поделиться/Сохранить PNG».
Промежуток генерации — шиммер-плейсхолдер.

**Задача todo.md.** T4.2, T6.3 (этот файл), дальше — вынести в отдельную фичу
`features/artifacts.md` при необходимости.

---

## 5. Think-режим («размышления»)

**Что в Grok.** Полноценный трейс Reasoning:
`Thinking`, `ThinkingInfo(traceSteps=…)`, `ThinkingMarkdown(id=…)`,
`ThinkingNotes(id=…)`, `ThinkingHarderClicked`, `isThinkHarder`,
`willThinkLong`, `will_think_long`, `thinkingStartTimeMs`/`thinkingEndTimeMs`,
`hide_thinking_trace`, `is_thinking`, `thinking-md`, `thinking`,
`summarizedThinkingEnabled` / `android_chat_summarized_thinking_enabled`,
`SingleThinkingDifferentSummary` (Kind: `KIND_THINKING_START`,
`KIND_SINGLE_THINKING_DIFFERENT_SUMMARY`), `reasoningEffort` / `reasoning_ui_layout`,
`ResponseOutputTextDeltaXGrok(isThinking=…)`, `ANDROID_CHAT_ORBITAL_THINKING_ENABLED`,
регэксп триггера `thinking about (the|your) request`, кнопка в follow-up
`FollowUpIcons(thinkHarder=…)` (`ThinkHarderClicked`).

**Как реализуем у себя.**
1. `core/src/net.rs`: парсить отдельный поток reasoning — для OpenAI-совместимых
   провайдеров это `/choices/0/delta/reasoning` и `/reasoning_content`; сохранять в
   `Message` новое поле `reasoning: Option<String>` (`core/src/models.rs`).
2. `AppViewModel`: отдельный `StateFlow<String?> reasoning` + «фаза» ответа
   (`thinking` → `answering`), чтобы UI знал, что показать.
3. `ChatScreen.kt`: блок «Размышления» — сворачиваемый (`AnimatedVisibility`) контейнер
   над/внутри пузыря ассистента: маркдаун-текст трейса, таймер
   `thinkingEndTimeMs - thinkingStartTimeMs` («думал 12 c»), кнопка «скрыть трейс».

**Как отображается у пользователя.** Серая полупрозрачная плашка «Размышления ▾» с
моноширинным/мелким текстом шагов; при стриме — анимированные точки; в финале —
свёрнутая строка «Размышления · 12 c». Кнопка «Думать harder» — чип в панели модели.

**Задача todo.md.** T4.2, T4.3, T3.15.

---

## 6. Вложения: фото, камера, файлы, PDF

**Что в Grok.**
- Точки входа: `CHAT_PHOTOS_OPENED`, `CHAT_CAMERA_OPENED`, `CHAT_FILES_OPENED`,
  `chat_camera_upload`, `onAttachmentClicked`, `onAttachmentMenuRequestConsumed`,
  `isAttachmentButtonHidden`, `ALWAYS_ATTACH_AS_FILE`, `ANDROID_PASTE_AS_FILE`
  (вставка из буфера как файл), `ANDROID_CHAT_MAXIMUM_ATTACHMENTS`, `maxAttachments`.
- Ограничения/конфиг: `ANDROID_SUPPORTED_MIME_TYPES`, `FileUploadConfig(maxSize=…)`,
  `FileUploadImageConfig(maxSize=…)`, `FileUploadTransportConfig(maxSizeMb=…)`,
  `FileSizeExceeded`, `File too large`, `GrokFileTooLargeException`,
  `GrokFileTypeNotAcceptedException`, `GrokVirtualFileExportException`.
- Ошибки модерации/размера в протоколе: `attachment_moderated`,
  `AttachmentModeratedDetails{}`, `attachment_image_too_large`
  (`AttachmentImageTooLargeDetails{}`), `attachment_file_too_large`
  (`AttachmentFileTooLargeDetails{}`), `attachment_too_many_pages`
  (`AttachmentTooManyPagesDetails{}`), `attachment_load_failed`
  (`AttachmentLoadFailedDetails{}`).
- PDF как первоклассный объект: `chat/PdfBrowseTool`, `chat/PdfSearchTool`,
  `pdf_browse`/`pdf_search`, `PdfBrowse`/`PdfSearch`, «Pdf Preview», `numberPages`,
  «Read, merge, split, create, and manipulate PDF files.», `PdfPasswordException`,
  `application/pdf`, `.previewdoc.pdf`.
- Ретраи: `hasRetryableAttachmentFailures`, `onRetryAttachment`,
  `failedAttachmentMessage`, `failedAttachmentUris`, `uploadingAttachmentUris`.

**Как реализуем у себя.**
- Модель: расширить `Message` (`core/src/models.rs`) полем `attachments: Vec<Attachment>`
  (`Attachment { id, kind: image|file|pdf, name, mime, byte_len, uri_or_blob }`) +
  валидатор максимального размера/числа/MIME (аналог `FileUploadConfig`).
- Отправка: `core/src/net.rs` — OpenAI-совместимый multimodal-формат:
  `content: [{"type":"text",…}, {"type":"image_url","image_url":{"url":"data:image/png;base64,…"}}]`
  (для файлов — base64 data-URI либо pre-signed upload, если провайдер поддерживает).
  FFI: `Core::send_message_with_attachments(chat_id, text, attachments, listener)`.
- Файлы в песочнице приложения: `context.filesDir/attachments/<id>` + `ContentResolver`
  (SAF) для выбора; таблица соответствий «имя → uri» для превью.

**Как отображается у пользователя.** В поле ввода — иконка «+» с меню
«Фото / Камера / Файлы / Вставить как файл»; над полем — горизонтальный ряд чипов
вложений с миниатюрой, именем, размером и «×». В пузыре пользователя — сетка
превью (1–4 изображения) + иконка файла/PDF с числом страниц; у PDF — плашка
«PDF · 12 стр.» с тапом «открыть превью». Превышение лимита — снипбар
«Файл слишком большой».

**Задача todo.md.** T4.2, T3.3 (tools `files`), T4.12 (настройки: макс. размер/MIME).

---

## 7. Редактирование сообщения и регенерация ответа

**Что в Grok.** `EditMessage(item=…)`, `OnEditMessageDismissed`, `isEditingMessage`,
`CHAT_MESSAGE_EDITED`, `chat_message_edited`, `CHAT_REGENERATE_PRESSED`,
`CHAT_REGENERATE_RESPONSE`, `CHAT_REGENERATE_FAILED_MESSAGE_PRESSED`,
`chat_regenerate_failed_message_pressed`, «Regenerate», «RegenerateMessageAction(messageItem=…)»,
`No video found for regeneration`, «Error. Retry, friend.», `requireGeneratedMessage`.

**Как реализуем у себя.**
- `core/src/models.rs`: `Message.edited_at: Option<DateTime>` + вариант «ветки»
  (`parent_id`) — редактирование user-сообщения обрезает историю с этой точки.
- `core/src/ffi.rs`: `Core::edit_message(chat_id, message_id, new_text, listener)` —
  перезаписать сообщение, откатить всё, что было после, и заново запустить стрим;
  `Core::regenerate(chat_id, assistant_message_id, listener)` — удалить ответ и
  перегенерировать с той же history.
- `ChatScreen.kt`: long-press по пузырю → `ModalBottomSheet` с действиями
  «Копировать / Редактировать / Регенерировать / Удалить / Озвучить / Поделиться».

**Как отображается у пользователя.** При редактировании поле ввода раскрывается поверх
пузыря с исходным текстом и кнопками «Сохранить и отправить»/«Отмена»; история после
этого сообщения визуально «откатывается» (сообщения остаются, но помечаются
«устаревшие» и гаснут). У ответа ассистента — иконка «Обновить» и подпись
«Перегенерировано».

**Задача todo.md.** T4.2, T3.15.

---

## 8. Копирование, озвучка (TTS в чате), шеринг, скачивание

**Что в Grok.** `CHAT_COPY_PRESSED`, `CHAT_TTS_SPEECH_PRESSED`, `CHAT_TTS_PLAYBACK_STARTED`,
`CHAT_TTS_PLAYBACK_FINISHED`, `CHAT_TTS_PLAYBACK_CLOSED`, `CHAT_TTS_PLAYBACK_UAS`,
`CHAT_TTS_SEEK_BUTTON_PRESSED`, `CHAT_SHARE_PRESSED`, `CHAT_SHARE_TO_X_PRESSED`,
`CHAT_SHARED_PUBLICLY`, `CHAT_SHARED_WITH_TEAM`, `CHAT_DOWNLOAD_IMAGES`,
`ChatCopyText` (`CopyText`), `share_link_*`, `OpenShareSheet(shareLinkId=…)`,
`RedirectToShare(shareLinkId=…)`, `SharedConversation(id=…)`, `SystemShareLauncher`.

**Как реализуем у себе.**
- Копирование: `LocalClipboardManager` + `AnnotatedString` (сохранять разметку
  markdown и plain-текст).
- Озвучка: TTS-клиент ядра (см. `features/voice.md`) + foreground-сервис; в чате —
  мини-плеер «▶/⏸ · 0:12» под ответом.
- Шеринг: `Intent.ACTION_SEND` (`SystemShareLauncher`) — отправить текст/PNG-артефакт;
  своя «публичная ссылка» на чат — **не** делаем (нет сервера), вместо неё экспорт
  чата в Markdown/JSON.

**Как отображается у пользователя.** Bottom-sheet действий сообщения; при озвучивании —
плашка с таймбером и кнопкой «стоп»; шеринг — системный лист Android
«Поделиться через…».

**Задача todo.md.** T4.2, T3.7 (TTS-клиент), T6.12 (что не реализуем — публичные ссылки).

---

## 9. Follow-up подсказки после ответа

**Что в Grok.** `FollowUpSuggestion(label=…)`, `FollowUpUi(label=…)`,
`FollowUpIcons(thinkHarder=…)`, `FollowUpProperties(messageType=…)`, `followUps`,
`follow_up_suggestions`, `CHAT_SUGGESTION_TAPPED`, `chat_follow_ups_pressed`,
`disable_text_follow_ups`, `followUpType`, `steerModelId`,
`android_chat_steering_follow_ups_disabled`.

**Как реализуем у себе.** Клиентская генерация: после `on_done()` запрашивать у модели
отдельный короткий промпт («предложи 3 продолжения, ≤60 символов, без нумерации») —
параллельным запросом без стрима, с кэшем в `Chat`. Либо, если провайдер отдаёт
`follow_up_suggested_mode`/`follow_up_suggestions` — парсить как есть.

**Как отображается у пользователя.** Ряд чипов под ответом («Короче», «Пример кода»,
«Думать harder»), тап → мгновенная отправка как новый промпт (с индикатором очереди,
см. §2).

**Задача todo.md.** T4.2, T4.3.

---

## 10. Переключатель модели и «steering»

**Что в Grok.** `GrokModelId(value=…)`, `SuperGrokType` (`Chat`, `Generic`),
`SuperGrok` / `SuperGrok Heavy` / `SuperGrok Lite` / `SuperGrok Plus`,
`SuperGrok(requiredTier=…)`, `initialConversationModelId`, `steerModelId`,
`CHAT_MODEL_STEERING_SELECTED`, `chat_model_steering_selected`, `model_not_available`,
`ANDROID_ENABLE_SIDE_BY_SIDE`, `ANDROID_FORCE_SIDE_BY_SIDE`,
`isDefaultSideBySideEnabled`, `isSideBySide`, `user_side_by_side_preference`.

**Как реализуем у себя.**
- Переключатель: `Agent.model: ModelRef` (`core/src/models.rs`) уже ссылается на
  `endpoint_id + model`; меняем модель «на лету» через `Core::set_chat_model()`
  (поле `Chat.model_override: Option<ModelRef>`), не меняя агента.
- «Steering» (переключение модели посреди диалога с сохранением контекста) — отдельная
  кнопка в панели модели: диалог `ModelSwitchSheet` со списком моделей по kind'ам
  (`ModelKind` из T3.1) и пометкой «текущая».
- Side-by-side (два ответа рядом): T4.2+, режим «сравнение моделей» — два параллельных
  `chat_stream` на разные `ModelRef` в одном чате, лента с двумя колонками,
  кнопка «оставить этот вариант» (`CHAT_SBS_RESPONSE_CONFIRMED`).

**Как отображается у пользователя.** В топбаре чата — чип модели
`gpt-4o-mini ▾` (сейчас: `Text("${agent?.name} · ${agent?.model?.model}")`).
Тап → bottom-sheet: список эндпоинтов → модели, группа «kind: text/voice/image/video»,
иконка «i» с лимитами контекста. После выбора — снекбар «Модель переключена, контекст сохранён».

**Задача todo.md.** T4.3, T5.2 (каталог моделей: kind/контекст/лимиты), T3.1, T5.4.

---

## 11. Лимиты, гостевой/бесплатный режим, перегрев

**Что в Grok.**
- Тексты: «You've reached the free tier limit. Try again later or upgrade to SuperGrok
  for much higher limits and premium features.» (`all_strings.txt:255354`),
  «Served: You've hit your usage limits» (`:251845`), «Grok is under heavy usage»
  (`:68407`), «Rate Limit Hit» (`:89864`), «Rate limited (per device) — %s» (`:89865`).
- События/счётчики: `CHAT_RATE_LIMIT_HIT`, `chat_rate_limit_hit`, `chat_usage_10x`,
  `chat_usage_20x`, `chat_cooldown_break`, `ANDROID_COOLDOWN_BREAK_ENABLED`,
  `ANDROID_USAGE_CONFIG_LINKS`, `ANDROID_USAGE_TOP_UP_CONFIG`,
  `ANDROID_SAND_USAGE_LIMIT_*`, `UsageLimit`, `UsageLimitKind`, `AdditionalUsageLimit`,
  `isUsageLimit`, `MessagingTurnFailedUsageLimit(key=…)`.
- Протокольные причины отказа: `global_rate_limit`, `model_not_available`,
  `system_kill_switch`, `beyond_context_length` (`BeyondContextLengthDetails{}`),
  `user_prompt_too_long`, `attachment_moderated`, `attachment_image_too_large`,
  `attachment_file_too_large`, `attachment_too_many_pages`, `attachment_load_failed`,
  `internal_error`, `request_cancelled`, `render_tool_failed`,
  `render_tool_rate_limited`, `tool_call_failed`, `content_moderated`,
  `usage_pool_exhausted`, `usage_limit_reached`,
  `render_per_message_limit_exceeded`, `concurrency_limit`
  (`all_strings.txt:592023`).
- «Гостевой» доступ: `ANDROID_LOGIN_REQUIRED`, `Anonymous(anonId=…)`,
  `SoftUserIdentity{anonymousId=…}`, `AnonAuthServiceImpl`, `web_anonymous_id`
  — то есть до входа приложение работает анонимно и показывает лимиты/пейволл.

**Как реализуем у себя.** «Гостевой режим» у нас бесплатен по построению: нет аккаунтов,
ключи API хранятся локально (`core/src/store.rs` + Keystore, T6.12). Реализуем:
- Нормализованный enum `ChatLimitKind` (`core/src/net.rs::CoreError::Api` →
  парсинг HTTP 429/`error.code` и маппинг на 17 причин выше);
- «Мягкий лимит» токенов на чат: подсчёт символов history (`≈4 символа ≈ 1 токен),
  предупреждающий баннер при >80% контекста модели (`T5.2`);
- Отдельная очередь ретраев с exponential backoff + `Retry-After`
  (`core/src/net.rs`, T3.15);
- UI: `GrokLimitCard` — карточка-заглушка вместо ответа с текстом и кнопками
  «Повторить» / «Сменить модель» / «Понятно» (аналог `OnUsageLimitContinue`).

**Как отображается у пользователя.** При 429 — не просто ошибка, а карточка
«Достигнут лимит использования. Попробуйте позже или смените модель/эндпоинт»
(фолбэк на второй эндпоинт того же kind, T5.4). При длинной истории — плашка
«Контекст почти заполнен (87%) · очистить старые сообщения».

**Задача todo.md.** T3.15, T4.2, T5.2, T5.4, T6.12.

---

## 12. Цитаты, веб-результаты, ссылки, X-посты, MCP-приложения

**Что в Grok.** `CitationCard(id=…)`, `CitationClicked(item=…)`,
`CitationGroupSheet(item=…)`, `CHAT_CITATION_CLICKED`, `CHAT_WEB_RESULTS_OPENED`,
`card_type="citation_card"`, `render_inline_citation`, `Citation(ordinal=…)`,
`CHAT_XPOSTS_OPENED`, `CHAT_MCP_APP_RENDERED`, `chat_mcp_app_renderer…`,
`mcp_elicitation` (`SandMcpElicitationSchema(properties=…)`, `McpElicitationForm`),
`CHAT_TEMPLATE_*` (`StartTemplateChat`), `chat_about_this`.

**Как реализуем у себе.**
- Цитаты: `core/src/tools.rs` уже возвращает `SearchResult { answer, sources }` —
  отрендерить источники как нумерованные `[1] [2]` с кликабельными ссылками
  (`AnnotatedString` + `LinkAnnotation`/`ClickableText`) и bottom-sheet «Источники»
  (аналог `CitationGroupSheet`).
- Веб-режим: если `endpoint.search_url` задан, перед ответом делать turboseek и
  подмешивать `as_context()` в промпт (как в `orchestrator.rs` для субагентов),
  плюс выводить плашку «Веб-поиск: N источников».
- MCP-приложения и X-посты: **не реализуем** (зависимость от аккаунта xAI/X);
  аналог — собственные tools (`core/src/tools.rs`).

**Как отображается у пользователя.** Под ответом — строка «🌐 3 источника» с чипами
домена; тап по `[1]` — открытие ссылки в браузере/`WebView`-листе;
  долгий тап — «Скопировать ссылку».

**Задача todo.md.** T3.3 (web_search), T4.2, T4.12.

---

## 13. Ошибки, фидбек, баннеры, шаблоны чатов

**Что в Grok.** `GrokChatErrorCardFactory`, `CHAT_MESSAGE_ERROR`,
`Something went wrong, please try again`, `Something went wrong`,
`Error. Retry, friend.`, `CHAT_POSITIVE_FEEDBACK_PRESSED`,
`CHAT_NEGATIVE_FEEDBACK_PRESSED`, `CHAT_NEGATIVE_FEEDBACK_ACTION`,
`FeedbackSheetComponent` / `FeedbackReason(key=…)`, `CHAT_ANNOUNCEMENT_BANNER_SHOWN`,
`banner_message`, `disclaimer`, `CHAT_TEMPLATE_STARTED/UNSEEN/KICKOFF_*`,
`StartNewConversation(enabled=…)`, «Creating new chat», `chat_shutting_down`.

**Как реализуем у себя.**
- Единая карточка ошибки `ChatErrorCard(kind, message, retry)` вместо голого текста;
  маппинг `CoreError::{Http,Api,NotFound,Io,Json}` → человеческие тексты
  (`CoreRepository.toUserMessage()`).
- Feedback: thumbs up/down отправляем как метку в `state.json` (`Message.feedback`),
  чтобы не терять сигнал между сессиями.
- Шаблоны чатов: JSON-шаблон промпта (`initialChatTemplate`) — «Новый чат из шаблона»
  в `ChatsScreen.NewChatDialog`.

**Как отображается у пользователя.** Пузырь-ошибка красной обводкой с текстом причины и
кнопкой «Повторить»; под ответом — две иконки 👍/👎; сверху — баннер объявлений
(скрываемый, хранится «просмотрен»).

**Задача todo.md.** T4.2, T8.1 (тесты парсинга SSE/ошибок).

---

## 14. Перенос и обмен контекстом

**Что в Grok.** `GrokChatConversationLoader`, `SharedConversation(id=…)`,
`SharedAttachment(attachments=…)`, `shareLinkId`, `share_link_*`,
`shared_conversation_continue_pressed`, `RedirectToSharedConversation`,
`SharedLinkItem`, `initialAttachments`, `initialConversationModelId`,
`ConversationSearchTool`, `relatedConversationId`, `Article(relatedConversationId=…)`,
`chat_cooldown_break`, `resumeImagineConversation` / `ImagineResumeSeed`
  (переиспользование контекста генерации в Imagine).

**Как реализуем у себя.**
- «Слить контекст» (T4.3): диалог «Перенести контекст из чата» — выбрать источник,
  вставить его сообщения как системное преамбульное сообщение
  («# Контекст из чата „<title>“: …») или как сводку (суммаризация через ту же модель).
  Реализация: `Core::carry_context(target_chat_id, source_chat_id, mode: full|summary)`
  (`core/src/ffi.rs`), хранение `Message.role == "system", kind = "carried"`.
- Экспорт/импорт переписки: `Core::export_chat_markdown(id)` /
  `import_chat(json)` (T3.12).
- Поиск по истории диалога: `conversation_search` — локальный полнотекстовый поиск по
  `Chat.messages`.

**Как отображается у пользователя.** В меню чата — «Перенести контекст из…» → список
чатов с превью последних сообщений → выбрать → баннер «Контекст из „<чат>“ добавлен
(N сообщений)». В настройках/истории — «Экспорт чата (Markdown)».

**Задача todo.md.** T4.3, T3.12, T3.10 (память — другой механизм, но тот же UI-слой).

---

## 15. Итоговая карта возможностей чата

| Возможность Grok | У нас сейчас | План |
|---|---|---|
| SSE/WS-стриминг | ✅ `net.rs::chat_stream` | отмена, ретраи |
| Очередь промптов | ❌ | T4.2 |
| Markdown + код | ✅ `MarkdownText` | таблицы, LaTeX, подсветка |
| Mermaid/chart артефакты | ❌ | T4.2 / T6.3 |
| Think-режим | ❌ (только финальный текст) | T4.2/T4.3 |
| Вложения (фото/файлы/PDF) | ❌ | T4.2 |
| Редактирование/регенерация | ❌ | T4.2 |
| Копирование/шеринг | ❌ | T4.2 |
| TTS ответа в чате | ❌ | T3.7 |
| Follow-up подсказки | ❌ | T4.2 |
| Переключатель модели | ⚠️ статичный (агент) | T4.3 |
| Лимиты/429-карточки | ⚠️ текстовое сообщение | T3.15 |
| Перенос контекста | ❌ | T4.3 |
| Цитаты/веб-источники | ⚠️ `tools.rs` только текст | T4.2 |

---

## Чеклист: статус у нас → следующий шаг

- [ ] **Стриминг** — ✅ базовый (`net.rs`, `AppViewModel.streaming`). **Шаг:** добавить
      отмену (`AbortHandle`) + `Retry-After`/backoff, дебаунс парсинга markdown.
- [ ] **Очередь промптов** — ❌. **Шаг:** `QueuedPrompt` в `models.rs` + FFI + панель в
      `ChatScreen`.
- [ ] **Markdown/код** — ⚠️ базовый. **Шаг:** таблицы, LaTeX (jlatexmath-аналог на Compose),
      раскраска кода по языку.
- [ ] **Артефакты (mermaid/charts)** — ❌. **Шаг:** `MermaidBlock` + `ChartCard` в
      `MarkdownText.kt`, ассеты mermaid/canvas.
- [ ] **Think-режим** — ❌. **Шаг:** парсинг `delta.reasoning`, блок «Размышления» + таймер.
- [ ] **Вложения/PDF** — ❌. **Шаг:** `Attachment` в модели, multimodal-content в `net.rs`,
      SAF-picker + превью.
- [ ] **Редактирование/регенерация** — ❌. **Шаг:** `edit_message`/`regenerate` в `ffi.rs`,
      bottom-sheet действий сообщения.
- [ ] **Копирование/TTS/шеринг** — ❌. **Шаг:** clipboard-экшен, мини-плеер TTS,
      `ACTION_SEND`.
- [ ] **Follow-up** — ❌. **Шаг:** пост-запрос подсказок + чипы.
- [ ] **Переключатель модели / steering** — ⚠️. **Шаг:** `Chat.model_override`,
      `ModelSwitchSheet` (T4.3).
- [ ] **Лимиты/гость** — ⚠️. **Шаг:** `ChatLimitKind` (17 причин), `GrokLimitCard`,
      фолбэк на второй эндпоинт (T5.4).
- [ ] **Перенос контекста** — ❌. **Шаг:** `carry_context` + UI выбора чата (T4.3).
- [ ] **Цитаты/источники** — ⚠️. **Шаг:** кликабельные `[n]` + лист «Источники» из
      `SearchResult.sources`.

**Итог по фиче:** ядро стрима готово; UI-слой чата требует самого большого объёма работ
(T4.2) — от артефактов и вложений до редактирования/регенерации. Всё перечисленное
не требует серверной части Grok: реализуемо поверх OpenAI-совместимых эндпоинтов.