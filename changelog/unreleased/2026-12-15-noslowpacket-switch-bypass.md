# 2026-12-15 - NoSlowPacket: switch-slot bypass pattern

- **Затронуто:** badpackets / NoSlow
- **Причина:** публичный bypass-паттерн (быстрый switch hotbar туда-обратно во время использования предмета) мог обходить NoSlow.
- **FP-риск:** низкий (экспериментальный чек, нужен повторяющийся паттерн при движении/спринте и использовании предмета).
- **Проверка:** `:common:compileJava :bukkit:shadowJar -x test` (запускался перед этим ответом).

## Изменения

- `NoSlowPacket`: добавлен детект быстрого `HELD_ITEM_CHANGE` switch-away/switch-back во время `isSlowedByUsingItem()` при движении (повторяющиеся циклы, sprint-бias, ping-ограничение).
- `NoSlowPacket`: добавлен консервативный детект повторяющихся `SWAP_ITEM_WITH_OFFHAND` во время use-item/slowed + sprint/moving (offhand swap NoSlow паттерн).

## Файлы

| Файл | Что изменено |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/badpackets/NoSlowPacket.java` | Детект switch-slot и offhand-swap NoSlow bypass паттернов. |
| `changelog/unreleased/2026-12-15-noslowpacket-switch-bypass.md` | Этот changelog. |
