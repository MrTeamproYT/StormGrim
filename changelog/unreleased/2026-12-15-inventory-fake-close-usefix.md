# 2026-12-15 - Inventory fake-close+use cycle, MultiActionsD, InventoryU/T fixes

- **Затронуто:** inventory / multiactions
- **Причина:** аудит показал цикл `fake close -> USE_ITEM (не-use предмет) -> CLICK -> Flying`, мёртвый `MultiActionsD` для своего инвентаря, недостижимый `InventoryU` и слабый `InventoryT` для темпа 300-350 мс.
- **FP-риск:** низкий/средний (exemption `lastBlockPlaceUseItem` снят только при активном inventory-взаимодействии; остальные правки в experimental-чеках).
- **Проверка:** `:common:compileJava :bukkit:shadowJar -x test`.

## Изменения

- `InventoryD/I/L/Y`: 80/150 мс exempt по `lastBlockPlaceUseItem` больше не действует, если `isInventoryInteractionRecent(150)` (закрывает цикл close -> use item -> click -> движение).
- `MultiActionsD`: учёт inventory-контекста через `isInventoryInteractionRecent()`/`lastInventoryOpen` (не только сброшенный `PacketPlayerWindow` `hasInventoryOpen`), теперь close своего инвентаря на ходу виден.
- `InventoryU`: калибровка base `z` (`-7.0` -> `-1.5`), чтобы порог `0.965` был достижим (макс. сумма признаков 9.0 давала sigmoid(2.0)=0.88).
- `InventoryT`: sustained-ветка требует `burst >= 2` (было 3), чтобы ловить темп ~300-350 мс при накопленном score.

## Файлы

| Файл | Что изменено |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryD.java` | Условие exemption `lastBlockPlaceUseItem` с учётом inventory-контекста. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryI.java` | То же. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryL.java` | То же (150 мс). |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryY.java` | То же. |
| `common/src/main/java/ac/grim/grimac/checks/impl/multiactions/MultiActionsD.java` | Inventory context для close своего инвентаря. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryU.java` | Калибровка логит-модели. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryT.java` | Sustained branch `burst >= 2`. |
| `changelog/unreleased/2026-12-15-inventory-fake-close-usefix.md` | Этот changelog. |
