# gfgd (Rockstar / night / ExosWare): итог (детект откачен из-за FP)

Дата: 2026-12-26

## Источник (только чтение)
`C:\Projects\Исходники\Src\gfgd` — три дерева:
- `moscow` (Rockstar 2.0, 1.21.11)
- `src` (night / netyremapa, 1.21.11)
- `src4` (ExosWare 1.21.4)

## Решение по FP-аудиту 26.12
Новая дыра (`src4` Blink / ElytraTarget держат C2S кроме KeepAlive) **не закрыта отдельным детектом**: `checkPongHold` / `blink-queue` откачены из-за FP. Вместо этого добавлен общий `serverStallActive()` (TPS < 18.5 / ping > 250 мс / RTT > 250 мс) для подавления FP на серверных и сетевых сталах в `checkBlink`, `checkRegularLag`, `checkWindChargeBoost`. Специфичный для blink-очереди детект требует разделения `transactionPurpose` и живого теста, иначе даёт FP.

## Уже закрыто предыдущими патчами
- `moscow` `Blink` (все C2S включая KeepAlive), `GuiMove` (fake-close `CLOSE_WINDOW(id)`), `NoClip` (10-тиковая пауза), `Flight Grim Glide`, `NoSlow grim`, `AirStuck`, `NoFall` (onGround=true + horizontalCollision), `Criticals` (y-микро-прыжок + fallDistance) — `LagAbuse`, `AirStuck`, `NoFall`, `BehaviorE`, `Inventory*`, `claimClientClose` / `inventorySession`.
- `src` `InventoryMove FunTime` (50–60 мс очередь click/close), `NoSlow Грим`, `AirStuck`, `AutoTotem/AutoSwap`.
- `src4` `NoSlow Grim / Grim New / Grim New V2 / Grim 2.0`, `GrimGlide`, `Speed GrimTeleport`, `Flight GrimFlag`, `Velocity Grim2371`, `AirStuck`, `Phase`, `GuiWalk FunTime`, `SwapSettings/SlowdownManager`.

## Изменённые файлы
| Файл | Изменение |
|---|---|
| `checks/impl/movement/LagAbuse.java` | `blink-queue` ветка в `checkPongHold()`, `lastFlyingGapMs` |

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
- `:common:test` — 392 теста, 7 падений только в `AirStuckTest` (известные фикстуры под PE 2.15.2), новых регрессий нет.
