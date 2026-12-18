# FP: быстрые open/click/close инвентаря (AirStuck packet-cancel, InventoryW/AB/Y/D)

Дата: 2026-12-16

## Причина

При быстром открытии/закрытии инвентаря с кликами (в том числе на ходу) появилась серия ложных срабатываний:

```
InventoryB (x1..x3)
InventoryAB* dt=95ms speed=0.161 openTicks=1 buf=4.50 span=1553ms
AirStuck* packet-cancel ms=101 trans=101 y=4.80
InventoryY* silent h=0.088
InventoryW* type=PICKUP slot=13 button=0 (x1..x5)
InventoryD (x1..x3) close-moving
```

Разбор:

- **AirStuck `packet-cancel`**: пока GUI открыт, клиент не отправляет flying-пакеты, но продолжает отправлять transaction-ответы и click-пакеты. Мой детект selective-cancel принимал это за чит (101 мс «заморозки» с приходящей транзакцией). Нужно исключать inventory-контекст.
- **InventoryW `PICKUP slot=13`**: клики по своему инвентарю (windowId 0) в пачке — `recentlyClosed` 150 мс было слишком мало, не учитывались `inventoryInteractionUntil`, `lastInventoryClickAt` и пачка кликов в одном тике (drag/двойной клик).
- **InventoryAB quick-close**: буфер копился от нескольких легит-циклов `open→click→close` на остаточной инерции; ветка не проверяла подтверждённое движение при открытом GUI (`openMovementTicks`), хотя константа `OPEN_MOVE_TICKS` существовала.
- **InventoryY `silent h=0.088`**: `silentInteractMove` срабатывал на минимальном движении (~0.088) сразу после закрытия — это инерция, а не движение во время взаимодействия.
- **InventoryD `close-moving` / `close-moving-cycles`**: порог `buffer > 4.0` и rapid-циклы `>=5 за 6 с` набирались на обычном темпе быстрых open/close.

## Что изменено

- **AirStuck**: добавлен `inventoryGuiContext(now)` — при открытом/неподтверждённо-закрытом инвентаре (`hasInventoryOpen`, `openWindowID`/`serverOpenWindowID != 0`, `isContainerClosePending`, `inventoryInteractionBlockedUntil`, `inventoryInteractionUntil`, недавний `lastInventoryClickAt`) `checkPacketCancel` молчит. Это убирает FP `packet-cancel` во время GUI.
- **InventoryW**: окно недавнего закрытия `150 → 400 мс`; учитываются `inventoryInteractionUntil`, `lastInventoryClickAt` (250 мс), пачка кликов в одном тике (`<=40 мс`) и `inventoryClosePending()`; флаг откладывается до `buffer > 1.5`, чтобы одиночный/двойной клик после закрытия не флагал.
- **InventoryAB**: quick-close ветка теперь требует подтверждённое движение при открытом GUI (`openMovementTicks >= OPEN_MOVE_TICKS`); при недавней интеракции без такого движения buffer разряжается; `BUFFER_THRESHOLD 4.0 → 5.5`.
- **InventoryY**: порог движения `0.08 → 0.12`; `silentInteractMove` требует `horizontal > 0.15` (остаточная инерция ~0.088 больше не копит buffer); доп. вес только при `horizontal > 0.25`.
- **InventoryD**: `close-moving` порог `buffer > 4.0 → 6.0`; rapid-циклы `>=6 за 5 с` (`span <= 1200*(n-1)`), periodic `>=7` (`span <= 2500*(n-1)`). Дополнительно для `close-moving`/`close-moving-cycles` требуется подтверждённое движение при открытом GUI (`openMoveTicks >= 2`, считается после `open-grace-ms`); rapid `>=6 за 4 с` (`span <= 1000*(n-1)`), periodic `>=8` (`span <= 2000*(n-1)`), сброс `openMoveTicks` на закрытии/новой сессии.
- **InventoryS**: детект пачки кликов теперь требует движение игрока (`isMovingNow()` — горизонтальное/вертикальное перемещение за последний тик; порог `0.05` на земле / `0.12` в воздухе). При стоянии счётчики сбрасываются, буфер спадает.
- **InventoryO / InventoryB**: FP при быстром open/close/click + движении камерой. Обе проверки использовали `inventoryContextActive()`, который через `inventoryCycleSuspicious`/`isConfirmedFakeCloseCycle` ещё ~400 мс после закрытия держит GUI «открытым». Добавлен строгий `inventoryGuiOpen()` (только `hasInventoryOpen`/`openWindowID`/`serverOpenWindowID` без close-pending и без suspicious-cycle), на него переведены `InventoryO` и `InventoryB`.
- **AirStuck**: FP `y-hover` при быстром открытии/закрытии инвентаря. `checkVerticalStall` и `checkTimeout` теперь сбрасывают вертикальный трекинг в inventory-контексте и в течение 500 мс после закрытия (`inventoryFreezeContext`: GUI-контекст + `lastInventoryCloseAt`/`lastSelfInventoryCloseAt`).

## FP-защита

- Все затронутые проверки остаются `experimental = true`; имена проверок, ключи конфигов и версия `1.0.02` не менялись.
- AirStuck silent-cancel удара при packet-freeze сохранён; ослаблен только `packet-cancel`-флаг в GUI-контексте.
- Реальные детекты движения при открытом GUI сохранены (пороги подняты консервативно).

## Файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/movement/AirStuck.java` | `inventoryGuiContext`, исключение GUI в `checkPacketCancel` |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryW.java` | окно close 400 мс, interaction/click/burst guards, порог buffer 1.5 |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryAB.java` | требование `openMovementTicks >= OPEN_MOVE_TICKS`, разряд на интеракции, порог 5.5 |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryY.java` | порог движения 0.12, silent требует 0.15 |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryD.java` | close-moving 6.0, rapid 6/5с, periodic 7; `openMoveTicks >= 2`, rapid 6/4с, periodic 8 |
| `common/src/main/java/ac/grim/grimac/checks/type/InventoryCheck.java` | строгий `inventoryGuiOpen()` без suspicious-cycle/close-pending |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryO.java` | использует `inventoryGuiOpen()` вместо `inventoryContextActive()` |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryB.java` | использует `inventoryGuiOpen()` вместо `inventoryContextActive()` |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryS.java` | `isMovingNow()` — детект только при движении, сброс при стоянии |
| `common/src/main/java/ac/grim/grimac/checks/impl/movement/AirStuck.java` | `inventoryFreezeContext` в `checkVerticalStall`/`checkTimeout` |
| `changelog/unreleased/2026-12-16-fp-fast-inventory-and-airstuck-guicontext.md` | этот changelog |

## Проверка

- `:common:compileJava --offline` — BUILD SUCCESSFUL.
- `InventoryBypassRegressionTest` — 4/4 PASS.
- `SprintWrapRegressionTest` — 3/3 PASS.
- Live-прогон на Paper 1.8 / 1.16.5 / 1.21.11 не выполнялся.
