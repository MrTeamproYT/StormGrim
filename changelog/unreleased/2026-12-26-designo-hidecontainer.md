# designo-kall: GuiMove hideContainer fake-close (без FP)

Дата: 2026-12-26 (FP-аудит: `claimClientClose` откачен к исходному, легитный E по контейнеру `id != 0` закрывает эпизод сразу; `designo-kall` `hideContainer` не закрывается данным патчем из-за неразличимости с легитным E)

## Источник (только чтение)
`C:\Projects\Исходники\Src\designo-kall` — `GuiMoveModule.java`, `hideContainer` (default `true`), `PacketHooks.java`, `ConnectionMixin.java`, `VoidTeleport.java`, `AirStuckModule.java`, `GodModeRWModule.java`.

## Проблема
`GuiMoveModule.hideContainer()` при `hideContainer=true` отправляет `ServerboundContainerClosePacket(id)` один раз на серверно открытый контейнер при движении в GUI, но клиент оставляет GUI открытым и продолжает кликать/двигаться. В `CompensatedInventory.claimClientClose()` этоtreated как закрытие: вызывался `inventorySession.onClose(now)`, обнуляя канонический эпизод инвентаря до подтверждения закрытия сервером. Checks (`InventoryP`, `InventoryL`, `InventoryR` и др.) теряли контекст открытого GUI.

## Что исправлено
- `CompensatedInventory.claimClientClose()` больше **не завершает** `inventorySession` по одному лишь `CLOSE_WINDOW(id != 0)` от клиента. Эпизод закрывается только по подтверждённому сервером `confirmServerClose()` / `closeInventory()`, либо по таймауту `expireClientClaimedClose()` (1500 мс) — то есть по реальному состоянию окна, а не по fake-close.
- `handleInventoryClose()` (легитное закрытие `CLOSE_WINDOW(0)` по E) и `confirmServerClose()` не изменены.

## FP-защита
- Легитное закрытие E шлёт `CLOSE_WINDOW(0)` → `claimClientClose` не вызывается, эпизод закрывается как раньше.
- Подтверждённое сервером закрытие контейнера и таймаут по-прежнему закрывают эпизод, поэтому зависших «открытых» сессий не остаётся.
- Дублирующий `isFakeClose` в `CompensatedInventory` убран (первая проверка уже покрывает тот же случай).

## Изменённые файлы
| Файл | Изменение |
|---|---|
| `utils/latency/CompensatedInventory.java` | `claimClientClose()` не вызывает `inventorySession.onClose()`; убран дубль `isFakeClose` |

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
- `:common:test` — 392 теста, 7 падений (все в `AirStuckTest`, известное расхождение фикстур с PacketEvents 2.15.2 `blockVersion`; новых регрессий нет).
