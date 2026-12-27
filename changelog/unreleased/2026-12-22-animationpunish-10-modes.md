# AnimationPunish: 10 режимов анимации + реальное убийство

Дата: 2026-12-22

## Команда

`/grim animationpunish PLAYER kick|ban|tempban [TIME] [REASON] [ANIMATE]` (алиас `/grim effectpunish` с тем же форматом).

## 10 анимаций (все на базовых ванильных пакетах: BlockChange + EntityTeleport + SoundEffect)

| Режим | Блоки | Траектория | Звуки |
|---|---|---|---|
| `sculk` | SCULK_CATALYST / SCULK_VEIN | погружение | sensor click → shriek → warden roar |
| `sand` | SAND / RED_SAND | погружение | sand fall → gravel fall |
| `freeze` | ICE / BLUE_ICE | медленное погружение | glass break → hurt freeze |
| `void` | OBSIDIAN | быстрое падение вниз (24 блока) | sculk charge → enderman teleport |
| `lava` | LAVA / MAGMA_BLOCK | погружение | lava ambient → hurt on fire |
| `drain` | WATER | воронка (глубже + вращение) | bobber splash → water ambient |
| `crumble` | GRAVEL / COARSE_DIRT | погружение | stone break → gravel fall |
| `roots` | ROOTED_DIRT / MANGROVE_ROOTS + корни | погружение | rooted dirt break → grass break |
| `amethyst` | AMETHYST_BLOCK / CALCITE | подъём-погружение | amethyst resonate → chime |
| `warden` | SCULK_SHRIEKER / SCULK | погружение | warden heartbeat → angry → roar |

## Убийство

В конце анимации (строго после):
- `WrapperPlayServerDeathCombatEvent` от entityId последнего дамагера (плейсхолдеры `%killer%` и т.п.),
- `kill %player%` через конфиг-команду `kill-command` (гарантированный death),
- затем ban / tempban / kick через конфиг-команды.

## Конфиг

```yaml
effect-punish:
  enabled: true
  mode: "Animate BAN"
  default-animation: "sculk"
  kill-command: "kill %player%"
  death-message: true
  ban-command: "ban %player% %time% %reason%"
  tempban-command: "tempban %player% %time% %reason%"
  kick-command: "kick %player% %reason%"
```

## Изменённые файлы

| Файл | Изменение |
|---|---|
| `manager/EffectPunishManager.java` | 10 режимов, BlockChange-анимация, kill в конце |
| `command/commands/GrimEffectPunish.java` | /grim animationpunish + алиас, аргумент animatemode |
| `config/en.yml`, `config/ru.yml` | default-animation, kill-command |

## Проверка

- `:common:compileJava --rerun-tasks` — BUILD SUCCESSFUL.
- Живой тест не проводился.
