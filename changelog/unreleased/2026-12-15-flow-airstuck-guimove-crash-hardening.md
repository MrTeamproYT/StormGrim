# 2026-12-15 — FlowSRC AirStuck/GuiMove bypass и crash-hardening

- **Область:** movement / inventory / crash
- **Причина:** FlowSRC AirStuck обновляет вертикальную позицию маленькими шагами каждые 16–22 тика, чтобы сбрасывать старые таймеры «нет движения» и «Y изменился». SilentInventory/GuiMove закрывает инвентарь через ~110 мс, удерживает движение 2 тика после close и выполняет короткие stationary-сессии кликов. Дополнительно закрыты остатки crash-векторов из аудита (`PICK_ITEM`, legacy/Via lectern, tab-complete rate).
- **Исправлено:**
  - `AirStuck`: добавлены два независимых признака реальной физики: счётчик тиков без вертикального сдвига и окно максимального снижения от недавнего high-water Y. Малые колебания 0.15–0.6 блока больше не сбрасывают окно; обычный прыжок/свободное падение сбрасывают его. Добавлены безопасные исключения: riptide/pose, slime/honey/ice, powder snow и существующие water/vehicle/ground/climbing/gliding/levitation/slow-falling.
  - `InventoryAB`: quick-close-ветка больше не срабатывает на остаточное движение перед открытием GUI. Она требует устойчивого движения (`>=2` наземных тиков со скоростью `>0.12`) уже при открытом серверном инвентаре, поэтому исходный FP `dt=22ms speed=0.226` не набирает buffer. Cycle-ветка переведена на подсчёт коротких player-inventory сессий: stationary clicks, close в пределах 350 мс после последнего клика, движение сразу после предыдущего close; порог 6 сессий за 2 с сохранён. Это соответствует observable-механике FlowSRC, но не зависит от её внутренних констант.
  - `CrashF`: для `PICK_ITEM`/`UNKNOWN` click type добавлен слот-гард `0..35`; для контейнера, который уже отправлен клиенту (`serverOpenWindowID`), но ещё не подтверждён, применяется только абсолютный предел `1024`.
  - `CrashD`: lectern определяется и по modern `MenuType`, и по legacy-строке (`contains("lectern")`), а клик принимается при совпадении с `lecternId` или `serverOpenWindowID`. Это закрывает legacy/Via-случаи, где `window.getType()` даёт `UNKNOWN`.
  - `CrashH`: лимит tab-complete снижен с 20 до 8 пакетов за 50 мс; обычный tab-complete не затрагивается, отмена и флаг остаются на устойчивом flood.
- **FP-политика:** новые ветки остаются `experimental`/консервативными; реальные проверки не отключались. `InventoryAB` быстрый close без движения при открытом GUI больше не считается доказательством, но cycle-детект сохранён и усилен.
- **Проверка:** `:common:compileJava` — BUILD SUCCESSFUL; `:common:compileJava :bukkit:shadowJar -x test` — BUILD SUCCESSFUL. Jar: `bukkit/build/libs/stormgrim-bukkit-1.0.02.jar`.
- **Live-проверка:** Paper 1.8 / 1.16.5 / 1.21.11 не запускалась; результат ограничен компиляцией и сборкой.

## Файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/movement/AirStuck.java` | Детект micro-wiggle AirStuck, high-water Y, тиковый счётчик, безопасные исключения. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryAB.java` | Убран FP quick-close на остаточном движении; добавлен session-based GuiMove cycle. |
| `common/src/main/java/ac/grim/grimac/checks/impl/crash/CrashF.java` | Слот-гард `PICK_ITEM`/`UNKNOWN` (0..35), учёт `serverOpenWindowID`. |
| `common/src/main/java/ac/grim/grimac/checks/impl/crash/CrashD.java` | Lectern через legacy type и `serverOpenWindowID`. |
| `common/src/main/java/ac/grim/grimac/checks/impl/crash/CrashH.java` | Tab-complete cap 20 → 8 за 50 мс. |
| `changelog/unreleased/2026-12-15-flow-airstuck-guimove-crash-hardening.md` | Этот changelog. |
