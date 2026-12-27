# AimC FP-fix + EffectPunish protocol error fix

Дата: 2026-12-22

## AimC FP

Лог: `gcd-snap dy=10.200 dp=3.000 yawRem=0.0003`, `dy=11.100 ... same=68` — легит-повороты мышью.

Исправлено:
- **Удалён GCD-детект entirely** — Minecraft сам квантует rotation в GCD ~0.015°, это ваниль, FP гарантирован.
- Micro-шаги ограничены ≤2.5° (было ≤12°) — большой drag мышью теперь сбрасывает счётчики.
- sameDir/decay сбрасываются при любом шаге >2.5°.
- Добавлено требование недавней атаки (≤1500мс) и `player.lastAttackTime > 0` (было `atkMs=1797936338017` — мусорное значение).
- Пороги вынесены в конфиг (`AimC.max-micro-step`, `attack-window-ms`, `ticks-needed`, `decay-needed`).

## EffectPunish protocol error

`Network protocol error` у игрока при кике — вызван кастомным `WrapperPlayServerSpawnEntity` FALLING_BLOCK с невалидным block state id (getId() может вернуть -1) + entityId 2_100_000_000.

Исправлено:
- Удалён спавн FALLING_BLOCK-«щупалец» и их metadata/teleport entirely.
- Анимация стала **только ванильными пакетами**: `WrapperPlayServerEntityTeleport` игрока (погружение) + звуки скалка/вардена.
- Удалён cleanup destroyed entities.

## Изменённые файлы

| Файл | Изменение |
|---|---|
| `checks/impl/aim/AimC.java` | удалён GCD-детект, микро-шаги ≤2.5°, требование атаки |
| `manager/EffectPunishManager.java` | удалены рискованные entity-пакеты |

## Проверка

- `:common:compileJava` — BUILD SUCCESSFUL.
- Живой тест не проводился.
