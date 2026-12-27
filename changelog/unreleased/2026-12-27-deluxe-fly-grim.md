# Deluxe Fly «Grim»: zero-input flight детект

Дата: 2026-12-27

## Источник (только чтение)
`C:\Users\ПАВЕЛ\Desktop\litka.beta\deluxe_cheat_dump\FLY_GRIM_READABLE.java` (395 строк, реконструкция `drm_iiiiiiiii_21/156/30/55` из Deluxe cheat, MC 1.21.11 Fabric).

## Механизм обхода
- `GrimEngine.onMoveInput` → `MovementCorrector.sanitizeInput`: обнуляет `forward`/`strafe` в клиентском вводе (`EventMoveInput`), чтобы Grim-предикшн видел нулевой ввод.
- `safeDelta()` подбирает «безопасные» микро-шаги 0.02–0.2 блока (`MIN_MOVE=0.07`, `MAX_MOVE=0.2`, `STEP=0.02`, `MAX_STEPS=12`), таймеры 1000/1500/2500/3000/5000 мс разносят корректировки.
- `sendStandingPacket()` при необходимости шлёт `onGround=true`, `ChatAutoReply` отвечает на сообщения с `"grim"`.

## Почему не ловилось
На 1.21.11 `PredictionEngine.applyInputsToVelocityPossibilities` при `supportsEndTickPreVia()` берёт ввод из `player.packetStateData.knownInput` (`PLAYER_INPUT`), а стартовую скорость — из `player.clientVelocity`. Клиент, подгоняя микро-дельты, **`offset` держит ниже `threshold`**, поэтому `Simulation` не реагировала, а активных flying-udpate без оффсета не проверял никто.

## Исправление (`checks/impl/prediction/OffsetHandler.java`)
Добавлен `checkZeroInputFlight()`: при **устойчивом горизонтальном движении ≥0.07 б/тик** в воздухе, **нулевом `knownInput`** (`!moving() && !jump()`), **минимальном оффсете** (`offset < threshold`) и ≥20 тиках / ≥2.0 блока подряд → `zero-input-flight` + `executeViolationSetback()` (кроме Via-переводимых клиентов).

FP-защита: полный набор исключений (земля, транспорт, creative/spectator, полёт/элитра/плавание/лазание, вода/лава, KB/взрывы/трезубец, slime/honey/ice, hard-colliding entity, gliding change, spawn grace 8 с), сброс при любом реальном вводе или оффсете ≥threshold, кулдаун 3 с.

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
- `:common:test` — 392 теста, те же 7 падений в `AirStuckTest` (фикстуры под PE 2.15.2), новых регрессий нет.
