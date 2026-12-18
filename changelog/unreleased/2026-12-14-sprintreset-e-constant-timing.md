# 2026-12-14 - SprintResetE: constant pre-attack timing

- **Затронуто:** combat sprint-reset checks
- **Причина:** Обходы могут делать сброс спринта с одинаковым таймингом перед ударом (постоянный `dt`).
- **FP-риск:** низкий (экспериментальный чек, нужен повторяющийся паттерн).
- **Проверка:** `:common:compileJava :bukkit:shadowJar -x test` — успешно.

## Изменения

- `SprintResetE`: добавлен учёт постоянства тайминга (`sameDt`, допуск `<=20ms`) между STOP_SPRINT и атакой.
- Флаг при повторяющемся стабильном паттерне (`sameDt>=6 && matches>=8`) или при высокой доле совпадений.
- Alert теперь показывает `sameDt` и `dt`.

## Файлы

| Файл | Что изменено |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/combat/SprintResetE.java` | Константность pre-attack sprint-stop тайминга. |
| `changelog/unreleased/2026-12-14-sprintreset-e-constant-timing.md` | Этот changelog. |
