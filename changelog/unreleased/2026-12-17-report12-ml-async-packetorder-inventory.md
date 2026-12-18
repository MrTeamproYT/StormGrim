# Report 12: ML IO/threading, PacketOrderB/C/E и inventory session

## Что изменено

### ML: главный поток и целостность метрик
- `MlManager.appendSample` больше не пишет TSV синхронно в main-тике: сэмплы складываются в ограниченную очередь (`MAX_PENDING_SAMPLE_WRITES`) и пакетно сбрасываются async-задачей под `ioLock`. Счётчики `sampleCount`/`recording.count` обновляются при постановке в очередь, лимит `max-samples` сохранён.
- Периодическая перезагрузка `MlMenuConfig`/settings остаётся в async и защищена `menuReloading`; повторные запуски не наслаиваются.
- `MlTracker` уже сериализует `tick/snapshot/onFlag/onAttack` через `synchronized`; `PlayerState`-поля остаются volatile.
- `MlTrainer` теперь помечает модель флагом `groupSplit`: при невозможности player-group split (мало разных игроков в классах) метрики validation помечаются как недостоверные в сообщении обучения и в `grim ml info`. Флаг сохраняется в `model.yml` (старые модели без ключа считаются `true`).
- Минимальный порог прямого вызова `MlTrainer.train` поднят с 8 до 20 валидных сэмплов (сервисный порог `min-train-samples` остаётся 80).
- Старт/стоп записи датасета через `grim record` логируются с именем администратора и цели; существующее право `grim.record` не изменено.
- `MlMenuManager.tick` обновляет открытые меню не чаще раза в 500 мс, чтобы не строить и не отправлять окно каждый тик.

### PacketOrder
- `PacketOrderB`:
  - `sentAnimationSinceLastAttack` инициализируется `false`;
  - первая атака 1.9+ всё ещё не получает pre-attack FP без предыдущей анимации, но контролируется post-attack путём;
  - post-attack проверка не сбрасывает подозрение на первом non-async пакете после атаки: флаг только при повторном non-async без анимации, чтобы не ловить задержку ANIMATION на один пакет.
- `PacketOrderC`:
  - `KIND_MISMATCH` (entity/hand/sneaking) накапливает `mismatchBuffer` и флагует/отменяет только со второго несоответствия; успешная пара мягко снижает буфер;
  - `KIND_SKIPPED_INTERACT_TICK` при flying с висящим `INTERACT_AT` также требует двух повторов (`tickSkipBuffer`), одиночная потеря пакета/лага не даёт мгновенный флаг.
- `PacketOrderE`:
  - в skip-tick ветке HELD_ITEM_CHANGE отменяется только вместе с реальным флагом (`skipBuffer > 3`), без «тихой» отмены на `skipBuffer >= 2`.

### Inventory session
- Поля `InventorySessionTracker` переведены в `volatile`, чтобы исключить visibility-гонку при будущем чтении сессии из main-тика/адаптеров.

## Файлы
| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/ml/MlManager.java` | Async-очередь записи сэмплов, флаг достоверности метрик в результате обучения |
| `common/src/main/java/ac/grim/grimac/ml/MlTrainer.java` | `groupSplit` в Split/MlModel, минимальный порог 20 сэмплов |
| `common/src/main/java/ac/grim/grimac/ml/MlModel.java` | Поле `groupSplit` |
| `common/src/main/java/ac/grim/grimac/ml/MlModelIO.java` | Сохранение/загрузка `group-split` с обратной совместимостью |
| `common/src/main/java/ac/grim/grimac/ml/MlMenuManager.java` | Троттлинг обновления меню в тике (500 мс) |
| `common/src/main/java/ac/grim/grimac/command/commands/GrimMl.java` | Предупреждение о недостоверных метриках при отсутствии group split |
| `common/src/main/java/ac/grim/grimac/command/commands/GrimRecord.java` | Логирование старта/останова записи датасета |
| `common/src/main/java/ac/grim/grimac/player/InventorySessionTracker.java` | `volatile` для полей сессии |
| `common/src/main/java/ac/grim/grimac/checks/impl/packetorder/PacketOrderB.java` | Проверка первой атаки и буфер post-attack non-async пакетов |
| `common/src/main/java/ac/grim/grimac/checks/impl/packetorder/PacketOrderC.java` | Буферы для mismatch и skipped-tick |
| `common/src/main/java/ac/grim/grimac/checks/impl/packetorder/PacketOrderE.java` | Отмена HELD только при сработавшем флаге |

## Проверка
- `.\gradlew.bat :common:compileJava --offline` — `BUILD SUCCESSFUL`.
- `:common:test --offline` по `ac.grim.grimac.ml.*`, `VerboseTemplateAuditTest`, `PredictionEngineTest` — PASS (`MlPersistenceSmokeTest` 2/2, `VerboseTemplateAuditTest` 3/3, `PredictionEngineTest` 10/10).
- `:common:test --offline` по `InventoryBypassRegressionTest`, `SprintWrapRegressionTest` — PASS (4/4 и 3/3).
- `:bukkit:shadowJar -x test --offline` — `BUILD SUCCESSFUL`, jar `bukkit/build/libs/stormgrim-bukkit-1.0.02.jar`.
