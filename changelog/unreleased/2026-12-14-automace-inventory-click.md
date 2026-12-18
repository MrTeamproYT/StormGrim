# 2026-12-14 - AutoMace: inventory-click signal

- **Затронуто:** combat checks
- **Причина:** AutoMace/InventoryMove-сценарий (быстрый клик mace в инвентаре перед air-smash) мог не ловиться `InventoryAB` и слабее ловился `AutoMace`.
- **FP-риск:** низкий (экспериментальный чек, нужен повторяющийся air-mace паттерн).
- **Проверка:** `:common:compileJava :bukkit:shadowJar -x test` — успешно.

## Изменения

- `AutoMace`: учитывает `CLICK_WINDOW` с mace (clicked/carried) как быстрый swap-сигнал (`click<=350ms`) в дополнение к `HELD_ITEM_CHANGE`.
- Добавлен отдельный усиленный паттерн для inventory-click automace (`quickClick + swapBackSoon + tightSwapSamples + hitsInWindow`) с порогом `buffer>=4.0`.
- Alert теперь включает `click=...ms`.

## Файлы

| Файл | Что изменено |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/combat/AutoMace.java` | Учёт инвентарного клика по mace и усиление паттерна automace. |
| `changelog/unreleased/2026-12-14-automace-inventory-click.md` | Этот changelog. |
