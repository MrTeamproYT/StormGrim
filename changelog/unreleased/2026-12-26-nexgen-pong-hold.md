# Nexgen Recode 4.5.7: итог (детекты откачены из-за FP)

Дата: 2026-12-26

## Источник (только чтение)
`https://github.com/ww123rov/Nexgen-recode-Community` (клонирован в temp): `ClientConnectionMixin.java:93-112`, `Criticals.java:191-221`, `TickQueue.java:12-21`, `NoWeb.java:204-222`, `GuiMove.java:211-268`.

## Решение по FP-аудиту 26.12
`checkPongHold()` (`pong-hold`) **полностью откачен**: `baselinePingMs` был session-minimum, `skew` раздувается собственными `sendTransaction()` (~57 вызовов), а `LagWaveGuard` требует ≥6 игроков за 500 мс и не защищает одиночного игрока. Детект давал FP на обычном сетевом хитче. Убран дубль `blinkPending = true;` в `checkBlink()`.

## Уже закрыто Previously
- `inventoryCloseTransaction` снимается по ACK/close (PONG-hold не блокирует инвентарь),
- `blink/no-skew` ровные пульсы ≥200 мс без skew,
- `PacketPlayerWindow` игнорирует фабрикованный `CLOSE_WINDOW(id != 0)`,
- `NoFall` не даёт TP-grace в полёте/элитре (GrimGlide),
- `InventoryAC` фильтр инъекционного tick-end, `AirStuck` inbound-proof.

## Изменённые файлы
| Файл | Изменение |
|---|---|
| `checks/impl/movement/LagAbuse.java` | `checkPongHold()` + убран дубль blinkPending |

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
