# Inventory trusted state, session tracking, ML/Spoof hardening

## Что исправлено

### Доверенная модель инвентаря (#1–#7)
- Серверный `CLOSE_WINDOW` больше не обнуляет `serverOpenWindowID`/`hasInventoryOpen` до подтверждения транзакцией: состояние освобождается в `CompensatedInventory.confirmServerClose()` на transaction task; устаревший close игнорируется, если уже открыто новое окно.
- `clientClaimedClose` получил тайм-аут (`1500 мс`), защиту от duplicate-close и отдельный признак `serverClosingWindowID`, чтобы клиентский close во время уже отправленного сервером закрытия не создавал ложный цикл.
- `PacketPlayerWindow` валидирует `CLICK_WINDOW` по известному окну, `acceptsClicks`, типу клика и допустимому диапазону слота (с учётом ещё не подтверждённого открытия контейнера); unknown/stale/blocked-клики не обновляют контекст и не считаются активностью.
- `isPlayerInventoryWindow` учитывает `serverOpenWindowID == 0`; состояние GUI остаётся консистентным на протяжении всего transaction-окна.
- Добавлен per-player `InventorySessionTracker` (`episodeId`, `startAt`, `lastClickAt`, `lastMoveAt`, `accumulatedActiveMs`, учёт tick/exempt-доли).
- Введены канонические `GrimPlayer.inventoryContextActive()`, `recentInventoryClick(ms)`, `inventoryContainerClosePending()`, `inventoryCycleSuspicious(now)`; на них переведены inventory-проверки и связанные combat/elytra проверки.
- `InventoryCheck` синхронизирует state-митигацию независимо от `shouldModifyPackets()`; `closeInventory()` обновляет сессию и больше не зависит от synthetic-close путей.
- Для exemption-веток добавлен `decayOnExempt()`: подозрение не обнуляется одним exempt-тиком, скорость decay снижается при высокой доле exempt-тиков эпизода.
- `AutoTotemA` вычитает полный измеренный transaction RTT вместо `ping / 2`, закрывая высокопинговый bypass по времени реакции.

### ML/Spoof
- YAML в `MlModelIO`, `MlMenuConfig`, `MlManager.loadSettings()` читается через `SafeConstructor` с `LoaderOptions`.
- `MlModel.valid()` проверяет конечность и пределы весов/смещений/mean/std, ограничивает размеры слоёв и общее число параметров, валидирует `threshold` в `(0, 1)`.
- При reload ML сохраняется последняя валидная модель, если файл временно отсутствует или повреждён; после тренировки/сброса корректно очищаются `scoreEwma`, `hitScore`, `smoothedScore`, `averageScore`, `peakScore`, `suspiciousStreak`.
- `avgAlertMinScore` синхронизируется с `alertMinScore` (не может быть строже per-hit порога); существующие ключи конфигов не менялись.
- `SpoofVisibilityManager.reload()` восстанавливает скрытые сущности/контейнеры и удаляет fake-игроков у онлайн-наблюдателей перед применением новой конфигурации, чтобы отключение spoof не оставляло клиент в изменённом состоянии.

## Проверка
- `:common:compileJava` — успешно.
- `InventoryBypassRegressionTest` — успешно.
- `MlPersistenceSmokeTest` — успешно.
- `:bukkit:shadowJar -x test` — см. финальную сборку.

## Ограничения
- Live-проверка на Paper `1.8` / `1.16.5` / `1.21.11` и FlowSRC не выполнялась.
- Рискованные проверки остаются `experimental = true`; ключи конфигов, имена проверок, права и версия `1.0.02` не менялись.

## Изменённые файлы
| Файл | Изменение |
| --- | --- |
| `common/src/main/java/ac/grim/grimac/utils/latency/CompensatedInventory.java` | transaction-confirmed server close, client claim timeout, duplicate/server-close защита |
| `common/src/main/java/ac/grim/grimac/events/packets/PacketPlayerWindow.java` | валидация кликов, pending-close flow, session/tick-обновления |
| `common/src/main/java/ac/grim/grimac/player/GrimPlayer.java` | канонический контекст, лимиты, fake-close циклы, session tracker |
| `common/src/main/java/ac/grim/grimac/player/InventorySessionTracker.java` | новый per-player трекер эпизодов/активности/exempt-доли |
| `common/src/main/java/ac/grim/grimac/checks/type/InventoryCheck.java` | канонические helper-ы, mitigation независимо от cancel, suspicion carry |
| `InventoryA.java`, `InventoryB.java`, `InventoryC.java`, `InventoryD.java`, `InventoryE.java`, `InventoryF.java`, `InventoryG.java`, `InventoryI.java`, `InventoryK.java`, `InventoryL.java`, `InventoryM.java`, `InventoryN.java`, `InventoryO.java`, `InventoryP.java`, `InventoryQ.java`, `InventoryR.java`, `InventoryY.java`, `InventoryAB.java` | переход на канонический контекст/сессии, pending-close и exempt-decay |
| `AutoCrystalA.java`, `TriggerB.java`, `ElytraK.java` | переход на `inventoryContextActive()` |
| `SwapIllegal.java` | переход на канонический контекст инвентаря |
| `AutoTotemA.java` | полный transaction RTT вместо `ping / 2` |
| `common/src/main/java/ac/grim/grimac/ml/MlModel.java` | строгая валидация модели и лимиты параметров |
| `common/src/main/java/ac/grim/grimac/ml/MlModelIO.java` | `SafeConstructor` при загрузке модели |
| `common/src/main/java/ac/grim/grimac/ml/MlMenuConfig.java` | `SafeConstructor` при загрузке меню |
| `common/src/main/java/ac/grim/grimac/ml/MlManager.java` | сохранение валидной модели при reload, сброс состояния, синхронизация порогов |
| `common/src/main/java/ac/grim/grimac/utils/spoof/SpoofVisibilityManager.java` | восстановление состояния онлайн-наблюдателей при reload |
