# FP-аудит 26.12: устранение ложняков P0/P1

Дата: 2026-12-26

## Причина
FP-аудит по HEAD выявил регрессии от детектов 26.12 и системные источники FP:
- `LagAbuse.checkPongHold` (`pong-hold`, `blink-queue`) флагал обычный сетевой/серверный hitch: `baselinePingMs` — session-minimum, `skew` раздувается собственными `sendTransaction()` (~57 вызовов), `LagWaveGuard` diagnostic-only (≥6 игроков / 500 мс) и не защищает одиночного игрока.
- `LagAbuse.checkBlink` / `checkRegularLag` не имели server-side lag-gate.
- `InventoryCheck.closePacketsToSkip` оставался per-check (36 копий), а `inventoryCloseTransaction` — общим; при пинге >3 с легит-клики отменялись на весь RTT.
- `claimClientClose` больше не закрывал `inventorySession` по легитному `CLOSE_WINDOW(id != 0)` (1.9+ E по контейнеру), из-за чего эпизод висел 1500 мс → `InventoryY*`/`InventoryD`/`MultiActionsC`/`InventoryG*`.
- `AirStuck` выставлял `damageCancelUntil` и `queueFreezeCorrection()` до combat/lag grace → тихие отмены урона без алерта.
- `TriggerA` не компенсировал пинг; `wind-charge-boost` делал мгновенный setback на сетевом стале.

## Исправления (без ослабления детектов)
| Файл | Изменение |
|---|---|
| `checks/impl/movement/LagAbuse.java` | Откачены `pong-hold` и `blink-queue`; добавлен `serverStallActive()` (TPS < 18.5, transaction ping > 250 мс или keepalive RTT > 250 мс → 1500 мс grace) в `checkBlink`, `checkRegularLag`, `checkWindChargeBoost`; убран авто-`setback()` из `wind-charge-boost` |
| `checks/type/InventoryCheck.java` | `closePacketsToSkip` перенесён на `GrimPlayer` (общий для всех 36 чеков); `inventoryCloseExpired()` снимает `inventoryCloseTransaction` по таймауту `max(4000, min(12000, ping*3+2000))` мс |
| `player/GrimPlayer.java` | `inventoryClosePacketsToSkip` |
| `checks/impl/inventory/InventoryAC.java`, `InventoryAB.java`, `InventoryG.java` | читают общий `closePacketsToSkip()` |
| `utils/latency/CompensatedInventory.java` | `claimClientClose()` откачен к исходному: первое легитное `CLOSE_WINDOW(id != 0)` сразу закрывает `inventorySession` |
| `checks/impl/multiactions/MultiActionsD.java` | grace: `lastBlockPlaceUseItem < 150 мс`, `getTransactionPing() > 250 мс` |
| `checks/impl/inventory/InventoryY.java` | grace: `getTransactionPing() > 250 мс` |
| `checks/impl/movement/AirStuck.java` | `recentCombatOrLagGrace()` проверяется **до** `damageCancelUntil` / `queueFreezeCorrection()` |
| `checks/impl/combat/TriggerA.java` | `allowedSpread = maxSpread + min(60, ping/4)` |
| `checks/impl/inventory/InventoryD.java` | добавлен `stableKey = "grim.inventory.open_move"` (убирает `[grim-history]` warning) |

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
- `:common:test` — 392 теста, 7 падений только в известных `AirStuckTest` (фикстуры под PE 2.15.2), новых регрессий нет.
