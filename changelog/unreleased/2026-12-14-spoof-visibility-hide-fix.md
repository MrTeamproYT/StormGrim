# 2026-12-14 - Spoof: скрытие игроков/контейнеров за стенами

- **Затронуто:** spoof visibility (hide players/items/containers behind walls)
- **Причина:** контейнеры могли скрываться даже когда были видимы (без проверки видимости при получении/скане), из-за чего появлялись баги/фликер.
- **FP-риск:** низкий (только логика видимости spoof).
- **Проверка:** `:common:compileJava :bukkit:shadowJar -x test` — успешно.

## Изменения

- Скрытие контейнеров теперь применяется только если контейнер реально не виден (`shouldHideContainer` + LOS/ exposed-side check) — и в packet handler, и в периодическом скане.
- При появлении видимого контейнера stale hidden-state очищается.

## Файлы

| Файл | Что изменено |
|---|---|
| `common/src/main/java/ac/grim/grimac/utils/spoof/SpoofVisibilityManager.java` | Добавлен общий visibility-check для контейнеров; скан скрывает только невидимые контейнеры. |
| `common/src/main/java/ac/grim/grimac/events/packets/PacketSpoofVisibility.java` | BLOCK_CHANGE/MULTI_BLOCK_CHANGE скрывают контейнеры только при отсутствии видимости. |
| `changelog/unreleased/2026-12-14-spoof-visibility-hide-fix.md` | Этот changelog. |
