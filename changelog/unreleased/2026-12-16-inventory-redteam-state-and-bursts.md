# Inventory red-team: state machine, fake-close, bursts, Via corridors

## Что исправлено

### Доверенная модель инвентаря
- `CompensatedInventory.isFakeClose` больше не принимает close контейнера (`id != 0`) при полностью закрытом окне — такой пакет не сбрасывает открытый инвентарь и не обнуляет инвентарь-эпизод.
- `PacketPlayerWindow` валидирует `CLICK_WINDOW` по известному окну (`isKnownWindow`): клики в неизвестный/stale window-id не помечают инвентарь открытым и не обновляют контекст.
- Перед `handleInventoryOpen` фиксируются `inventoryOpenBeforeClick`, `inventoryRecentBeforeClick` и быстрый self-reopen (`recordInventoryQuickReopen`).
- `InventoryCheck.closeInventory()` больше не инжектит синтетический клиентский `CLOSE_WINDOW` в receive-pipeline: состояние обновляется напрямую, реальный close не путается с действием игрока, убран разъезжающийся `closePacketsToSkip`.
- Добавлены канонические `inventoryContextActive()`, `recordRapidInventoryClickClose`, `isConfirmedFakeCloseCycle`, лимит сбросов `inventoryActivityStart` (`20` / `60 с`).

### Детекты
- `ChestStealer`: клики с дельтой `< 5 мс` больше не игнорируются (batched-click bypass), drag-шаги остаются исключены; порог `total >= 8 && fast >= 6 && streakHasJump && buffer > 5`.
- `InventoryS`: `QUICK_CRAFT` учитывается, «бесплатные» 12 кликов/тик снижены до 6, отдельно контролируются старты драга/длина драга; иначе драг-лут и batching невидимы.
- `MultiActionsC`: sneak считается сильным сигналом на всех версиях (включая Via `1.16.5` без `PLAYER_INPUT`), движение снижено до `> 0.05`, sneak-only требует дополнительного подтверждения (без FP на первый residual-тик).
- `InventoryD/K/L/I/P`: движение снижено до `~0.05` земли / `0.12` воздуха, добавлены слизь/мёд/лёд, эпизод берётся из `inventoryActivityStart`; post-close движение учитывается только через `isConfirmedFakeCloseCycle` (3 подтверждённых rapid click→close цикла) — обычное закрытие GUI + бег по-прежнему не флагает.
- `InventoryD`: добавлен учёт повторяющихся `click→close` в движении (rolling 4 с, 3 цикла) — ловит цикл на «коридорной» скорости (`< 0.2`).
- `InventoryP`: счётчики `movedWhileOpen`/`clicksThisWindow`/`queuedBurstTicks` больше не сбрасываются при смене `episodeStart`, очистка только после >5 с реального простоя.
- `InventoryG/M/N/O/Q`: учтён контейнерный open и подтверждённый fake-close цикл; `ID 0` больше не «разоружает» проверки; у `InventoryN` порог поднят, чтобы первый прыжок у честно открытого инвентаря не флагал.
- `InventoryU/V`: медленный равномерный tempo-branch (`~160–500 мс`, низкий std/spread/CV) и расширенный tiny/long парный паттерн (`2 клика/тик` через `~300 мс`), история не сбрасывается на fake-close.
- `InventoryT`: slow constant-speed перед close, стационарный клик между движущимися больше не обнуляет score.
- `InventoryW`: stale/unknown container-id и клики, бывшие in-flight на момент close, не флагаются как `player inventory while closed`.
- `InventoryAB`: учтён `inventoryActivityStart`/rapid-cycle контекст, движение снижено до `0.05`, расширены интервалы сессий и разрешён смешанный `moving/stationary` click set без потери детекта.
- `InventoryAC`: добавлен альтернативный pre-tick/Flying-aligned branch (не требует только `CLIENT_TICK_END`), для клиентов без tick-end пакета — отдельное окно 1 мс.
- `AutoSwapC`: SWAP-кнопки `0–8`, no-close сессии, допуск одного Flying между swap/close, меньший штраф при `clientWasSkippingTicks`.
- `AutoTotemA/B/C`: добавлен контейнерный путь (`QUICK_MOVE` тотема → `HELD_ITEM_CHANGE`), минимум samples поднят до 3, пересчитаны `flyingsSincePop`/`flyingsSinceSwap`.
- `SwapIllegal`: расширен на не-броневые silent-swap (тотем/оружие/зелья и т.п.), не делает полный early-return для спокойной честной экипировки, расширены интервалы/`airborne`, `fallDistance > 0` больше не единственный признак.

## FP-защита
- Пост-close контекст активируется только при подтверждённом повторяющемся `click→close` (≥3) — обычное закрытие инвентаря и бег не считаются «инвентарём открытым».
- Все рискованные проверки остаются `experimental = true`; новых включённых по умолчанию проверок нет; ключи конфигов, имена проверок и версия `1.0.02` не менялись.

## Ограничение
- Полностью серверно детектировать удержание W у стены на Via-клиенте `1.16.5` без ложных срабатываний нельзя: клиент не отправляет `PLAYER_INPUT`/`CLIENT_TICK_END`. Это оставлено как известное ограничение, без ложного флага.

## Изменённые файлы
| Файл | Изменение |
| --- | --- |
| `common/src/main/java/ac/grim/grimac/player/GrimPlayer.java` | контекст инвентаря, rapid click-close/reopen, лимит сбросов activity |
| `common/src/main/java/ac/grim/grimac/events/packets/PacketPlayerWindow.java` | валидация окон, pre-click контекст, rapid close |
| `common/src/main/java/ac/grim/grimac/utils/latency/CompensatedInventory.java` | fake-close контейнера, окна, игра |
| `common/src/main/java/ac/grim/grimac/checks/type/InventoryCheck.java` | close без synthetic injection |
| `ChestStealer.java`, `InventoryS.java` | same-tick батчи, QUICK_CRAFT |
| `MultiActionsC.java` | sneak/Via/порог движения |
| `InventoryD.java`, `InventoryI.java`, `InventoryK.java`, `InventoryL.java`, `InventoryP.java` | пороги, эпизоды, fake-close guard |
| `InventoryG.java`, `InventoryM.java`, `InventoryN.java`, `InventoryO.java`, `InventoryQ.java` | контейнерный/fake-close контекст |
| `InventoryT.java`, `InventoryU.java`, `InventoryV.java`, `InventoryW.java` | tempo/burst/stale-close |
| `InventoryAA.java`, `InventoryPatternA.java`, `InventoryY.java`, `InventoryZ.java` | канонический контекст |
| `InventoryAB.java`, `InventoryAC.java` | сессии/пути детекта |
| `AutoSwapC.java`, `AutoTotemA.java`, `AutoTotemB.java`, `AutoTotemC.java` | swap/no-close/контейнерный totem |
| `SwapIllegal.java` | silent non-armor swaps |
