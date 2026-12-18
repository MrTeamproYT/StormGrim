# 2026-12-15 — InventoryAC: GuiMove/SilentInventory по пачке click после client tick end

- **Область:** inventory / GuiMove (FlowSRC SilentInventory)
- **Причина:** FlowSRC не двигает игрока, пока серверный player-inventory открыт, поэтому ветки «движение при открытом инвентаре» и часть cycle-эвристик `InventoryAB` не срабатывают. При этом его `SilentInventory` ставит player-inventory клики в очередь и пишет их **сразу после** пакета `CLIENT_TICK_END` (1.21.2+), тогда как ванильный клиент отправляет клик из обработчика экрана и обычно не в том же flush, что tick end.
- **Добавлено:**
  - Новая экспериментальная проверка `InventoryAC` (`grim.inventory.tick_end_click`). Она считает только player-inventory клики (window id 0), которые являются следующим пакетом после `CLIENT_TICK_END` и пришли в пределах 5 мс от него.
  - Дополнительные условия: клик сделан при горизонтальной скорости `<=0.08`, незадолго до него было реальное движение (`<=1500 мс`), игрок не в creative/spectator, не в транспорте/кровати, нет teleport/block-offsets/push-uncertainty.
  - Серия из `>=6` таких кликов с интервалом `<=5000 мс` и span `>=500 мс`, после которой идёт реальный close player-inventory не позже `350 мс` от последнего клика. Один случайный клик после tick end не флагует; серия сбрасывается любым обычным (не tick-end) player-inventory кликом.
  - При срабатывании: alert, `needResend`, закрытие инвентаря через существующий `closeInventory()` (с учётом `shouldModifyPackets()` и прав). Синтетический close и close во время `closeTransaction` игнорируются, чтобы не было рекурсии.
  - Проверка зарегистрирована в `CheckManager`; добавлена в `checks/*.yml` как `experimental` и в пример `enabled-experimental-checks` для en/ru.
- **FP-политика:** проверка `experimental`, работает только при native 1.21.2+ (сервер и клиент), требует серию из разных tick-end, а не один пакет. Обычный drag-click в одном тике не набирает серию: после первого клика `tickEndPending` сбрасывается, поэтому следующий клик без нового tick end серию ломает. Старые проверки не ослаблялись.
- **Ограничение:** на 1.8/1.16.5 проверка неприменима (там нет `CLIENT_TICK_END`); на 1.21.2+ через Via для старых клиентов `supportsEndTick()` её отключает.
- **Проверка:** `:common:compileJava :bukkit:shadowJar -x test` — BUILD SUCCESSFUL. Jar: `bukkit/build/libs/stormgrim-bukkit-1.0.02.jar`.
- **Live-проверка:** Paper 1.8 / 1.16.5 / 1.21.11 не запускалась; результат ограничен компиляцией и сборкой.

## Файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryAC.java` | Новая experimental-проверка tick-end click серии для player inventory. |
| `common/src/main/java/ac/grim/grimac/manager/CheckManager.java` | Регистрация `InventoryAC`. |
| `common/src/main/resources/checks/*.yml` | `InventoryAC.enabled: true` (experimental) во всех языковых дефолтах (13 файлов). |
| `common/src/main/resources/config/en.yml` | Пример `InventoryAC` в `enabled-experimental-checks`. |
| `common/src/main/resources/config/ru.yml` | Пример `InventoryAC` в `enabled-experimental-checks`. |
| `changelog/unreleased/2026-12-15-inventoryac-tick-end-click.md` | Этот changelog. |
