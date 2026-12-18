# 2026-12-13 - AntiPushA: FP-safe rewrite and stable identity

- **Область:** movement / inventory / team collision
- **Риск:** средний; `AntiPushA` намеренно сужен до одного высоконадёжного сценария, реальные push-читы с несколькими сущностями или в спорных состояниях временно не детектируются
- **FP-риск:** низкий; несколько сущностей, неопределённая интерполяция, поршни/блоки, KB/взрыв/тридент, лёд/слизь/мёд, креатив/спектатор и Bedrock исключены
- **Проверка:** `.\gradlew.bat :common:compileJava` — успешно; финальная сборка jar выполняется отдельно

## AntiPushA

- Добавлен `stableKey = "grim.movement.anti_push"`. Предупреждение `has no stableKey declared` больше не появляется, legacy-ключ `grim.legacy.antipusha` не используется.
- Проверка переведена в alert-only по умолчанию: `setback = -1`, явные `setbackIfAboveSetbackVL()` убраны. Детект и алерты остаются, движение игрока проверкой не откатывается.
- Вместо «любого длительного оверлапа» проверяется один высоконадёжный случай:
  - клиент 1.9+ и поддерживаемый entity push (`pushRange` не пуст);
  - ровно одна pushable-сущность рядом (`entityCount == 1`), иначе толпа/питомцы/встречные push пропускаются;
  - перекрытие строго по X/Z и по Y не менее `0.10` (стояние на сущности больше не считается push);
  - сущность — игрок, не едет в транспорте, интерполяция подтверждена;
  - другой игрок не в креативе/спектаторе, не Bedrock, не NPC;
  - другой игрок реально движется (`interpVelEstimate` по X/Z не меньше `0.02`);
  - игрок стоит на земле, не движется по X/Z больше `0.01`, не жмёт ввод (для 1.21.2+);
  - ожидаемый push считается по центрам игроков и должен быть не меньше `0.015`; диапазон `pushRange` используется только для проверки, что симулятор увидел тот же push, а не как середина диапазона (она всегда занижена, так как диапазон включает ноль).
- Один флаг на непрерывный эпизод. Состояние сбрасывается при движении, смене цели, отсутствии контакта (5 чистых тиков) и на всех ранних выходах.
- Убраны штрафы за скорость, `collisions > 1`, глубокий оверлап и «центр» — они усиливали FP в толпе и на льду, не доказывая игнор push.
- Добавлены пропуски: KB/explosion/trident, `firstBreadKB`, `likelyExplosions`, вода/лава/кровать, gliding/swimming, поршни/`blockPushes`, fishing rod, slime/honey/ice/bouncy, bubble/scaffolding/shulker/glitchy block, hard border, shulker nearby, vehicle/gliding/teleport transitions, hard colliding entity, stuck speed, горизонтальная коллизия и близость блока.

## Inventory/window consistency

- `isFakeClose` теперь считает `serverOpenWindowID` авторитетным. Закрытие старого окна больше не сбрасывает только что открытое новое окно.
- `closeInventory()` отправляет synthetic close для `serverOpenWindowID`, если транзакционно подтверждённый `openWindowID` ещё равен нулю.
- `InventoryI` игнорирует fake/synthetic close и использует общий `isPlayerInventoryWindow`.
- `InventoryK` учитывает `serverOpenWindowID`, поэтому не «слепнет» в первые тики после открытия контейнера.
- `MultiActionsC/D` больше не считают `knownInput.moving()` или спринт сами по себе движением; нужен реальный горизонтальный сдвиг. Добавлены push/KB/slime/honey/ice guards, synthetic close игнорируется.
- `InventoryAA/AB` также требуют реальный горизонтальный сдвиг и получили KB/explosion/trident и slime/honey/ice guards.
- `EntityPredicates.canBePushedBy` исправлен по семантике `CollisionRule`: `PUSH_OTHER_TEAMS` больше не включает push внутри своей команды, `PUSH_OWN_TEAM` — между разными командами.

## Файлы

| Файл | Что изменилось |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/movement/AntiPushA.java` | Полный FP-safe rewrite: `stableKey`, alert-only, один движущийся игрок, строгий vertical overlap, проверка ожидаемого push по центрам и `pushRange`, сброс состояния, расширенные исключения. |
| `common/src/main/java/ac/grim/grimac/utils/team/EntityPredicates.java` | Исправлена семантика `CollisionRule.PUSH_OWN_TEAM` / `PUSH_OTHER_TEAMS`. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryAA.java` | Движение только по фактическому X/Z, добавлены KB/trident/explosion и slime/honey/ice guards. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryAB.java` | Движение только по фактическому X/Z, добавлены KB/trident/explosion и slime/honey/ice guards. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryI.java` | Fake/synthetic close игнорируются, окно 0 проверяется через `isPlayerInventoryWindow`, учитывается `serverOpenWindowID`. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryK.java` | Учитывает `serverOpenWindowID` в дополнение к `openWindowID`. |
| `common/src/main/java/ac/grim/grimac/checks/impl/multiactions/MultiActionsC.java` | Ввод/спринт больше не считаются движением; добавлены push/KB/slime/honey/ice guards; контейнер учитывает `serverOpenWindowID`. |
| `common/src/main/java/ac/grim/grimac/checks/impl/multiactions/MultiActionsD.java` | Synthetic close игнорируется, движение только фактическое, добавлены push/KB/slime/honey/ice guards, `serverOpenWindowID` учитывается. |
| `common/src/main/java/ac/grim/grimac/checks/type/InventoryCheck.java` | `closeInventory()` выбирает `serverOpenWindowID`, если `openWindowID` ещё 0. |
| `common/src/main/java/ac/grim/grimac/utils/latency/CompensatedInventory.java` | `isFakeClose` считает `serverOpenWindowID` авторитетным и не принимает close старого окна. |
| `changelog/unreleased/2026-12-13-antipush-fp-safe.md` | Эта запись. |
