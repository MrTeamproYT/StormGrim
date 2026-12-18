# 2026-12-14 - InventoryG/D: window consistency and FP guard

- **Затронуто:** inventory checks
- **Причина:** Точечное усиление inventory-детектов без ослабления; дополнительная защита от FP при закрытии окна во время внешнего push.
- **FP-риск:** снижен.
- **Проверка:** `:common:compileJava` — успешно.

## Изменения

- `InventoryG`: игнорирует synthetic/fake close (`isSyntheticClose`/`closeTransaction`/`closePacketsToSkip`/`isRealClose`), использует `isPlayerInventoryWindow(...)` вместо жёсткой проверки только на `windowId == 0`. Это убирает рассинхрон состояния player-inventory при служебном закрытии окна.
- `InventoryD`: `close-moving` не срабатывает при `isPushUncertain()` (entity/piston/block push), чтобы не наказывать закрытие окна во время внешнего толчка.

## Файлы

| Файл | Что изменено |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryG.java` | Реальные/синтетические close и player-inventory window проверяются консистентно. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryD.java` | `close-moving` пропускается при push-неопределённости. |
| `changelog/unreleased/2026-12-14-inventoryg-window-consistency.md` | Этот changelog. |
