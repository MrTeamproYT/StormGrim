# InventoryO / InventoryD / InventoryS / AutoSwapC / AirStuck: FP-фиксы 26.12 (вечер)

Дата: 2026-12-26

## Исправленные FP
| Чек | Проблема | Фикс |
|---|---|---|
| `InventoryO` | `delta=8.47 score=8.47` — один поворот на 8.47° после закрытия GUI (pending-close / RTT) давал флаг ×7 | `inventoryGuiOpen() && !inventoryClosePending()`, сброс `score` при закрытии, требуется `>=4` сэмплов поворота и `score > 12.0` за 400 мс |
| `InventoryD` | Быстрый E→клик→E давал FP: `singleQuickOpenClickClose()` кэшировал `quickEpisodeAllowed` один раз на `episodeId` и не видел клик, пришедший после открытия | Убран кэш `quickEpisodeId/quickEpisodeAllowed`, перерасчёт каждый вызов с окном 500 мс; в `InventoryD` буфер/счётчик сбрасываются на быстром цикле + grace `ping > 250 мс` |
| `InventoryS` | `closed-gui-burst` флагал MouseTweaks/ItemScroller (3+ клика за 1000 мс без движения) | Ветка `closed-gui-burst` удалена полностью; остался только детект кликов при одновременном движении |
| `AutoSwapC` | `slot=41 clicks=1 flyings=8 close=false` — одиночный SWAP + 8 flying-тиков накапливал буфер каждые 250 мс | Пинг-адаптивный `noCloseTimeoutMs() = clamp(ping+200, 250, 450)`; decay при `!hadClose && clicks==1 && flyings>=6`; гейты teleport/blockOffsets/GM |
| `AirStuck` | FP на лодке и на льду при коротком `shortFreeze` | `checkVerticalStall()` и `shortFreezeOutOfAir()` учитывают `inVehicle()`, `isVehicleGraceActive()`, `hasRideableSupport()`, `lastVehicleSwitch`, `isSteppingOnIce`, активный ввод |

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
- `:common:test` — 392 теста, те же 7 падений в `AirStuckTest` (фикстуры под PE 2.15.2), новых регрессий нет.
