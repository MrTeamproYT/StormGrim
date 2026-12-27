# NoFall: короткое исключение для телепорта от перла (FP-fix)

Дата: 2026-12-24

## FP
Игрок кидает эндер-перлы в разные стороны → в момент телепорта клиент шлёт `onGround`-пакет до схождения серверной позиции с симуляцией → `NoFall` ложерно флагит `flagWithSetback()`.

## Что исправлено
- В `NoFall` добавлен трек `USE_ITEM` с `ENDER_PEARL` (main/off hand) → `lastPearlThrowAt`.
- Добавлен трек серверного `PLAYER_POSITION_AND_LOOK` (PacketSendListener), **только если TP пришёл в течение 1000 мс после броска перла** → `lastPearlTeleportAt`.
- Короткое исключение только для `flagWithSetback()`: **150 мс от pearl-телепорта** (+ `lastPacketWasTeleport`). Броском перла без TP окно НЕ открывается; любым серверным TP без перла — тоже.
- Реенкод `onGround=false` при отсутствии земли **сохранён** — реальный NoFall-эксплойт не открывается (grace защищает только от ложного флага/сетбека).
- Добавлен `GhostBlockDetector` guard сохранён.

## Изменённые файлы
| Файл | Изменение |
|---|---|
| `checks/impl/groundspoof/NoFall.java` | pearl/TP grace, PacketSendListener, USE_ITEM трек |

## Проверка
- `:common:compileJava` / `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
