# NoSlow: FP-fix Grim Swap (легит F + еда в оффханде)

Дата: 2026-12-22

## FP

`StormGrim » MrTeamproYT failed NoSlow* (x10) packet grim-swap-use offhand delay=200ms move=0.234` — легит взял еду в оффханд (F) и ест на ходу. Был ошибочно детектён как Grim Swap.

## Причина

Детект `grim-swap-use` срабатывал на связку `SWAP_ITEM_WITH_OFFHAND → USE_ITEM(OFF_HAND)` + движение, не различая легита.

## FP-guard

Добавлен трек `lastMainHandUseAt` (USE_ITEM в MAIN_HAND). В SWAP-ветке:
- если до F-swap'а был недавний `USE_ITEM(MAIN_HAND)` (≤600мс) → это легит, который переложил уже используемую еду в оффханд → `lastGrimSwapAt` НЕ ставится, детект не сработает.
- чит Grim Swap отменяет START main-hand use-item (`useItemEvent.cancel()`), поэтому до F-swap у него НЕТ main-hand USE_ITEM → детект срабатывает.

Дополнительно: легит, который сразу ест в оффханде без F, не имеет `lastGrimSwapAt` → не флагается.

## Изменённые файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/badpackets/NoSlowPacket.java` | lastMainHandUseAt + FP-guard в SWAP-ветке |

## Проверка

- `:common:compileJava` — BUILD SUCCESSFUL.
- Живой тест FP-кейса не проводился.
