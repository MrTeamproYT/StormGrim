# AirStuck: короткие зависания в воздухе

Дата: 2026-12-26

## Проблема
`AirStuck.y-stall` и `short freeze` были привязаны к `AirStuck.y-stall-ticks` (default 40 = 2000 мс):
- `shortFreezeMs() = yStallMs / 4 = 500 мс`,
- `staticAirFlagTicks() = yStallMs / 200 = 10` тиков.
При `max-ticks: 40` в конфиге короткие аирстаки 120–400 мс не дотягивали до порога и вообще не детектились.

## Исправление (`checks/impl/movement/AirStuck.java`)
- `shortFreezeMs()` теперь **не зависит от `yStallMs`**: при доверенном стабильном каденсе flying (`fastFreezeTrusted`, ≥8 сэмплов) порог = `median(flyingIntervals) + max(40 мс, ping/20)` в диапазоне `120..600 мс`; иначе безопасный fallback `120 мс`.
- `staticAirFlagTicks()` = `shortFreezeMs() / 50` (4..10 тиков) вместо `yStallMs / 200`.
- Добавлен FP-гейт: `shortFreeze` требует свежего подтверждения транзакции (`player.lastTransReceived` в пределах 1000 мс), чтобы сетевой stall не флагал.

## FP-защита
- Требуется стабильный flying-каденс и низкий RTT (`fastFreezeTrusted`: `isTickingReliablyFor(3)`, `rtt <= 100 мс`), иначе используется консервативный порог 120 мс.
- Сохранены все существующие гейты: `isAirborneFreezeContext`, `inventoryFreezeContext`, `isExempt`, `recentCombatOrLagGrace`, `GAMEMODE_GRACE_MS`, `VEHICLE_GRACE_MS`.
- `damageCancelUntil` / `queueFreezeCorrection()` не выставляются до `recentCombatOrLagGrace()`.
- **FP на льду (исправлено):** `shortFreezeOutOfAir()` исключает `shortFreeze`, если `isSteppingOnIce`, активен ввод (`knownInput.moving()`, sprint/sneak), либо `isExempt()` / teleport / blockOffsets. При скольжении по льду Y может не меняться при нормальных flying-пакетах — это больше не флагается. `longStall` (2000 мс) не затронут.

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
- `:common:test --tests '*AirStuckTest*'` — 47 тестов, те же 7 падений (фикстуры под PE 2.15.2 `blockVersion`), новых регрессий нет.
