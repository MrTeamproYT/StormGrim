# Независимые от конфига FP/стабильность-фиксы (26.12, evening)

Дата: 2026-12-26

## Контекст
На сервере друга (38 плагинов, ViaVersion/ViaBackwards 5.13.1, AxInventoryRestore, Paper 1.21.11):
- `StormGrim` не стопал читера, конфиг `punishments.yml` / `config.yml` не наказывает и молчит;
- в логе 6× `IndexOutOfBoundsException` в `AutoTotemD.safeSlot` на `NotImplementedMenu` (0 слотов) → падение `PacketReceiveEvent` на Netty-потоке до остальных чеков;
- ViaVersion/ViaBackwards на 1.21.2+ не поддерживается → `Simulation` сыпет флаги даже на ваниле и в GM3, `LagWaveGuard` загорается от потока флагов.

## Что исправлено (без правки конфигов, без FP на легит)
| Файл | Изменение |
|---|---|
| `checks/impl/inventory/AutoTotemD.java` | Ранний return при `NotImplementedMenu` / пустом `menu` / `slot >= menu.getSlots().size()`; `safeSlot()` проверяет bounds до `getSlot()`. Убирает `IndexOutOfBoundsException` в Netty-пайплайне, который обрывал доставку пакетов всем последующим чекам |
| `checks/impl/prediction/OffsetHandler.java` | `isViaTranslatedClient()` (через `Via.getManager().getConnectionManager().getConnectedClient(uuid)`, сравнение `protocolVersion` и `serverProtocolVersion`) отключает **только авто-`setback()`** `Simulation` для клиентов, проходящих через ViaVersion/ViaBackwards. Флаги/алерты/логи остаются, то есть детект не ослаблен, но легит-игроков на Via не телепортирует |

## Примечание
- `LagWaveGuard` в коде **diagnostic-only** (`Check.java:166,190` — `// diagnostic only, never suppresses`); он не глушит флаги и не является причиной «не работает», а только индикатор потока `Simulation` при Via.
- `AxInventoryRestore` пересобирает `ClientboundBundlePacket` в своём Netty-хендлере; это сторонний конфликт, который нельзя починить без отключения самого плагина.
- `punishments.yml` (`Simulation: 100:40 [alert]`, `AirStuck: 1:1 [alert]` без `kick`) и `config.yml` (`AirStuck.max-ticks: 40`) — конфигурация сервера, не трогалась по запросу.

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
