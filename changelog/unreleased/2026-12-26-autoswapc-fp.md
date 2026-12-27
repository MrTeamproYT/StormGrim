# AutoSwapC: FP на одиночный SWAP с 8 flying-тиками

Дата: 2026-12-26

## Проблема
Лог: `AutoSwapC (×3/×4) slot=41 clicks=1 flyings=8 close=false`.
`slot=41` в 1.9+ — это слот хотбара (38–44 = хотбар), `SWAP` с `button=40` = замена оффханда, а `clicks=1 flyings=8 close=false` = игрок сделал **один** SWAP и 8 тиков (~400 мс) спокойно побежал, без закрытия окна. Ветка no-close давала `gain = 1.0 * 0.75 = 0.75` за каждую такую сессию через каждые 250 мс — 4 сессии (~1.6 с) давали флаг. Это не «изолированный свап без тика», а обычная игра.

## Исправление (`checks/impl/inventory/AutoSwapC.java`)
- Пинг-адаптивный `noCloseTimeoutMs()` = `clamp(ping + 200, 250, 450)` мс вместо хардкода 250 мс (раньше при пинге >250 мсclose-пакет просто не успевал дойти до таймаута).
- В `evaluatePendingSwap()` при `!hadClose && clicks==1 && flyings>=6` буфер **не растёт**, а спадает (`-0.5`) — одиночный SWAP с нормальным тиком больше не накапливается.
- Аналогичный decay при `!hadClose && clicks>=3 && flyings>=4` (множественные свапы с активным тиком).
- Добавлены гейты Creative/Spectator и `lastPacketWasTeleport`/`blockOffsets`.

## FP-защита / сохранение детекта
- Реальный silent-свап без тика (`clicks=1, flyings=0..2, close=false` или `SWAP + CLOSE_WINDOW` в ≤8 тиков) по-прежнему накапливает `gain` до `buffer >= 4.0`.
- `reflective-restore` (A→B→A за 20–120 мс) не изменён.

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
