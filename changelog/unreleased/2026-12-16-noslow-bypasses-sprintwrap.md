# NoSlow полный обход (Release→Use, slot-change) + Sprint-wrap InventoryBypass

Дата: 2026-12-16
Версия: 1.0.02

## Суть

Red-team-проход показал полные обходы NoSlow и обход inventory-пачек (#2499, Full Sprint InvMove).
Закрыт и только он, без ослабления реальных детектов.

### A1. Release→Use-пинболл (same-tick noslow)
Раньше `RELEASE_USE_ITEM` сразу гасил slowed, а следующий `USE_ITEM` в том же тике снова включал его,
поэтому на приёмке движения slowed уже был false и `NoSlow` не проверял.

Теперь релиз запоминает момент (`lastItemReleaseTimestamp`/`lastItemReleaseTick`), и повторный
`USE_ITEM` в пределах `RELEASE_USE_COOLDOWN_MS` (60 мс) и `SLOT_CHANGE_GRACE_TICKS` (2 тика)
**не** включает slowed и гасит его. Цикл даёт «движение при заявленном использовании предмета»
→ `NoSlow` срабатывает.

`NoSlowPacket` получил tick-based ветку `release-use` (циклы релиз→использование с нулевой
задержкой), чтобы ловить именно same-tick паттерн (прежний ms-коридор его пропускал по построению).

### A2. Slot-change-цикл
Раньше `HELD_ITEM_CHANGE`/движение гасили slowed бесконечно (для `canSkipTicks()` клиентов),
и `NoSlow` был слеп на приёмке движения.

Теперь:
- гашение по слоту ограничено `releaseTooSoon()`; после реального релиза use слот-цикл slowed не сбрасывает;
- для `canSkipTicks()` клиентов допускается только **один** слот-грант на одно использование
  (`itemUseSlotChangeGraceUsed`), затем slowed сохраняется;
- `NoSlow.didSlotChangeLastTick` учитывается и для `canSkipTicks()` клиентов;
- `NoSlowPacket` расширен веткой `slot-switch-use` (переключение слота рядом с использованием при движении/спринте).

### A3/Б1. `isSlowedByUsingItem()` больше не полный иммунитет
`InventoryD/K/I` ранее `return`-или на любом slowed → чек выпадал из игры. Заменено на
`InventoryCheck.slowedMovementExempt(horizontal)`: освобождение только если slowed **и** движение
≤ 0.20. Полноскоростное движение под фейковым slowed-состоянием снова проверяется.

### В1/В2. Анти-FP NoSlow-семейства
- `NoSlowPacket` offhand-swap: требует `sprinting` + slowed + окно 300 мс (убрана ветка по
  «недавнему использованию»), снижает FP легит-паттерна «F при sprint-eat».
- `MultiActionsE`: версión-гейт расширен с ≤1.7.10 до ≤1.8 (включая ViaRewind 1.8), убрано
  ложное срабатывание на ванильных swing-анимациях еды/блока.

### #2499. Sprint-wrap inventory-пачки (SprintWrap)
Отдельная проверка `SprintWrap` (experimental) отслеживает хронологию пакетов внутри одного тика:
`STOP_SPRINTING → CLIENT_STATUS(OPEN_INVENTORY_ACHIEVEMENT) → CLICK_WINDOW → CLOSE_WINDOW → START_SPRINTING`.
Флаг только при ≥3 идентичных повторов (hash), буфер ≥2.0, инвентарь закрыт, окно 2 тика + 100 мс.
Имена/ключи конфигов не менялись.

## Файлы

| Файл | Изменение |
|------|-----------|
| `common/.../events/packets/PacketPlayerDigging.java` | release-tick трекинг; `handleUseSlotChange`, один слот-грант для `canSkipTicks()`; `releaseTooSoon()` |
| `common/.../utils/data/PacketStateData.java` | флаг `itemUseSlotChangeGraceUsed` |
| `common/.../player/GrimPlayer.java` | поля `lastItemReleaseTimestamp`, `lastItemReleaseTick` |
| `common/.../checks/impl/movement/NoSlow.java` | учёт `didSlotChangeLastTick` для `canSkipTicks()` |
| `common/.../checks/type/InventoryCheck.java` | хелпер `slowedMovementExempt(horizontal)` |
| `common/.../checks/impl/inventory/InventoryD.java` | снят `isSlowedByUsingItem()` из exempt; порог по движению |
| `common/.../checks/impl/inventory/InventoryK.java` | снят `isSlowedByUsingItem()` из exempt; порог по движению |
| `common/.../checks/impl/inventory/InventoryI.java` | снят `isSlowedByUsingItem()` из exempt; порог по движению |
| `common/.../checks/impl/badpackets/NoSlowPacket.java` | tick-based ветки `release-use`, `slot-switch-use`; анти-FP offhand-swap |
| `common/.../checks/impl/multiactions/MultiActionsE.java` | версión-гейт swing ≤1.8 |
| `common/.../checks/impl/inventory/SprintWrap.java` | новая проверка #2499 |
| `common/.../checks/impl/packetorder/PacketOrderProcessor.java` | tick-counter и вызов `SprintWrap` до сброса флагов |
| `common/.../manager/CheckManager.java` | регистрация `SprintWrap` |
| `common/src/test/.../inventory/SprintWrapRegressionTest.java` | регрессионные кейсы #2499 |

## Результат

- `:common:compileJava` — BUILD SUCCESSFUL.
- `SprintWrapRegressionTest` (3 кейса) — PASS.
- `InventoryBypassRegressionTest` — PASS.
