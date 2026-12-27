# Отчёт 17: регрессии 25.12, телепорт-безопасность, крит-баги

Дата: 2026-12-26

## Критические (телепорты / регрессии)

- **T-1/T-2 EffectPunishManager:** добавлен `SetbackTeleportUtil.sendCosmeticTeleport()` — 50 тиков анимации больше не вызывают `addSentTeleport()`, не вытесняют `pendingTeleports`, не перезаписывают `requiredSetBack`, `lastKnownGoodPosition` и `recentTeleports`. `cleanup()` снимает `blockOffsets` только если его выставила сама анимация (`ownsBlockOffsets`) и нет незавершённого `requiredSetBack`.
- **Р1 Check.java:** убран сброс `violations` из `shouldSetback()` (гонка с параллельным `violations++`); decay в `recordFlag()` обёрнут в `synchronized (this)`.
- **Р3 PunishmentManager:** убрана модификация `lastAlertAt` внутри `compute()` (риск `IllegalStateException: Recursive update`); чистка вынесена до `put()`.
- **Б6 AutoClickerLagGuard:** убран `!isTickingReliablyFor(3)` (обход через 0.03/vehicle-switch), порог `lastTrans` 250 → 500 мс.
- **Б1 PacketStaffListSpoof.profileId:** детерминированный `UUID.nameUUIDFromBytes("grim-fake:" + name)` вместо UUID первого онлайн-игрока.
- **Б2 CrashK:** `offerCount = -1` сбрасывается на `CLOSE_WINDOW`/`OPEN_WINDOW`.

## Анти-FP / логика

- **B-1 LagAbuse:** `regularBeforeAttack` теперь требует `skew >= blinkMinSkew` и `gap >= 200`, убран FP на 100–199 мс пинге при `skew=0`.
- **B-2 NoSlow:** после флага `grim-swap-no-slow` добавлен `return` — убран двойной `buffer += bestOffset` и двойной флаг за тик.
- **P0 InventorySessionTracker.onOpen:** при `now - lastCloseAt > 1500` эпизод перезапускается (`startEpisode`), убран «вечный startAt» при кликах раз в <5 с.
- **P0 InventoryAC:** `tickEndPending` больше не съедается любым пакетом — сброс только на `CLICK_WINDOW`/flying.
- **P1 InventoryCheck.closeInventory:** `closePacketsToSkip = 1` вместо `0`.

## Изменённые файлы
| Файл | Изменение |
|---|---|
| `manager/SetbackTeleportUtil.java` | `sendCosmeticTeleport()` |
| `manager/EffectPunishManager.java` | косметические TP + `ownsBlockOffsets` |
| `checks/Check.java` | synchronized decay, убран сброс в shouldSetback |
| `manager/PunishmentManager.java` | чистка до put вместо compute |
| `checks/impl/combat/AutoClickerLagGuard.java` | убран isTickingReliablyFor, 500 мс |
| `events/packets/PacketStaffListSpoof.java` | стабильный profileId |
| `checks/impl/crash/CrashK.java` | сброс offerCount |
| `checks/impl/movement/LagAbuse.java` | FP-guard regularBeforeAttack |
| `checks/impl/movement/NoSlow.java` | return после grim-swap |
| `player/InventorySessionTracker.java` | перезапуск эпизода |
| `checks/impl/inventory/InventoryAC.java` | сброс tickEndPending |
| `checks/impl/inventory/InventoryCheck.java` | closePacketsToSkip=1 |

## Проверка
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
- `:common:test` — из 392 тестов падают 5 в `AirStuckTest` (расхождение фикстуры с PE 2.15.2 `blockVersion`); отложено.
