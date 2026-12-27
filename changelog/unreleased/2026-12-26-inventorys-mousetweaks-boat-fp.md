# InventoryS / AirStuck: FP под MouseTweaks и лодку

Дата: 2026-12-26

## Проблемы
1. `InventoryS` флагал `closed-gui-burst` при 3+ кликах за 1000 мс с закрытым/неподтверждённым GUI без требования движения — FP под MouseTweaks / ItemScroller (сортировка инвентаря), хотя чек должен детектить только движение в инвентаре.
2. `AirStuck` флагал игрока на лодке: `checkVerticalStall()` проверял `inVehicle()`, но не `hasRideableSupport()` (близкая лодка/минecart в `entityMap`), из-за чего Y-неподвижность на лодке принималась за `shortFreeze`.

## Исправления
| Файл | Изменение |
|---|---|
| `checks/impl/inventory/InventoryS.java` | Удалён весь branch `closed-gui-burst` (константы, счётчики, `lastMovedWhileGuiOpenAt`); остался только детект «много кликов за тик при **одновременном движении**» (`isMovingNow()` + `inventoryContextActive()` + `isKnownWindow`), т.е. чистое движение в инвентаре |
| `checks/impl/movement/AirStuck.java` | `checkVerticalStall()` и `shortFreezeOutOfAir()` учитывают `inVehicle()`, `isVehicleGraceActive()`, `hasRideableSupport()` и `lastVehicleSwitch` (при лодке/транспорте сбрасывают Y-stall tracking) |

## FP-защита
- MouseTweaks/ItemScroller без движения больше не флагается `InventoryS` ни при открытом, ни при закрытом GUI.
- Реальный InventoryWalk (движение + пачка кликов в открытом инвентаре) сохраняется: `FREE_NORMAL_CLICKS=6`, `FREE_DRAG_STARTS=2`, `FREE_DRAG_STEPS=9`, `buffer > 12`.
- На лодке `AirStuck` не флагает короткие Y-зависания; `longStall` (2000 мс) и packet-freeze детекты работают как раньше.

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
- `:common:test` — 392 теста, те же 7 падений в `AirStuckTest` (фикстуры под PE 2.15.2), новых регрессий нет.
