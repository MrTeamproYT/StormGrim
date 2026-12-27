# Holo (Aim/Move %) + 81 анимация + DGuard anti-FP шлюз

Дата: 2026-12-22

## /grim holo
- Переделан под 2 строки: `Aim - ???%` и `Move - ???%` — процент «насколько игрок читер» по живым violations категорий.
- Категории: Aim (Aim/Aura/Trigger/Hitboxes/Reach/Behavior/AutoClicker/AutoCrystal) и Move (Simulation/NoSlow/Timer/Speed/Flight/AirStuck/LagAbuse/NoFall/Phase/Sprint/Elytra/Strafe/Vehicle).
- Насыщение `100*(1-exp(-sum/22))`, цвет по порогам 35/70%, настраиваемые `line-aim`/`line-move` в `holo.yml`.

## AnimationPunish — 81 анимация
- Полностью убраны BlockChange (реальный мир больше не подменяется).
- Только базовые protocolsafe-пакеты: `Particle`, `Sound`, `PlayerPositionAndLook`, `PlayerListHeaderAndFooter` (tablist с прогресс-баром).
- Игрок подлетает вверх (~4.5 блока), парит, затем утаскивается вниз; в конце `kill` → ban/kick.
- 30 базовых + **50 новых** цветных/тематических анимаций (aurora, nebula, blackhole, rainbow, matrix, apocalypse, galaxy и др.) + сюжетный режим **`chains`**:
  1. облачко поднимает игрока вверх,
  2. цепи со всех сторон сдерживают,
  3. цепи обкручивают/наматываются на игрока,
  4. убийство,
  5. облачко спокойно улетает вверх и исчезает.
- Tablist: заголовок с названием анимации, футер с прогресс-баром/именем/причиной, восстанавливается в cleanup.

## DGuard → без FP (только безопасное)
- **`LagWaveGuard`** (`checks/LagWaveGuard.java`): при массовых флагах от ≥6 разных игроков за 500мс подавляет накопление VL на 1.5с (серверная просадка TPS, а не массовый чит). Ничего не отменяет, не добавляет детектов. Конфиг `lag-wave-guard.*`.
- **НЕ внедрял** (риск сломать ViaVersion/протокол/наказания): маскировка ping-ID, freeze-lagging, stealth, trust levels, Golem-судья, episode-гейт в PunishmentManager.

## Изменённые файлы
| Файл | Изменение |
|---|---|
| `manager/HoloManager.java`, `resources/holo.yml` | Aim/Move %, настраиваемые строки |
| `manager/EffectPunishManager.java` | 81 анимация, частицы + tablist, режим chains, без BlockChange |
| `checks/LagWaveGuard.java`, `checks/Check.java`, `manager/CheckManager.java`, `config/{en,ru}.yml` | анти-FP шлюз серверной лаг-волны |

## Проверка
- `:common:compileJava` — BUILD SUCCESSFUL
- `:common:test` — 54 теста, 5 прежних падений AirStuck (не регрессии)
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL
