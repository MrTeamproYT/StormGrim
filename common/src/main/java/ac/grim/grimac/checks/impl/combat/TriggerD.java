package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.combat.TriggerUtil;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

@CheckData(name = "TriggerD", configName = "TriggerD", description = "Robotic attack timing consistency", experimental = true, decay = 0.05)
public class TriggerD extends Check implements PacketReceiveListener {
    private final long[] intervals = new long[16];
    private int count;
    private long lastAttackMs;
    private int ticksSinceAttack;
    private double buffer;

    public TriggerD(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (!TriggerH.hasEvidence(player)) buffer = 0;
        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            ticksSinceAttack++;
            return;
        }
        int entityId = TriggerUtil.getAttackEntityId(event);
        if (entityId == -1) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || System.currentTimeMillis() - player.joinTime < 5000) return;
        if (ticksSinceAttack <= 3) {
            ticksSinceAttack = 0;
            lastAttackMs = System.currentTimeMillis();
            return;
        }
        ticksSinceAttack = 0;

        PacketEntity entity = TriggerUtil.getLivingTarget(player, entityId, true);
        if (entity == null) return;

        long now = System.currentTimeMillis();
        long interval = now - lastAttackMs;
        lastAttackMs = now;
        if (interval < 1 || interval > 2000) {
            count = 0;
            return;
        }

        intervals[count++] = interval;
        if (count < 16) return;

        long sum = 0;
        for (int i = 0; i < count; i++) sum += intervals[i];
        double mean = sum / (double) count;
        if (mean < 120 || mean > 900) {
            count = 0;
            return;
        }
        double variance = 0;
        for (int i = 0; i < count; i++) {
            double d = intervals[i] - mean;
            variance += d * d;
        }
        double stddev = Math.sqrt(variance / count);
        double cv = stddev / mean;

        if (cv < 0.03) {
            buffer++;
            if (buffer > 6 && TriggerH.hasEvidence(player)) {
                flagAndAlert("cv=" + String.format(java.util.Locale.ROOT, "%.4f", cv) + " mean=" + (int) mean);
            }
        } else {
            buffer = Math.max(0, buffer - 0.35);
            reward();
        }
        count = 0;
    }
}
