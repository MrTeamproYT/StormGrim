# LagAbuse PingSpike/Blink/regular-lag + combat FP-фиксы

Дата: 2026-12-24

## LagAbuse: детект paste PingSpike (FakeLag / Blink)
Разобрана механика `tech.fasik.client.feature.impl.player.PingSpike`:
- `onPacket` задерживает **весь** исходящий поток (`heldPackets.add(packet); packetEvent.cancel()`), режимы `pulse` (100–1000 мс, дефолт 500), `leave`, `toggle`, авто-отключение 29.9 с.
- На сервере это выглядит как пауза flying 150–1500 мс + растущий transaction skew (PONG удержан вместе с flying), после чего приходит пачка ≥4 flying с суммарным смещением ≥0.6 блока.

Добавлено:
- `checkBlink()` — пауза + skew ≥3 + сброс пачкой; 3 pulse за 5 с → `blink/pingspike`. Guard: `LagWaveGuard.isWaveActive()` (серверная просадка не флагится).
- `checkRegularLag()` — **одинаковая длительность лагов** (±25 мс), **одинаковое время между лагами** (±40 мс), 3+ подряд → `regular-lag`. Плюс счётчик «лаг перед ударом» (`lastAttackTime` в окне −400…+150 мс).
- Все пороги настраиваются в `config.yml` (`LagAbuse.blink-*`), чек остаётся `experimental=true`, `setback=0`, `stableKey=grim.movement.lag_abuse`.

## FP-фиксы
- **InvalidInteract**: добавлен near-hitbox guard — блок в радиусе 1.5 блока по XZ и ±2 по Y от игрока (копание под собой / вплотную к хитбоксу) больше не флагится; `self == null` guard; `stableKey`.
- **TriggerJ**: `minAngle` 14→22; FP-guard на собственный страйф и движение цели (дистанция <2.5 блока, резкое изменение дистанции при движении игрока/цели); `lastTargetDist`; `stableKey`.
- **BehaviorE**: сброс буфера при посадке на землю и 400 мс после неё; guard на `lastFlyingStatusChange` / `lastHardCollidingLerpingEntity`; `stableKey`.
- **AirStuck**: `isPacketFreeze` и `checkPacketCancel` не срабатывают в окне боя (±350 мс) и во время серверной lag-волны — убраны FP «когда меня бьют».
- **AutoClickerA/B/C/D/L**: новый общий `AutoClickerLagGuard` — при серверной lag-волне, нестабильном тикинге, свежем `lastTransReceived` (>250 мс) или transaction skew ≥3 счётчики сбрасываются/декают, чтобы лаг не давал FP по CPS/интервалам.

## Отправка сообщений игроку (прошлый шаг)
- `BukkitSenderFactory`: для `Player` используется нативный `player.sendMessage(Component)` + legacy-fallback вместо `adventure-platform 4.x` на Paper 1.21.11 / Adventure 5.
- `MessageUtil.miniMessage`: try/catch + legacy-fallback при некорректных тегах.

## Изменённые файлы
| Файл | Изменение |
|---|---|
| `checks/impl/movement/LagAbuse.java` | blink/pingspike + regular-lag + before-attack, конфиг, stableKey |
| `checks/impl/combat/InvalidInteract.java` | near-hitbox FP guard, self null guard, stableKey |
| `checks/impl/combat/TriggerJ.java` | minAngle 22, strafe/target-move FP guard, stableKey |
| `checks/impl/combat/BehaviorE.java` | ground/lag guards, stableKey |
| `checks/impl/movement/AirStuck.java` | combat/lag-wave guards в isPacketFreeze/checkPacketCancel |
| `checks/impl/combat/AutoClickerLagGuard.java` | новый общий lag-guard |
| `checks/impl/combat/AutoClickerA.java` | вызов lag-guard |
| `checks/impl/combat/AutoClickerB.java` | вызов lag-guard |
| `checks/impl/combat/AutoClickerC.java` | вызов lag-guard |
| `checks/impl/combat/AutoClickerD.java` | вызов lag-guard |
| `checks/impl/combat/AutoClickerL.java` | вызов lag-guard |
| `platform/bukkit/sender/BukkitSenderFactory.java` | нативная отправка Component игроку |
| `utils/anticheat/MessageUtil.java` | безопасный miniMessage fallback |

## Проверка
- `:common:compileJava` и `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
- Артефакт: `bukkit/build/libs/stormgrim-bukkit-1.0.03.jar`.
