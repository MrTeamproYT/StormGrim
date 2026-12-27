# FP-аудит всех чеков (27.12): точечные правки без ослабления детектов

Дата: 2026-12-27

## Метод
Запущен `explore`-агент по всем `checks/impl` (P0/P1/P2), затем каждое утверждение перепроверено по коду. Часть выводов агента была неточной (например, `LagWaveGuard` вызывается в `LagAbuse.checkPongHold` до его отката, а не «нигде»), поэтому в работу взяты только подтверждённые FP-источники.

## Что исправлено
| Файл | Проблема | Правка |
|---|---|---|
| `checks/impl/badpackets/BadPacketsZ.java` | Мгновенный флаг на 2-м `PLAYER_INPUT` в тике (Via 26.2/1.21.4 дублирует) | Требуется ≥3 повтора подряд в окне 100 мс |
| `checks/impl/badpackets/BadPacketsX.java` | Мгновенный флаг на первом дубле `START/STOP_SPRINTING/SNEAKING` (Via/respawn/vehicle sync) | Требуется ≥2 дубля подряд в одном окне тика |
| `checks/impl/misc/NoServerRotation.java` | Флаг при `dYaw != 0` (0.0001°) после телепорта | Допуск `> 0.01°` по обеим осям |
| `checks/impl/movement/BlockFlyGhost.java` | `minPing=200`, `minTicks=6` → FP на обычном бридже при 200+ мс | `ping > 400` + `sustained >= 20` + кулдаун 3000 мс |
| `checks/impl/inventory/InventoryE.java` | Бинд слота при `inventoryClosePending()` (RTT) | Grace, пока закрытие не подтверждено |
| `checks/impl/packetorder/PacketOrderE.java` | Бинд 1–9 во время спринта/правого клика | Порог `ping > 150` в `currentFlags()` |
| `checks/impl/packetorder/PacketOrderO.java` | GUI/хотбар-пакеты между flying и `CLIENT_TICK_END` | Исключены `CLICK_WINDOW`, `CLOSE_WINDOW`, `HELD_ITEM_CHANGE`, `ENTITY_ACTION` |
| `checks/impl/inventory/InventoryS.java` | MouseTweaks + лёд/толчок/pending-close | Добавлены `inventoryClosePending`, `ping > 250`, `isSteppingOnIce/Honey/Slime`, `isPushUncertain()` |

## Остальное из отчёта (не трогал — требует живого лога/теста)
- `BadPacketsH` (sequence), `PacketOrderB/C/D`, `BadPacketsF/G`, `BadPacketsP`, `BadPacketsAG`, `CrashD/F/K`, `InventoryAC/T/AB`, `Elytra*`, `OffsetHandler` (Simulation/Via), `LagAbuse` — потенциальные FP при Via 26.2/1.21.4, но ужесточение/ослабление без конкретных алертов рискует открыть обходы. Нужен свежий `latest.log` с алертами при онлайне.

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
- `:common:test` — 392 теста, те же 7 падений в `AirStuckTest` (фикстуры под PE 2.15.2), новых регрессий нет.
