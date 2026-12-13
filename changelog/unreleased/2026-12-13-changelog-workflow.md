# 2026-12-13 - changelog workflow

- **Область:** process / tooling
- **Риск:** низкий (только документация и скрипты, код не затрагивается)
- **FP-риск:** нет
- **Проверка:** build-description.ps1 проверен на диапазоне HEAD~1..HEAD, 0 файлов без описания

## Файлы

| Файл | Что изменилось |
|---|---|
| `changelog/README.md` | Описание процесса: одна запись на изменение, сборка описания по файлам, перенос в released. |
| `changelog/TEMPLATE.md` | Шаблон записи изменения с метаданными и таблицей файл → описание. |
| `changelog/build-description.ps1` | Собирает описание по каждому изменённому файлу из `unreleased/` (и `released/` с `-IncludeReleased`), помечает файлы без описания. |
| `changelog/install-hooks.ps1` | Опционально ставит `.git/hooks/pre-push` для авто-вывода описания перед пушем. |
| `changelog/unreleased/README.md` | Правило именования и формата записей в `unreleased/`. |
| `changelog/released/v1.0.02.md` | Зафиксированы изменения релиза 1.0.02 по каждому файлу. |
| `changelog/unreleased/2026-12-13-changelog-workflow.md` | Эта запись: внедрение процесса changelog. |
