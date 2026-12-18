# 2026-12-14 - ML: player-aware train/validation split

- **Затронуто:** ML training
- **Причина:** Legit, записанный на одном аккаунте, мог давать FP на другом из-за переобучения под конкретного игрока/сессию.
- **FP-риск:** снижен при переобучении модели.
- **Проверка:** `:common:compileJava` — успешно.

## ML training

- Train/validation split теперь старается делить данные по UUID игрока (целыми группами), а не перемешивать строки одного игрока между train и validation.
- Это уменьшает утечку паттернов одного игрока в валидацию и делает выбор модели ближе к поведению на “невиданном” игроке.
- Если групповой split невозможен (мало данных/игроков), используется старый fallback по строкам.

## Файлы

| Файл | Что изменено |
|---|---|
| `common/src/main/java/ac/grim/grimac/ml/MlTrainer.java` | Player-aware split по UUID + fallback на старый row-split. |
| `changelog/unreleased/2026-12-14-ml-player-aware-split.md` | Этот changelog. |
