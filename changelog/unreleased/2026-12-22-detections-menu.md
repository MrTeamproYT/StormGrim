# /grim menu — инвентарь-меню живых детектов

Дата: 2026-12-22

## Что добавлено

- **`/grim menu [page]`** — виртуальное инвентарь-меню (PacketEvents, 54 слота, 45 на страницу) с живыми детектами онлайн-игроков.
- Головы игроков сортируются по сумме текущих `violations`: больше детектов → выше. `Simulation` считается с весом `0.25` (чтобы доминирующий Simulation не перекрывал остальные чеки).
- Лора головы (настраиваемая/локализуемая):
  ```
  Detections:
  Simulation(x265)
  BadPacketsA(x5)
  NoSlow(x18)
  ```
- Клик по голове открывает профиль игрока с полным списком детектов; стрелки — страницы; BARRIER — закрыть.
- Для консоли — текстовый фолбэк.
- Все строки вынесены в секцию `menu:` конфига (`config/en.yml`, `config/ru.yml`): `title`, `profile-title`, `detections-header`, `detection-line`, `empty-line`, `hint-line`, `simulation-key`, `simulation-weight`, `max-checks`, `close-name`, `prev-name`, `next-name`.

## Изменённые файлы

| Файл | Изменение |
|---|---|
| `common/.../manager/DetectionsMenuManager.java` | новое: сбор violations, сортировка, head/lore, страницы, клики |
| `common/.../events/packets/DetectionsMenuListener.java` | новое: обработка CLICK_WINDOW/CLOSE_WINDOW/OpenWindow/CloseWindow |
| `common/.../command/commands/GrimMenu.java` | новое: команда /grim menu [page] (民生 menu.yml опции) |
| `common/.../command/CloudCommandService.java` | регистрация GrimMenu |
| `common/.../manager/init/start/PacketManager.java` | регистрация DetectionsMenuListener |
| `common/.../utils/anticheat/PlayerDataManager.java` | onQuit → DetectionsMenuManager.onQuit |
| `common/src/main/resources/config/en.yml` | секция menu |
| `common/src/main/resources/config/ru.yml` | секция menu |

## Проверка

- `:common:compileJava --offline --rerun-tasks` — BUILD SUCCESSFUL.
- `:bukkit:shadowJar -x test --offline` — BUILD SUCCESSFUL.
- Живой тест /grim menu на сервере не проводился.
