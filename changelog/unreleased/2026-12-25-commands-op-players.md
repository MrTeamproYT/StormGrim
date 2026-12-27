# Commands for OP players: единый Bukkit CommandMap-путь

Дата: 2026-12-25

## Причина
На Paper 1.21.11 `LegacyPaperCommandManager.registerBrigadier()` включает `ModernPaperBrigadier`, который регистрирует команду через `Commands.registerWithFlags(..., FLATTEN_ALIASES)` в Paper Brigadier, а не в Bukkit `CommandMap`. При этом `plugin.yml` объявлял `grim` как обычную Bukkit-команду. Возникал рассинхрон: из консоли команда доходила до Cloud, а у OP-игрока ответа не было; вдобавок при совмещении с `registerAsynchronousCompletions()` вылетал `ClassCastException: ModernPaperBrigadier cannot be cast to BukkitPluginRegistrationHandler` в `AsyncTabCompleteEvent`.

## Исправление
- `GrimACBukkitLoaderPlugin.createCloudCommandManager()`: убран `registerBrigadier()` / `FORCE_EXECUTABLE`; остаётся только `registerAsynchronousCompletions()` при `ASYNCHRONOUS_COMPLETION`. Регистрация команд идёт через стандартный `BukkitPluginRegistrationHandler` (Bukkit `CommandMap`) одинаково для игроков и консоли, tab-completion работает через `AsyncCommandSuggestionListener` без ClassCastException.
- `bukkit/build.gradle.kts`: убрана секция `commands { grim }` из `plugin.yml` — Cloud сам регистрирует `grim`/`grimac` в `CommandMap`, заглушка из plugin.yml больше не перехватывает команду.
- Ранее: `BukkitSenderFactory.sendMessage(Component)` отправляет игроку нативно через `player.sendMessage(Component)` + legacy-fallback; `MessageUtil.miniMessage()` обёрнут в try/catch с legacy-fallback.

## Изменённые файлы
| Файл | Изменение |
|---|---|
| `platform/bukkit/GrimACBukkitLoaderPlugin.java` | убран `registerBrigadier`, оставлен `registerAsynchronousCompletions` |
| `bukkit/build.gradle.kts` | убрана секция `commands` из `plugin.yml` |
| `platform/bukkit/sender/BukkitSenderFactory.java` | нативная отправка Component игроку |
| `utils/anticheat/MessageUtil.java` | безопасный miniMessage fallback |

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL; в `plugin.yml` нет `commands:`.
