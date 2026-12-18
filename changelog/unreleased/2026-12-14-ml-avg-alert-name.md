# 2026-12-14 - ML: rename ML-AVG alert to AVG

- **Затронуто:** ML alerts
- **Причина:** Единый стиль алертов (`ML` и `AVG`).
- **FP-риск:** нет (только текст алерта).
- **Проверка:** `:common:compileJava :bukkit:shadowJar -x test` — успешно.

## Изменения

- Алерт среднего ML-скорa переименован: `ML-AVG` -> `AVG` (формат полей сохранён).

## Файлы

| Файл | Что изменено |
|---|---|
| `common/src/main/java/ac/grim/grimac/ml/MlManager.java` | Переименован префикс алерта среднего скора на `AVG`. |
| `changelog/unreleased/2026-12-14-ml-avg-alert-name.md` | Этот changelog. |
