# AsyncTabCompleteEvent ClassCastException: исправление регистрации Cloud

Дата: 2026-12-24

## Причина
В `GrimACBukkitLoaderPlugin.createCloudCommandManager()` при восстановлении `registerBrigadier()` блок `ASYNCHRONOUS_COMPLETION` был изменён с `else if` на отдельный `if`. На Paper 1.21.11 `LegacyPaperCommandManager.registerBrigadier()` ставит `ModernPaperBrigadier` в качестве `commandRegistrationHandler`, а `registerAsynchronousCompletions()` вешает `AsyncCommandSuggestionListener`, который делает `checkcast BukkitPluginRegistrationHandler` → `ClassCastException` на каждом TabComplete.

## Исправление
- Возвращена upstream-логика `else if`: при `NATIVE_BRIGADIER` async completions не registering; `FORCE_EXECUTABLE = true` восстановлен для Brigadier-менеджера.
- Ошибка регистрации Brigadier снова логируется, а не гасится молча.

## Изменённые файлы
| Файл | Изменение |
|---|---|
| `platform/bukkit/GrimACBukkitLoaderPlugin.java` | `else if` + `FORCE_EXECUTABLE` + логирование ошибки |

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
