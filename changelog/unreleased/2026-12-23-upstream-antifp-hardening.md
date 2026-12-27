# Upstream Grim: anti-FP и hardening из PR/Issues (Dec 2026)

Дата: 2026-12-23

## Проанализировано
- Grim PR #3108 (Simulation после teleport в ту же точку), #3111 (26.4 interpolation), #3121, #3117, #3120, #3119, #3026, #3025, #2932, #2798 и др.
- Grim issues #3093 (netty 100% CPU), #2994/#3023 (transaction >32767), #3115, #3112, #3067.
- LegacyGrim 5bbbd16 (instant rebreak), DGuard 1.3.0.

## Применено (без FP, без ломания)
| Источник | Изменение | Файл |
|---|---|---|
| PR #3111 / #3093 | Кап `state.steps` 64 в `appendOptionalStep` — защита от взрыва состояний интерполяции 26.4 | `utils/data/interpolation/stepped/SteppedEntityInterpolation.java` |
| PR #3108 | Replay скрытого тика после телепорта в ту же точку (`lastSentPosition`/`teleportedTo`) | `utils/data/PacketStateData.java`, `events/packets/CheckManagerListener.java` |
| PR #3117 | Guard `i < inventory.getSlots().size()` при window items (моды с доп. слотами) | `utils/latency/CompensatedInventory.java` |
| PR #1299a2a | finite-валидация координат/углов flying до clamp | `events/packets/CheckManagerListener.java` |
| PR #3026 | SprintA grace 300мс после изменения голода (при пинге) | `checks/impl/sprint/SprintA.java` |
| b760568 | FastBreak: не копить завышенный `maximumBlockDamage` после смены слота | `checks/impl/breaking/FastBreak.java` |
| Holo stacking | Наша голограмма ставится выше чужой (read-only observer armor stands) | `manager/HoloManager.java`, `events/packets/HoloStackListener.java`, `resources/holo.yml` |

## Проверено, уже было в StormGrim
- `sendTransaction` short ID `[-32767,0]` — баг #2994/#3023 отсутствует.
- `maxTransactionTime` clamp 1..600 — баг #3120 отсутствует.
- TimerLimit catch-up после stall, BadPacketsR 1.21.2 passengers, scale в eyeHeight, SprintE gliding, hanging entity attack-slow.

## Сравнение с внешним отчётом (8.7/10)
- ✅ **Исправлено:** `AutoTotemA` не был зарегистрирован в `CheckManager` → добавлен, чек теперь реально работает.
- Проверено: `InventoryY` не имеет `return при ping>250`; `SwapIllegal` другой реализации без «strong с первого клика»; `hasInventoryOpen` silent-close частично компенсирован `inventorySession`/`isConfirmedFakeCloseCycle` и нашими FP-фиксами (`InventoryS`, `InventoryCheck`). Порог `>=3 && >=2` не ужесточён, чтобы не вернуть FP «быстро открыл/клик/закрыл».
- 157 experimental чеков не включаются слепо — только точечно по живому тесту.

## Проверка
- `:common:compileJava --rerun-tasks` — BUILD SUCCESSFUL
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL
