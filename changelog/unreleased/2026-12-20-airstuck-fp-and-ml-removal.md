# AirStuck FP: knockback/hit + более консервативный packet-freeze

Дата: 2026-12-20

## Что исправлено

- `AirStuck`: добавлен exempt при активном knockback/explosion/trident (`predictedVelocity` + `firstBreadKB/firstBreadExplosion`), чтобы удар по игроку/полёт от отдачи не давал FP.
- `AirStuck`: поднят минимальный порог adaptive packet-freeze до `100 мс` (вместо слишком низкого порога от `15 мс` margin floor), чтобы редкие сетевые/тик-джиттеры не считались freeze.
- Удалён ML-контур (код/команды/листенеры/тесты) по запросу.

## Изменённые файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/movement/AirStuck.java` | knockback/explosion exempt + минимальный adaptive threshold 100 мс |
| `common/src/test/java/ac/grim/grimac/checks/impl/movement/AirStuckTest.java` | тесты под новый безопасный порог 100 мс |
| `common/src/main/java/ac/grim/grimac/manager/HoloManager.java` | удалены ML-зависимости/плейсхолдеры |
| `common/src/main/java/ac/grim/grimac/player/GrimPlayer.java` | удалён вызов ML onFlag |
| `common/src/main/java/ac/grim/grimac/events/packets/PacketPlayerAttack.java` | удалён вызов ML onAttack |
| `common/src/main/java/ac/grim/grimac/utils/anticheat/PlayerDataManager.java` | удалён вызов ML onQuit |
| `common/src/main/java/ac/grim/grimac/command/CloudCommandService.java` | удалены ML/record/menu команды из регистрации |
| `common/src/main/java/ac/grim/grimac/command/commands/GrimProfile.java` | удалён ML-блок |
| `common/src/main/java/ac/grim/grimac/manager/TickManager.java` | удалён TickMl |
| `common/src/main/java/ac/grim/grimac/manager/init/start/PacketManager.java` | удалён MlPacketListener |
| `common/src/main/java/ac/grim/grimac/command/commands/GrimMl.java` | удалён ML command |
| `common/src/main/java/ac/grim/grimac/command/commands/GrimMenu.java` | удалён ML menu command |
| `common/src/main/java/ac/grim/grimac/command/commands/GrimRecord.java` | удалён ML record command |
| `common/src/main/java/ac/grim/grimac/manager/tick/impl/TickMl.java` | удалён ML tick |
| `common/src/main/java/ac/grim/grimac/events/packets/MlPacketListener.java` | удалён ML packet listener |
| `common/src/main/java/ac/grim/grimac/ml/*` | удалён ML пакет |
| `common/src/test/java/ac/grim/grimac/ml/*` | удалены ML тесты |

## Проверка

- `:common:compileJava --offline` — BUILD SUCCESSFUL.
- `:common:test --offline --tests AirStuckTest` — 47 тестов, 5 прежних падений AirStuck (известные до этого фикса).
