# Голос (Voice + Dictation) — Grok → GrokBot

Документ фичи **T6.7**. Речь в `ai.x.grok` — самый большой под-модуль: отдельный
foreground-сервис, WebSocket-аудиотранспорт, системный голосовой ассистент, интеграция
с телефонией, «личности голоса», инструменты (календарь/почта/навигация)
и голосовые заметки. Всё вынесено в пакеты `ai.x.grok.voice.*` и `ai.x.grok.dictation.*`.

Улики — `all_strings.txt` (номера строк в виде `:NNNN`).

**Ссылки на наш код:** `core/src/net.rs` · `core/src/ffi.rs` · `core/src/orchestrator.rs` ·
`android/app/src/main/java/ai/grokbot/app/ui/AppViewModel.kt` ·
`.../ui/screens/ChatScreen.kt` · (планируется) `.../voice/VoiceService.kt`,
`.../voice/VoiceScreen.kt`.

---

## 1. Речь-в-текст (STT)

**Что в Grok.**
- WebSocket-транскрипции: `wss://grok.com/ws/v1/stt` (`all_strings.txt:108456`,
  `:394423` рядом со `stream_audio`).
- Единый gRPC-эндпоинт распознавания: `/grok_api.Voice/SpeechToText`
  (`:222369`), сообщения `SpeechToTextGenerateRequest{}` / `SpeechToTextGenerateResponse{}`
  (`:605506`).
- Потоковый режим (dictation): `dictation/streaming/StreamingSttSessionException`,
  «Streaming transcription succeeded in …», «Streaming transcription timed out after …»,
  «Falling back to non-streaming transcription», «Retry transcription returned empty text»,
  «Retry transcription timed out after …», `transcriptionSessionId`, `transcriptionText`,
  `transcription_stalls`, `cancelDictation`.
- Батчевый режим: «Batch transcription succeeded in …», «Transcribing»,
  «Transcription returned empty text», `Transcription failed, retry data available`.
- Метрики: `android_dictation_time_to_transcription_ms`,
  `DICTATION_TIME_TO_TRANSCRIPTION_MS`, `lastUserTranscriptionAt`.
- Аудио-кодек: `opus`, `opus_enabled`, `ANDROID_TTS_OPUS_ENABLED`,
  `AudioChunk(pcmData=…)` (`:349696`), «Device has no Opus encoder; sending PCM»
  (`:66930`), `OpusEncoder`, `Opus decoder warmed up in …`,
  `pcm_decode_failures`.
- Ограничения буфера записи: `dictation/audio/EncodingOutputLimitExceededException`.

**Как реализуем у себя.**
- Новый модуль `core/src/voice.rs`: `SttClient` — WebSocket (`tokio-tungstenite`)
  к эндпоинту с `ModelKind::voice` (в стиле `net.rs::Client`), передача PCM16-chunks
  (или Opus, если у провайдера нужен), приём дельта-транскрипта и финального текста;
  fallback на не-потоковый `POST /audio/transcriptions` (OpenAI-совместимый).
- FFI (`core/src/ffi.rs`): `Core::start_stt(listener)` / `push_audio(bytes)` /
  `finish_stt()` + callback-интерфейс `SttEvents { on_partial, on_final, on_error }`.
- Android: `VoiceService` (foreground, `PartiallyWakeLock` как `GrokVoice:SessionWakeLock`),
  `AudioRecorder` (16 kHz mono PCM), буфер с лимитом, отправка чанков в Rust-мост.

**Как отображается у пользователя.** В диктовке/чате: при нажатии микрофона —
полупрозрачная плашка «Слушаю…» с живым транскриптом (слова появляются по мере
распознавания), затем текст подставляется в поле ввода. При таймауте/пустом результате —
«Не расслышал, повторите» + кнопка «Ещё раз».

**Задача todo.md.** T3.7 (STT-клиент ядра), T4.8 (голос UI), T1.2 (voice-эндпоинт в
онбординге), T5.2 (каталог voice-моделей).

---

## 2. Текст-в-речь (TTS) и озвучка чата

**Что в Grok.**
- gRPC: `/grok_api.Chat/TextToSpeech` (`all_strings.txt:63483`),
  `TextToSpeechRequest{}` (`:605888`), `TTSSlot(responseMessageId=…)`,
  `GrokTTSComponent`.
- Аудиопоток: `wss://grok-v2.x.ai/ws/app_chat/stream_audio` (`:108452`, `:394423`),
  «Have to start TTS streaming over.», `streaming_audio_generation_response`.
- Параметры запроса к oai-совместимому TTS:
  `model=xai&client=oai&client_name=android&output_format=opus&enable_search=true&enable_markdown_transcript=true`
  (`:349346`) — важная деталь: **транскрипт с markdown-разметкой**.
- В чате: `CHAT_TTS_SPEECH_PRESSED`, `CHAT_TTS_PLAYBACK_STARTED/FINISHED/CLOSED/UAS`,
  `CHAT_TTS_SEEK_BUTTON_PRESSED`, `chat_tts_playback_*`.
- Загрузка голосов: `VOICE_TTS_DOWNLOADED`.
- Декодер Opus + PCM-chime: «PCM chime playback started» (`:250204`),
  «Opus decoder warm-up skipped», `android_voice_chime`, `start_chime`, `end_chime`.

**Как реализуем у себя.**
- `core/src/voice.rs::TtsClient`: SSE/streaming `POST /audio/speech`
  (`response_format=opus|mp3`) → чанки → `AudioTrack` через JNI (`uniffi` callback
  `TtsEvents { on_chunk, on_done, on_error }`).
- Управление скоростью/голосом — параметры запроса (`voice`, `speed`), см. §4.
- Мини-плеер в чате (кнопка «Озвучить» в bottom-sheet сообщения) — таймер, пауза,
  перемотка (аналог `CHAT_TTS_SEEK_BUTTON_PRESSED`).

**Как отображается у пользователя.** Под ответом ассистента — иконка 🔊; тап — плашка
«Озвучиваю… 0:12» с полосой прогресса и «стоп». Звуковые «чимы» на start/end сессии
(ассеты `assets/chimes/`).

**Задача todo.md.** T3.7, T4.2 (кнопка в чате), T4.8.

---

## 3. Режимы разговора (Voice Mode)

**Что в Grok.** Полноценный «звонок» с ИИ, события аналитики описывают States-машину:
- Сессия: `VOICE_MODE_STARTED`, `VOICE_MODE_STARTED_WITH_TOKEN`, `VOICE_MODE_READY`,
  `VOICE_MODE_CONNECTED`, `VOICE_MODE_DISCONNECTED`, `VOICE_MODE_CONNECT_ERROR`,
  `VOICE_MODE_ERROR`, `VOICE_MODE_DEAFENED`, `VOICE_MODE_RATED`,
  `VOICE_MODE_DEBUG_MENU_OPENED/TAB`, `VOICE_MODE_DEEPLINK_LAUNCHED`,
  `VOICE_MODE_A_CONVERSATION_LOG`.
- Речь: `VOICE_MODE_USER_SPOKEN`, `VOICE_MODE_SPEECH_ENDED`,
  `VOICE_MODE_RESPONSE_CREATED`, `VOICE_MODE_SEND_TEXT` (набрать текстом внутри
  голосового режима), `VOICE_MODE_ATTACHMENTS_ADDED`.
- Очереди/мытье: `Push to Talk` (`:89716`), `PUSH_TO_TALK` (`:89433`),
  `pttMutedTalkConfig`, `PTTMutedTalkConfig(rmsThreshold=…)` — определение тишины
  по RMS-порогу.
- Фазы/комнаты: `VoiceConversationPhase`, `VoiceRoom`, `RoomInteractor`
  (`EnableMicException`, `EnableCameraException`, `AgentQuitUnexpectedlyException`,
  `ConnectionFailedException`, `UnexpectedDisconnectException`, `UpdateSessionException`).
- Качество связи: `GrokVoiceController.ConnectionQuality`,
  `VOICE_MODE_ADAPTIVE_BITRATE`, `NetworkStallException`, `WebSocketClosedException`,
  `NormalCloseException`, `Reconnect resumed`, «App resumed while disconnected;
  the reconnect sends update_session».
- Конфиг сервера: `GrokVoiceRemoteConfig(voiceWsUrl=…)`, `GrokVoiceConfig(remoteConfig=…)`,
  `ANDROID_VOICE_CONFIG`, `ANDROID_VOICE_ASSISTANT_ENABLED`, `ANDROID_SAND_VOICE_ENABLED`.
- Системный ассистент: `ai.x.grok.voice.assistant.system.GrokVoiceInteractionService`
  (`VoiceInteractionService`), `VOICE_DEEP_LINK`, `SHOW_SESSION`,
  `REQUEST_ACCOUNT_SETTINGS`.
- Телефония: `ANDROID_VOICE_TELECOM_ENABLED`, `VoiceTelecomManager`, `Telecom-Jetpack`,
  `avoidSpeakerOverrideOnCallStart…`, `telecom_integration_error_reason`,
  `telecom_actions` — режим «звонок» с маршрутизацией на гарнитуру/спикер.

**Как реализуем у себя.**
- `VoiceScreen` (T4.8) + `VoiceViewModel`: состояний автомат
  `Idle → Connecting → Ready → Listening → Thinking → Speaking → …` (аналог
  `VoiceConversationPhase`), duplex-цикл: пуш аудио в `SttClient` → on_final →
  `Core::send_message(...)` (или отдельный голосовой агент) → `TtsClient` проигрывает
  ответ → снова слушаем.
- Push-to-talk как **режим по умолчанию** на Android (энергозатратность): клавиша
  «держи и говори» + авто-детект тишины по RMS (порог в настройках, аналог
  `PTTMutedTalkConfig(rmsThreshold=…)`), полная duplex-мода — опционально.
- Индикация: `WaveBars` (FFT-бары амплитуд), «пульс» при Thinking, «волна» при Speaking.
- Телефонию/системный ассистент не реализуем (требует роль `ASSIST`/`CAPTURE_AUDIO_OUTPUT`
  и системных привилегий).

**Как отображается у пользователя.** Тёмный полноэкранный режим с крупной круглой
кнопкой: серый (Idle/Ready) → пульсирующий фиолетовый (Speaking) → «волны» микрофона
(Listening). Сверху — имя агента и таймер сессии `03:24`, снизу — субтитры.
В topbar'е — «микрофон» (mute), «динамик» (deafen/route), «камера», «⚙».
Выход — свайп вниз или крестик с подтверждением.

**Задача todo.md.** T4.8, T3.7, T3.6/T3.2 (агент как «голосовая личность»).

---

## 4. Голосовые личности и их настройки

**Что в Grok.**
- Сущности: `Voice` / `Voice.Predefined`, `VoicePersonality.Predefined`,
  `CustomPersonality`, `CustomPersonalityArgs(editingPersonalityId=…)`,
  `CustomPersonalitySlotConfig(editingPersonality=…)`,
  `editingPersonalityTitle`, `editingPersonalityInstructions`,
  `personality_id`, `personality_ids`, `selectedPersonality`, `personality`.
- Идентификаторы/выбор: `VoiceId(value=…)`, `selectedVoiceId`, `selectedVoice`,
  `getSupportedVoices: no voice matches …`, «Unknown voice: »,
  `GrokBotVoiceChoice(id=…)`, `GrokBotVoice(voiceId=…)`, `OnVoicePicked(voiceId=…)`,
  `selectPersonality(VoicePersonality)`, `VoiceListOpened`, `OnStartVoice`.
- Скорость/тембр: `SetVoiceTool` / `SetVoiceSpeedTool` (`FieldDescription(value=Voice to switch to. Match the listed casing when possible.)`),
  «Adjust the assistant's voice playback speed when the user asks to change»,
  «Switch the assistant's voice when the user explicitly requests a …»,
  `SessionVoiceOverride(voice=…)`, `GrokBotVoiceChatState(voices=…)`.
- Детские/аудио-аккаунт-настройки: `VoiceAccountSettings(isKidsMode=…)`,
  `ANDROID_VOICE_FORCE_PERSONALITY_OVERRIDE_DISABLED`.
- «Мой голос» и дизайн голоса (в Imagine): `ImagineMyVoice(displayName=…)`,
  `ImagineDesignedVoice(assetId=…)`, `ImagineVoiceSample(voiceId=…)`,
  «Voice rate limit exceeded», «Voice delete/rename/discard failed», «Voice rate limited»,
  `IMAGINE_VOICE_DESIGN_*`.
- Боты с голосом: `GrokBotProfileVoiceChat`, `ArgsSetAgentVoice(id=…)`,
  `BotVoiceSettings`, «Saving the voice of bot …», `GrokBotVoiceMemo(entryId=…)`.

**Как реализуем у себя.** `Agent` (`core/src/models.rs`) получает
`voice_id: Option<String>` + `voice_speed: Option<f32>` + `voice_personality_id`;
отдельная таблица «пула голосов» эндпоинта (`ModelKind::voice` → список `voice` из
`/models` или ручной список, T5.3). UI: `VoicePickerSheet` (список голосов с превью —
короткая фраза «Привет! Это мой голос»), `PersonalityEditor` (имя, инструкции
тона/манеры → уходят в system-промпт агента, T3.11).

**Как отображается у пользователя.** В настройках агента — строка «Голос: Ария ▾»
(тап — список с прослушиванием), слайдер «Скорость речи 1.0×». В голосовом режиме
кнопка «сменить голос» без прерывания сессии (в Grok: «Switch the assistant's voice when the user explicitly requests…»). «Мой голос» — опционально и требует
voice-модели с клонированием; в MVP — не реализуем.

**Задача todo.md.** T4.8, T3.7, T3.11 (кастомизация), T5.2/T5.3 (каталог голосов).

---

## 5. Микрофон: разрешения, mute, камера, скриншер

**Что в Grok.**
- Разрешения: `VOICE_MODE_MIC_GRANTED`, `VOICE_MODE_MIC_DENIED`,
  `EnableMicException`, `visibleVoiceModePermissionNudge`
  («State(visibleVoiceModePermissionNudge=…)»), `isVoiceDisabledByTeam`,
  `ANDROID_LOGIN_REQUIRED`-like геstирование.
- Mute/deafen: `VOICE_MODE_MUTED`, `VOICE_MODE_DEAFENED`, `isMicrophoneMuted`,
  `microphoneMuted`, `setMicrophoneMute`, `speakerMuted`, `isMuted`,
  `MicMute#`, `Muted`, `VOICE_MODE_NOTIFICATION_MUTE`,
  `VOICE_MODE_NOTIFICATION_UN_MUTE`, `onGlobalMuteStateChanged`.
- Камера/экран: `VOICE_MODE_CAMERA_ENABLED/DENIED/AUTHORIZED/TAPPED/FLIPPED`,
  `EnableCameraException`, `VoiceCaptureSource.Camera` / `VoiceCaptureSource.None`,
  `GrokVoiceCameraConfig(frameUploadIntervalMs=…)`, `VOICE_MODE_SCREEN_SHARE_TAPPED`,
  `ANDROID_VOICE_CAMERA_CONFIG`, `ANDROID_VOICE_ATTACHMENTS_LIMIT`.
- Аудио-маршрут: `OutputDeviceInfo(available=…)`, `OutputDeviceInfo$Device`,
  `selectOutputDevice`, `setInputRoute`, `setAudioRoute`, `resumeAudioFocus`,
  `Speaker`, `wired_headset`, `maybeSwitchToSpeakerOnCallStart`,
  `isStreamMute`, `VOICE_MODE_FFT_BARS` (`ANDROID_VOICE_FFT_BARS_DISABLED`).
- Liveness/anti-fraud: `ANDROID_VOICE_LIVENESS_CONFIG`, `mintVoiceCallSecret`,
  «Voice stream mute state unavailable».

**Как реализуем у себя.**
- `AndroidManifest`: `RECORD_AUDIO`, `CAMERA`, `MODIFY_AUDIO_SETTINGS`,
  `FOREGROUND_SERVICE_MICROPHONE`; runtime-запрос с плейсхолдером-заглушкой
  (аналог `visibleVoiceModePermissionNudge`), отдельный экран «Нужен микрофон»
  со ссылкой в настройки при отказе.
- Mute — флаг в `VoiceService` (остановка захвата, но не разрыв сессии);
  deafen — остановка воспроизведения TTS.
- Аудио-роутинг: `AudioManager` + `setCommunicationDevice`/`setSpeakerphoneOn`,
  отображение текущего устройства (спикер/гарнитура/Bluetooth).
- Камера и screen-share — **откладываем** (T4.8 опирается на голос; camera-модуль
  в Imagine, см. `features/imagine.md`).

**Как отображается у пользователя.** Первый вход в голосовой режим — модалка
«Разрешить доступ к микрофону?» («Без него режим разговора не работает»). В сессии —
иконки: микрофон с зачёркиванием при mute, динамик при deafen, индикатор
«Спикер / Наушники / BT». При отказе — упорный баннер с кнопкой «Открыть настройки».

**Задача todo.md.** T4.8, T3.7.

---

## 6. Субтитры, транскрипты, голосовые заметки

**Что в Grok.**
- Живой транскрипт: `awaitingTranscript`, `liveTranscript`, `transcript`,
  `transcriptionText`, `lastUserTranscriptionAt`, `subtitle`,
  `GrokBotTranscriptSnapshots`, `GROK_BOT_TRANSCRIPT_OPENED`,
  `GROK_BOT_TRANSCRIPT_PAGE_LOADED`, `BOT_TRANSCRIPT_LOAD_FAILED`,
  «Transcript snapshot unreadable; opening without one»,
  «Saved transcript index read/write failed…».
- Ответы ассистента тоже транскрибируются: `enable_markdown_transcript=true`
  (строка запроса TTS `:349346`).
- Заметки/мемо: `GrokBotVoiceMemo(entryId=…)`, `GrokBotVoiceMemoPlayback(entryId=…)`,
  `GrokBotVoiceMemoPlayer`, `OnVoiceMemoSeeked(memo=…)`,
  `OnVoiceMemoSpeedCycled(memo=…)`, `OnVoiceMemoToggled(memo=…)`,
  `BOT_VOICE_MEMO_SPEED`, `VoiceCallFeedback`, `SandVoiceCallTurn(atMs=…)`,
  `SandVoiceCallEvent(atMs=…)`, `SandVoiceCallConversation(events=…)`.
- Мультиязычность субтитров: в WebView-рантайме есть детектор CJK (`detect` ja/ko/zh-TW/zh-CN)
  — то есть субтитры адаптируются под язык.

**Как реализуем у себя.**
- Субтитры в `VoiceScreen`: два «строка-роля» блока — пользователь (снизу) и
  ассистент (сверху), с автопрокруткой и затуханием старых строк.
- Сохранение: при завершении голосовой сессии писать транскрипт как
  `Message` в активный чат (`role=user/assistant`, `source="voice"`) —
  так сессия становится историей.
- Голосовые заметки (memo) — отдельная сущность в `core/src/models.rs`
  (`VoiceMemo { id, chat_id, audio_file, transcript, duration_ms, speed }`),
  хранение аудио в `filesDir/voice/`, плеер с изменением скорости.

**Как отображается у пользователя.** Во время разговора — «субтитры»:
крупный полупрозрачный текст реплики. После — в истории чата появляются сообщения
с пометкой «🎙 голос»; долгий тап — «Сохранить как заметку» → в списке
«Голосовые заметки» (плеер 1.0×/1.5×/2×, перемотка).

**Задача todo.md.** T4.8, T3.10 (источник `source="voice"` в сообщениях).

---

## 7. Голосовые инструменты и звонки между ботами

**Что в Grok.**
- Инструменты в голосе: `AddCalendarEventTool`, `ComposeEmailTool`,
  `SetFlashTool` (фонарик), `StartNavigationTool`, `SetVoiceTool`,
  `SetVoiceSpeedTool` (`ai.x.grok.voice.tools.*`), `VoiceToolRouter`.
- Голосовые звонки бот↔бот / бот↔пользователь: `VoiceCall(kind=…)`,
  `ArgsGetVoiceCall(callId=…)`, `ArgsMintVoiceCallSecret(model=…)`,
  `ArgsRecordVoiceCall(record=…)`, `ArgsSetVoiceCallPresence(acceptsOverheard=…)`,
  `VoiceCallHandoff(fromAgentName=…)`, `VoiceCallOpened(entry=…)`,
  `VoiceCallDismissed`, `SandVoiceCallSummary(agentRequestId=…)`,
  `SandVoiceCallToolCall(argumentsJson=…)`, `SandVoiceCallNudge(answer=…)`,
  `mintVoiceCallSecret`.
- Лимиты: `VOICE_RATE_LIMIT_HIT`, `voice_rate_limited`, `VoiceRateLimit`,
  `VoiceLimitException`, `voice_usage_limit`,
  `android_voice_usage_limit_upsell_enabled`, `ANDROID_VOICE_LIVENESS_CONFIG`.

**Как реализуем у себя.**
- Инструменты: расширить `core/src/tools.rs` (T3.3) — калькулятор, погода-тайлы,
  навигация (deep-link `geo:`), фонарик (`setTorchMode`), «напомнить»;
  в голосовом режиме они вызываются теми же тулами, что и в чате.
- Звонки бот↔бот: **не реализуем** (требует серверной telephony-инфраструктуры Grok);
  аналог — bot2bot-раннунды (T3.4) в текстовом виде.

**Как отображается у пользователя.** Во время сессии модель может сказать
«Поставил событие в календарь на 18:00» и показать плашку-инструмент
(«📅 Календарь · создано») под субтитрами. При превышении лимита — карточка
«Голосовой лимит исчерпан» с кнопкой «Продолжить текстом» (переход в чат).

**Задача todo.md.** T3.3, T4.8, T3.15, T6.12 (что вырезаем).

---

## 8. Что мы намеренно НЕ клонируем

| Grok | Почему не реализуем |
|---|---|
| SSO/аккаунты (`accounts.x.ai`, `Anonymous(anonId=…)`, `AnonAuthServiceImpl`) | У нас только API-ключи эндпоинтов (T6.12) |
| SuperGrok-подписки/пейволл (`SuperGrok(requiredTier=…)`, `IncreaseLimits`) | Нет платежей |
| Системный ассистент (`VoiceInteractionService`, `VOICE_DEEP_LINK`, `SHOW_SESSION`) | Требует системной роли ассистента и подписи OEM |
| Телефония (`VoiceTelecomManager`, `telecom_actions`) | Требует `MANAGE_OWN_CALLS`/`CAPTURE_AUDIO_OUTPUT` |
| Screen-share голоса | Сложный consent-флоу; отложено |
| Голосовые звонки между аккаунтами (`MintVoiceCallSecret`) | Нет серверной инфраструктуры |
| Камера в голосовом режиме | Отдельная фича Imagine/T4.9 |

---

## Чеклист: статус у нас → следующий шаг

- [ ] **STT (потоковый + батчевый)** — ❌ нет. **Шаг:** `core/src/voice.rs::SttClient`
      (WebSocket + fallback `/audio/transcriptions`), FFI `start_stt/push_audio/finish_stt`.
- [ ] **TTS / озвучка** — ❌ нет. **Шаг:** `TtsClient` + мини-плеер в чате (T4.2) и в
      голосовом экране.
- [ ] **Voice Mode (сессия)** — ❌ нет. **Шаг:** `VoiceService` (foreground + wakelock) +
      `VoiceScreen` с автоматом фаз `Idle→Connecting→Listening→Thinking→Speaking`.
- [ ] **Push-to-talk** — ❌. **Шаг:** режим по умолчанию + RMS-детект тишины
      (порог в настройках).
- [ ] **Голосовые личности** — ❌. **Шаг:** `Agent.voice_id/voice_speed`,
      `VoicePickerSheet`, превью-фраза при выборе.
- [ ] **Разрешения/mute/deafen/route** — ❌. **Шаг:** runtime-permission экран +
      иконки микрофона/динамика + `AudioManager`-роутинг.
- [ ] **Субтитры/транскрипт в чат** — ❌. **Шаг:** двустроковые субтитры + запись
      сообщений с `source="voice"`.
- [ ] **Голосовые заметки** — ❌. **Шаг:** `VoiceMemo` + плеер со скоростью.
- [ ] **Голосовые инструменты** — ❌. **Шаг:** расширение `tools.rs` (T3.3),
      плашка-инструмент в UI.
- [ ] **Лимиты голоса** — ❌. **Шаг:** карточка «лимит исчерпан» + «продолжить текстом».

**Итог по фиче:** голос — крупнейший новый модуль (и в Grok, и у нас). Порядок работ:
STT → TTS → текстовая сессия-дуплекс → UI-режим разговора → личности/субтитры.
Всё поверх эндпоинтов с `ModelKind::voice` (T1.2/T3.1/T3.7).