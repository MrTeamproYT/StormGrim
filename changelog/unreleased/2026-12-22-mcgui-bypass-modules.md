# mcgui bypass (native DLL) — точечное закрытие 4 модулей

Дата: 2026-12-22

## Контекст

Чит `mcgui-26.2` (native `ClientGUI.dll`, VMProtect, vtable-хуки) не шлёт «невозможные» пакеты — он sends правдоподобную последовательность с задержками. Разбор из `C:\Projects\Исходники\нада\anticheat_bypass_logic`.

## Что закрыто

1. **InvMove / GuiMove / InventoryWalk** (ring-буфер 8, replay по одному с syncId, movement в обход GUI-блока)
   - `InventoryS`: трек движения при открытом GUI (`lastMovedWhileGuiOpenAt`); post-close burst усиливается пометкой `moved-before-close`. Синергия с уже существующим `closed-gui-burst` (3+ CLICK_WINDOW за 1000мс при закрытом GUI).

2. **SilentSwap / BreachSwap / AutoSwap** (`setSelectedSlotReflective` + `restoreSwap` через 2 тика)
   - `AutoSwapC`: новый детект `reflective-restore` — HELD_ITEM_CHANGE A→B→A за 20–120мс без инвентарного клика, buffer>=3.

3. **AutoTotem** (нативный `equipOffhandTotem` / ItemSwap, 0.4s delay, danger-предикаты)
   - `AutoTotemD`: снято требование `hasInventoryOpen` — чек теперь видит offhand-подмену тотема и при закрытом GUI (нативный equip не открывает инвентарь).

4. **ElytraSwap** (`pushActionStep` + `releaseAttack`/`swingMainHand` + tick-hook по refCount)
   - `SwapIllegal`: новый детект `swap-sprint` — HELD_ITEM_CHANGE + STOP/START_SPRINTING в течение 120мс (ровно releaseAttack + reflective swap чита).

## FP-защита

- `reflective-restore` требует 3 повтора и узкий интервал 20–120мс (легит не дёргает хотбар туда-обратно 3 раза подряд за ~0.1с).
- `moved-before-close` усиливает существующий burst, но не заменяет его — обычный быстрый open/click/close по-прежнему под порогом 3.
- `AutoTotemD` сохранил все остальные gating'и (digging, push, teleport, gated interval/mean/sd).
- `swap-sprint` использует общий `crystalSwapBuffer` с порогом >2.

## Изменённые файлы

| Файл | Изменение |
|---|---|
| `checks/impl/inventory/InventoryS.java` | трек movement-before-close для closed-gui-burst |
| `checks/impl/inventory/AutoSwapC.java` | reflective-restore детект |
| `checks/impl/inventory/AutoTotemD.java` | снято требование hasInventoryOpen |
| `checks/impl/elytra/SwapIllegal.java` | swap-sprint детект + импорт EntityAction wrapper |

## Проверка

- `:common:compileJava --offline` — BUILD SUCCESSFUL.
- Живой тест на mcgui не проводился.
