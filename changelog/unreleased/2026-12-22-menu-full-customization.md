# /grim menu: полная настройка, красивый lore, забираемые предметы

Дата: 2026-12-22

## Что добавлено

- **Забирание предметов**: Shift+клик по голове игрока или по кнопке «Take Head» выполняет настраиваемую команду `take-head-command` (по умолчанию `give %viewer% minecraft:player_head{SkullOwner:"%target%"} 1`).
- **Кнопки действий в профиле** (все настраиваются в menu.yml):
  - `profile-kick` → `grim animationpunish %target% kick ... chains`
  - `profile-ban` → `grim animationpunish %target% ban permanent ... chains`
  - `profile-tempban` → `grim animationpunish %target% tempban 7d ... chains`
  - `profile-alerts`, `profile-verbose`, `profile-holo`, `profile-givehead`, `profile-back`, `profile-close`
- **Красивый lore**: разделители, `Detections: %total%`, `Aim: %aim% | Move: %move%`, прогресс-бар `%bar%`, список чеков `%checks%`, подсказки LMB/Shift+LMB. Поддержка переноса строк `\n` в lore.
- **Всё настраивается** в `menu.yml` (автосоздаётся, перечитывается каждые 5с, приоритет над `config.yml` секцией `menu`):
  - `title`, `profile-title`, `head-name`, `head-lore`, `detection-line`, `empty-line`,
  - `simulation-weight`, `max-checks`, `refresh-ms`, `bar-full`, `bar-empty`, `bar-size`,
  - `close-name`, `prev-name`, `next-name`, `back-name`, `take-head-command`,
  - `buttons.<id>.{slot,material,name,lore,action,command}` — полная кастомизация каждого слота/кнопки.

## Изменённые файлы
| Файл | Изменение |
|---|---|
| `manager/DetectionsMenuManager.java` | полный редизайн, кнопки, lore, menu.yml, take-команда |
| `events/packets/DetectionsMenuListener.java` | передаёт shift-флаг в handleClick |

## Проверка
- `:common:compileJava --rerun-tasks` — BUILD SUCCESSFUL
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL
