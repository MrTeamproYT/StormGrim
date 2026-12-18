# FP-аудит обновлённого кода: AutoTotem, AirStuck, InventoryCheck

Дата: 2026-12-17

## Что исправлено

- **AutoTotemA/B/C**: удалён контейнерный путь `QUICK_MOVE тотема → HELD_ITEM_CHANGE`. Обычная смена хотбара в 600 мс после Shift-клика тотема больше не трактуется как offhand-своп; детект offhand-свопов (`slot 45`, `SWAP`/button 40, `SWAP_ITEM_WITH_OFFHAND`) сохранён без изменений. Это устраняет ложный флаг с cancel/resend/блоком/дропом тотемов у легит-игроков.
- **AirStuck**: packet-freeze путь (`shouldCancelDamage`, `onAttackWhilePacketFrozen`) теперь требует inbound-подтверждение (`lastTransReceived > lastFlyingTime`, свежесть ≤1000 мс) и `isExempt()`. Без подтверждённого ответа сервера/при exemption атаки и урон не отменяются; сам флаг и setback-логика не ослаблены.
- **InventoryCheck**: глобальный `blockInventoryInteractions()` в `onFlag()` применяется со второго флага (`violations >= 1`), а не с первого FP; алерты/нарушения не меняются.

## Изменённые файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/AutoTotemA.java` | убран HELD_ITEM_CHANGE после QUICK_MOVE тотема |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/AutoTotemB.java` | убран HELD_ITEM_CHANGE после QUICK_MOVE тотема |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/AutoTotemC.java` | убран HELD_ITEM_CHANGE после QUICK_MOVE тотема |
| `common/src/main/java/ac/grim/grimac/checks/impl/movement/AirStuck.java` | inbound-proof и isExempt в isPacketFreeze |
| `common/src/main/java/ac/grim/grimac/checks/type/InventoryCheck.java` | blockInventoryInteractions со второго флага |
| `common/src/test/java/ac/grim/grimac/checks/impl/movement/AirStuckTest.java` | обновлён тест inbound-proof + новый тест без подтверждения |

## Проверка

- `:common:compileJava --offline` — BUILD SUCCESSFUL (в составе `:common:test`).
- `AirStuckTest` — 43/48 PASS, 5 прежних падений incremental-descent/landing (не связаны с правками); новые/обновлённые тесты inbound-proof PASS.
- `InventoryBypassRegressionTest`, `SprintWrapRegressionTest`, `PredictionEngineTest` — PASS.
