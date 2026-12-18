# 2026-12-15 - Безопасные upstream FP-фиксы (Grim/LightningGrim)

- **Категория:** movement / prediction / packets / inventory
- **Причина:** аудит upstream-коммитов выявил исправления ложных срабатываний, которые не ослабляют детект читеров: исправляют ванильную симуляцию, порядок транзакций и граничные случаи без изменения порогов детекта.
- **FP-риск:** снижается (фиксы только убирают ложные срабатывания на ванильных действиях); детект читеров не ослаблен.
- **Проверка:** `:common:compileJava`.

## Что изменено

- `Riptide`: нулевая длина взгляда больше не приводит к NaN при расчёте запуска riptide.
- `PacketEntityCamel`: для dash используется `VectorUtils.normalize(player, ...)` вместо сырого `.normalize()`.
- `PacketPlayerAttack`: добавлен `shouldPredictAttackSlow(...)`, исключающий `ABSTRACT_HANGING` из prediction attack-slow.
- `PacketPlayerRespawn`: задача восстановления еды привязана к `lastTransactionSent` вместо `lastTransactionReceived` (корректная задержка).
- `Collisions`: `maybeBackOffFromEdge`/`isAboveGround` используют `canFallAtLeast(...)`; стена больше не считается землёй, учтены боксы 1.20.5+/1.21.5+.
- `UncertaintyHandler`: вертикальное смещение воды/лавы на bouncy-блоках учитывает `influencedByBouncyBlock()`.
- `MovementTicker.applyBlockBounce`: используется `predictedVelocity.preUncertainty`, если скорость падения меньше.
- `MovementCheckRunner`: добавлено исключение `hiddenBeforeKnockback` перед сбросом `lastPointThree`.
- `CorrectingPlayerInventoryStorage`: добавлен `isServerChangeInFlight(slot)` и отложенная до 40 тиков ресинхронизация слота, пока серверное изменение в пути; прямое `pendingFinalizedSlot.remove(key, value)`.
- `CompensatedWorld`: перенесён real-time transaction/revert flow `handlePredictionConfirmation`; `applyBlockChanges` разделён на `revertPredictions` (обёртка `applyBlockChanges` сохранена для pre-1.19 scheduler).
- `GrimPlayer` + `PlayerBaseTick`: добавлен `baseTickApplied` для swim-hop/climbable, сбрасывается в `doBaseTick`.

## Файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/utils/nmsutil/Riptide.java` | Guard нулевой длины взгляда (NaN). |
| `common/src/main/java/ac/grim/grimac/utils/data/packetentity/PacketEntityCamel.java` | Ванильная нормализация вектора dash. |
| `common/src/main/java/ac/grim/grimac/events/packets/PacketPlayerAttack.java` | Исключение `ABSTRACT_HANGING` из attack-slow prediction. |
| `common/src/main/java/ac/grim/grimac/events/packets/PacketPlayerRespawn.java` | Ключ real-time задачи еды по `lastTransactionSent`. |
| `common/src/main/java/ac/grim/grimac/utils/nmsutil/Collisions.java` | `canFallAtLeast` для sneak-edge/wall ground. |
| `common/src/main/java/ac/grim/grimac/predictionengine/UncertaintyHandler.java` | Bouncy-блоки для воды/лавы. |
| `common/src/main/java/ac/grim/grimac/predictionengine/movementtick/MovementTicker.java` | Pre-uncertainty скорость падения при bounce. |
| `common/src/main/java/ac/grim/grimac/predictionengine/MovementCheckRunner.java` | `hiddenBeforeKnockback` перед сбросом point-three. |
| `common/src/main/java/ac/grim/grimac/utils/lists/CorrectingPlayerInventoryStorage.java` | Отложенный ресинк слота при серверном изменении в пути. |
| `common/src/main/java/ac/grim/grimac/utils/latency/CompensatedWorld.java` | Real-time transaction/revert flow предсказанных блоков. |
| `common/src/main/java/ac/grim/grimac/player/GrimPlayer.java` | `baseTickApplied` для swim-hop/climbable. |
| `common/src/main/java/ac/grim/grimac/predictionengine/PlayerBaseTick.java` | Сброс `baseTickApplied` в `doBaseTick`. |
| `changelog/unreleased/2026-12-15-fp-safe-grim-batch.md` | Этот changelog. |
