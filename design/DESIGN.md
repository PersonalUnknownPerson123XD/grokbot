# Дизайн-спецификация GrokBot — 1:1 как Grok, но MD3

Источники: скриншоты Grok 1.2.63 (`design/screens/shot-2.jpg`, `shot-4.jpg`,
`shot-5.jpg` — реальные Store-скриншоты), ресурсы APK (`rev/res-out/resources`),
строки UI (`grok_strings_all.txt`), REVERSE-ENGINEERING.md.

> Правило: окна, которые есть в Grok, повторяем **1:1** (структура, геометрия,
> поведение). Фич, которых в Grok нет (мультиэндпоинты, субагенты-задачи,
> компьютер-агент, бот2бот), делаем **в духе Grok** — теми же токенами и
> паттернами. Всё — на компонентах Material 3 (MD3), без кастомной отрисовки
> там, где есть MD3-эквивалент.

## 1. Дизайн-токены (authoritative — из ресурсов/кода APK)

Взяты из декомпилированных ресурсов APK (`rev/res-out/resources/res/values*/`) и
shape-drawable'ов — не «на глаз»:

| Токен | Значение (из APK) | MD3-соответствие |
|---|---|---|
| Фон тёмный | `@color/appBackground` = **`#0a0a0a`** (`values-night/colors.xml`) | `background`/`surface` = `Color(0xFF0A0A0A)` |
| Фон светлый | `@color/appBackground` = **`#f8f7f5`** (`values/colors.xml`) | light-схема |
| Тема приложения | `Theme.Grok` parent=`Theme.AppCompat.DayNight.NoActionBar`, `windowBackground=@color/appBackground` | MD3-тема + `enableEdgeToEdge` (прозрачные бары — `Theme.GrokAssistantPermission`) |
| Инпут-пил | `grok_widget_preview_input_bg`: radius **100dp**, solid `#e0e0e0` | `RoundedCornerShape(percent=50)` / MD3 extraLarge |
| Кнопка-пил | `grok_widget_preview_button_bg`: radius **50dp**, `#d6d6d6` | `CircleShape` |
| Карточка | `grok_widget_preview_bg`: radius **40dp**, `#f0f0f0` | MD3 `large`/`extraLarge` |
| Диалоги | `satisfaction_dialog_background`=`#ff0a0a0a`, `satisfaction_dialog_text`=`#ffffffff` | `AlertDialog` тёмный |
| Текст | white `#ffffff` | `onSurface` |
| Шейпы пузырей | кастомные Compose-shape (пузырь ~20dp, «хвостик» 6dp у правого нижнего угла) | MD3 shapes small–extraLarge |
| Типографика | системный sans (в Compose — MD3 Typography дефолт) | MD3 `Typography` |

Строки UI для 1:1 (из `res/values/strings.xml`):
- `grok_agent_customization_name_placeholder` = «Agent name»
- `grok_agent_customization_instructions_placeholder` = «How should this agent behave?»
- `grok_agent_customization_grok_instructions_placeholder` = «How should Grok behave?»
- `error_imagine_content_moderated_title` = «We can’t generate this image.»
- Home-табы (из скриншотов): «Ask» / «Imagine» / «Build», плейсхолдер «Ask anything…»,
  чипы «Auto», кнопка «Speak».

## 2. Компоненты Grok → наши (Compose MD3)

| В Grok | Наш компонент |
|---|---|
| Верхний бар: гамбургер в круге слева, табы Ask/Imagine/Build в центре, круговая action-кнопка справа | `GrokTopBar` (`TopAppBar`) + `TabRow` с кастомным индикатором; круги — `IconButton` с `CircleShape`/`Surface(shape=CircleShape)` |
| Сообщение пользователя — правый скруглённый «пузырь» без хвоста | `Bubble(shape = RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp))` справа |
| Ответ модели — простой текст слева, без пузыря | `MarkdownText` слева |
| Картинки-результаты — карточки с radius ~16dp | `Card(shape = RoundedCornerShape(16.dp))` |
| Нижний инпут-пил: «Ask anything…», внутри `+`, `Auto ▾`, белая `Speak` | `Surface(shape = RoundedCornerShape(28.dp))` + `IconButton` + `AssistChip` + `Button(shape=CircleShape, colors=inverted)` |
| Таб Imagine: горизонтальная карусель «Animate your photos» + `See All >`, сетка `Featured Templates` с подписями | `LazyRow` + `LazyVerticalGrid` (MD3 `Card` с `Box` overlay-подписью) |
| Аватар пользователя — маленький круг | `AgentAvatar` (MD3 `CircleShape` для main, `RoundedCornerShape` для sub / «капля» для модератора — регламент T2.1) |

## 3. Инвентарь экранов Grok (что клонируем 1:1)

1. **Home / Ask** (таб «Ask»): пустой чат → инпут внизу; чат с историей; фото-вопрос.
2. **Imagine** (таб): карусель «Animate your photos», сетка шаблонов, инпут «Type to imagine».
3. **Build** (таб): (интерфейс конструктора приложений/агентов — Grok App Builder).
4. **History** (из гамбургера/нижней навигации): список чатов + задачи.
5. **Voice mode** (кнопка Speak): полноэкранный режим с волнами и субтитрами.
6. **Settings** (гамбургер): профиль, кастомизация, память, коннекторы, автоматизации,
   недавно удалённые, общие ссылки.
7. **Bots**: список ботов, создание/редактирование, тест.

## 4. Наши экраны и их соответствие

| Наш экран | Основа | Что переносим 1:1 |
|---|---|---|
| `AskScreen` (главный чат) | Grok Ask | топбар с табами, пузыри, инпут-пил с `+`/`Auto`/`Speak`, поток ответа |
| `ImagineScreen` | Grok Imagine | карусель + сетка шаблонов + инпут |
| `BuildScreen` | Grok Build | конструктор ботов/агентов (наш — создание бота/мелкого агента) |
| `HistoryScreen` | Grok History | список чатов и задач |
| `VoiceScreen` | Grok Voice | волны, субтитры, push-to-talk |
| `SettingsScreen` | Grok Settings | память/кастомизация/коннекторы/экспорт |
| `BotsScreen` | Grok Bots | список/создание ботов |
| `OnboardingScreen` | «в духе» (в Grok — логин) | **наше**: ввод эндпоинтов по типам моделей (T1.2) |
| `Bot2BotScreen`, `ComputerAgentScreen`, `AutomationsScreen` | «в духе» | новых окон в Grok нет — те же токены и паттерны |

## 5. Поведение (детали 1:1)

- Табы топбара: переключение без перезагрузки стейта, подчёркивание активного.
- Инпут: «Ask anything…» (плейсхолдер), `+` — вложения (наше: файлы/фото/ссылки),
  `Auto` — режим (авто/модель/Think), `Speak` — войс-режим.
- Долгое нажатие на сообщение → действия (копировать, редактировать, регенерить).
- Ответ модели стримится посимвольно; фото/видео — карточки с превью.
- Тёмная тема — по умолчанию; светлая — «в духе» (Grok тёмный first-party).

## 6. Что делаем в MD3 (а не кастомно)

- `Scaffold`/`TopAppBar`/`TabRow`/`NavigationBar`/`Card`/`Surface`/`Chip`/
  `FloatingActionButton`/`Slider`/`Switch`/`AlertDialog` — базовый каркас.
- Shape-система MD3 с кастомными значениями под геометрию Grok (`Shapes`).
- Цветовая схема — `darkColorScheme(background=Black, ...)`; light — парная.
- Аватарки агентов: MD3 `Box(Modifier.clip(shape).background(color))` + монограмма
  (шейп по роли: main=circle, sub=rounded-square, moderator=«капля»/heart).