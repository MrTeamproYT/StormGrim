# EffectPunish: анимированная кара (sculk drag → death → ban/kick)

Дата: 2026-12-22

## Что добавлено

**`/grim effectpunish kick|ban|tempban PLAYER [ВРЕМЯ] [ПРИЧИНА]`** — анимированная кара:
1. **Анимация** (~30 тиков): игрок замораживается (`blockInventoryInteractions` + `blockOffsets`), его плавно утаскивает под землю на 8 блоков (`WrapperPlayServerEntityTeleport`), вокруг спавнятся тёмные скалк-«щупальца» (FALLING_BLOCK: SCULK / SCULK_CATALYST / SCULK_VEIN / ROOTED_DIRT), играют звуки скалка и вардена (`BLOCK_SCULK_SHRIEKER_SHRIEK`, `ENTITY_WARDEN_HEARTBEAT`, `ENTITY_WARDEN_ROAR`, `ENTITY_WARDEN_EMERGE`), щупальца тянутся вверх. Визуал — как на прикреплённом скриншоте.
2. **Убийство от лица последнего дамагера** — трекер по `DAMAGE_EVENT` (`sourceDirectId`/`sourceCauseId`), в конце анимации шлётся `WrapperPlayServerDeathCombatEvent` от его entityId, чтобы плейсхолдеры `%killer%` и т.п. сработали.
3. ** ПОСЛЕ анимации** — ban / tempban / kick через конфиг-команды (не сразу!).

## Конфиг (`effect-punish.*`)

```yaml
effect-punish:
  enabled: true
  mode: "Animate BAN"        # Animate BAN / Animate KICK (default)
  death-message: true
  ban-command: "ban %player% %time% %reason%"
  tempban-command: "tempban %player% %time% %reason%"
  kick-command: "kick %player% %reason%"
```
- `ban` = навсегда, `tempban` = на время (`[ВРЕМЯ]`), `kick` = кик (время становится причиной, если причина не указана).
- Режим из конфига — default; action в команде переопределяет его.
- Настройки перечитываются при каждом `start()` — live-правки без полного reload.

## Изменённые файлы

| Файл | Изменение |
|---|---|
| `manager/EffectPunishManager.java` | новое: анимация, трекер дамагера, ban/kick |
| `command/commands/GrimEffectPunish.java` | новое: команда /grim effectpunish |
| `events/packets/EffectPunishListener.java` | новое: DAMAGE_EVENT → трекер |
| `command/CloudCommandService.java` | регистрация GrimEffectPunish |
| `manager/init/start/PacketManager.java` | регистрация EffectPunishListener |
| `utils/anticheat/PlayerDataManager.java` | onQuit → EffectPunishManager.onQuit |
| `config/en.yml`, `config/ru.yml` | секция effect-punish |

## Проверка

- `:common:compileJava --rerun-tasks` — BUILD SUCCESSFUL.
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
- Живой тест анимации не проводился.
