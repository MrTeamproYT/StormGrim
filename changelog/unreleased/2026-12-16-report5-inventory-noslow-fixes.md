# Отчёт 5: закрытие обходов inventory/NoSlow и снижение FP

Дата: 2026-12-16

## Что изменено

- **A1**: повторный `USE_ITEM` в пределах 60 мс / 2 тиков после `RELEASE_USE_ITEM` больше не сбрасывает `slowedByUsingItem` — состояние остаётся замедленным, движение проверяет prediction `NoSlow`.
- **A2**: убран жёсткий ping-гейт `ping <= maxPing` из веток `NoSlowPacket`; при высоком пинге повышается только требуемое число циклов (`minCycles + 2`).
- **A3**: порог `slowedMovementExempt` снижен с `0.20` до `0.13` бл/тик.
- **A4/B1**: `InventoryD` close-moving-cycles считает интервалы по буферу на 12 cycles за 15 с: быстрые серии (3+ цикла, span <= 3 с и <= 1.5 с между циклами) или периодические серии (6+ циклов, средний интервал <= 3 с). Три медленных легит-цикла в 4 с больше не флагаются; период 2 с закрывается на 6-м цикле.
- **A5**: `InventoryAB` учитывает moving-клик-циклы (убрано `sessionMovingClicks == 0`) и quick-close больше не требует двух тиков движения при открытом GUI.
- **A6**: `ChestStealer` больше не сбрасывается по `hasInventoryOpen` (fake-close использует доверенный window-id), ширина drag рассчитывается по меню (`HopperMenu` = 5, `DispenserMenu` = 3, player inventory = 9), добавлена ветка для темпа 100–130 мс без мгновенного decay.
- **A7**: `AutoSwapC` оценивает SWAP при любом числе кликов в сессии; паддинг-клики добавляют вклад в buffer (до +0.75).
- **A8**: `AutoTotemC` ловит delayed-close до 600 мс после свапа со ступенчатым весом (200 мс delay = 0.5), а не только `flyingsSinceSwap <= 2`.
- **A9**: `InventoryAC` включает legacy-путь pre-tick click для Via/старых клиентов (`canSkipTicks()`), а не только `supportsEndTick()`.
- **A10**: `InventoryN` снижен grace открытия до 50 мс и убран exempt по `isSlowedByUsingItem()`.
- **A11/B6**: `InventoryT` не обнуляет score контейнерных кликов при интервале 500–2000 мс (мягкий decay 0.25); `slow-const-speed` требует 6 кликов и spread <= 12 мс.
- **B2**: `ChestStealer closeBurst` требует `totalClicks >= 8`, `fastClicks >= 6`, `buffer >= 4.0`.
- **B3**: `InventoryI` click-moving порог поднят с 6 до 10 для снижения FP на инерции.
- **A12**: без изменений — `didSlotChangeLastTick` для `canSkipTicks()` уже ограничен одним грантом на использование.

## Файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/events/packets/PacketPlayerDigging.java` | A1: повторный USE не сбрасывает slowed |
| `common/src/main/java/ac/grim/grimac/checks/type/InventoryCheck.java` | A3: порог slowed exempt 0.13 |
| `common/src/main/java/ac/grim/grimac/checks/impl/badpackets/NoSlowPacket.java` | A2: ping-гейт заменён на +2 цикла, покрыты все ветки |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryD.java` | A4/B1: 12-слотовый буфер, rapid/periodic детект |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryAB.java` | A5: moving-клик-циклы и quick-close без openTicks |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/ChestStealer.java` | A6/B2: окно fake-close, drag width меню, темп 100–130 мс, closeBurst пороги |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/AutoSwapC.java` | A7: SWAP оценивается без лимита кликов, паддинг в score |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/AutoTotemC.java` | A8: delayed-close до 600 мс со ступенчатым весом |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryAC.java` | A9: legacy pre-tick путь для canSkipTicks клиентов |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryN.java` | A10: grace 50 мс, снят slowed exempt |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryT.java` | A11/B6: удержание container score, slow-const 6 кликов <=12 мс |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryI.java` | B3: click-moving порог 10 |

## Проверка

- `:common:compileJava --offline` — BUILD SUCCESSFUL.
- `InventoryBypassRegressionTest` — 4/4 PASS.
- `SprintWrapRegressionTest` — 3/3 PASS.
