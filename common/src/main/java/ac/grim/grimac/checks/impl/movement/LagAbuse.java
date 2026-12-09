package ac.grim.grimac.checks.impl.movement;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

@CheckData(name = "LagAbuse", description = "Detected repeated pulse blink lag gaps", experimental = true, setback = 0)
public class LagAbuse extends Check implements PacketReceiveListener {
    private long lastFlyingMs = -1L;
    private int pulses;
    private long windowStartMs;
    private long lastPulseMs;
    private boolean pendingPulse;
    private long pendingGap;
    private int burstMoves;

    public LagAbuse(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (!WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) return;

        long now = System.currentTimeMillis();
        if (lastFlyingMs < 0L) {
            lastFlyingMs = now;
            return;
        }

        long gap = now - lastFlyingMs;
        lastFlyingMs = now;

        if (player.packetStateData.lastPacketWasTeleport
                || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate
                || player.inVehicle()
                || player.compensatedEntities.self.isDead
                || player.isFlying
                || player.gamemode == com.github.retrooper.packetevents.protocol.player.GameMode.SPECTATOR
                || !player.getSetbackTeleportUtil().hasAcceptedSpawnTeleport
                || player.getSetbackTeleportUtil().insideUnloadedChunk()
                || player.getSetbackTeleportUtil().blockOffsets
                || now - player.joinTime < 8000L) {
            resetWindow();
            return;
        }

        if (gap >= 200L && gap <= 1500L) {
            if (now - player.lastTransactionReceived.get() <= 5000L) {
                pendingPulse = true;
                pendingGap = gap;
                burstMoves = 0;
            }
            return;
        }

        if (gap < 100L) {
            if (pendingPulse) {
                boolean moved = (player.x - player.lastX) * (player.x - player.lastX) + (player.z - player.lastZ) * (player.z - player.lastZ) > 0.0001;
                if (moved) burstMoves++;
                if (burstMoves >= 3) {
                    pendingPulse = false;
                    if (windowStartMs == 0L || now - windowStartMs > 25000L) {
                        windowStartMs = now;
                        pulses = 0;
                    }
                    if (now - lastPulseMs >= 250L) {
                        pulses++;
                        lastPulseMs = now;
                        if (pulses >= 5 && flagAndAlert("pulses=" + pulses + " gap=" + pendingGap + "ms burst=" + burstMoves)) {
                            pulses = 2;
                            windowStartMs = now;
                        }
                    }
                }
            }
            if (pulses > 0 && now - lastPulseMs > 8000L) {
                pulses = Math.max(0, pulses - 1);
            }
            return;
        }

        pendingPulse = false;
        burstMoves = 0;
    }

    private void resetWindow() {
        pulses = 0;
        windowStartMs = 0L;
        lastPulseMs = 0L;
        pendingPulse = false;
        pendingGap = 0L;
        burstMoves = 0;
    }
}
