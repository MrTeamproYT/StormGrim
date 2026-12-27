package ac.grim.grimac.checks.impl.badpackets;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.InteractionHand;
import com.github.retrooper.packetevents.protocol.world.BlockFace;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerBlockPlacement;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUseItem;
import org.jetbrains.annotations.NotNull;

@CheckData(name = "NoSlowPacket", stableKey = "grim.badpackets.noslow_packet", setback = 0, decay = 0.2, experimental = true, description = "Suspicious use-item release/restart pattern while moving")
public class NoSlowPacket extends Check implements PacketReceiveListener {
    private long lastReleaseUseItem = -1L;
    private long lastUseItem = -1L;
    private int cycleBuffer;
    private double buffer;
    private int movingSamples;

    private int maxPing = 250;
    private int minCycles = 6;

    private int lastSlot = -1;
    private int switchAwaySlot = -1;
    private long lastSwitchAway = -1L;
    private int switchCycleBuffer;
    private double switchBuffer;

    private long lastOffhandSwap = -1L;
    private int offhandSwapBuffer;
    private double offhandSwapScore;
    private int grimSwapBuffer;
    private long lastGrimSwapAt = -1L;
    private long lastMainHandUseAt = -1L;

    private long lastUseTick = -1L;
    private long releaseTick = -1L;
    private int zeroDelayBuffer;
    private double zeroDelayScore;
    private int switchedUseBuffer;
    private double switchedUseScore;
    private long lastSwitchedUse = -1L;
    private int tickCounter;

    public NoSlowPacket(GrimPlayer player) {
        super(player);
    }

    @Override
    public @NotNull String getDisplayName() {
        return "NoSlow";
    }

    private boolean flagPacket(String detail) {
        return flagAndAlert("packet " + detail);
    }

    @Override
    public void onReload(ConfigManager config) {
        maxPing = config.getIntElse("NoSlowPacket.max-ping", 250);
        minCycles = config.getIntElse("NoSlowPacket.cycles", 6);
        if (maxPing < 100) maxPing = 100;
        if (maxPing > 500) maxPing = 500;
        if (minCycles < 4) minCycles = 4;
        if (minCycles > 12) minCycles = 12;
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        boolean tickPacket = isTickPacketIncludingNonMovement(event.getPacketType());
        if (tickPacket) {
            tickCounter++;
        }

        if (player.inVehicle() || player.isFlying || player.isGliding || player.isRiptidePose || player.riptideSpinAttackTicks > 0) return;
        if (player.packetStateData.lastPacketWasTeleport) return;
        if (player.compensatedEntities.self.isDead) return;
        if (player.gamemode == GameMode.SPECTATOR || player.gamemode == GameMode.CREATIVE) return;
        if (System.currentTimeMillis() - player.joinTime < 8000) return;
        if (player.wasTouchingWater || player.wasTouchingLava) return;

        if (event.getPacketType() == PacketType.Play.Client.HELD_ITEM_CHANGE) {
            WrapperPlayClientHeldItemChange change = new WrapperPlayClientHeldItemChange(event);
            int newSlot = change.getSlot();
            long now = System.currentTimeMillis();
            if (lastSlot < 0) lastSlot = player.packetStateData.lastSlotSelected;
            if (newSlot == lastSlot) return;

            boolean moving = player.isSprinting || (player.actualMovement != null && (Math.abs(player.actualMovement.getX()) > 0.12 || Math.abs(player.actualMovement.getZ()) > 0.12));
            int ping = (int) Math.max(0L, Math.min(1000L, player.getTransactionPing()));
            int cycleNeed = requiredCycles(ping);

            if (moving && lastUseTick >= 0L && tickCounter - lastUseTick <= 2) {
                switchedUseBuffer++;
                switchedUseScore += (player.isSprinting ? 1.0 : 0.75);
                if (switchedUseBuffer >= cycleNeed && switchedUseScore >= cycleNeed && player.isSprinting) {
                    flagPacket("slot-switch-use cycles=" + switchedUseBuffer + " tickDelay=" + (tickCounter - lastUseTick) + " ping=" + ping);
                    switchedUseBuffer = cycleNeed - 2;
                    switchedUseScore = cycleNeed - 2;
                }
                lastSwitchedUse = now;
            } else if (lastSwitchedUse > 0L && now - lastSwitchedUse > 1500L) {
                switchedUseBuffer = Math.max(0, switchedUseBuffer - 1);
                switchedUseScore = Math.max(0, switchedUseScore - 0.35);
            }

            // C09 switch-slot NoSlow bypass: using item -> switch away -> switch back quickly while moving
            if (moving && player.packetStateData.isSlowedByUsingItem() && lastSwitchAway < 0L) {
                switchAwaySlot = lastSlot;
                lastSwitchAway = now;
            } else if (lastSwitchAway > 0L && newSlot == switchAwaySlot) {
                long since = now - lastSwitchAway;
                lastSwitchAway = -1L;
                switchAwaySlot = -1;
                if (moving && since >= 0L && since <= 250L) {
                    switchCycleBuffer++;
                    switchBuffer += (player.isSprinting ? 1.0 : 0.75);
                    if (switchCycleBuffer >= cycleNeed && switchBuffer >= cycleNeed && player.isSprinting) {
                        flagPacket("switch cycles=" + switchCycleBuffer + " delay=" + since + "ms ping=" + ping + " sprint=true");
                        switchBuffer = cycleNeed - 2;
                        switchCycleBuffer = cycleNeed - 2;
                    }
                } else {
                    switchCycleBuffer = Math.max(0, switchCycleBuffer - 1);
                    switchBuffer = Math.max(0, switchBuffer - 0.35);
                }
            } else if (lastSwitchAway > 0L && now - lastSwitchAway > 500L) {
                lastSwitchAway = -1L;
                switchAwaySlot = -1;
                switchCycleBuffer = Math.max(0, switchCycleBuffer - 1);
                switchBuffer = Math.max(0, switchBuffer - 0.35);
            } else {
                switchCycleBuffer = Math.max(0, switchCycleBuffer - 1);
                switchBuffer = Math.max(0, switchBuffer - 0.35);
            }
            lastSlot = newSlot;
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.PLAYER_DIGGING) {
            WrapperPlayClientPlayerDigging dig = new WrapperPlayClientPlayerDigging(event);
            if (dig.getAction() == DiggingAction.SWAP_ITEM_WITH_OFFHAND) {
                long now = System.currentTimeMillis();
                boolean sprinting = player.isSprinting;
                boolean moving = sprinting || (player.actualMovement != null && (Math.abs(player.actualMovement.getX()) > 0.12 || Math.abs(player.actualMovement.getZ()) > 0.12));
                int ping = (int) Math.max(0L, Math.min(1000L, player.getTransactionPing()));
                int cycleNeed = requiredCycles(ping);
                long since = lastOffhandSwap < 0L ? Long.MAX_VALUE : (now - lastOffhandSwap);
                lastOffhandSwap = now;
                // Legit: the player was already eating in the main hand and moved it to the offhand.
                // The Grim Swap bypass cancels the main-hand START, so no such use exists before F.
                boolean legitMainHandUse = lastMainHandUseAt > 0L && now - lastMainHandUseAt <= 600L;
                lastMainHandUseAt = -1L;
                lastGrimSwapAt = legitMainHandUse ? -1L : now;

                if (sprinting && moving && since <= 300L && player.packetStateData.isSlowedByUsingItem()) {
                    offhandSwapBuffer++;
                    offhandSwapScore += 1.0;
                    if (offhandSwapBuffer >= cycleNeed && offhandSwapScore >= cycleNeed) {
                        flagPacket("offhand-swap cycles=" + offhandSwapBuffer + " delay=" + since + "ms ping=" + ping + " slowed=true");
                        offhandSwapBuffer = cycleNeed - 2;
                        offhandSwapScore = cycleNeed - 2;
                    }
                } else {
                    offhandSwapBuffer = Math.max(0, offhandSwapBuffer - 1);
                    offhandSwapScore = Math.max(0, offhandSwapScore - 0.35);
                }

                if (player.packetStateData.isSlowedByUsingItem() && since <= 300L) {
                    grimSwapBuffer++;
                    if (grimSwapBuffer >= 3 && flagPacket("grim-swap cycles=" + grimSwapBuffer
                            + " delay=" + since + "ms slowed=true moving=" + moving)) {
                        grimSwapBuffer = 1;
                    }
                } else {
                    grimSwapBuffer = Math.max(0, grimSwapBuffer - 1);
                }
                return;
            }
            if (dig.getAction() == DiggingAction.RELEASE_USE_ITEM) {
                if (player.packetStateData.isSlowedByUsingItem()) {
                    lastReleaseUseItem = System.currentTimeMillis();
                    releaseTick = tickCounter;
                } else {
                    lastReleaseUseItem = -1L;
                    releaseTick = -1L;
                }
            }
            return;
        }

        boolean useItem = event.getPacketType() == PacketType.Play.Client.USE_ITEM;
        boolean blockPlaceUse = event.getPacketType() == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT
                && (!SERVER_HAS_OFFHAND || new WrapperPlayClientPlayerBlockPlacement(event).getFace() == BlockFace.OTHER);
        if (!useItem && !blockPlaceUse) return;

        long now = System.currentTimeMillis();

        // Grim Swap: the client swaps food into the offhand, waits for the server's slot-45
        // confirmation (1+ RTT), then starts eating from the offhand WITHOUT applying the vanilla
        // slowdown. Don't flag here — mark the suspicion and let NoSlow's post-prediction confirm
        // that speed was not dropped.
        if (useItem) {
            WrapperPlayClientUseItem use = new WrapperPlayClientUseItem(event);
            if (use.getHand() == InteractionHand.MAIN_HAND) lastMainHandUseAt = System.currentTimeMillis();
            if (use.getHand() == InteractionHand.OFF_HAND && lastGrimSwapAt > 0L
                    && now - lastGrimSwapAt <= 2000L) {
                double speedSq = player.actualMovement == null ? 0.0D
                        : player.actualMovement.getX() * player.actualMovement.getX()
                        + player.actualMovement.getZ() * player.actualMovement.getZ();
                if (speedSq > 0.04D) {
                    player.checkManager.getNoSlow().markGrimSwapSuspicion(now);
                }
                lastGrimSwapAt = -1L;
            }
        }

        long useTick = tickCounter;
        long sinceRelease = lastReleaseUseItem >= 0L ? now - lastReleaseUseItem : -1L;
        long previousUseTick = lastUseTick;

        if (lastReleaseUseItem >= 0L && releaseTick >= 0L && useTick - releaseTick <= 1) {
            boolean sprinting = player.isSprinting;
            boolean moving = sprinting || (player.actualMovement != null && (Math.abs(player.actualMovement.getX()) > 0.12 || Math.abs(player.actualMovement.getZ()) > 0.12));
            int ping = (int) Math.max(0L, Math.min(1000L, player.getTransactionPing()));
            int cycleNeed = requiredCycles(ping);
            if (moving) {
                zeroDelayBuffer++;
                zeroDelayScore += sprinting ? 1.0 : 0.5;
                if (zeroDelayBuffer >= cycleNeed && zeroDelayScore >= cycleNeed && sprinting) {
                    flagPacket("release-use cycles=" + zeroDelayBuffer + " tickDelay=" + (useTick - releaseTick) + " ping=" + ping);
                    zeroDelayBuffer = cycleNeed - 2;
                    zeroDelayScore = cycleNeed - 2;
                }
            } else {
                zeroDelayBuffer = Math.max(0, zeroDelayBuffer - 1);
                zeroDelayScore = Math.max(0, zeroDelayScore - 0.35);
            }
        } else if (lastReleaseUseItem < 0L) {
            zeroDelayBuffer = Math.max(0, zeroDelayBuffer - 1);
            zeroDelayScore = Math.max(0, zeroDelayScore - 0.2);
        }

        lastUseTick = useTick;
        lastReleaseUseItem = -1L;
        releaseTick = -1L;

        if (useTick < 0L || previousUseTick < 0L || useTick - previousUseTick > 2) {
            decay();
            return;
        }

        if (sinceRelease < 0L || sinceRelease > 1200L) {
            decay();
            return;
        }

        int ping = (int) Math.max(0L, Math.min(1000L, player.getTransactionPing()));
        int cycleNeed = requiredCycles(ping);

        boolean sprinting = player.isSprinting;
        boolean moving = sprinting || (player.actualMovement != null && (Math.abs(player.actualMovement.getX()) > 0.12 || Math.abs(player.actualMovement.getZ()) > 0.12));
        if (!moving) {
            decay();
            movingSamples = 0;
            return;
        }
        movingSamples++;
        if (!sprinting && movingSamples < 3) {
            decay();
            return;
        }

        long minDelay = Math.max(120L, ping + 140L);
        long maxDelay = Math.max(minDelay + 80L, ping + 380L);
        if (sinceRelease >= minDelay && sinceRelease <= maxDelay) {
            cycleBuffer++;
            if (lastUseItem > 0L && now - lastUseItem < 2000L) {
                buffer += 1.0;
            } else {
                buffer += 0.5;
            }
            if (cycleBuffer >= cycleNeed && buffer >= cycleNeed && movingSamples >= cycleNeed && sprinting) {
                flagPacket("cycles=" + cycleBuffer + " delay=" + sinceRelease + "ms ping=" + ping + " sprint=true");
                buffer = cycleNeed - 2;
                cycleBuffer = cycleNeed - 2;
                movingSamples = cycleNeed - 2;
            }
            lastUseItem = now;
        } else {
            decay();
        }
    }

    private int requiredCycles(int ping) {
        return minCycles + (ping > maxPing ? 2 : 0);
    }

    private void decay() {
        cycleBuffer = Math.max(0, cycleBuffer - 1);
        buffer = Math.max(0, buffer - 0.35);
        movingSamples = Math.max(0, movingSamples - 1);
        switchCycleBuffer = Math.max(0, switchCycleBuffer - 1);
        switchBuffer = Math.max(0, switchBuffer - 0.25);
        offhandSwapBuffer = Math.max(0, offhandSwapBuffer - 1);
        offhandSwapScore = Math.max(0, offhandSwapScore - 0.25);
        grimSwapBuffer = Math.max(0, grimSwapBuffer - 1);
    }

    private static final boolean SERVER_HAS_OFFHAND = PacketEvents.getAPI().getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_1_9);
}
