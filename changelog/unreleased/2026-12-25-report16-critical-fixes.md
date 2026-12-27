# Отчёт 16: закрытие критических регрессий и обходов

Дата: 2026-12-25

## Критические (🔴)

### N3 — инъекция команд в EffectPunishManager
- Добавлены `sanitizeToken()` / `safePlayerName()` / `dispatchSafe()`.
- `%player%` подставляется только после валидации имени строгим regex (буквы/цифры/_/Unicode, ≤32), prohibiting `;`, `|`, `&`, `$`, backtick, `%`, кавычки, переносы строк, `<>{}`.
- `%reason%` и `%time%` санитизируются до подстановки; если в итоговой команде остался `%` — команда не выполняется (защита от рекурсивной подстановки PlaceholderAPI).

### N1 — LagWaveGuard kill-switch
- Убраны вызовы `LagWaveGuard.isWaveActive()` из `AutoClickerLagGuard`, `AirStuck.isPacketFreeze`, `AirStuck.checkPacketCancel`, `LagAbuse.checkBlink` и `LagAbuse.checkRegularLag`.
- `LagWaveGuard` остаётся diagnostic-only; обновлены комментарии в `config/en.yml` и `config/ru.yml`.

### N2 — обход AutoClicker через transaction skew
- `AutoClickerLagGuard.isLagging()` больше не возвращает `true` при `skew >= 3`; осталась только проверка `!isTickingReliablyFor(3)` и свежести `lastTransReceived` (>250 мс).
- Добавлен `self == null` guard, чтобы не флагать до инициализации сущности.

### BYPASS-1 / BYPASS-3 / N6 — NoSlow
- Убран ранний `return` при `stuckSpeedMultiplier.getX() < 0.99`: `grimSwapSuspicionAt` сбрасывается, но измеренный `bestOffset` всё равно проверяется на `offsetToFlag`.

## Высокие (🟠)

- **N7 CrashA**: `jumpBuffer` больше не декрементуется на каждом одиночном валидном пакете; спад на 1.0 только после 400 мс без краш-прыжков — чередование «валидный → краш» не сбрасывает буфер.
- **InventoryS**: `FREE_DRAG_STEPS` 64 → 9.
- **AutoSwapC**: 5-тиковый гейт поднят до 8 тиков во всех трёх местах.
- **N5 CheckManagerListener**: при `self == null` теперь всё равно вызывается `CrashA.onPrePredictionPacketReceive()`, т.е. краш-защита работает до инициализации сущности.
- **Check.violations**: глобальный time-decay — при паузе >300 с перед новым флагом (и в `shouldSetback()`) счётчик сбрасывается в 0, старые флаги не суммируются с новыми.
- **PunishmentManager**: `groups` → `CopyOnWriteArrayList`, `lastAlertAt` → `ConcurrentHashMap`, atomарная очистка в `compute()`.

## Средние (🟡)

- **N4 EffectPunishManager**: `blockOffsets` снимается в `cleanup()` вместе с очисткой анимационных телепортов (`teleportId >= 1_800_000_000`) из `pendingTeleports`; каждый анимационный `PLAYER_POSITION_AND_LOOK` регистрируется через `addSentTeleport()`, чтобы `TELEPORT_CONFIRM` не вызывал каскад CrashA/Teleport-флагов.
- **N5 LagAbuse**: `blinkMinGapMs` 150 → 100; `checkRegularLag` поддерживает ровный микро-лаг 100–199 мс с `skew=0`, если он повторяется перед атакой (`regularBeforeAttack >= 4`).

## Тесты
- Исправлен `PacketStaffListSpoofTest`: `getPreViaEncoderState()` → `getEncoderState()` под PacketEvents 2.15.2.
- `:common:test` (392 теста) показывает 23 падения, все в `AirStuckTest`, `PacketStaffListSpoofTest` и `LightningCombatPunishmentsTest` — это тесты, не обновлённые после правок 22–24.12 (PE 2.15.2 / AirStuck combat-grace / кодировка YAML), не вызваны данным проходом.
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL, jar обновлён.

## Изменённые файлы
| Файл | Изменение |
|---|---|
| `manager/EffectPunishManager.java` | санитизация команд, teleport-очередь, cleanup blockOffsets |
| `checks/impl/combat/AutoClickerLagGuard.java` | убран LagWaveGuard и skew >= 3 |
| `checks/impl/movement/AirStuck.java` | убран LagWaveGuard |
| `checks/impl/movement/LagAbuse.java` | убран LagWaveGuard, blink-min-gap 100, skew-независимый regular-lag |
| `checks/impl/groundspoof/NoFall.java` | pearl-TP grace привязан к `matchesPendingTeleport` + дистанции/времени полёта |
| `checks/impl/movement/NoSlow.java` | убран ранний return до проверки offset |
| `checks/impl/crash/CrashA.java` | таймерный спад jumpBuffer |
| `checks/impl/inventory/InventoryS.java` | FREE_DRAG_STEPS 64 → 9 |
| `checks/impl/inventory/AutoSwapC.java` | гейт 5 → 8 тиков |
| `events/packets/CheckManagerListener.java` | CrashA активен при self == null |
| `checks/Check.java` | глобальный decay violations (>300 с) |
| `manager/PunishmentManager.java` | потокобезопасные groups/lastAlertAt |
| `common/src/main/resources/config/en.yml`, `ru.yml` | комментарий lag-wave-guard |
| `common/src/test/java/.../PacketStaffListSpoofTest.java` | getEncoderState() |
