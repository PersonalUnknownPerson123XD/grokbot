# Безопасность

> Задачи: **T6.12** (этот документ). Смежные: **T12** (шифрование ключей), T1.5 (экспорт/импорт), T4.12 (настройки), T0.2 (release-подпись), T7.2 (vault ботов), T7.9/T7.12 (вырезанные фичи).

Модель угроз проста: **самое ценное в приложении — API-ключи эндпоинтов** и пользовательские данные (чаты, память). Всё остальное (сеть, файлы) подчинено этим двум активам.

---

## 1. Где хранятся ключи: сейчас

```
context.filesDir/state.json          ← AppState целиком, ВКЛЮЧАЯ api_key (plaintext!)
```

- `core/src/store.rs:62-68` — `persist()` сериализует `AppState` в `to_vec_pretty` и атомарно пишет в `state.json`.
- `core/src/ffi.rs:154` — `Core::state_json()` отдаёт **весь** стор в виде текста (отладка/экспорт T1.5).
- `android/.../MainActivity.kt:22` — `Core(filesDir.absolutePath)`: каталог приватный для приложения, но доступен при root/`adb backup`/экспорте.

**Вывод: сейчас любой, кто получил файл (или вывод экспорта), получает ключи.**

---

## 2. План: EncryptedFile / Keystore (T12)

Вариант, сохраняющий архитектуру (ключи остаются данными Rust-стора, но шифруются на диске):

### 2.1 Рекомендуемая схема (Kotlin-сторона + прозрачный мост)
```
MainActivity:
  keyAlias = "grokbot_master"
  MasterKey(AES256_GCM) из androidx.security-crypto
  EncryptedFile(filesDir/keys.json, masterKey) — JSON {"endpoints": {"<id>": "<key>"}}
  keysProvider = object : KeyProvider {            // uniffi::export(callback_interface)
      override fun loadKeys(): Map<String, String> = keys.json (расшифровка)
      override fun saveKeys(map: Map<String, String>) = keys.json (шифрование)
  }
  Core(filesDir, keysProvider)
```

- `Core::new(files_dir: String, keys: Box<dyn KeyProvider>)` — реестр ключей вне `state.json`.
- `store.rs` пишет `state.json` **без** `api_key` (поле `api_key` → `#[serde(skip)]`; при загрузке ключи подтягиваются из провайдера в оперативную память; в кэше `RwLock<AppState>` ключи присутствуют для запросов).
- Резервный сценарий (если не хочем callback'ев): шифрование всего `state.json` файло-ключом из Keystore; минус — каждый `persist()` платит шифрованием и нет выборочной защиты.

### 2.2 Параметры
- `MasterKey` (AES-256-GCM), `KeyGenParameterSpec` `setUserAuthenticationRequired(false)` (иначе фоновые автоматизации T3.5 отваливаются), `setKeySize(256)`.
- `allowBackup=false` в манифесте + `android:dataExtractionRules` (Android 12+) — исключить `keys.json` из облачного бэкапа.
- `EncryptedFile` нельзя создать дважды для одного файла — использовать per-file instance.

---

## 3. Что вырезано относительно Grok

Основание: `REVERSE-ENGINEERING.md` (Firebase, Braze, Mixpanel, Intercom, Plaid, SSO `accounts.x.ai`). Решения фиксируем здесь:

| Убрано из Grok | Наш статус | Почему |
|---|---|---|
| SSO `accounts.x.ai` / OAuth `id_token` | **Не реализуем** — только API-ключи эндпоинтов | Нет аккаунтов = нет утечки токенов аккаунта |
| Платежи, подписки SuperGrok | Не реализуем | Нет платёжных данных в приложении |
| Plaid (банк-триггеры автоматизаций) | Заменено на «нет» (T7.9) | Максимально чувствительная категория; заменяем webhook/время |
| Firebase (Analytics/Crashlytics/Messaging) | Не реализуем (T7.12) | Телеметрия «чистая комната»; уведомления — локальные (T4.13) |
| Braze / Mixpanel / Intercom | Не реализуем | Аналитика/маркетинг — утечки поведения |
| Ably realtime | Не реализуем | Достаточно собственных WS к эндпоинтам |
| Обучение на данных / opt-in | Вырезано (T7.12) | Принципиально |
| Секреты ботов (`GrokBotAppSecrets…`) | Свой аналог — vault бота (T7.2) с тем же шифрованием, что и ключи эндпоинтов | Боты могут держать свои ключи инструментов |

Пер-фича-утверждение: **любая новая сетевая точка (новый kind, новый инструмент, webhook автоматизации) наследуют правила этого документа**: без ключей в URL-query, без логирования заголовков, https по умолчанию.

---

## 4. Угрозы и меры

| # | Угроза | Где проявляется | Мера |
|---|---|---|---|
| У1 | **Утечка ключа при экспорте конфига** (T1.5: JSON на первый экран + share) | `Core::state_json` / `AppViewModel.exportState` (экран настроек) | **Маскирование**: экспорт по умолчанию содержит `api_key: "••••••••sk-1234"` (последние 4 символа) + поле `api_key_present: true`; полный ключ — только при явном чекбоксе «включить ключи в экспорт» с предупреждением. Импорт: ключи из экспорта не восстанавливаются, поля пустые. |
| У2 | Показ ключа в UI | `EndpointDialog` (EndpointsScreen.kt:196-203): `OutlinedTextField` показывает текст | Ввод по умолчанию `VisualTransformation = PasswordVisualTransformation` + «глазик»; в списке — `LabeledText("Ключ", mask(ep.api_key))` (последние 4). Никогда не показывать в `state_json` в debug-экране (T4.12) без маскирования. |
| У3 | Root/бэкап достали `state.json`/`keys.json` | файлы в filesDir | T12 (шифрование) + `allowBackup=false` + `dataExtractionRules` |
| У4 | Ключ в логах/logcat | `CoreError` может содержать текст HTTP-ответа | `net.rs` при ошибках **резать** `authorization`/`api-key` заголовки; добавить `fn redact(s: &str)` для тел ошибок; не печатать URL с query-ключа |
| У5 | Cleartext-трафик | http-эндпоинт в heuristic (T1.4: локальный сервер) | `usesCleartextTraffic=false` + `network_security_config` с исключением только для явно помеченного `debug_local` эндпоинта; UI-предупреждение жёлтым |
| У6 | Скриншот с ключом | UI | `FLAG_SECURE` на экранах редакторов эндпоинтов (опц., настройка) |
| У7 | Перехват ключа злым инструментом | ключ уходит в Bearer к стороннему хосту | Предупреждение в UI при http/неизвестном домене (см. У5); ключи шифруются в транзите самим TLS |
| У8 | Фоновые задачи (автоматизации, T3.5) держат ключи в памяти | рантайм ядра | Не требовательны к аутентификации пользователя (иначе не работают); компенсация — T12 на диске |

Правило «красных линий» для код-ревью: **никакого `api_key` в открытом виде в новом экспорте/логе/UI** — только маска (`mask_key` в Kotlin + `redact` в Rust, единые тесты на T8.1).

---

## 5. Сетевые разрешения и manifest

Текущий `android/app/src/main/AndroidManifest.xml`:
- `uses-permission INTERNET` — **единственное** что нужно ядру и чату. Дополнительно появятся:
  - `RECORD_AUDIO` — голос T3.7 (Push-to-talk);
  - `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MICROPHONE` — сервис голоса T3.7;
  - `POST_NOTIFICATIONS` — уведомления T4.13.
  Больше ничего: **нет** чтения контактов/календаря/SMS/локации (phonehost-инструменты T7.8 — только opt-in пользователя через computer-agent/локальные тулы, не через Android-permission'ы).
- `android:allowBackup="true"` — **сменить на `false`** (или добавить `fullBackupContent`/`dataExtractionRules`, исключающие `*.json`), иначе `adb backup`/облако вынесут `state.json`.
- `usesCleartextTraffic` + `networkSecurityConfig` — по У5.
- `extractNativeLibs="false"` (есть) — ок; `.so` подписаны вместе с APK (T0.2/T9.1), проверка 16KB-align — T0.4.
- Webhook автоматизаций (T3.5): URL + signing-secret в настройках пользователя, HMAC-подпись запросов, исходящий трафик только от пользовательского действия.

---

## 6. Шаги реализации

| # | Задача | Действие |
|---|---|---|
| 1 | T12 | `KeyProvider` (callback) в `ffi.rs`, `Core::new(files_dir, keys)`, `#[serde(skip)]` для `api_key` в сторе; Kotlin: `EncryptedFile` + `MasterKey` |
| 2 | T4.12/T1.5 | Маскирование в UI (`mask_key`, `PasswordVisualTransformation`) и в экспорте (`state_json(masked: bool)`) |
| 3 | У4 | `redact()` для ошибок `net.rs` + тест «нет ключа в ошибке HTTP 500» |
| 4 | У5 | `network_security_config` + предупреждение в эндпоинт-диалоге |
| 5 | У3 | Манифест: `allowBackup=false`, `dataExtractionRules` |
| 6 | T7.2 | Vault ботов — тем же механизмом, что и ключи |
| 7 | T0.2/T9.1 | Release-keystore: ключи подписи **не** в репозитории (T0.5 `.gitignore`) |

## 7. Критерий готовности

- [ ] `grep -r "<часть-ключа>" filesDir/state.json` → пусто: ключи только в `keys.json` (шифр) / в памяти.
- [ ] Экспорт конфига (T1.5) по умолчанию маскирован; полный ключ — только по явному чекбоксу; тест на round-trip импорт без ключей.
- [ ] UI: ключ скрыт в списке и в редакторе (глазик — опционально).
- [ ] Сообщения об ошибках сети/API не содержат `Authorization`/ключей (T8.1 тест).
- [ ] Манифест: `INTERNET` + только перечисленные разрешения; `allowBackup=false`; cleartext запрещён (кроме opt-in debug).
- [ ] `REVERSE-ENGINEERING.md`-список вырезанных фич (SSO/Plaid/Firebase/Braze/Mixpanel/Intercom/Ably/Plaid-триггеры/обучение) подтверждён код-ревью: ни одного зависимого SDK/URL в коде и манифесте.