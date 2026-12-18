# 2026-12-15 - Inventory grace-window bypass, fake-close episode tracking и batched-click фиксы

- **Категория:** inventory / multiactions
- **Причина:** аудит показал, что fake-close каждый тик сбрасывает `openTime`/грейсы inventory-чеков, а batched-клики и input=false тики обходят `InventoryV`/`MultiActionsC`.
- **FP-риск:** минимальный: эпизод инвентаря объединяет только быстрые close/reopen (≤1.5 с), а новые ветки требуют повторяющегося движения по земле/серий кликов; ванильные одиночные открытия и остаточная инерция не накапливают флаг.
- **Проверка:** `:common:compileJava` (BUILD SUCCESSFUL).

## Что изменено

- **Общий эпизод инвентаря:** `GrimPlayer.inventoryActivityStart` обновляется в `PacketPlayerWindow.handleInventoryOpen` только при новом эпизоде (после паузы >1.5 с от последнего close), поэтому серия fake-close/reopen больше не сбрасывает грейсы `InventoryN/O/P/Q/M/I/Y`.
- `InventoryN/O/M/Q/I`: грейс-время берётся из эпизода (`inventoryActivityStart`), а не из последнего открытия.
- `InventoryI`: исправлен сброс `clientInventoryOpen` — теперь проверяется `isPlayerInventoryWindow(close.getWindowId())`, а не всегда истинное `isPlayerInventoryWindow(0)`.
- `InventoryQ`: `ticks` не обнуляются при быстром reopen и не списываются, пока эпизод инвентаря активен.
- `InventoryY`: `serverOpenMove` учитывает длительность эпизода (>300 мс), убран жёсткий штраф `-0.5` на каждом close (fake-close больше не топит buffer), закрытые тики замедленно уменьшают buffer.
- `InventoryP`: счётчики кликов/движения живут в рамках эпизода (не стираются на каждом CLOSE); grace по эпизоду; queued-burst увеличивает buffer только при реальном движении.
- `InventoryT`: sustained self-inventory branch принимает серию кликов в окне 450 мс (шаг 300–350 мс) при повышенном score.
- `InventoryV`: добавлена ветка повторяющихся батчей (≥3 интервала ≤25 мс и ≥2 разрыва >100 мс) при движении по земле — ловит паттерн 2 клика/тик раз в 300 мс, не задевая одиночный drag.
- `MultiActionsC`: для self-inventory кликов без sprint/sneak/input (включая честный `PLAYER_INPUT(false)` на 1.21.2+) добавлен медленный буфер только при движении по земле; 7 подтверждённых кликов подряд в пределах 1.2 с, ванильная остаточная инерция не успевает накопить.

## Файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/player/GrimPlayer.java` | Поле `inventoryActivityStart`. |
| `common/src/main/java/ac/grim/grimac/events/packets/PacketPlayerWindow.java` | Сохранение начала эпизода при быстрых close/reopen. |
| `common/src/main/java/ac/grim/grimac/checks/type/InventoryCheck.java` | Helper `inventoryActivityStart(fallback)`. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryN.java` | Грейс по эпизоду. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryO.java` | Грейс по эпизоду; score не сбрасывается при быстром reopen. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryM.java` | Грейс по эпизоду. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryQ.java` | Грейс по эпизоду; сохранение `ticks` в активном эпизоде. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryI.java` | Исправлен сброс по id окна; грейс по эпизоду. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryY.java` | Длительность эпизода для `serverOpenMove`; мягче close/closed-decay. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryP.java` | Episode-aware счётчики, grace и queued-burst только при движении. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryT.java` | Окно 450 мс для sustained branch. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryV.java` | Ветка повторяющихся same-tick батчей. |
| `common/src/main/java/ac/grim/grimac/checks/impl/multiactions/MultiActionsC.java` | Ground-only inputless буфер для повторяющихся движущихся кликов. |
| `changelog/unreleased/2026-12-15-inventory-grace-episode-fixes.md` | Этот changelog. |
