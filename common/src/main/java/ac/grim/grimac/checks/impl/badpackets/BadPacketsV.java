package ac.grim.grimac.checks.impl.badpackets;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.math.GrimMath;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

@CheckData(name = "BadPacketsV", stableKey = "grim.badpackets.slow_move", description = "Did not move far enough", experimental = true)
public class BadPacketsV extends Check implements PacketReceiveListener {
    private static final Verbose V = Verbose.of("delta={f64} ticks={uint} edge={uint}");

    private int noReminderTicks;
    private int edgeStreak;

    public BadPacketsV(GrimPlayer player) {
        super(player);
    }

    public void handleRespawn() {
        noReminderTicks = 0;
        edgeStreak = 0;
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (!player.canSkipTicks() && isTickPacket(event.getPacketType())) {
            if (event.getPacketType() == PacketType.Play.Client.PLAYER_POSITION || event.getPacketType() == PacketType.Play.Client.PLAYER_POSITION_AND_ROTATION) {
                int positionAtLeastEveryNTicks = player.getClientVersion().isOlderThanOrEquals(ClientVersion.V_1_8) ? 20 : 19;
                if (noReminderTicks == positionAtLeastEveryNTicks - 1) {
                    edgeStreak++;
                } else if (noReminderTicks < positionAtLeastEveryNTicks - 1) {
                    edgeStreak = Math.max(0, edgeStreak - 1);
                }

                if (noReminderTicks < positionAtLeastEveryNTicks && !player.uncertaintyHandler.lastTeleportTicks.hasOccurredSince(1)) {
                    final Vector3d position = new WrapperPlayClientPlayerFlying(event).getLocation().getPosition();
                    final double deltaSq = GrimMath.square(player.lastX - position.x)
                            + GrimMath.square(player.lastY - position.y)
                            + GrimMath.square(player.lastZ - position.z);
                    if (deltaSq <= player.getMovementThreshold() * player.getMovementThreshold()) {
                        double delta = Math.sqrt(deltaSq);
                        flag(V.write(verbose()).f64(delta).uint(noReminderTicks).uint(edgeStreak));
                    }
                }

                noReminderTicks = 0;
            } else {
                noReminderTicks++;
            }
        }
    }
}
