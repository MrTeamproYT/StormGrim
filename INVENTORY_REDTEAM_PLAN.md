# Inventory — red-team тест-план (StormGrim)

Документ описывает **набор атакующих сценариев** для семейства Inventory-чеков и
чеков свопа предметов, и то, **каким ассертом** каждый сценарий должен закрепляться
в регрессионном наборе. Это defensive-QA: тесты подают пакеты в сам античит и
проверяют, что он реагирует, — это не чит и не обход.

- Область: `checks/impl/inventory/*` (InventoryA–Y, InventoryPatternA, AutoSwapC,
  AutoTotemA–D) + `checks/impl/elytra/SwapIllegal`.
- Цель: не «написать чит», а получить **измеримый сигнал**: какие классы обхода
  ловятся сегодня, какие проходят, и что должно стать регрессией после фиксов.
- Легенда статусов:
  - ✅ — покрыто исполняемым тестом в `InventoryBypassRegressionTest`.
  - 🟡 — сценарий описан, тест ещё не написан (нужна инфраструктура).
  - 🔴 — известный разрыв: **сейчас не ловится** или ловится нестабильно; тест
    должен быть добавлен как «падающий» и закрыт фиксом.

---

## 0. Как запускать

```powershell
# только новый набор
.\gradlew.bat :common:test --tests "ac.grim.grimac.checks.impl.inventory.InventoryBypassRegressionTest" --console=plain

# весь модуль
.\gradlew.bat :common:test --console=plain
```

Исполняемый набор лежит в
`common/src/test/java/ac/grim/grimac/checks/impl/inventory/InventoryBypassRegressionTest.java`.

---

## 1. Модель угроз (в одном абзаце)

Сервер **не знает**, открыт ли у клиента экран **собственного** инвентаря (с 1.9
клиент вообще не шлёт об этом пакет). `player.hasInventoryOpen` выводится из
`CLICK_WINDOW` (окно 0) и сбрасывается любым `CLOSE_WINDOW`, а `inventory.openWindowID`
отражает только **серверные контейнеры** (`OPEN_WINDOW`/`OPEN_HORSE_WINDOW`).
Поэтому «двигаться с открытым своим инвентарём» само по себе серверу не доказать;
реально наказуемо то, что **требует клика по окну 0**: тихие свопы экипировки,
авто-тотем, авто-своп хотбара, «очередь кликов» — то есть **корреляция
`CLICK_WINDOW` с движением/прыжком/спринтом/использованием предмета**. Основной
таргет — не «факт открытого GUI», а **пакетная последовательность**, которую чит
обязан отправить, чтобы получить преимущество.

---

## 2. Каталог сценариев

### 2.1. Действия в мире при открытом GUI (серверное состояние)

| ID | Атакующий делает | Вход (пакеты/состояние) | Ожидаемый чек | Ассерт | Статус |
|----|------------------|--------------------------|----------------|--------|--------|
| INV-01 | Бьёт/взаимодействует с сущностью, не закрывая инвентарь | `INTERACT_ENTITY` (ATTACK/INTERACT) при `hasInventoryOpen=true` | `InventoryA` | `flagAndAlert("action=...")` вызван | ✅ `flagsEntityInteractionWhileInventoryOpen` |
| INV-02 | Начинает копать блок «из GUI» | `BlockBreak(action=START_DIGGING)` при `hasInventoryOpen=true` | `InventoryB` | `flagAndAlert()` вызван + `blockBreak.cancel()` | 🟡 |
| INV-03 | Ставит блок «из GUI» | `BlockPlace` при `hasInventoryOpen=true` | `InventoryC` | `flagAndAlert()` вызван + `place.resync()` при `shouldModifyPackets` | 🟡 |
| INV-04 | Меняет слот хотбара клавишей, не кликая контейнер | `HELD_ITEM_CHANGE` при `hasInventoryOpen=true` и подтверждённой транзакции | `InventoryE` | `flagAndAlert()` вызван | ✅ `flagsHotbarKeyChangeWhileInventoryOpen` |
| INV-05 | Кликает по окну, будучи мёртвым (ghost-loot) | `CLICK_WINDOW` при `compensatedEntities.self.isDead=true` | `InventoryJ` | `flagAndAlert()` вызван | ✅ `flagsInventoryClickWhileDead` |
| INV-06 | Дроп/свап во вторую руку «из GUI» | `PLAYER_DIGGING` (DROP_ITEM / DROP_ITEM_STACK / SWAP_ITEM_WITH_OFFHAND) при GUI открыт >300 мс | `InventoryM` | `flagAndAlert("action=...")` вызван | ✅ `flagsDiggingActionWhileInventoryOpen` |
| INV-07 | Использует предмет «из GUI» | `USE_ITEM` (или `PLAYER_BLOCK_PLACEMENT face=OTHER` на <1.9) при GUI открыт | `InventoryR` | `flagAndAlert()` вызван; не флагать, если предмет начали использовать до открытия | 🟡 |
| INV-08 | Кликает по своему инвентарю, когда он «закрыт» | `CLICK_WINDOW window=0` при `hasInventoryOpen=false`, `openWindowID=0` | `InventoryW` | `flagAndAlert(...)` вызван | 🟡 |
| INV-09 | Кликает во сне | `CLICK_WINDOW` при `isInBed=true` | `InventoryH` | `flagAndAlert("window=...")` вызван | 🟡 |

### 2.2. Движение / прыжок / спринт / поворот при GUI

| ID | Атакующий делает | Вход | Ожидаемый чек | Ассерт | Статус |
|----|------------------|------|----------------|--------|--------|
| INV-10 | Идёт с открытым своим инвентарём | 6+ тиков движения `hypot(dx,dz) > 0.2` (земля) / `>0.28` (воздух) при `hasInventoryOpen` | `InventoryD` | `flag()` после `buffer > 5` (земля) / `>10` (воздух) | 🔴 нужен prediction-harness |
| INV-11 | То же, но по `clientInventoryOpen` (из `CLIENT_STATUS`/`CLICK_WINDOW window=0`) | `CLIENT_STATUS OPEN_INVENTORY_ACHIEVEMENT` → движение | `InventoryI` | `flag()` после `buffer > 5/10` | 🔴 |
| INV-12 | Двигается с открытым **контейнером** | `openWindowID != 0` → движение | `InventoryK` | `flag()` после `buffer > 5/10` | 🔴 |
| INV-13 | Прыгает с открытым GUI | `lastOnGround && !onGround && (y-lastY) > 0.2` | `InventoryN` | `flagAndAlert("dy=...")` | 🔴 |
| INV-14 | Спринтит с открытым GUI | `isSprinting` 20+ тиков при `hasInventoryOpen` | `InventoryQ` | `flagAndAlert("ticks=...")` | 🔴 |
| INV-15 | Вращается с открытым GUI | серия `RotationUpdate` с `deltaYawABS+deltaPitchABS` | `InventoryO` | `flagAndAlert("delta=... score=...")` при `score>8` или `delta>12` | 🔴 |
| INV-16 | «Тихий» интерфейс: клик → мгновенное движение | `CLICK_WINDOW window=0` + движение в пределах окна | `InventoryY` | `flagAndAlert("silent|open ...")` | 🔴 |
| INV-17 | Очередь кликов вылетает при движении | 5+ `CLICK_WINDOW` подряд + `movedSinceOpen` | `InventoryPatternA` | `flagAndAlert("clicks=...")` при `buffer>7` | 🟡 (packet-level, без prediction) |

> Примечание по INV-10..16: это **самая ценная, но и самая дорогая** часть.
> Требуется `PostPredictionListener`-харнесс: `PredictionComplete(0, mock(PositionUpdate), true)`,
> мок `player.uncertaintyHandler` (поле `final`, ставится рефлексией) с
> `lastHardCollidingLerpingEntity.hasOccurredSince(...) = false` и
> `influencedByBouncyBlock() = false`, мок `player.predictedVelocity` (все `is*() = false`).

### 2.3. Клики, тайминги, «очередь» (silent inventory / auto-clicker)

| ID | Атакующий делает | Вход | Ожидаемый чек | Ассерт | Статус |
|----|------------------|------|----------------|--------|--------|
| INV-18 | Высылает пачку >12 кликов за тик | 13+ `CLICK_WINDOW` между двумя `Flying` при `hasInventoryOpen` | `InventoryS` | `flagAndAlert("clicks=13 ...")` | 🟡 |
| INV-19 | Ровный авто-кликер ~30–80 мс | 5+ кликов с интервалами 20–200 мс, затем `CLOSE_WINDOW` | `InventoryT` | `flagAndAlert("const-speed|flush-close ...")` | 🟡 |
| INV-20 | Очень быстрая «очередь» (≤25 мс) с движением | 5+ кликов `delta<=25`, `mean<=20`, `max<=45` при движении | `InventoryV` | `flagAndAlert("tiny=...")` при `buffer>2` | 🟡 |
| INV-21 | Статистически «машинные» клики | 8+ кликов, низкий `std`, `mean<=120`, `burst>=0.6`, движение | `InventoryU` | `flagAndAlert("p=...")` при `buffer>2.5` | 🟡 |
| INV-22 | Изолированный SWAP+CLOSE без тика | `CLICK_WINDOW type=SWAP button=40 window=0` + `CLOSE_WINDOW`, ≤1 `Flying` | `AutoSwapC` | `flagAndAlert("slot=... clicks=... flyings=...")` при `buffer>=4` | 🟡 |
| INV-23 | Бросок/firework сразу после silent-свапа | `USE_ITEM` с бросаемым предметом в руке в пределах 450 мс после клика по окну 0 | `InventoryX` | `flagAndAlert("sinceClick=...")` при `buffer>1` | 🟡 |
| INV-24 | Клик «пачкой» + движение (container) | клики по `openWindowID` + движение | `InventoryT` / `InventoryP` | `flagAndAlert(...)` | 🟡 |

### 2.4. Свопы экипировки и тотемы

| ID | Атакующий делает | Вход | Ожидаемый чек | Ассерт | Статус |
|----|------------------|------|----------------|--------|--------|
| INV-25 | Быстрый ре-тотем (offhand) | `ENTITY_STATUS=35` (pop) → `CLICK_WINDOW slot=45 / SWAP button=40` в пределах `threshold` | `AutoTotemA` | `flagAndAlert("delta=... adjusted=...")` при `adjustedDelta<threshold` | 🟡 |
| INV-26 | Ре-тотем с постоянным интервалом | серия pop→swap с малым `sd` | `AutoTotemB` | `flagAndAlert("sd=... mean=...")` | 🟡 |
| INV-27 | Pop → swap → close за ≤1 тик | `pop` → `SWAP`/`slot=45` → `CLOSE_WINDOW` | `AutoTotemC` | `flagAndAlert("swaps=... flyings=...")` при `buffer>4` | 🟡 |
| INV-28 | Тотем из хотбара в offhand без остановки | pickup тотема → offhand swap в пределах 180 мс при движении | `AutoTotemD` | `flagAndAlert(...)` | 🟡 |
| INV-29 | Свап нагрудника/элитры в воздухе | `CLICK_WINDOW slot=6 PICKUP` с элитрой в руке / `QUICK_MOVE` элитры при `!onGround` | `SwapIllegal` | `flagAndAlert("reason=airborne ...")` | 🟡 |
| INV-30 | Silent-armor экип | `QUICK_MOVE`/`SWAP` брони при `hasInventoryOpen=false` | `SwapIllegal` | `flagAndAlert("reason=silent-armor ...")` | 🟡 |

---

## 3. Известные разрывы (приоритезировано)

Ниже — то, что **сейчас проходит** и должно стать падающими тестами до фиксов.

### P0

1. **`hasInventoryOpen` управляется клиентом.**
   `CLICK_WINDOW` ставит `true`, любой `CLOSE_WINDOW` — `false`
   (`PacketPlayerWindow`). Клиент может слать `CLOSE_WINDOW`, оставляя GUI
   визуально открытым; для ≥1.9 сервер вообще не получает сигнала об открытии
   своего инвентаря.
   - Ломает: A, B, C, E, I, M, N, Q (везде, где опора на `hasInventoryOpen`).
   - Частичный костыль: `shadowOpen` в `D`/`Y`/`P` (`lastInventoryCloseAt<=120ms &&
     lastInventoryClickAt<=800ms`) — окно всего 120 мс.
   - Тест-цель: **INV-31** — «CLICK_WINDOW (window=0) → CLOSE_WINDOW → сразу
     движение/прыжок/свап»: чек обязан флагать, а не сбрасывать `wasOpen`.

2. **Любой `CLOSE_WINDOW` обнуляет `wasOpen`/`buffer` без проверки корреляции.**
   `D`, `I`, `N`, `P` при закрытии окна сбрасывают состояние; `close-moving`/
   `close-jump` флагают только если `buffer` уже накоплен (`>1.0` / `>0.5`).
   Атакующий «сбрасывает» буфер между микродвижениями.
   - Тест-цель: **INV-32** — движение 4 тика (buffer=4, ещё не флаг) →
     `CLOSE_WINDOW` → движение ещё 4 тика: суммарно должно флагнуть; сейчас
     сброс делает замер бесконечным.

3. **Grace-окна обходатся «паузами».**
   `openGraceMs=300`, `jumpGraceMs=500`; буферы `-0.25`/тик. Чит двигается
   всплесками `< 300 мс`, между ними стоит ≥2 тика — буфер не растёт.
   - Тест-цель: **INV-33** — 5 тиков движения / 2 тика покоя в цикле 30 сек:
     устойчивый паттерн должен флагать по накоплению, а не по подряд-тикам.

### P1

4. **Порог скорости слишком высокий.**
   `>0.2` (земля) / `>0.28` (воздух) в `D/I/K/L/P/Q`, `>0.18` в PatternA.
   Микро-движение 0.15–0.19 на земле не детектится вообще.
   - Тест-цель: **INV-34** — 40 тиков по 0.19/тик при открытом GUI: сейчас
     `moving=false`, флага нет.

5. **Exempt-спам.** `now - lastBlockPlaceUseItem < 150ms` (I/K/L/P) и `<80ms` (D)
   + `isSlowedByUsingItem()`. Чит чередует right-click/place и движение, оставаясь
   в exemption. Аналогично `<5000ms joinTime`, вода/лава, vehicle, elytra.
   - Тест-цель: **INV-35** — движение + `USE_ITEM` каждые 100 мс: чек не должен
     бесконечно молчать; нужен бюджет exemption (например, не более N подряд).

6. **Wall-clock статистика.** Все интервалы на `System.currentTimeMillis()`.
   Лаг-спайк/фриз искажает `mean/std`, а `AutoTotemA` дополнительно вычитает
   `ping/2` из `delta` — раздутый ping увеличивает окно «нечеловеческой» скорости.
   - Тест-цель: **INV-36** — `getTransactionPing()=400` и быстрый ре-тотем:
     должен ловиться (сейчас `adjustedDelta` уходит в 0 и глушит детект).
   - `InventoryY` жёстко `return` при `ping>250` — **INV-37** (ping-inflation bypass).

7. **Доверие клиентскому состоянию предметов.**
   `menu.getSlot(...)`, `getCarriedItemStack()` (AutoTotemD, SwapIllegal, X).
   Клиент может прислать клик с «правильным» carried/слотом, чтобы пройти
   эвристику. Нужны серверно-пересчитанные `menu` (это уже latency-компенсация,
   но `getCarriedItemStack` — из пакета).
   - Тест-цель: **INV-38** — клик с поддельным `carried=ELYTRA` при пустом
     серверном слоте: детект не должен зависеть только от `carried`.

### P2

8. **`SwapIllegal` слишком легко даёт «strong»** (риск ложных): `hotbarSwapElytra`,
   `quickMoveElytraEquip`, `silentArmorEquip` сразу делают `strong=true` →
   `buffer > 1.5 || strong` флагает с первого клика. Легитимный быстрый
   quick-move элитры стоя на земле может улететь в бан.
   - Тест-цель (FP): **INV-39** — стоя на земле, `QUICK_MOVE` элитры в слот
     нагрудника: флага быть **не должно** (или только после серии).

9. **`AutoTotemA` порог `100ms` и `buffer>1`**: одиночный быстрый своп + лаг
   может не набрать buffer; а `totemPopTransaction` сбрасывается после первого
   свопа — серия из двух свопов между pop и подтверждением не считается.

10. **`InventoryW`/`InventoryF`**: первый `CLICK_WINDOW window=0` при
    `hasInventoryOpen=false` — единственный шанс; после него состояние `true`, и
    повторные клики W не ловит. Для >1.8 F вообще выключен (Via-hack). Нужен
    счётчик «кликов без открытия» на основе `PacketPlayerWindow`-последовательности.

---

## 4. Must-NOT-flag (защита от ложных срабатываний)

Эти тесты обязательны не меньше must-flag: чек, который ловит всё, бесполезен.

| ID | Легитимный кейс | Условие | Ожидание | Статус |
|----|-----------------|---------|----------|--------|
| FP-01 | Игрок открыл **сундук** (серверный контейнер) и кликает | `openWindowID != 0`, клик по этому окну | `A/B/C/E/G/I/J/M/W` не флагают; флагают только контейнерные (K/T/P по контейнеру) по своим правилам | 🟡 |
| FP-02 | Игрок получил knockback с открытым GUI | `predictedVelocity.isKnockback()=true` | `D/I/K/L/P/Q` не флагают | 🟡 |
| FP-03 | Высокий ping | `getTransactionPing()>250` | `Y` не флагает (и это надо сохранить) | 🟡 |
| FP-04 | Сервер сам открыл инвентарь в этом тике | `serverOpenedInventoryThisTick=true` | все Inventory-чеки не флагают | 🟡 |
| FP-05 | Одиночный сдвиг после открытия | 1 тик движения, затем стоп | буфер не достигает порога, флага нет | 🟡 |
| FP-06 | Использование предмета начато до открытия GUI | `useStartedBeforeOpen && isSlowedByUsingItem()` | `R` не флагает | 🟡 |
| FP-07 | Телепорт/сетбек | `predictionComplete.getData().isTeleport()` / `blockOffsets` | все не флагают | 🟡 |
| FP-08 | Creative/Spectator | `gamemode ∈ {CREATIVE, SPECTATOR}` | все не флагают | 🟡 |
| FP-09 | Езда на лошади/в лодке | `inVehicle()` | все не флагают | 🟡 |
| FP-10 | Легитимный быстрый quick-move элитры стоя | `onGround`, не gliding, одиночный `QUICK_MOVE` | `SwapIllegal` не флагает (см. P2 п.8) | 🟡 |
| FP-11 | Легитимный ре-тотем с человеческой задержкой | `delta > threshold`, `sd` высокий | `AutoTotem*` не флагают | 🟡 |

---

## 5. Как добавить сценарий (харнесс)

В `InventoryBypassRegressionTest` уже есть рабочая база:

- `GrimPlayerFixture.initializePacketEvents()` в `@BeforeAll`.
- `GrimPlayerFixture.player()` — мок `GrimPlayer`; поля (`hasInventoryOpen`,
  `x/lastX`, `y/lastY`, `onGround`, `isSprinting`, …) ставятся напрямую.
- `player.predictedVelocity` ставим `mock(VectorData.class)` (все `is*() = false`).
- `player.compensatedEntities.self` — мок `PacketEntitySelf`; `isDead` — публичное
  поле, ставится через `GrimPlayerFixture.set(..., "isDead", true)`.
- Чек создаётся как `mock(InventoryX.class, CALLS_REAL_METHODS)`, поле `player`
  ставится рефлексией; `closeTransaction = Long.MAX_VALUE`;
  стабы: `closeInventory()` → no-op, `shouldModifyPackets()` → `false`,
  `isNoSetbackPermission()` → `true`, `flagAndAlert()/flagAndAlert(String)` → `true`.
- Пакет подаётся **реальным** `PacketReceiveEvent` с `ByteBuf`:
  - если чек парсит wrapper (`new WrapperPlayClient...(event)`), payload нужно
    **сериализовать**: `wrapper.setClientVersion/setServerVersion/setBuffer; wrapper.write()`;
  - если чек смотрит только `event.getPacketType()`, достаточно пустого буфера.
  - `ByteBuf` освобождается в `@AfterEach`.

Шаблон сценария:

```java
@Test
void invXX_<класс_обхода>() throws ReflectiveOperationException {
    InventoryX check = check(InventoryX.class);
    // предусловия: поля player/check, время, состояние
    check.onPacketReceive(event(PacketType.Play.Client.CLICK_WINDOW, wrapper));
    verify(check).flagAndAlert(anyString()); // или verify(check).flag()
}
```

Для movement-чеков (`PostPredictionListener`) дополнительно:

```java
PositionUpdate data = mock(PositionUpdate.class);
when(data.isTeleport()).thenReturn(false);
PredictionComplete pc = new PredictionComplete(0.0, data, true);
check.onPredictionComplete(pc); // повторять N тиков, обновляя player.x/lastX
```

`player.uncertaintyHandler` — `final`, поэтому ставится рефлексией:
`GrimPlayerFixture.set(player, "uncertaintyHandler", mock(UncertaintyHandler.class))`;
затем `when(uncertaintyHandler.influencedByBouncyBlock()).thenReturn(false)` и
`when(uncertaintyHandler.lastHardCollidingLerpingEntity).thenReturn(reachMock)` с
`hasOccurredSince(int) -> false`.

---

## 6. Roadmap фиксов, привязанный к тестам

| Приоритет | Фикс | Закрывает тесты |
|-----------|------|-----------------|
| P0 | **Серверный shadow-open**: `inventoryInteractionUntil = now + WINDOW` на `CLICK_WINDOW window=0`/`OPEN_WINDOW`; **не** сбрасывать по `CLOSE_WINDOW` раньше `WINDOW`; использовать его в D/I/K/N/P/Q/Y вместо/вместе с `hasInventoryOpen`. | INV-31, INV-32 |
| P0 | Убрать `wasOpen=false`/`buffer=0` из `CLOSE_WINDOW`-веток D/I/N/P; оставить только «close-flag» как усиление. | INV-32 |
| P0 | Накопление движения как **интеграл** по окну открытия, а не «подряд идущие тики»; буфер не должен обнуляться паузой < N тиков. | INV-33 |
| P1 | Снизить/сделать адаптивным порог скорости; учитывать `knownInput`/input-пакеты, а не только `hypot(dx,dz)`. | INV-34 |
| P1 | Бюджет exemption: `lastBlockPlaceUseItem`/`isSlowedByUsingItem` не должны глушить детект бесконечно; лимит подряд. | INV-35 |
| P1 | Убрать `ping/2`-вычитание из `AutoTotemA`; ограничить вклад ping; не `return` при `ping>250` в `Y`, а повышать порог/требовать больше доказательств. | INV-36, INV-37 |
| P2 | `SwapIllegal`: `hotbarSwapElytra`/`quickMoveElytraEquip`/`silentArmorEquip` не должны делать `strong` мгновенно; требуется серия/контекст. | INV-39 (FP) |
| P2 | `InventoryW/F`: считать `CLICK_WINDOW window=0` без предшествующего open-сигнала, не полагаясь на уже выставленный `hasInventoryOpen`. | INV-08 |

---

## 7. Текущее покрытие

Реализовано и проходит (4/4):

1. `flagsEntityInteractionWhileInventoryOpen` — InventoryA.
2. `flagsHotbarKeyChangeWhileInventoryOpen` — InventoryE.
3. `flagsInventoryClickWhileDead` — InventoryJ.
4. `flagsDiggingActionWhileInventoryOpen` — InventoryM.

Следующая партия (по возрастанию стоимости):
`InventoryW` → `InventoryS` → `InventoryT` → `InventoryV` → `InventoryU` →
`AutoSwapC` → `AutoTotemC` → `SwapIllegal`, затем movement-набор
`InventoryD/I/K/N/Q/O/Y/PatternA` на prediction-харнессе.

---

## 8. Definition of done

Набор считается закрытым, когда:

- все 🔴-сценарии имеют исполняемые тесты, которые **падали до фикса и проходят
  после**;
- все FP-сценарии имеют тесты «флага нет»;
- `:common:test` зелёный;
- для каждого P0/P1-фикса есть ссылка на тест в PR.
