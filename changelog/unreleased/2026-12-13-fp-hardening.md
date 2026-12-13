# False-positive hardening batch (2026-12-13)

| File | Change |
| --- | --- |
| `common/src/main/java/ac/grim/grimac/checks/impl/aim/AimModulo360.java` | Skips the first rotation after a server-thread stall so lag spins are not treated as a modulo-360 reset, while real resets still flag immediately. |
| `common/src/main/java/ac/grim/grimac/checks/impl/combat/EntityPierce.java` | Requires two pierces within five seconds before alerting, so one ambiguous latency-compensated hit cannot flag. |
| `common/src/main/java/ac/grim/grimac/checks/impl/combat/Reach.java` | Stops expanding non-target boxes on 1.8.9, requires a clear obstruction margin, and respects the 1.21.11 spear reach when the attack-range component is not exposed. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/AutoTotemD.java` | Ignores inventory swaps during an actual entity, piston or block push. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryAA.java` | Ignores movement-click samples during an actual push. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryAB.java` | Ignores quick close/move samples during an actual push. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryD.java` | Exempts movement within 1 block of a received world border and during actual pushes. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryI.java` | Ignores movement while the player inventory is open during an actual push. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryK.java` | Ignores container-open movement during an actual push. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryL.java` | Ignores clicks while moving during an actual push. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryN.java` | Ignores jump-with-inventory samples during an actual push. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryP.java` | Ignores inventory movement/click patterns during an actual push. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryPatternA.java` | Treats push-driven movement as non-player movement in burst detection. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryQ.java` | Ignores sprint-with-inventory samples during an actual push. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryT.java` | Ignores close-burst samples during an actual push. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryU.java` | Ignores click-timing samples during an actual push. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryV.java` | Ignores queued click bursts during an actual push. |
| `common/src/main/java/ac/grim/grimac/checks/impl/inventory/InventoryY.java` | Ignores move/interact samples during an actual push. |
| `common/src/main/java/ac/grim/grimac/checks/impl/movement/AirStuck.java` | Exempts rideable support and mount/dismount/gliding transitions to stop happy-ghast and vehicle false positives. |
| `common/src/main/java/ac/grim/grimac/checks/impl/timer/TimerLimit.java` | Treats back-to-back movement packets as network catch-up up to a ping-scaled bound, so genuine timer cheats still flag. |
| `common/src/main/java/ac/grim/grimac/checks/type/InventoryCheck.java` | Adds a shared push-uncertainty helper based on simulated push range, hard collisions, boat collisions, block pushes and pistons. |
| `common/src/main/java/ac/grim/grimac/events/packets/PacketPlayerRespawn.java` | Makes the BadPacketsM death/respawn callbacks null-safe. |
| `common/src/main/java/ac/grim/grimac/events/packets/PacketWorldBorder.java` | Tracks whether a border packet was actually received before applying border-proximity exemptions. |
| `common/src/main/java/ac/grim/grimac/utils/nmsutil/WorldRayTrace.java` | Stops expanding non-target minimum entity boxes on 1.8.9 and shrinks by the movement threshold for conservative EntityPierce checks. |
| `common/src/main/resources/config/en.yml` | Adds InventoryD.world-border-margin and TimerLimit burst settings. |
| `common/src/main/resources/config/de.yml` | Adds InventoryD.world-border-margin and TimerLimit burst settings. |
| `common/src/main/resources/config/es.yml` | Adds InventoryD.world-border-margin and TimerLimit burst settings. |
| `common/src/main/resources/config/fr.yml` | Adds InventoryD.world-border-margin and TimerLimit burst settings. |
| `common/src/main/resources/config/it.yml` | Adds InventoryD.world-border-margin and TimerLimit burst settings. |
| `common/src/main/resources/config/ja.yml` | Adds InventoryD.world-border-margin and TimerLimit burst settings. |
| `common/src/main/resources/config/nl.yml` | Adds InventoryD.world-border-margin and TimerLimit burst settings. |
| `common/src/main/resources/config/pl.yml` | Adds InventoryD.world-border-margin and TimerLimit burst settings. |
| `common/src/main/resources/config/pt.yml` | Adds InventoryD.world-border-margin and TimerLimit burst settings. |
| `common/src/main/resources/config/ro.yml` | Adds InventoryD.world-border-margin and TimerLimit burst settings. |
| `common/src/main/resources/config/ru.yml` | Adds InventoryD.world-border-margin and TimerLimit burst settings. |
| `common/src/main/resources/config/tr.yml` | Adds InventoryD.world-border-margin and TimerLimit burst settings. |
| `common/src/main/resources/config/zh.yml` | Adds InventoryD.world-border-margin and TimerLimit burst settings. |
| `changelog/unreleased/2026-12-13-fp-hardening.md` | Records this batch for the push-time per-file description. |
