# AirStuck: закрыт разрыв между детектами

Дата: 2026-12-17

## Что исправлено

- Убрано «свободное окно» между детектами AirStuck: во время cooldown после флага проверка больше не сбрасывает таймеры фриза и продолжает применять `damageCancel`/коррекцию, пока freeze-условие активно. Повторные алерты по-прежнему ограничены cooldown.

## Изменённые файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/movement/AirStuck.java` | enforcement (damage cancel/correction) продолжается в cooldown без сброса freeze-таймеров |

## Проверка

- `:common:test --offline --tests ac.grim.grimac.checks.impl.movement.AirStuckTest` — 42/47 PASS, 5 прежних падений incremental-descent/landing (не регрессия этого фикса).
