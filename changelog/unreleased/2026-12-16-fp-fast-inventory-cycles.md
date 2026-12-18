# FP при быстрых open/click/close циклах в движении

Дата: 2026-12-16

## Причина

При беге инерция после открытия инвентаря сохраняется 2–3 тика (примерно 0.28 → 0.15 → 0.08 → 0.045 бл/тик). Быстрые циклы «открыл → кликнул → закрыл» в этот момент накапливали suspicion в InventoryD/I/P/Y/L/G, а InventoryF флагал клик по окну 0 (собственный инвентарь) после быстрого закрытия. Episode-grace не обновлялся на быстром reopen, поэтому проверки видели старый `startAt`.

## Что изменено

- **InventoryF**: клики по `windowId == 0` / player inventory больше не флагаются; проверка оставлена для container-window кликов без открытого GUI.
- **InventoryI**: добавлен per-open `lastOpenAt` и 250 мс grace на инерцию после открытия/реопена (click-moving и prediction).
- **InventoryL**: grace открытия считается от последнего реального открытия (`lastInventoryOpen` / `lastOpenAt`), а не от старого episode start.
- **InventoryY**: `serverOpenMove` требует `openTicks > 3`, убрана ветка по старому episode `activityStart`.
- **InventoryD**: `close-moving` порог поднят с `>1.0` до `>4.0`, buffer сбрасывается на реальном close; rapid `close-moving-cycles` теперь требует 5 циклов вместо 3.
- **InventoryP**: `clicksThisWindow` и `queuedBurstTicks` сбрасываются на close/новом open; `suspiciousBurst` требует 4 клика за 300 мс, `suspiciousRhythm` — 3 клика с интервалом ≤60 мс.
- **InventoryG**: buffer сбрасывается на реальном close, чтобы одиночные ENTITY_ACTION в быстрых циклах не накапливались между сессиями.

## Файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryF.java` | не флагать клики по player inventory window 0 |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryI.java` | per-open grace 250 мс на инерцию |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryL.java` | grace от последнего открытия |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryY.java` | serverOpenMove только по openTicks > 3 |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryD.java` | close-moving >4.0, reset buffer на close, rapid 5 циклов |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryP.java` | сброс счётчиков на close/open, пороги burst/rhythm |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryG.java` | сброс buffer на close |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryP.java` | + stableKey `grim.inventory.click_move_pattern` |
