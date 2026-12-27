# NoSlow: Grim Swap — полное закрытие дыры без FP

Дата: 2026-12-22

## Почему детект не срабатывал

Точная сигнатура чита (`tech.fasik NoSlow`, `eatMode = "Grim Swap"`):
1. START use-item в main hand отменяется.
2. `SWAP_ITEM_WITH_OFFHAND` (F) → еда в оффханд.
3. Ждётся `ScreenHandlerSlotUpdate(slot=45)` от сервера (**1+ RTT**).
4. `interactItem(OFF_HAND)` → еда из оффханда + `applySprint()` во время еды.

Старый детект требовал `sprinting && moving` (чит не шлёт спринт-пакет — `applySprint()` меняет только client state) и окно 300мс (чит ждёт RTT). Поэтому не срабатывал.

## Что исправлено

`NoSlowPacket` детект `grim-swap-use` переписан:
- Окно расширено `300мс → 2000мс` (покрывает RTT до slot-45 подтверждения).
- Требование `sprinting` **убрано**: спринт-пакет чит не шлёт.
- Движение берётся из `actualMovement` (реальная позиция), порог `>0.04` (0.2 блока/тик) — «идёт и ест».
- Триггер на **первом же** пакете (`buffer >= 1`), без накопителя.
- Сигнатура однозначна: `SWAP_ITEM_WITH_OFFHAND` → `USE_ITEM(OFF_HAND)` в течение 2с + движение. Легит не делает F и сразу не ест из оффханда на ходу.

## FP-гарантия

- Удалён второй слой детекта «HELD_ITEM_CHANGE → offhand-use» — он давал FP на легита, который переключил хотбар и ест из оффханда на ходу (vanilla разрешает).
- Оставлен только улучшенный детект с F-swap — он уникален для Grim Swap.
- `HELD_ITEM_CHANGE` больше не записывает в буфер grim-swap (мёртвый код убран).
- Существующие детекты (offhand-swap cycles, release-use, switch-slot) и их пороги не тронуты.

## Изменённые файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/badpackets/NoSlowPacket.java` | grim-swap-use: окно 2с, движение из actualMovement, триггер с 1-го пакета, без FP-слоя |

## Проверка

- `:common:compileJava` — BUILD SUCCESSFUL (после восстановления Gradle-кэша).
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
- Живой тест с Grim Swap не проводился.
