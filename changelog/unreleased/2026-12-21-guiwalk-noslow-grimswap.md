# GuiWalk (SpookyTime/SpaceTime/Funtime/Advanced/Auto) + NoSlow Grim-swap

Дата: 2026-12-21

## Механика GuiWalk (из исходников клиента `tech.fasik`)

GuiWalk с режимами `SpookyTime`, `SpaceTime`, `Funtime`, `Advanced`, `Auto` использует **inventory buffer**:
- при движении в GUI клики `CLICK_WINDOW` и `CLOSE_WINDOW` не отправляются, а копятся в `delayedClickPackets` (`GuiWalk.java:631-648`);
- при закрытии игрок **полностью останавливается и шлёт STOP_SPRINTING** (`closeStage=1`, `GuiWalk.java:363-370`), затем пачками по 1–2 клика в тик (`flushBufferedStep`, `GuiWalk.java:491-521`) выгружает накопленные клики и шлёт `CLOSE_WINDOW(0)`;
- режим `Reallyworld` буфер **не использует** (`usesInventoryBuffer():187-193` → false), поэтому ReallyWorld не обходит — клики идут сразу, античит видит настоящий GUI-контекст.

Поэтому инвентарные чеки (требующие `inventoryContextActive()`) молчали: во время ходьбы кликов нет, а при flush GUI уже закрыт.

## Что исправлено

- `InventoryS`: добавлен точный детект `closed-gui-burst` — 3+ `CLICK_WINDOW` за 1000 мс, когда GUI закрыт (`!hasInventoryOpen && openWindowID==0 && serverOpenWindowID==0`), окно известное, не QUICK_CRAFT, гейммод не creative/spectator. Это ровно сигнатура GuiWalk-flush; легит после закрытия инвентаря пачки кликов не шлёт.
- `NoSlow`: убрано «прощение» `didSlotChangeLastTick` на `canSkipTicks()`-клиентах, если игрок в момент swap двигается с полной скоростью (Grim swap bypass на 1.21.11). Легит-смена слота в покое по-прежнему прощается.
- `NoSlowPacket`: добавлен накопитель `grimSwapBuffer` — 3+ `SWAP_ITEM_WITH_OFFHAND` подряд с интервалом ≤300 мс во время `isSlowedByUsingItem()`, вне зависимости от движения. Обходит случай, когда чит останавливается перед swap (GuiWalk/Grim swap). Добавлен decay буфера в общий `decay()`.

## Изменённые файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryS.java` | closed-gui-burst детект 3+ CLICK_WINDOW за 1000 мс при закрытом GUI |
| `common/src/main/java/ac/grim/grimac/checks/impl/movement/NoSlow.java` | не прощать slot-change swap при движении |
| `common/src/main/java/ac/grim/grimac/checks/impl/badpackets/NoSlowPacket.java` | grimSwapBuffer накопитель + decay |

## Проверка

- `:common:compileJava --offline` — BUILD SUCCESSFUL.
- `:common:test --offline` (inventory + AirStuckTest) — 54 теста, 5 прежних падений AirStuck (не регрессии).
- Живой тест на Paper с GuiWalk-режимами не проводился.
