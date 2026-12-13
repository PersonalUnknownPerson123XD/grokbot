# Imagine: изображения и видео — Grok → GrokBot

Документ фичи **T6.8**. В `ai.x.grok` Imagine — это не «генератор картинок», а целая
медиа-студия: лента результатов, холст (canvas), шаблоны-пайплайны, референсы,
редактирование (region/draw/palette), видео (t2v/i2v/r2v/extend), музыка, дизайн
голоса, библиотека с коллекциями/тегами, шаринг с аудиторией и возрастной контроль.
Пакет: `ai.x.grok.image.*`.

Улики — `all_strings.txt` (ссылки `:NNNN`).

**Ссылки на наш код:** `core/src/models.rs` (планируется `ImagineJob`, `ImagineAsset`) ·
`core/src/net.rs` · `core/src/ffi.rs` · `core/src/tools.rs` ·
`android/app/src/main/java/ai/grokbot/app/ui/screens/*.kt`.

---

## 1. Режимы генерации (единая модель запроса)

**Что в Grok.** Протокольный union режимов (`all_strings.txt:592041`):
`text_to_image | image_to_image | text_to_video | image_to_video |
reference_to_video | video_extension | template`.
Плюс настройки качества: `Imagine480p`, `Imagine720p`, `Imagine6SecondVideo`,
`Imagine30SecondVideo`, `Imagine20xMoreUsageFast`, `ImagineHighUsageFast`,
`ImagineBasicCreation`, `ImagineStunningCreation`, `ImagineStunningCreationHd`,
`ImagineStunningCreationFullHd`, `ImagineFeatureQuota(available=…)`,
`ImageResolutionConfig(selectedOption=…)`, `ImageResolutionOption(displayName=…)`,
`AspectRatio(width=…)`, `maxResolution`, `imageGenResolutionPro`,
`imageEditResolution`, `resolutionConfigByKind`, `durationConfigByKind`.

**Как реализуем у себя.**
- `core/src/models.rs`: `MediaGenKind` (`text_to_image|image_to_image|text_to_video|
  image_to_video|reference_to_video|video_extension|template`),
  `ImagineRequest { kind, prompt, refs: Vec<MediaRef>, aspect, resolution, duration,
  model: ModelRef (kind=image|video) }`.
- `core/src/ffi.rs`: `Core::imagine_generate(req, listener) -> job_id` — создаёт задачу
  (`ImagineJob { id, status, assets: Vec<String>, error }`) и запускает её в
  `runtime::runtime()` (как `orchestrator::spawn_task`), стриминг прогресса через
  callback `ImagineEvents { on_progress(job_id, pct), on_asset(job_id, path),
  on_error(...) }`.
- Транспорт: OpenAI-совместимые `/images/generations` и `/images/edits`
  (`response_format=b64_json` / `url`), плюс видео-эндпоинты провайдера
  (`ModelKind::video`, T3.9). Для провайдеров без видео — явная ошибка
  «эндпоинт не поддерживает video».

**Как отображается у пользователя.** Экран Imagine: крупное поле промпта, панель
параметров (соотношение сторон, разрешение, длительность/секунды, число результатов),
кнопка «Создать». Ниже — сетка результатов (2 колонки на телефоне), элементы
появляются по мере готовности с прогресс-кольцом.

**Задача todo.md.** T3.8, T3.9, T4.9, T1.2 (image/video-эндпоинты), T5.2.

---

## 2. Промпт: улучшение, «думать harder», пресеты подписей

**Что в Grok.**
- Prompt-enhancer: `ImaginePromptEnhancer`, `ImaginePromptEnhanceController`,
  `IMAGINE_ENHANCE_PROMPT_CLICKED`, `IMAGINE_ENHANCE_PROMPT_SUCCEEDED`,
  `IMAGINE_ENHANCE_PROMPT_CANCELLED`, `_REVERTED`, `PromptEnhanceFailedException`,
  «I don't like this story, add formatting».
- «Think harder» для медиа: `ANDROID_IMAGINE_THINK_HARDER`,
  `IMAGINE_AGENT_THINK_HARDER_CLICKED`, `IMAGINE_AGENT_MODE_MESSAGE_SENT`.
- Подписи/описания: `ImagineAudioConsent`, `ImagineCaption`, `IMAGINE_CAPTION_VIDEO_*`
  (`START`, `FIRST_CHUNK`, `COMPLETED`, `FAILED`, `CLICKED`),
  `ANDROID_IMAGINE_CAPTION_PRESETS`, `captionPresets`, `captionVideo…`,
  `ImagineAgentChat`, `ImagineAgentRequestOptions(imageGenerationCount=1,
  enableWatermark=…)`.
- Упоминания/имена: `ANDROID_IMAGINE_PROMPT_MENTION_NAMES`,
  `ANDROID_IMAGINE_VIDEO_ENHANCE_PROMPT`.

**Как реализуем у себя.**
- «Улучшить промпт» — кнопка ✨ рядом с полем: отдельный не-стримовый запрос к
  text-модели агента («перепиши промпт для генератора изображений, до 80 слов,
  добавь детали композиции/света/стиля»), результат подставляет в поле с возможностью
  откат («Вернуть исходный» — аналог `ENHANCE_PROMPT_REVERTED`).
- «Думать harder» — пресет промпта: расширенный системный префикс (детализация стиля,
  отказ от типичных шаблонов).
- Подписи к готовым медиа — отдельный режим: выделить ассет → «Описать» → text-модель.

**Как отображается у пользователя.** Рядом с полем промпта иконка ✨; во время
улучшения — shimmer в поле и «Отмена». После — snackbar «Промпт улучшен · Вернуть».
Под каждым результатом — кнопка «i» с метаданными (промпт, модель, сид).

**Задача todo.md.** T4.9, T3.11 (пресеты кастомизации), T4.2 (общий движок промпта).

---

## 3. Шаблоны и пайплайны

**Что в Grok.** `ImagineTemplate(id=…)`, `ImagineTemplate.PipelineOutputMediaType`,
`UnsupportedImagineTemplateException`, `ANDROID_IMAGINE_AGENT_TEMPLATES`,
`ANDROID_IMAGINE_PIPELINE_TEMPLATES_ENABLED`, `/grok_api.Media/RunTemplatePipeline`,
`ImagineProgress(jobId=…)`, `ImagineResult(jobId=…)`,
`imagine_template_generation_started/completed/error/cancelled`,
`imagine_template_detail_shown`, `image_template_clicked`, `image_template_photo_picked`,
`openTemplateDetail(ImagineTemplate)`, `ANDROID_IMAGINE_TURN_MANAGER`,
`ANDROID_IMAGINE_TURN_ADOPTION`.

**Как реализуем у себя.** Шаблон = JSON-пресет («пайплайн»): имя, превью-картинка,
`kind` + набор шагов (генерация → апскейл → i2v → добавить музыку), дефолтные
параметры и промпт-заготовка. Хранилище: `filesDir/imagine/templates/*.json`
(импорт/экспорт, T3.14). Запуск — `Core::run_template(template_id, inputs)`.

**Как отображается у пользователя.** На экране Imagine — горизонтальная лента
шаблонов-плиток («Аватар в стиле аниме», «Логотип», «Видео 6 c»); тап → экран шаблона
с описанием, списком требуемых входов (например, «загрузите фото») и кнопкой «Запустить».
Прогресс многошагового пайплайна — вертикальные шаги с галочками.

**Задача todo.md.** T4.9, T3.14, T3.8.

---

## 4. Референсы (i2i, multi-ref, R2V)

**Что в Grok.**
- Сущности: `ImagineSavedReference(id=…)`, `ImagineSavedReferenceRepository`,
  `ImagineReferencePickerUiState(isVisible=…)`, `ImagineReferenceEditorUiState(name=…)`,
  `ImagineReferenceEditorArgs.Create` / `.Edit`, `attachSavedReference`,
  `selectReference`, `editReference`, `deleteReference`,
  `ImagineSelfUpload`, `ImagineUploadedFile(id=…)`, `ImagineImageUploadRepository`.
- Лимиты/ошибки: `TooManyReferencesException` («Too many references»),
  `InputMediaNotFoundException` («Input media not found»),
  «Only ImageEdit, MultiRefVideoGen and TemplatePipeline allow multiple source images»,
  `ANDROID_IMAGINE_MULTI_REF_IMAGE_GENERATION`, `multi_ref_batch_size`,
  `isMultiRefImageEdit`, `MultiReferenceEdit(referenceImagePostId=…)`.
- Reference-to-video: `ANDROID_IMAGINE_R2V`, `R2VideoGen(prompt=…)`,
  `PostUploadAction.R2VideoGen`, `reference_to_video`, `ANDROID_IMAGINE_I2V_REFERENCE_MODE_ENABLED`,
  `ANDROID_IMAGINE_MEDIA_REFERENCE_CONFIG`.
- Ключевые кадры: `ImagineKeyframePin(assetId=…)`.

**Как реализуем у себя.**
- `core/src/models.rs`: `SavedReference { id, name, file_path, thumb_path, tags }` +
  привязка к чату/агенту (общая библиотека референсов).
- `Core::attach_reference(reference_id, job)` — сборка multipart-запроса
  (`/images/edits` с `image[]`/`mask`), либо `image_url` как data-URI.
- Ограничения: константы `MAX_REFERENCES` (по умолчанию 3–5), понятная ошибка
  при превышении (аналог `TooManyReferencesException`).

**Как отображается у пользователя.** Кнопка «+ Референс» → лист с вкладками
«Недавние изображения / Галерея / Референсы / Загрузить». В рамках задачи референсы —
чипы с миниатюрами, порядок важен (номер на чипе), «×» для удаления.
Для видео — отдельно «Первый кадр» / «Последний кадр» (keyframe pin).

**Задача todo.md.** T4.9, T3.8, T3.9.

---

## 5. Инструменты редактирования изображений

**Что в Grok.** `ImagineImageToolsState(mode=…)`, `ANDROID_IMAGINE_IMAGE_TOOLS`,
`ImageEditConfig(imageResolutionConfig=…)`, `ImagineDrawEdit(styleId=…)`,
`ImagineDrawStyle(id=…)`, `ImagineDrawUpload(file=…)`, «Draw base image has no pixels»,
«Failed to decode draw base image», «Failed to load latest image»,
`ANDROID_IMAGINE_REGION_EDIT_ENABLED`, `ImaginePaletteExtractor`,
`IMAGINE_COLOR_PALETTE_APPLIED`, `imagine_color_palette_applied`,
`ImaginePalettePreset(id=…)`, `GrokMermaidPalette` (палитра тем),
`ImagineSegment(name=…)`, `ImagineSegmentRepository`, «No image refs for redo»,
`ANDROID_IMAGINE_X_REPLY_ENABLED`, «Animate this image» (`:349553`),
«Extend this video» (`:351386`), «Generate a video» (`:352000`),
`ImagineErrorCopy(moderated=…)`.

**Как реализуем у себя.**
- «Закрасить/removal»: маска (Lasso/кисть) → `/images/edits` с `mask`
  (inpaint). «Заменить фон» — отдельный пресет инструкции inpaint.
- «Рисование» (draw): канвас поверх изображения → стиль-фильтр → `image_to_image`.
- «Палитра»: извлечение доминирующих цветов (аналог `PaletteExtractor`) + применение
  пресета палитры к промпту («в тёплых тонах, палитра #AABBCC…»).
- «Сегменты»: именованные части изображения для точечного редактирования
  (в MVP — маска + bounding-box).
- «Анимировать» (i2v) и «Продолжить видео» — кнопки под каждым ассетом.

**Как отображается у пользователя.** Открытие ассета → панель инструментов:
«Закрасить», «Заменить фон», «Рисовать», «Палитра», «Апскейл», «Анимировать»,
«Поделиться». Закрашивание — полноэкранный канвас с кисточкой, размером кисти и
ластиком; предпросмотр «до/после» слайдером; кнопка «Применить» → новый вариант
(исходный не теряется, версии хранятся в ленте чата).

**Задача todo.md.** T4.9, T3.8.

---

## 6. Видео: генерация, апскейл, музыка, продление

**Что в Grok.**
- Генерация: `text_to_video/image_to_video/reference_to_video/video_extension`,
  `ImagineMultiSceneVideos`, `ImagineShortVideos`, `Imagine480p`, `Imagine720p`,
  `Imagine6SecondVideo`, `Imagine30SecondVideo`, `ANDROID_MEDIA_GEN_VIDEO_CONFIG`,
  `durationConfigByKind`, `CHAT_VIDEO_SKILL_DURATION/RESOLUTION/ASPECT_RATIO`,
  `ANDROID_IMAGINE_VIDEO_ENHANCE_PROMPT`, `Null defaultVideoProfile`,
  «Null videoProfiles», `GrokVideoPlayerImpl`, `Using fallback VIDEO bitrate`.
- Апскейл: `ANDROID_IMAGINE_VIDEO_UPSCALE`, `image_feed_video_upscale_clicked/success/fail`,
  «Upgrade to SuperGrok Heavy or free up space to keep generating.»
- Продление: `ANDROID_IMAGINE_EXTEND_VIDEO`, `video_extension`, «Canvas videos cannot be redone».
- Музыка: `AddMusicToVideoRequest{}`, `AddMusicToVideoFailed`,
  `ANDROID_IMAGINE_MUSIC_OVERLAY_ENABLED`, `ANDROID_IMAGINE_MUSIC_GENERATION_ENABLED`,
  `ImagineGeneratedMusic(assetId=…)`, `ImagineAudioWaveformRepo`, `ImagineAudioConsent`.
- Прогресс/возобновление: `ImagineProgress(jobId=…)`, `ImagineResult(jobId=…)`,
  `ImagineResumePlanner`, `ANDROID_IMAGINE_RESUME_IMAGE_GEN`,
  `ANDROID_IMAGINE_VIDEO_RECONNECT`, `resumeImagineConversation`,
  `ANDROID_IMAGINE_TRANSIENT_WORKER_ANALYTICS`,
  `IMAGINE_TRANSIENT_WORKER_ENQUEUED`, `ImagineNotConnectedException`.
- Аудио-переключатель: `ANDROID_IMAGINE_VIDEO_AUDIO_TOGGLE_ENABLED`.

**Как реализуем у себя.** Задача `ImagineJob` с полем `progress` (оцениваем по
времени/статусу провайдера, либо через webhook/поллинг), кнопка «Отменить»
(`ConcurrencyLimitException`, `IMAGINE_AGENT_MODE_GENERATION_CANCEL`),
«возобновление» — ре-коннект задачи после сворачивания приложения
(`VideoReconnect` = пересоздание job с тем же запросом). Музыка/озвучка — отдельный
шаг пайплайна после генерации видео.

**Как отображается у пользователя.** Плейсхолдер с прогресс-кольцом и статусом
«Генерация видео… 45%»; готовое видео — автоплей в ленте (без звука), плеер с
таймлайном в фулскрине; кнопки «Апскейл», «Добавить музыку», «Продолжить +5 c».
При уходе в фон — уведомление «Видео готово» (`ANDROID_IMAGINE_VIDEO_READY_LOCAL_NOTIFICATION`).

**Задача todo.md.** T3.9, T4.10, T4.13 (уведомления), T3.8.

---

## 7. Лента результатов, библиотека, коллекции, теги

**Что в Grok.**
- Лента: `ImagineFeed(imageGen=…)`, `ImagineTabContent`, `FocusHighlightContainerElement(containerKey=imagine-feed-grid)`,
  `ANDROID_IMAGINE_GALLERY_IN_FEED_ENABLED`, `ImagineLastGeneration`,
  `ANDROID_IMAGINE_LIGHTBOX_HEADER_SPEEDOMETER`, `ANDROID_IMAGINE_AGENT_LIGHTBOX`,
  `ANDROID_IMAGINE_LIGHTBOX_SURVEY`, `ImagineSingleMediaPager`,
  `ANDROID_IMAGINE_LIBRARY_SEARCH`, `ImagineRecentImagesRepository`,
  `ImagineRecentImage(id=…)`, `ANDROID_IMAGINE_RECENT_IMAGES_PICKER_ENABLED`,
  `ImagineAudioRecentsPage/Pager`, `ImagineRecentAudio(id=…)`.
- Массовые операции: `IMAGINE_BULK_DELETE`, `IMAGINE_BULK_DOWNLOAD`,
  `IMAGINE_BULK_SHARE`, `IMAGINE_BULK_MANAGE_TAGS`, `IMAGINE_BULK_TAG_ADDED/CREATE/REMOVE/TOGGLED`,
  `IMAGINE_BULK_REMOVE_FROM_FAVORITES`, `DELETE_ALL_IMAGINE_POSTS(_PRESSED/_ERROR)`,
  `ShowDeleteAllImagineMediaPrompt`, `ImagineConnection`, `ImagineConversation`,
  `IMAGINE_CONVERSATION_DELETED/STARTED/FAILED`, `HydratedImagineConversation(container=…)`,
  `ANDROID_IMAGINE_TREAT_WORKSPACE_CONVERSATION_AS_CANVAS`.
- Коллекции/шаринг: `ANDROID_IMAGINE_V2_COLLECTIONS`, `AssetCollection{}`,
  `AssetCollectionItem{}`, `AddAssetsToCollectionRequest{}`, `ImagineShareAudience`,
  `ImagineShareMember(userId=…)`, `ImagineSharePicker`, `ImagineShareResult(rootAssetId=…)`,
  `ANDROID_IMAGINE_SHARE_AUDIENCE_ENABLED`, `MediaShareDestination.ShareLink`,
  `AskToShareAssetRequest{}`, `AssetAccessRequest{}`, `AssetAccessDeniedException`.
- Хранилище: `ImagineStorageError`, `StorageExhaustedException`,
  `ANDROID_IMAGINE_STORAGE_EXHAUSTED_VIEW_ENABLED`, `ANDROID_IMAGINE_FREE_PAGE_SIZE_RESTRICTED`,
  `ImagineCredits`, `ImagineTrial`, `ImagineTrialCancellation`.

**Как реализуем у себя.**
- Локальное хранилище: `filesDir/imagine/assets/<id>.png|mp4` + индекс в
  `state.json` (`ImagineAsset { id, kind, path, prompt, model, created_at, chat_id,
  favorite, tags, parent_id (для redo), width/height, duration_ms }`) — T3.12.
- Библиотека: `ImagineLibraryScreen` — сетка, поиск по промпту/тегу, фильтры
  «все / изображения / видео / избранное», сортировка по дате.
- Коллекции: папки-теги («Работа», «Мемы»), множественный выбор
  (long-press) → нижняя панель «Удалить / Скачать / Поделиться / Теги».
- «Красное/redo»: у каждого ассета `parent_id`, в ленте чата — ветка
  «было → стало» (`No image refs for redo`).

**Как отображается у пользователя.** Вкладка «Imagine» с сеткой 2 колонки; тап —
лайтбокс (свайп между медиа, зум, метаданные, кнопки действий). Долгий тап —
режим множественного выбора со счётчиком. Отдельный экран «Библиотека» с поиском.
Переполнение хранилища — экран «Освободите место» с размером кэша и кнопкой очистки.

**Задача todo.md.** T3.8, T4.9, T3.12, T3.13 (проекты как группировка).

---

## 8. Сохранение, шаринг, водяной знак, X-реплаи

**Что в Grok.** `ImagineExport`/`MediaExportException`, `FileDownloadConfirmed(media=…)`,
`IMAGINE_BULK_DOWNLOAD`, `DownloadManager`, `ImagineShareAudience`,
`ImagineSharePicker`, `ANDROID_IMAGINE_SHARE_AUDIENCE_ENABLED`,
`ImagineShareResult(rootAssetId=…)`, `ANDROID_IMAGINE_X_REPLY_ENABLED`,
`ANDROID_IMAGINE_X_REPLY_GENERATED_WITH_GROK_ENABLED`,
`ANDROID_IMAGINE_X_REPLY_IN_SHARE_SHEET`, `watermarkEnabled`, `watermarkPref`,
`ANDROID_IMAGINE_WATERMARK_SETTING_ENABLED`, `imagine_watermark_enabled`,
`watermark_notice_dismissed`, `IMAGINE_ACCESS_REQUEST_ASKED/RESOLVED`,
`ANDROID_IMAGINE_SUPERGROK_REQUIRED`, `ANDROID_IMAGINE_RATE_LIMIT_PAYWALL`,
`UKContentRestrictionException`, `ANDROID_IMAGINE_UK_CONTENT_RESTRICTION`,
`ANDROID_IMAGINE_CONTENT_COPYRIGHTED_MESSAGE`,
`ANDROID_IMAGINE_CONTENT_COPYRIGHTED_TOAST_ENABLED`.

**Как реализуем у себя.**
- Сохранение: `MediaStore.Images/Video` (API 29+ без `WRITE_EXTERNAL_STORAGE`) —
  «Сохранить в галерею», прогресс в уведомлении; кнопка «Поделиться» →
  `FileProvider` + `ACTION_SEND`.
- Шаринг по ссылке/аудитории — **не реализуем** (нет сервера и аккаунтов);
  вместо этого «поделиться файлом» + «экспорт в Markdown/JSON» истории.
- Водяной знак: настройка «Добавлять отметку GrokBot» — рисуем мелкий текст/лого
  в углу при сохранении/шеринге (аналог `watermarkSetting`), с возможностью отключить.
- Блокировки контента: при ошибке провайдера (`content_moderated`,
  `content_policy_violation`) показываем карточку с причиной и кнопками
  «Изменить промпт» / «Понятно» (`ImagineErrorCopy(moderated=…)`).

**Как отображается у пользователя.** Лист действий ассета: «Сохранить», «Поделиться»,
«Скопировать промпт», «Повторить (redo)», «Удалить». После сохранения — снекбар
«Сохранено в Галерею/DCIM/GrokBot». При модерации — плашка «Изображение заблокировано
политикой контента» + предложение переформулировать.

**Задача todo.md.** T4.9, T3.8, T6.12 (что не реализуем).

---

## 9. Квоты, лимиты, «спидометр»

**Что в Grok.** `ImagineQuotaSnapshot(image=…)`, `ImagineQuotaInfo{}`,
`GetImagineQuotaInfoRequest{}`, `ImagineUsageDetails{}`, `ImagineCredits`,
`ImagineFeatureQuota(available=…)`, `ImagineQuotaWarning(feature=…)`,
`IMAGINE_QUOTA_LIMIT_REACHED_SHOWN`, `IMAGINE_QUOTA_WARNING_SHOWN`,
`IMAGINE_QUOTA_SPEEDOMETER_SHOWN/TAPPED`, `IMAGINE_QUOTA_SPEEDOMETER_SWITCH_RESOLUTION_TAPPED`,
`_SWITCH_TO_6S_TAPPED`, `IMAGINE_QUOTA_SPEEDOMETER_UPGRADE_TAPPED`,
`IMAGINE_QUOTA_NOTIFY_ME_TAPPED`, `IMAGINE_QUOTA_RESET_WORKER_TRIGGERED/FINISHED`,
`ANDROID_IMAGINE_QUOTA_RESET_NOTIFICATION`, `ANDROID_IMAGINE_LIST_RESOURCE_EXHAUSTED_RETRY_DELAY_MS`,
`ANDROID_IMAGINE_TOKEN_SPEND_CONFIG`, `UsagePoolExhaustedException`,
`ConcurrencyLimitException`, `RateLimitedException`,
`ImagineFewCreationsPerDay`, `ImagineBasicCreation`, `ANDROID_IMAGINE_USAGE_LIMIT_UNVEIL`,
`ANDROID_IMAGINE_USAGE_LIMIT_UPSELL_ENABLED`,
`ANDROID_IMAGINE_USAGE_SPEEDOMETER_REFRESH_ENABLED`,
`imagine_usage_limit_cta_tapped/shown/unveiled`,
`ANDROID_IMAGINE_HEAVY_USERS_ONE_TIME_MIGRATION_TO_720P`.

**Как реализуем у себя.**
- Локальный счётчик на «период» (сутки): сколько генераций сделано с каждого
  эндпоинта (по `ModelKind::image/video`), лимит — настраиваемый в Settings
  («предупреждать после N генераций/сутки»), сброс по локальной дате.
- «Спидометр» = наш индикатор оставшейся квоты в топбаре Imagine
  (`N / лимит`), тап → лист с пояснением и кнопкой «Сменить эндпоинт»
  (фолбэк T5.4) или «Подождать».
- Реальные 429/квоты провайдера: маппинг в `CoreError` + карточка
  «Провайдер вернул лимит: … · повторить через …» (ретрай с `Retry-After`).

**Как отображается у пользователя.** В топбаре — мини-индикатор «⚡ 7/20 сегодня»;
при подходе к лимиту — предупреждающий баннер; при исчерпании — модалка
«Дневная квота исчерпана» с вариантами «Сменить эндпоинт», «Понятно».
Предложение «снизить разрешение до 480p, чтобы хватило квоты»
(аналог `SPEEDOMETER_SWITCH_RESOLUTION_TAPPED`).

**Задача todo.md.** T3.8, T3.15, T5.4, T4.9.

---

## 10. Возрастная проверка и контроль контента

**Что в Grok.**
- Флаги: `ANDROID_IMAGINE_VERIFIED_AGE_ENABLED`, `ANDROID_IMAGINE_MIN_AGE_CHECK`,
  `ANDROID_IMAGINE_ENABLE_NSFW_FOR_AGE_UNDEFINED`,
  `ANDROID_IMAGINE_UK_CONTENT_RESTRICTION`, `UKContentRestrictionException`,
  `isVerifiedAgeEnabled`, `isVerifiedAgeGateEnabled`, `isAgeGateShown`,
  `AgeVerificationRequirement(acceptableStatuses=…)`, `age_gate`,
  `DECLINED_AGE_GATE`, `left_during_age_gate`, `imagine_verified_age_continue_tapped`.
- selfie-верификация: `/grok_api.VerifiedAge/VerifiedAgeVerifySelfie`,
  `/grok_api.VerifiedAge/VerifiedAgePersonaStatus`,
  `VerifiedAgePersonaStatusRequest{}/Response{}`, `VerifiedAgeVerifySelfieRequest{}/Response{}`,
  `ai.x.grok.ageverification.impl.UnknownVerifiedAgeStatusException`,
  `image/verifiedage/SelfieDecodeException`, `SelfieAgeVerification`,
  `VerifiedAgeSheet`, `VerifiedAgeRetry`, `AgeVerificationSheet(source=…)`,
  `AgeVerificationRequired(retry=…)`, `AgeVerificationSuccess`,
  `AgeVerificationFinished`, `AgeVerificationFailureDialog(matureCheckFailure=…)`,
  `AgeVerificationYearSelected`, `OnSelfieCaptured(selfie=…)`,
  `OnSelfieCaptureFailed(selfie=…)`, `Selfie capture failed`,
  `Selfie verification failed`, `Selfie capture requested while the camera was not ready`,
  `SelfieDecodeException`, `imagineSelfieAgeVerification`, `isRemovingSelfie`,
  `SelfieRemoveConfirmed`, `SelfieRemoveFailed`, `SelfieRetried`, `SelfieSaved`,
  `answerQuestionAfterAgeVerification`.
- «Age-gated» секции ленты: `image/api/error/AgeGatedSectionMissingException`,
  `ResendAgeGated(requestId=…)`, `feedSectionId`, `age_verification_continue_tapped`.
- Смежное — примерка одежды (try-on): `PutTryOnSelfie(imageDataUrl=…)`,
  `GrokBotTryOnSelfie(imageUrl=…)`, `TryOnSelfie(imageUrl=…)`,
  `ANDROID_SAND_SHOPPING_TRY_ON`, `OnTakeSelfieClicked`, `OnOpenSelfieSettings`,
  `SelfieSheetOpened(start=…)`, `deleteTryOnSelfie`, `putTryOnSelfie`,
  `ANDROID_BIRTHDAY_SCREEN_ENABLED`, `OnAgeVerificationYearSelected(birthday=…)`.

**Как реализуем у себя.**
- Локальный экран «Возрастная проверка»: ввод даты рождения + подтверждение
  («Мне 18+») → флаг `age_verified: bool` в `state.json` (без фото/себя, без
  внешних сервисов). Хранилище — обычный JSON, признак легко сбросить в настройках.
- Если age-gate не пройден — блокируем «взрослые» режимы/шаблоны и показываем
  пояснение; при ошибке модерации от провайдера — понятную карточку.
- Selfie/Persona-верификацию и try-on **не реализуем** (биометрия, PII, compliance);
  в документации это явно обозначено как вырезанное (T6.12).

**Как отображается у пользователя.** Перед первым использованием «взрослых» шаблонов —
модалка «Подтвердите возраст» (дата рождения + чекбокс). Далее — в настройках
строка «Возрастной контроль: подтверждён / не подтверждён» со сбросом.
При отказе провайдера по возрасту — карточка с причиной и кнопкой «Изменить промпт».

**Задача todo.md.** T4.9, T6.12 (security/compliance-границы), T4.12 (настройки).

---

## 11. Аудио внутри Imagine: музыка, дизайн голоса, «мой голос»

**Что в Grok.**
- Музыка: `ImagineAudioPicker`, `ImagineMusicPicker`, `ImagineAudioPickerTab`,
  `ImagineGeneratedMusic(assetId=…)`, `ImagineAudioRecentsPage/Pager`,
  `ImagineAudioWaveformRepo`, `ImagineAudioSamplesRepo`,
  `NoMusicRenderedException`, `AddMusicToVideoFailed`,
  `ANDROID_IMAGINE_MUSIC_GENERATION_ENABLED`, `ANDROID_IMAGINE_MUSIC_OVERLAY_ENABLED`,
  `ANDROID_IMAGINE_CUSTOM_AUDIO_ENABLED`, `ANDROID_IMAGINE_AUDIO_CONSENT_CONFIG`,
  `IMAGINE_AUDIO_CONSENT_SHOWN/ACCEPTED/DECLINED`, `imagine_audio_consent_version`.
- Дизайн голоса: `ImagineVoiceDesignController`, `ImagineVoicePreviewPlayer`,
  `ImagineVoiceSample(voiceId=…)`, `ImagineDesignedVoice(assetId=…)`,
  `ImagineMyVoice(displayName=…)`, `IMAGINE_VOICE_DESIGN_STARTED/SUCCEEDED/FAILED/
  CANCELLED/DISCARDED/PICKED`, `NoVoiceRenderedException`,
  `ANDROID_IMAGINE_VOICE_DESIGN_ENABLED`, `ANDROID_IMAGINE_VOICE_DESIGN_CONFIG`,
  `requestVoiceDelete`, `requestVoiceRename`, «Voice rate limit exceeded».

**Как реализуем у себя.** MVP: музыка и voice-design **не реализуем**
(нужны специализированные audio-модели; у нас `ModelKind::voice` — только TTS/STT).
Оставляем в UI «заглушки-фичи» с пояснением «доступно при подключении audio-эндпоинта»,
через `ModelKind` (T3.1) — когда появится supporting-эндпоинт.

**Как отображается у пользователя.** В ленте инструментов видео — «🎵 Добавить музыку»
(неактивно, с подсказкой). В голосовых настройках — «Мой голос: создать»
(неактивно).

**Задача todo.md.** T4.9, T3.1 (ModelKind::audio в перспективе), T6.12.

---

## 12. Сводная таблица

| Возможность Grok | У нас сейчас | План |
|---|---|---|
| t2i / i2i | ❌ | T3.8, T4.9 |
| t2v / i2v / r2v / extend | ❌ | T3.9, T4.10 |
| Шаблоны-пайплайны | ❌ | T3.14, T4.9 |
| Референсы (multi-ref) | ❌ | T3.8, T4.9 |
| Инструменты (inpaint/draw/palette) | ❌ | T4.9 |
| Апскейл / музыка | ❌ | T3.9 |
| Лента/лайтбокс | ❌ | T4.9 |
| Библиотека/коллекции/теги | ❌ | T3.12, T4.9 |
| Сохранение/шеринг файлом | ❌ | T4.9 |
| Квоты/спидометр | ❌ | T3.15, T5.4 |
| Возрастной контроль | ❌ | T4.9, T6.12 |
| Selfie-верификация, try-on, X-share, share-link | ❌ (вырезано) | T6.12 |

---

## Чеклист: статус у нас → следующий шаг

- [ ] **Режимы генерации (t2i/i2i/t2v/i2v/r2v/extend/template)** — ❌. **Шаг:**
      `MediaGenKind` + `ImagineJob` в `models.rs`, `Core::imagine_generate` в `ffi.rs`.
- [ ] **Стрим прогресса/отмена** — ❌. **Шаг:** `ImagineEvents` callback,
      `JobHandle::cancel`, уведомление «готово» (T4.13).
- [ ] **Промпт-энхансер / «думать harder»** — ❌. **Шаг:** не-стримовый запрос к
      text-модели + кнопка ✨ в `ImagineScreen`.
- [ ] **Шаблоны/пайплайны** — ❌. **Шаг:** JSON-шаблоны в `filesDir/imagine/templates`,
      UI-лента плиток, мультишаговый прогресс.
- [ ] **Референсы / multi-ref / R2V** — ❌. **Шаг:** `SavedReference` + пикер +
      multipart `/images/edits`.
- [ ] **Инструменты редактирования** — ❌. **Шаг:** маска (inpaint), draw-канвас,
      палитра, i2v «Анимировать».
- [ ] **Видео: апскейл/продление/музыка** — ❌. **Шаг:** шаги пайплайна после
      генерации; музыка — за заглушкой до audio-эндпоинта.
- [ ] **Лента/лайтбокс/библиотека** — ❌. **Шаг:** `ImagineLibraryScreen`
      (сетка, поиск, теги, множественный выбор).
- [ ] **Сохранение/шеринг/водяной знак** — ❌. **Шаг:** `MediaStore` +
      `FileProvider` + опциональный watermark.
- [ ] **Квоты/спидометр** — ❌. **Шаг:** локальный счётчик суток + индикатор
      + фолбэк на второй эндпоинт (T5.4).
- [ ] **Возрастной контроль** — ❌. **Шаг:** локальный экран «дата рождения + 18+»
      и гейтинг «взрослых» шаблонов.
- [ ] **Вырезано:** selfie/Persona-верификация, try-on, share-link/аудитория,
      X-реплаи, SuperGrok-апгрейды. **Шаг:** задокументировать в `features/security.md`
      (T6.12), чтобы не возвращались в backlog.

**Итог по фиче:** фокус — t2i/i2i + референсы + лента/библиотека + сохранение/шеринг
(T3.8/T4.9). Видео (T3.9) — вторым приоритетом. Всё аудио-и-социальное и
age-selfie — намеренно вне Scope.