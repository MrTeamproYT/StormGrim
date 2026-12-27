# Аудит безопасности: P0 черные окна, краши и FP

Дата: 2026-12-23

## P0 — исправлено

| Пункт | Что сделано | Файл |
|---|---|---|
| **LagWaveGuard — глобальное окно неуязвимости 1.5с** | Убрано подавление флагов completely. Теперь `LagWaveGuard` только **диагностический observer** (`onFlag`/`isWaveActive`), `Check.recordFlag()` больше не возвращает false из-за волны. Альты не могут открыть blackout для читера. | `checks/LagWaveGuard.java`, `checks/Check.java` |
| **Краш `CLICK_WINDOW slot=-1/button OOB`** | `CompensatedInventory`: `doClick` только при `0 <= slot < menu.getSlots().size()` и `0 <= button <= 40`, `markPlayerSlotAsChanged` только при `0 <= s < 64`, + try/catch. | `utils/latency/CompensatedInventory.java` |
| **NPE при `compensatedEntities.self == null`** | Guard в `CheckManagerListener` до `checkManager.onPacketReceive` — чеки не dispatch'ятся до инициализации сущности (логин/респавн/переход). | `events/packets/CheckManagerListener.java` |
| **InventoryH отменяет пакет без `shouldModifyPackets()`** | Cancel + `closeInventory()` обёрнуты в `shouldModifyPackets()`. | `checks/impl/inventory/InventoryH.java` |
| **Отменённые пакеты мутируют инвентарное состояние** | `PacketPlayerWindow` CLOSE_WINDOW теперь проверяет `!event.isCancelled()` (как CLICK_WINDOW). | `events/packets/PacketPlayerWindow.java` |

## FP — исправлено

| Пункт | Что сделано | Файл |
|---|---|---|
| **AutoTotemB роняет тотемы на 250+мс пинге** | Вычитание `ping/2` из `delta` (Grim #3026), убран дубль `blockInventoryInteractions()`, side effects только под `shouldModifyPackets()`. | `checks/impl/inventory/AutoTotemB.java` |
| **AutoTotemA вычитал полный RTT** | Заменено на `ping/2` (консистентно с B). | `checks/impl/inventory/AutoTotemA.java` |
| **InventoryO мгновенный флаг при резком повороте мыши** | Убран `delta > 12.0`, оставлен накопительный `score > 8.0`; добавлен `vehicleData != null` guard. | `checks/impl/inventory/InventoryO.java` |
| **AutoSwapC залипание buffer/session** | `buffer` и `reflectiveRestoreBuffer` сбрасываются после флага; `reflectiveRestoreBuffer` затухает через 5с. | `checks/impl/inventory/AutoSwapC.java` |

## Примечание
- `AutoTotemA` уже зарегистрирован в `CheckManager` (исправлено в предыдущем заходе).
- Инверсия приоритета `PacketPlayerWindow` (LOWEST vs LOW) не менялась: повышение рискует сломать порядок Crash-чеков; вместо этого добавлен `!event.isCancelled()` guard.
- Сервер-авторитативный `hasInventoryOpen` и глобальный decay `Check.violations` не внедрялись — требуют живого теста и несут FP-риск на легитном закрытии E.

## Проверка
- `:common:compileJava --rerun-tasks` — BUILD SUCCESSFUL
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL

## P1 — безопасно добито (без изменения порядка пакетов)
| Пункт | Что сделано | Файл |
|---|---|---|
| `LatencyUtils.addRealTimeTask` check-then-act race | Проверка `lastTransactionReceived >= transaction` перенесена внутрь `synchronized(transactionMap)` — задача не зависнет навсегда, если PONG пришёл между проверкой и добавлением. | `utils/latency/LatencyUtils.java` |
| `LatencyUtils.handleNettySyncTransaction` реентрантность | Вместо общего поля `tasksToRun` — локальный список, задачи выполняются **вне** locks `transactionMap` (вложенные вызовы не теряют/не双击ют задачи). | `utils/latency/LatencyUtils.java` |
| `CrashC` безусловный setback | `executeViolationSetback()` + `event.setCancelled(true)` теперь под `if (flag(...) && shouldModifyPackets())` — отключённый/exempt чек не откатывает и не кикает. | `checks/impl/crash/CrashC.java` |
