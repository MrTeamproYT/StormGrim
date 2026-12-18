# Живой тест: FP при быстром открытии/закрытии инвентаря и AirStuck

Дата: 2026-12-17

## Что исправлено

- `InventoryM` больше не флагет обычное `SWAP_ITEM_WITH_OFFHAND` (клавиша F) при открытом инвентаре, если это не подтверждённый подозрительный cycle. Реальные drop/swap-паттерны в подтверждённом cycle сохранены.
- `InventoryD` и `InventoryI` получили узкую грацию для одного быстрого episode «открыл → клик → закрыл» (≤400 мс) и для оффхенд-свопа (≤300 мс): движение в этом окне не штрафуется. Повторяющиеся быстрые циклы по-прежнему считаются по накопителю `close-moving-cycles`, реальные детекты не ослаблены.
- `AirStuck`: короткий freeze на открытии/закрытии инвентаря больше не даёт `packet-cancel` FP — учтены свежие открытие, клик и `inventorySession.lastOpenAt` в `inventoryFreezeContext` (300 мс).
- `AirStuck`: нижняя граница короткого фриза снижена с 350 до 120 мс, чтобы закрыть «окно» между детектами; валидация и inbound-proof сохранены.

## Изменённые файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryM.java` | исключён обычный offhand-swap из подозрительных digging-действий |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryD.java` | grace для оффхенд-свопа и одного быстрого open-click-close episode |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryI.java` | те же грации для click-moving и prediction-ветки |
| `common/src/main/java/ac/grim/grimac/checks/type/InventoryCheck.java` | хелпер `singleQuickOpenClickClose()` с привязкой к `episodeId` |
| `common/src/main/java/ac/grim/grimac/checks/impl/movement/AirStuck.java` | расширен inventory-freeze context; MIN_SHORT_FREEZE_MS 350 → 120 |

## Проверка

- `:common:compileJava --offline` — BUILD SUCCESSFUL.
- `:common:test --offline` — `InventoryBypassRegressionTest`, `SprintWrapRegressionTest`, `AirStuckTest`; 5 прежних падений AirStuck (incremental descent/landing) не являются регрессией этих правок.
