# AimC: детект AimAssist (tech.fasik) + FP-fix NoSlow Grim Swap

Дата: 2026-12-22

## AimC переписан под AimAssist

Разбор `tech.fasik AimAssist.java`: «легитный ассистент» со сглаженной моторикой —
- `MouseLookEvent` добавляет assist к пользовательскому mouse delta;
- `smoothVelX/Y = targetAssist*(1-inertia) + prev*inertia` (экспоненциальное затухание);
- small random jitter (randomize), GCD-снап для Instant/Rage;
- работает постоянно при наличии цели в радиусе, **не только при атаке**.

Новый AimC ловит:
1. Устойчивые микро-коррекции в одном направлении (sameDirTicks).
2. Затухающую амплитуду шагов (`curMag < prevMag` в том же направлении) — «хвост» инерционного ассистента.
3. GCD-снап (углы кратны ~0.015°) для Instant/Rage.
4. Больше не требует атаки в течение 800мс — AimAssist работает всегда при цели.

Пороги вынесены в конфиг: `AimC.step-threshold`, `AimC.max-step`, `AimC.gcd-epsilon`, `AimC.ticks-needed`, `AimC.buffer-to-flag`.

## FP-fix NoSlow Grim Swap (правильный)

Прошлый FP-guard («был main-hand use») был неверным. Переделано:
- `NoSlowPacket` больше не флагает сразу, а выставляет метку `markGrimSwapSuspicion()` через `NoSlow`.
- `NoSlow` в PostPrediction флагает `grim-swap-no-slow`, **только если после offhand-еды игрок не сбросил скорость** (`bestOffset > offsetToFlag`).
- Легит при еде имеет `stuckSpeedMultiplier < 0.99` → early return → не флагается. Чит (eat-override) не замедляется → флаг.

## Изменённые файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/aim/AimC.java` | полностью переписан под AimAssist |
| `common/src/main/java/ac/grim/grimac/checks/impl/badpackets/NoSlowPacket.java` | метка вместо immediate-флага |
| `common/src/main/java/ac/grim/grimac/checks/impl/movement/NoSlow.java` | markGrimSwapSuspicion + grim-swap-no-slow детект |

## Проверка

- `:common:compileJava` — BUILD SUCCESSFUL.
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
- Живой тест AimAssist / Grim Swap не проводился.
