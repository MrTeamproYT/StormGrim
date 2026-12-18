# 2026-12-15 - InventoryT/InventoryAB conservative bypass tightening

- **Затронуто:** inventory (experimental)
- **Причина:** аудит показал, что медленный шаг + человеческий темп кликов не набирает score-ветку `InventoryT` (переменная `selfInvNearMove` была мёртвой), а `InventoryAB` пропускал close через 51-150 мс.
- **FP-риск:** низкий/средний (оба чека `experimental=true`, добавлены повышенные пороги и половинный вес для более медленного close).
- **Проверка:** `:common:compileJava :bukkit:shadowJar -x test`.

## Изменения

- `InventoryT`: реализована sustained-ветка для своего инвентаря (score >= need+2 и >=3 клика в окне) для moving/near-move — ловит медленный шаг (sneak) с обычным темпом кликов; burst-ветка сохранена.
- `InventoryAB`: окно close расширено до 150 мс, но close 51-150 мс добавляет 0.5 к буферу вместо 1.0 (быстрый <=50 мс остаётся 1.0) — порог/span не снижены.

## Файлы

| Файл | Что изменено |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryT.java` | Sustained self-inventory score-ветка + использование near-move. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryAB.java` | Graded close-delay окно (50 мс полный вес / 150 мс половинный). |
| `changelog/unreleased/2026-12-15-inventory-slow-walk-and-close-window.md` | Этот changelog. |
