# 2026-12-13 - CI: executable bit for Gradle wrapper

- **Область:** CI / GitHub Actions
- **Риск:** низкий; меняется только способ запуска wrapper'а, логика сборки не затрагивается
- **FP-риск:** нет
- **Проверка:** `git ls-files -s gradlew` показывает `100755`; workflow дополнительно выставляет `chmod +x ./gradlew`

## Что исправлено

- В индексе Git `gradlew` хранился как `100644`, поэтому Linux CI-раннер получал `Permission denied` при вызове `./gradlew`.
- Исправлен режим файла в индексе: `100644 -> 100755`.
- Во все workflow, которые вызывают `./gradlew` напрямую, добавлен шаг `chmod +x ./gradlew` как страховка от повторной потери бита при коммите с Windows.

## Файлы

| Файл | Что изменилось |
|---|---|
| `gradlew` | Режим в индексе Git изменён на `100755` (executable). |
| `.github/workflows/ci.yml` | Добавлен шаг `chmod +x ./gradlew` перед сборкой. |
| `.github/workflows/auto-release.yml` | Добавлен шаг `chmod +x ./gradlew` перед сборкой. |
| `.github/workflows/build-and-publish.yml` | Добавлен шаг `chmod +x ./gradlew` перед сборкой. |
| `changelog/unreleased/2026-12-13-ci-gradlew-exec.md` | Эта запись. |
