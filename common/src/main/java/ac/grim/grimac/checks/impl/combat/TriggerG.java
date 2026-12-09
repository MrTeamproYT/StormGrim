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

@CheckData(name = "TriggerG", configName = "TriggerG", description = "Quantized attack delays", experimental = true, decay = 0.05)
public class TriggerG extends Check implements PacketReceiveListener {
    private final long[] intervals = new long[14];
    private int count;
    private long lastAttackMs;
    private int ticksSinceAttack;
    private double buffer;

    public TriggerG(GrimPlayer player) {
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
        if (interval < 50 || interval > 2000) {
            count = 0;
            return;
        }
        intervals[count++] = interval;
        if (count < 14) return;

        int quantized = 0;
        for (int i = 0; i < count; i++) {
            long mod = intervals[i] % 50;
            if (mod <= 3 || mod >= 47) quantized++;
        }
        double ratio = quantized / (double) count;
        if (ratio >= 0.9) {
            buffer++;
            if (buffer > 4 && TriggerH.hasEvidence(player)) {
                flagAndAlert("ratio=" + String.format(java.util.Locale.ROOT, "%.2f", ratio));
            }
        } else {
            buffer = Math.max(0, buffer - 0.35);
            reward();
        }
        count = 0;
    }
}
