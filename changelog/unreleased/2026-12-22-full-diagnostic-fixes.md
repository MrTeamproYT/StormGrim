# Полная диагностика: 8 аудитов → точечные исправления без FP

Дата: 2026-12-22

## Проведено 8 параллельных аудитов
телепорты/сетбеки, animationpunish, crash/exploit/packet, свежие FP-фиксы,
simulation/movement, combat, velocity/knockback, scaffolding/blockplace.

## ✅ Исправлено (безопасно, без FP)

### FP-фиксы (P0)
- **NoSlow / NoSlowPacket** (`movement/NoSlow.java`, `badpackets/NoSlowPacket.java`):
  - `stuckSpeedMultiplier < 0.99` early return перенесён ВЫШЕ grim-swap-блока (легит с замедлением больше не флагается).
  - Требование реально измеренного `bestOffset < 1` (не дефолтный 1).
  - Возвращён `lastMainHandUseAt` guard (легит переложил уже используемую еду).
  - mark-ветка требует движение `>0.2 блока/тик` (actualMovement).
- **InventoryS** (`inventory/InventoryS.java`): `moved-before-close` больше не удваивает счётчик (был флаг на 2 кликах после 5-минутного stale movement); порог остаётся 3 реальных клика.
- **SwapIllegal** (`elytra/SwapIllegal.java`): `lastHeldItemChangeAt` сбрасывается после consumption (один свитчхотбара ≠ вечный триггер swap-sprint).
- **LagAbuse** (`movement/LagAbuse.java`): `if (!lagPulse) return;` — искусственный lag gap теперь обязателен (был `!lagPulse && (...)` с OR → ванильный wind-charge комбо флагался).
- **AimC** — ранее: удалён GCD-детект (ваниль квантует rotation), микро-шаги ≤2.5°, требование атаки.

### Баги детектов (без FP)
- **AutoSwapC** (`inventory/AutoSwapC.java`): исправлено мёртвое условие `reflective-restore` (`swappedAwaySlot == lastSelectedSlot && slot == swappedAwaySlot` никогда не было true → заменено на `slot == swappedAwaySlot`).

### Краши / NPE / утечки (netty↔main)
- **SetbackTeleportUtil**:
  - F1: null-guard `requiredSetBack` в `checkTeleportQueue` (NPE → disconnect).
  - F2: fallback на `player.x/y/z` когда `lastKnownGoodPosition == null` после респавна (NPE на relative TP).
  - F5: кап `pendingTeleports` 32 элемента.
  - F6: `volatile` на `safePositionThreshold`, `hasAcceptedSpawnTeleport`, `blockOffsets`, `lastKnownGoodPosition`, `isSendingSetback`, `cheatVehicleInterpolationDelay`, `requiredSetBack`.
- **PacketStateData**: `volatile lastPacketWasTeleport`.
- **CrashD**: `volatile type` / `lecternId` (netty send↔receive гонка, краш-защита).
- **GrimPlayer / CheckManagerListener**: `queuePlace`/`queueBreak` с лимитом 128 + `onPacketCancel()` при переполнении (OOM/lag-vector от USE_ITEM/place flood без flying).

### AnimationPunish (ранее в этой сессии)
- `PlayerPositionAndLook` вместо `EntityTeleport` (правильный yaw/pitch, уникальный teleportId).
- Единый `cleanup()`: restore blockOffsets, active map, lastDamagerId из finish/retired/onQuit/onDisable.
- try/catch в tick; убран рискованный DeathCombatEvent; kill через конфиг-команду.

## ⚠️ НЕ применял (требуют живого теста / риск FP)
- Reach: не-living сущности, EnderDragonPart, hardEntityExplains, latency-compensation — обходы реальные, но правки ломают легит-лагающий плей.
- TriggerH bait (читается из inbound), AttackCooldownHandler reset по ANIMATION, интервальные Trigger-чеки — требуют пересмотра дизайна.
- Simulation: boat/hard-entity reduceOffset −0.6/−1.2, couldSkipTick через climbable, legacy 0.03 — design-компромиссы Mojang-netcode; полное убрание → FP.
- Velocity: firstBreadKB не наказывается, pong-gating, collision leniency — часть by-design.
- Crash* `shouldModifyPackets` — конфигурационная проблема, чит не может выключить чек.
- Scaffolding experimental-чеки выключены по умолчанию.

## Проверка
- `:common:compileJava --rerun-tasks` — BUILD SUCCESSFUL.
- `:bukkit:shadowJar -x test` — BUILD SUCCESSFUL.
- Живые тесты не проводились.
