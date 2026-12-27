# NoSlow: Grim Swap (offhand eat) и прочие обходы

Дата: 2026-12-21

## Механика Grim Swap (из исходников клиента `tech.fasik` NoSlow.java)

`eatMode = "Grim Swap"` state-machine:
1. START use-item в main hand отменяется — сервер не видит начала еды.
2. `SWAP_ITEM_WITH_OFFHAND` (F) перекладывает еду в offhand.
3. Ждётся `ScreenHandlerSlotUpdate(slot=45)` (offhand), затем `interactItem(OFF_HAND)` — сервер видит «еда в оффханде».
4. `applySprint()` — игрок спринтует и ест без замедления.

Старый `NoSlowPacket` ловил offhand-swap только при `isSlowedByUsingItem()` — но в момент swap'а игрок ещё не using item (START отменён), поэтому детект не срабатывал.

## Что исправлено

- `NoSlowPacket`: трек `lastGrimSwapAt` на каждом `SWAP_ITEM_WITH_OFFHAND` (не только при slowed).
- `NoSlowPacket`: новый детект `grim-swap-use` — `USE_ITEM` с `InteractionHand.OFF_HAND` в течение 300 мс после swap'а + спринт/движение → flag (buffer>=2). Легит не делает F → еда из оффханда за 300 мс.
- `NoSlowPacket` (предыдущий проход): `grimSwapBuffer` для 3+ повторных swap'ов.
- `NoSlow` (предыдущий проход): не прощать `didSlotChangeLastTick` при движении на `canSkipTicks()`-клиентах.

## Изменённые файлы

| Файл | Изменение |
|---|---|
| `common/src/main/java/ac/grim/grimac/checks/impl/badpackets/NoSlowPacket.java` | lastGrimSwapAt + grim-swap-use детект (offhand eat после swap) |

## Проверка

- `:common:compileJava --offline` — BUILD SUCCESSFUL.
- Живой тест с `eatMode=Grim Swap` не проводился.
