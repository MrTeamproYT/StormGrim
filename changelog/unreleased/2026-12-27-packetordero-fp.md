# PacketOrderO: FP на чистых игроков

Дата: 2026-12-27

## Проблема
`PacketOrderO` флагал **мгновенно на первом же** не-async пакете между flying и `CLIENT_TICK_END` (без buffer, без учёта телепортов, синтетических close-пакетов и задержки пакетов): на 1.21.11/Via чистые игроки получали алерты «просто так».

## Исправление (`checks/impl/packetorder/PacketOrderO.java`)
- Сброс `flying` при `lastPacketWasTeleport`, `blockOffsets`, активном `inventoryCloseTransaction` и `ping > 250 мс`.
- Исключён `CLIENT_STATUS`, отменённые пакеты, кулдаун 1000 мс между флагами.
- Вместо мгновенного флага: `buffer >= 3.0` и `suspiciousStreak >= 3` повторов в окне тика, с распадом буфера на `CLIENT_TICK_END`.

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
- `:common:test` — 392 теста, те же 7 падений в `AirStuckTest` (фикстуры под PE 2.15.2), новых регрессий нет.
