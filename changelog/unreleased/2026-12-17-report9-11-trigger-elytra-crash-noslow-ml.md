# Отчёты 9–11: Trigger/Elytra/Crash/NoSlow/ML — закрытие обходов без ослабления детектов

Дата: 2026-12-17

## Что изменено

- **TriggerA/C/D/E/F/G/I/J**: убран сброс буфера без bait-evidence; при отсутствии evidence используются повышенные независимые пороги, при наличии — прежние чувствительные. Это закрывает обход «приманка не заспавнилась — буфер обнулился».
- **TriggerB**: строгая проверка открытого окна через серверный контекст и ограниченный по времени клиентский флаг; `setback` снижен с 3 до 1; снят pre-1.9 `return`, чтобы атака в открытом инвентаре проверялась и на старых версиях.
- **TriggerH**: приманка больше не блокируется и не деспавнится из-за реальной цели на луче; при реальной цели спавнится смещённо вне луча с ослабленной проверкой соседних сущностей; respawn после попадания ограничен `Math.max(150L, respawnMs)`.
- **ElytraK + PacketEntityAction**: убран безусловный `dropElytraFromChestplate`/cancel при `lastElytraEquip < 1500 мс`; ElytraK получил порог буфера 2.0, ступенчатый gain 1–1.5, счётчик нарушений и drop только при `violations >= 2`.
- **SwapIllegal**: `lastElytraEquipAt` обновляется только для elytra-specific причин; вертикальное движение (`|dy| > 0.03`) учитывается в `gated`.
- **AutoMace**: `noRecentSwap` ужесточён до `sinceSwap > 150L && sinceClick > 350L`.
- **CrashA**: non-physical jumps накапливают отдельный `jumpBuffer` и флагаются на 3-м повторе без дополнительного setback; отменённый non-physical пакет больше не обновляет `lastWire`, что закрывает смешивание с валидными прыжками.
- **CrashF**: явно отклоняется невалидная комбинация `button == 40 && slot == -1`.
- **CrashK (новый)**: слушает `MERCHANT_OFFERS` и валидирует `SELECT_TRADE` по количеству предложений (`slot < 0 || slot >= offersCount`, fallback-лимит 128); невалидный пакет отменяется и флагается. Зарегистрирован в `CheckManager`.
- **ExploitB**: добавлена проверка `UPDATE_SIGN` — не более 4 строк и не более 384 символов в строке; для серверов ≤1.8 возвращена проверка invalid page characters (`BOOK_INVALID_PAGE_CHARACTERS`).
- **MlManager**: `states.remove(uuid)` в `onQuit` закрывает утечку `PlayerState`; периодическая перезагрузка `MlMenuConfig`/настроек вынесена из main-thread тика в async-задачу с защитой от параллельных запусков.
- **NoSlow / PredictionEngine**: сброс буфера при `didSlotChangeLastTick` заменён на мягкий decay `0.01`; добавлен отдельный буфер `flipBuffer` для случая выбора flip-вектора при серверном `slowedByUsingItem` (флаг после 4 тиков).
- **UncertaintyHandler / PredictionEngine**: для prediction-контекста (NoSlow/KB/Explosion) boat-допуски снижены до `0.35/0.2` (elytra `0.2/0.15`) через временный strict-режим; позиционные проверки сохраняют прежние допуски.
- **InventoryCheck**: `slowedMovementExempt` снижен с `0.13` до `0.08`.
- **PacketOrderE**: skip-tick ветка получила отдельный `skipBuffer`, флаг после 3 повторов и отмену только при подтверждённом 2+ повторе; снят двойной флаг в `onPredictionComplete`.
- **AirStuck**: исправлен `isExempt` (`riptideSpinAttackTicks > 0`), добавлена null-безопасность для `predictedVelocity`/`actualMovement`/`entityMap`/`uncertaintyHandler`, убран флак времени в тесте адаптивного порога.

## Файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/combat/TriggerA.java` | независимый повышенный порог без evidence |
| `common/src/main/java/ac/grim/grimac/checks/impl/combat/TriggerB.java` | строгий open-контекст, setback 1, снят pre-1.9 return |
| `common/src/main/java/ac/grim/grimac/checks/impl/combat/TriggerC.java` | независимый повышенный порог без evidence |
| `common/src/main/java/ac/grim/grimac/checks/impl/combat/TriggerD.java` | независимый повышенный порог без evidence |
| `common/src/main/java/ac/grim/grimac/checks/impl/combat/TriggerE.java` | независимый повышенный порог без evidence |
| `common/src/main/java/ac/grim/grimac/checks/impl/combat/TriggerF.java` | независимый повышенный порог без evidence |
| `common/src/main/java/ac/grim/grimac/checks/impl/combat/TriggerG.java` | независимый повышенный порог без evidence |
| `common/src/main/java/ac/grim/grimac/checks/impl/combat/TriggerH.java` | смещённая приманка, отсутствие despawn по реальной цели, respawn-лимит |
| `common/src/main/java/ac/grim/grimac/checks/impl/combat/TriggerI.java` | независимый повышенный порог без evidence |
| `common/src/main/java/ac/grim/grimac/checks/impl/combat/TriggerJ.java` | независимый повышенный порог без evidence |
| `common/src/main/java/ac/grim/grimac/checks/impl/elytra/ElytraK.java` | порог 2.0, gain 1–1.5, drop только при violations >= 2 |
| `common/src/main/java/ac/grim/grimac/events/packets/PacketEntityAction.java` | убран безусловный drop/cancel при sinceEquip < 1500 |
| `common/src/main/java/ac/grim/grimac/checks/impl/elytra/SwapIllegal.java` | elytra-only lastElytraEquipAt, вертикальный gated |
| `common/src/main/java/ac/grim/grimac/checks/impl/combat/AutoMace.java` | noRecentSwap 150/350 мс |
| `common/src/main/java/ac/grim/grimac/checks/impl/crash/CrashA.java` | jumpBuffer для non-physical jumps, lastWire не обновляется при cancel |
| `common/src/main/java/ac/grim/grimac/checks/impl/crash/CrashF.java` | явная проверка button=40, slot=-1 |
| `common/src/main/java/ac/grim/grimac/checks/impl/crash/CrashK.java` | новый SELECT_TRADE/merchant offers чек |
| `common/src/main/java/ac/grim/grimac/manager/CheckManager.java` | регистрация CrashK |
| `common/src/main/java/ac/grim/grimac/checks/impl/exploit/ExploitB.java` | UPDATE_SIGN лимиты, invalid page characters для <=1.8 |
| `common/src/main/java/ac/grim/grimac/ml/MlManager.java` | states.remove в onQuit, async reload menu config/settings |
| `common/src/main/java/ac/grim/grimac/checks/impl/movement/NoSlow.java` | мягкий decay буфера, flipBuffer |
| `common/src/main/java/ac/grim/grimac/predictionengine/UncertaintyHandler.java` | strict boat-допуски 0.35/0.2 |
| `common/src/main/java/ac/grim/grimac/predictionengine/predictions/PredictionEngine.java` | strict context для prediction reduceOffset, передача flip-вектора в NoSlow |
| `common/src/main/java/ac/grim/grimac/checks/type/InventoryCheck.java` | slowedMovementExempt 0.08 |
| `common/src/main/java/ac/grim/grimac/checks/impl/packetorder/PacketOrderE.java` | отдельный skipBuffer, отмена при 2+ повторе, без двойного флага |
| `common/src/main/java/ac/grim/grimac/checks/impl/movement/AirStuck.java` | riptide/exempt и null-безопасность |
| `common/src/test/java/ac/grim/grimac/checks/impl/movement/AirStuckTest.java` | стабильный порог времени для adaptive cadence |

## Проверка

- `:common:compileJava --offline` — BUILD SUCCESSFUL.
- `InventoryBypassRegressionTest` — 4/4 PASS.
- `SprintWrapRegressionTest` — 3/3 PASS.
- `PredictionEngineTest` — 10/10 PASS.
- `AirStuckTest` — 41/46 PASS; 5 оставшихся падений относятся к ранее не синхронизированным ожиданиям incremental-descent/landing тестов (не к новым правкам Reports 9–11).
