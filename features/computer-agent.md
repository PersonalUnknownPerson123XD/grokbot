# Фича: компьютер-агент (Computer / Build)

Задачи: **T3.6**, **T4.7**. Смежные: bots.md §21 (бот → компьютер, VNC, Take control),
imagine.md (медиа-генерация), endpoints.md (kind=computer).

## Что в Grok

- `https://computer-hub.grok.com/` — облачный «компьютер» для агента;
- VNC-клиент в assets (`assets/vnc/`) и строки «Take control», `computer-hub`;
- Бот может управлять «телефоном-хостом» (`bots/phonehost`, Google Home/Calendar/Contacts).

## Что реализуем у себя (по требованиям проекта)

Три транспорта компьютер-агента, **без облака Grok** — целиком на стороне пользователя:

| Транспорт | Назначение | Статус |
|---|---|---|
| **CDP** (Chrome DevTools Protocol, `ws://host:9222/devtools/page/ID`) | управление браузером: навигация, клики, ввод, скриншоты | ✅ фаза 1 (ядра + UI) |
| **VNC** (`vnc://host:5900`) | удалённый рабочий стол (RFB) | ⚠️ рукопожатие; декодер кадров — фаза 2 |
| **SSH** (`ssh://user@host:22`) | выполнение команд на сервере | ⚠️ проба баннера; команды — фаза 3 |

## Реализация (ядро)

`core/src/computer.rs`:

- `CdpClient` — WebSocket-клиент (tokio-tungstenite) с числовыми `id`-командами:
  `Page.enable`, `Page.navigate`, `Page.captureScreenshot` (→ base64 PNG),
  `Input.dispatchMouseEvent` (click), `Input.insertText` (текст),
  `Input.dispatchKeyEvent` (клавиши).
- `ComputerSessionStore` — держит активную сессию (`Arc<CdpClient>`) в объекте `Core`.
- `vnc_hello()` — TCP + RFB-рукопожатие (`RFB 003.008`).
- `ssh_probe()` — TCP + чтение баннера + отправка нашего `SSH-2.0-GrokBot`.

FFI (`core/src/ffi.rs`): `computer_connect(cdp_url)`, `computer_navigate(url)`,
`computer_screenshot()`, `computer_click(x, y)`, `computer_type(text)`,
`computer_vnc_hello(url)`, `computer_ssh_probe(url)`.

## Как отображается у пользователя

`ComputerAgentScreen.kt`:

1. **Транспорт** — чипы CDP/VNC/SSH с типовыми URL (подставляются при выборе).
2. **Подключиться** — выполняет connect/hello/probe, результат в строке статуса.
3. **Перейти** (CDP) — `Page.navigate` по введённому URL.
4. **Экран** — область 220.dp: `Image` из `Base64.decode` → `BitmapFactory` →
   `asImageBitmap()` (`ContentScale.Fit`); плейсхолдер, пока скриншота нет.
5. **Действия** — x/y + «Клик»; текст + «Ввести».
6. **Лог шагов** — последние 20 строк с таймстампами, ошибки (`toUserMessage()`) красным.

## Дальше (фазы 2–3)

- [ ] VNC: после рукопожатия — безопасное握手 (VNC auth None), запрос
      `FramebufferUpdateRequest`, декод rect (raw + zlib) в Bitmap, инкрементальные
      обновления, ввод (`PointerEvent`/`KeyEvent`).
- [ ] SSH: полноценный транспорт команд (канал exec), вывод в лог, песочница
      «только команды из белого списка» для безопасности.
- [ ] Режим «Take control»: в Grok — переход управления VNC к человеку; у нас —
      кнопка «Взять управление» (активный ввод поверх скриншота).