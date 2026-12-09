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
import com.github.retrooper.packetevents.protocol.world.BlockFace;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerBlockPlacement;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;

@CheckData(name = "NoSlowPacket", stableKey = "grim.badpackets.noslow_packet", setback = 0, decay = 0.2, experimental = true, description = "Suspicious use-item release/restart pattern while moving")
public class NoSlowPacket extends Check implements PacketReceiveListener {
    private long lastReleaseUseItem = -1L;
    private long lastUseItem = -1L;
    private int cycleBuffer;
    private double buffer;
    private int movingSamples;

    private int maxPing = 250;
    private int minCycles = 6;

    public NoSlowPacket(GrimPlayer player) {
        super(player);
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
        if (player.inVehicle() || player.isFlying || player.isGliding || player.isRiptidePose || player.riptideSpinAttackTicks > 0) return;
        if (player.packetStateData.lastPacketWasTeleport) return;
        if (player.compensatedEntities.self.isDead) return;
        if (player.gamemode == GameMode.SPECTATOR || player.gamemode == GameMode.CREATIVE) return;
        if (System.currentTimeMillis() - player.joinTime < 8000) return;
        if (player.wasTouchingWater || player.wasTouchingLava) return;

        if (event.getPacketType() == PacketType.Play.Client.PLAYER_DIGGING) {
            WrapperPlayClientPlayerDigging dig = new WrapperPlayClientPlayerDigging(event);
            if (dig.getAction() == DiggingAction.RELEASE_USE_ITEM) {
                if (player.packetStateData.isSlowedByUsingItem()) {
                    lastReleaseUseItem = System.currentTimeMillis();
                } else {
                    lastReleaseUseItem = -1L;
                }
            }
            return;
        }

        boolean useItem = event.getPacketType() == PacketType.Play.Client.USE_ITEM;
        boolean blockPlaceUse = event.getPacketType() == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT
                && (!SERVER_HAS_OFFHAND || new WrapperPlayClientPlayerBlockPlacement(event).getFace() == BlockFace.OTHER);
        if (!useItem && !blockPlaceUse) return;
        if (lastReleaseUseItem < 0L) return;

        long now = System.currentTimeMillis();
        long sinceRelease = now - lastReleaseUseItem;
        lastReleaseUseItem = -1L;

        if (sinceRelease < 0L || sinceRelease > 1200L) {
            decay();
            return;
        }

        int ping = (int) Math.max(0L, Math.min(1000L, player.getTransactionPing()));
        if (ping > maxPing || player.getTransactionPing() > maxPing) {
            decay();
            return;
        }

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
            if (cycleBuffer >= minCycles && buffer >= minCycles && movingSamples >= minCycles && sprinting) {
                flagAndAlert("cycles=" + cycleBuffer + " delay=" + sinceRelease + "ms ping=" + ping + " sprint=true");
                buffer = minCycles - 2;
                cycleBuffer = minCycles - 2;
                movingSamples = minCycles - 2;
            }
            lastUseItem = now;
        } else {
            decay();
        }
    }

    private void decay() {
        cycleBuffer = Math.max(0, cycleBuffer - 1);
        buffer = Math.max(0, buffer - 0.35);
        movingSamples = Math.max(0, movingSamples - 1);
    }

    private static final boolean SERVER_HAS_OFFHAND = PacketEvents.getAPI().getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_1_9);
}
