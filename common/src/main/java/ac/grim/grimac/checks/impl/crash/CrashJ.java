package ac.grim.grimac.checks.impl.crash;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;

import static com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying.isFlying;

// The 1.17-1.20 Mojang duplicate position packet is isTickPacket=false, so it is exempt from the Timer
// throttle and never reaches the packet-spam counter. It also skips the prediction (handleFlying ignores
// its position), so a flood of them is cheap-but-unbounded. A legit client emits at most one per real
// tick; cap them at vanilla's own per-tick move ceiling (5) and let the surplus feed the spam kick.
@CheckData(name = "CrashJ", stableKey = "grim.crash.duplicate_flood", description = "Flood of duplicate movement packets")
public class CrashJ extends Check implements PacketReceiveListener {
    private static final int MAX_DUPLICATES_BETWEEN_TICKS = 5;
    private static final int MAX_VEHICLE_MOVES_BETWEEN_TICKS = 5;
    private static final long VEHICLE_WINDOW_NANOS = 50_000_000L;
    private int duplicates = 0; // netty-thread only
    private int vehicleMoves = 0; // netty-thread only
    private long vehicleWindowStart; // netty-thread only

    public CrashJ(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        final PacketTypeCommon type = event.getPacketType();
        if (isFlying(type)) {
            if (player.packetStateData.lastPacketWasOnePointSeventeenDuplicate) {
                // No setCancelled: the duplicate has no authoritative position to drop, so counting it
                // toward the spam kick cannot desync a legit client.
                if (++duplicates > MAX_DUPLICATES_BETWEEN_TICKS) player.onPacketCancel();
            } else if (!player.packetStateData.lastPacketWasTeleport) {
                duplicates = 0; // a real movement packet marks a new tick boundary
                vehicleMoves = 0;
            }
        } else if (type == PacketType.Play.Client.VEHICLE_MOVE) {
            // Vehicle moves are tick-bound too; cap floods that bypass the duplicate/flying counters.
            // Use a time window because pre-1.21.2 clients have no CLIENT_TICK_END packet.
            long now = System.nanoTime();
            if (now - vehicleWindowStart > VEHICLE_WINDOW_NANOS) {
                vehicleWindowStart = now;
                vehicleMoves = 0;
            }
            duplicates = 0;
            if (++vehicleMoves > MAX_VEHICLE_MOVES_BETWEEN_TICKS) {
                event.setCancelled(true);
                player.onPacketCancel();
            }
        } else if (type == PacketType.Play.Client.CLIENT_TICK_END) {
            duplicates = 0;
            vehicleMoves = 0;
        }
    }
}
