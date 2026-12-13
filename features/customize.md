# Фича: кастомизация (Customize)

Задачи: **T3.11** (ядро), смежные: bots.md §2, memory.md.

## Что в Grok

- `GrokCustomizationPresetType`: `Socratic`, `Formal`, `Concise`, `Custom`
  (строки ресурсов: «Customize», «How should Grok behave?»).
- Пресет задаёт системную инструкцию; пользователь видит превью поведения.
- Глобальная кастомизация применяется к аккаунту (SSO y Grok), плюс
  `GrokAgentCustomizationPresetType` для агентов/ботов.

## Как реализуем у себя

В `core/src/models.rs`:

```rust
pub enum CustomizationPreset { Socratic, Formal, Concise, Custom }
impl CustomizationPreset { pub fn instruction(&self) -> &'static str { ... } }

// Agent дополнительно:
pub use_customization: bool,
pub customization_preset: CustomizationPreset,
```

- `Agent.system_prompt` = `<user instructions>` + (если `use_customization`)
  `\n\n<customization_preset.instruction()>`; порядок фиксирован
  (инструкции пользователя важнее пресета).
- Эндпоинт-независимо: пресет живёт в агенте, не в модели.
- FFI: `add_agent/update_agent` получают `preset: String` (`"socratic"|…|"off"`).

## Как отображается у пользователя

- В диалоге агента (BuildScreen) — сегмент `FilterChip` пресетов
  (Socratic/Formal/Concise/Custom/Выкл) как в Grok-настройках.
- В меню drawer — «Кастомизация» (глобальный дефолт для новых агентов).

## Критерий готовности

- [ ] Пресет-инструкции в ядре + склейка промпта в `ffi.rs::send_message`.
- [ ] UI: чипы пресета в редакторе агента и в «Кастомизации».