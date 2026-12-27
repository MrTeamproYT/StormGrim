# Отчёт 18: MultiActions/MultiPlace краш-фиксы, TP-1, усиление MultiActionsC

Дата: 2026-12-26

## Критические

- **А2 MultiPlace NPE:** добавлены null-guard для `cursor`/`lastCursor`/`pos`/`lastPos` и `Objects.equals` вместо `.equals` — убран NPE в netty-потоке при `BlockPlace.cursor == null` (1.7–1.8 / `BlockFace.OTHER`).
- **А3 потокобезопасность:** `MultiPlace.flags` и `MultiActionsF.flags` → `Collections.synchronizedList`, чтение/очистка в `onPredictionComplete()` под `synchronized` со снимком.
- **TP-1 cosmetic TELEPORT_CONFIRM:** `EffectPunishManager.COSMETIC_TELEPORT_ID_BASE = 1_800_000_000`; `CheckManagerListener` отменяет `TELEPORT_CONFIRM` с `teleportId >= базы` до `checkTeleportQueue`/`handleFlying` — анимация наказания больше не провоцирует CrashA/Simulation на себя.

## HIGH

- **А1 MultiActionsC:** убран сброс `buffer = 0` по таймауту 1200 мс (обход «2 клика → пауза»); `!onGround || !lastOnGround` → `!onGround && !lastOnGround` (обход прыжком каждые 500 мс).

## Изменённые файлы
| Файл | Изменение |
|---|---|
| `checks/impl/scaffolding/MultiPlace.java` | null-guard + synchronized flags |
| `checks/impl/multiactions/MultiActionsF.java` | synchronized flags |
| `checks/impl/multiactions/MultiActionsC.java` | убраны buffer-reset и onGround-return |
| `manager/EffectPunishManager.java` | `COSMETIC_TELEPORT_ID_BASE` |
| `events/packets/CheckManagerListener.java` | игнор cosmetic TELEPORT_CONFIRM |

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
