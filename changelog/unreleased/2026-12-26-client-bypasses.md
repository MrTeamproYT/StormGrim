# ExpensiveSRC / ready-src Grim-обходы: точечное закрытие

Дата: 2026-12-26

## Что закрыто в этом проходе

1. **`PlayerActionUtil.updateSlots(true)` (ExpensiveSRC, `SwapUtil` GRIM / AutoTotem / AutoSwap / ScreenWalk):**
   фабрикованный `CloseHandledScreenC2SPacket(syncId)` без реально открытого серверного окна больше не сбрасывает доверенную inventory-модель. В `PacketPlayerWindow.onPacketReceive(CLOSE_WINDOW)` при `id != 0` и неуспешном `claimClientClose(id)` (т.е. серверное окно не открыто / id не совпадает) пакет игнорируется, а не вызывает `handleInventoryClose()`. Легит-закрытие `id == 0` и подтверждённый `claimClientClose` не изменены.

2. **Ранее в этом же цикле (PONG-hold ready-src `NoSlow «Grim»` / `InventoryWalk «Grim»`):**
   - `InventoryCheck`: `player.inventoryCloseTransaction` снимается по клиентскому `CLOSE_WINDOW` (`closePacketsToSkip`) и при `lastTransactionReceived > transaction`, а не только по realtime PONG-задаче;
   - `InventoryAC`: отфильтрована инъекционная `CLIENT_TICK_END` от `GrimItemAction` (движение есть, но `!isSprinting && !isSneaking`, `inventoryInteractionUntil > now`, `!inventoryContextActive()`).

## Источники (только чтение)
- `C:\Projects\Исходники\Src\ready-src`: `NoSlowPacketHandler.java`, `GrimItemAction.java`, `PacketBypassFilter.java`
- `C:\Projects\Исходники\Src\ExpensiveSRC 4.1.3`: `SwapUtil.java`, `GrimDelayHandler.java`, `PlayerActionUtil.java`, `ScreenWalkModule.java`

## Изменённые файлы
| Файл | Изменение |
|---|---|
| `events/packets/PacketPlayerWindow.java` | игнор `CLOSE_WINDOW(id != 0)` без серверно открытого окна |
| `checks/type/InventoryCheck.java` | снятие close-транзакции по ACK/close (из прошлого шага) |
| `checks/impl/inventory/InventoryAC.java` | фильтр инъекционного tick-end (из прошлого шага) |

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
