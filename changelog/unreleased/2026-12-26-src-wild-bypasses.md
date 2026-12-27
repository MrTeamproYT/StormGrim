# src-wild(1) Grim-обходы: точечное закрытие

Дата: 2026-12-26

## Закрыто

1. **Blink / FakeLag / Velocity «Lag» без transaction skew** (общая дыра для `src-wild Blink`, `ready-src FakeLags`, `ExpensiveSRC Blink/Phase`): `LagAbuse.checkBlink` теперь вооружается и при `skew == 0`, если `gap >= 200 мс`; флаг `blink/no-skew` требует **≥3 ровных пульса** подряд (длительность ±50 мс, интервал ±80 мс, ≤2000 мс) + пачку ≥4 flying / ≥0.6 блока. Случайный одиночный пинг не флагает; серверная lag-волна (`checkTeleportQueue`/existing gates) не влияет.
2. **GrimGlide / NoFall «Grim v72»** (`OnGroundOnly(true, true)` в полёте на элитрах / при TP): `NoFall` больше не даёт `lastPacketWasTeleport`-grace, если игрок глидится или летит — инъекция `onGround=true` в воздухе теперь флагается/реенкодится.

## Уже закрыто ранее
- Автотoтем/AutoSwap `SWAP + CloseHandledScreenC2SPacket(syncId)` — `PacketPlayerWindow` игнорирует `CLOSE_WINDOW(id != 0)` без серверно открытого окна + `claimClientClose` требует `id == serverOpenWindowID`.
- INV «Grim»/GrimDelayHandler tick-end — `InventoryAC` фильтр инъекционного tick-end, `InventoryCheck` единый close-транзакшен.
- AirStuck (`grimBypass=true`) — inbound-proof + combat-grace в `AirStuck`.

## Источники (только чтение)
`C:\Projects\Исходники\Src\src-wild(1)`: `player/Blink.java`, `movement/AirStuck.java`, `movement/GrimGlide.java`, `movement/NoFall.java`, `movement/InvMove.java`, `movement/Timer.java`, `combat/AutoTotem.java`.

## Изменённые файлы
| Файл | Изменение |
|---|---|
| `checks/impl/movement/LagAbuse.java` | blink/no-skew детект ровных пульсов |
| `checks/impl/groundspoof/NoFall.java` | убран TP-grace при gliding/flying |

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
