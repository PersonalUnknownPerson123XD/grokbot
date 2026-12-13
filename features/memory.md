# Фича: память (Memory)

Задачи: **T3.10** (ядро), **T4.11** (UI). Смежные: bots.md §16 (память бота),
customize.md.

## Что в Grok

- `GrokViewMemoryComponent` со состояниями `MemoryState.Loading/Empty/Error` —
  фильтрованная память ассистента (строки ресурсов: «Memory», «Add memory»,
  удаление по элементам).
- Память связана с аккаунтом; пользователь видит список сохрённых фактов и
  может удалить.
- Коннекторы/профиль (`Edit Profile`) тоже участвуют в персонализации.

## Как реализуем у себя

В `core/src/models.rs`:

```rust
pub struct MemoryFact {
    pub id: String,
    pub scope: MemoryScope,   // Chat { chat_id } | Agent { agent_id } | Global
    pub text: String,
    pub created_at: DateTime<Utc>,
}
```

- `AppState.memories: Vec<MemoryFact>` (с миграцией по `#[serde(default)]`).
- Инъекция: при `send_message` в `ffi.rs` — системное сообщение «Известные факты:\n…»
  для scope=Global и Agent{agent}, плюс последние N фактов scope=Chat.
- API в `ffi.rs`: `list_memories(scope) -> Vec<MemoryFact>`, `add_memory(text, scope)`,
  `delete_memory(id)`. UI пишет через `CoreRepository`.
- Автоматическое запоминание (опц.): субагент с инструментом `memory_write` —
  задача агенту после N сообщений чата (см. automations.md).

## Как отображается у пользователя

- Экран «Память» в drawer-меню (иконка `Memory`): список фактов с описанием
  области (глобально / агент / чат), свайп/иконка удаления, кнопка «+» с
  диалогом ввода.
- В чате — индикатор «использовано N фактов памяти» в чипе модели.

## Критерий готовности

- [ ] CRUD фактов в store + FFI; UI список/добавление/удаление.
- [ ] Факты scope=Agent подмешиваются в системный промпт при запросе.
- [ ] Тест T8.1: факт появляется в контексте сообщения.