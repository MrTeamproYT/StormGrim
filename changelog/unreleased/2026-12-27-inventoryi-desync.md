# InventoryI: десинк состояния GUI

Дата: 2026-12-27

## Проблема
`clientInventoryOpen` сбрасывался в `false` **только** по `CLOSE_WINDOW(0)` (`isPlayerInventoryWindow`). При 1.9+ закрытии контейнера / синтетическом close / задержке `CLOSE_WINDOW` флаг оставался `true`, а `onPredictionComplete` его не синхронизировал — чек продолжал считать GUI открытым и копил `buffer` на обычном движении → ложные `click-moving` / `moving`.

## Исправление (`checks/impl/inventory/InventoryI.java`)
- `onPacketReceive`: при отсутствии `inventoryContextActive()` и `hasInventoryOpen` сбрасывать `clientInventoryOpen=false`, `buffer=0`, `wasInventoryOpen=false`.
- `CLOSE_WINDOW`: при реальном закрытии сбрасывать `buffer=0` и `wasInventoryOpen=false`.
- `onPredictionComplete`: добавить `!player.hasInventoryOpen` в условие закрытия и сбрасывать `clientInventoryOpen=false`.

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
- `:common:test` — 392 теста, те же 7 падений в `AirStuckTest` (фикстуры под PE 2.15.2), новых регрессий нет.
