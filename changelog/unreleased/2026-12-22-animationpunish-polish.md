# AnimationPunish: полный аудит + красивая плотная анимация

Дата: 2026-12-22

## Доделано по всем 11 пунктам аудита

1. ✅ `PlayerPositionAndLook` вместо `EntityTeleport` (правильный yaw/pitch, уникальный teleportId).
2. ✅ **Восстановление исходных блоков** в `cleanup()` — фантомные блоки больше не остаются у клиента.
3. ✅ Единый `cleanup()` (restore блоков + `blockOffsets=false` + `active`/`lastDamagerId`) из finish/retired/onQuit/onDisable.
4. ✅ **Парсинг команды**: `isAnimationMode()` забирает режим анимации из `reason`/`time`, если он указан без reason.
5. ✅ try/catch в `tick()`.
6. ✅ `onDisable()` зарегистрирован в `GrimACBukkitLoaderPlugin.onDisable()`.
7. ✅ Удалён рискованный `DeathCombatEvent` (protocol error).
8. ✅ Реальное убийство через конфиг `kill-command`.
9. ✅ NPE-guard на `getClientVersion()` (if version == null → блоки не шлём).
10. ⚠️ Звуки 1.19+ на 1.8/ViaVersion — ViaVersion маппит/дропляет; зависимости от звука нет (kill идёт через консоль).
11. ⚠️ `mode`/`defaultMode()` — оставлен как конфиг-значение по умолчанию, реальный action берётся из команды.

## Красота анимации

- **Плотная вращающаяся воронка**: 16 углов × до 4 колец, каждые 2 тика, со спиральным смещением (`localAngle = angle + r * 0.28`) и «ползущим» радиусом.
- **Разлетающиеся обломки/корни**: 6 дополнительных блоков с псевдослучайным вращением вокруг игрока (как на референсных скринах).
- **Частицы**: `SCULK_SOUL` + `SCULK_CHARGE_POP` по 10 штук каждые 2 тика, поднимаются от воронки вверх (фиолетово-бирюзовые искры).
- По-прежнему 10 режимов (`sculk`, `sand`, `freeze`, `void`, `lava`, `drain`, `crumble`, `roots`, `amethyst`, `warden`) со своими блоками, траекторией и звуками.
- Все пакеты базовые ванильные: BlockChange + Particle + Sound + PlayerPositionAndLook.

## Изменённые файлы

| Файл | Изменение |
|---|---|
| `manager/EffectPunishManager.java` | restore блоков, плотная спираль, обломки, частицы, cleanup, onDisable |
| `command/commands/GrimEffectPunish.java` | isAnimationMode разбор аргументов |
| `bukkit/.../GrimACBukkitLoaderPlugin.java` | вызов EffectPunishManager.onDisable() |

## Проверка

- `:common:compileJava --rerun-tasks` — BUILD SUCCESSFUL.
- `:bukkit:shadowJar -x test --rerun-tasks` — BUILD SUCCESSFUL.
- Живой тест не проводился.
