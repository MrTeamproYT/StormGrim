package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;

import java.util.Locale;

@CheckData(name = "AuraB", description = "Consistent attack cadence", experimental = true)
public class AuraB extends Check implements PacketReceiveListener {
    private final long[] deltas = new long[8];
    private int index;
    private int count;
    private long lastHitAt;
    private double buffer;

    public AuraB(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY) return;
        WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
        if (interact.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) return;
        if (player.inVehicle() || player.packetStateData.lastPacketWasTeleport) return;

        long now = System.currentTimeMillis();
        long delta = lastHitAt > 0 ? now - lastHitAt : -1L;
        lastHitAt = now;
        if (delta <= 0 || delta > 1000L) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        deltas[index] = delta;
        index = (index + 1) % deltas.length;
        if (count < deltas.length) count++;

        if (count < 6) return;

        double mean = 0.0;
        for (int i = 0; i < count; i++) mean += deltas[i];
        mean /= count;
        double var = 0.0;
        for (int i = 0; i < count; i++) {
            double d = deltas[i] - mean;
            var += d * d;
        }
        double sd = Math.sqrt(var / count);

        boolean fast = mean <= 180.0;
        boolean veryConsistent = sd <= 12.0;
        boolean consistent = sd <= 25.0;
        boolean rotating = Math.abs(player.yaw - player.lastYaw) > 0.5f || Math.abs(player.pitch - player.lastPitch) > 0.5f;

        if (fast && rotating && (veryConsistent || (consistent && mean <= 120.0))) {
            buffer += veryConsistent ? 1.0 : 0.5;
            if (buffer > 2.5) {
                if (flagAndAlert(String.format(Locale.ROOT, "mean=%.1fms sd=%.1fms n=%d rot=%s buf=%.2f", mean, sd, count, rotating, buffer))) {
                    buffer = 1.25;
                }
            }
        } else {
            buffer = Math.max(0, buffer - 0.25);
        }
    }
}
