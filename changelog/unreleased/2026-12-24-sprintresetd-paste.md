# SprintResetD: детект paste SpacetimeSprintHandler без FP

Дата: 2026-12-24

## Почему были FP
- Эвристика `delay == lastDelay` («фиксированный delay») срабатывала на легит-игроков при стабильном 20 TPS: обычное восстановление спринта через 1–2 тика после атаки часто повторяет тот же delay.
- `ticks` считался по flying-пакетам, джиттер сдвигал delay на ±1.
- Не требовался полный цикл `STOP → ATTACK → START`, не хватало guards (gliding/flying/self null/duplicate).

## Что исправлено
- Убрана эвристика `delay == lastDelay` — главный источник FP.
- Требуется **полный цикл** `STOP_SPRINTING → ATTACK → START_SPRINTING` в окне ≤6 тиков — ровно механика paste `SpacetimeSprintHandler` (`onPreCritDrop` → `onPostAttack` → `resumeDelayTicks = 1`).
- Детект по доле 1-тиковых восстановлений: ≥6 циклов и ≥85% с `delay == 1` (одиночный легит-1-тик не флагится).
- Поддержаны все три пакета атаки: `INTERACT_ENTITY(ATTACK)`, `ATTACK` (1.21.4+), `SPECTATE_ENTITY`.
- Добавлены guards: `self == null`, teleport, duplicate, `shouldBlockMovement`, gliding/flying/water/lava/climbing, join-grace.
- Чек остаётся `experimental=true` и alert-only (без отмены пакетов).

## Изменённые файлы
| Файл | Изменение |
|---|---|
| `checks/impl/combat/SprintResetD.java` | переписан под полный цикл + долю 1-тиковых восстановлений |

## Проверка
- `:common:compileJava` / `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
