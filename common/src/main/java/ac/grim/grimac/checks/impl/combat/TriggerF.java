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

@CheckData(name = "TriggerF", configName = "TriggerF", description = "Constant attack period", experimental = true, decay = 0.05)
public class TriggerF extends Check implements PacketReceiveListener {
    private long lastAttackMs;
    private int ticksSinceAttack;
    private int sameStreak;
    private long lastInterval = -1;
    private double buffer;

    public TriggerF(GrimPlayer player) {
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
            lastInterval = -1;
            sameStreak = 0;
            return;
        }
        ticksSinceAttack = 0;
        PacketEntity entity = TriggerUtil.getLivingTarget(player, entityId, true);
        if (entity == null) return;

        long now = System.currentTimeMillis();
        long interval = now - lastAttackMs;
        lastAttackMs = now;
        if (interval < 80 || interval > 1500) {
            lastInterval = -1;
            sameStreak = 0;
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        if (lastInterval >= 0 && Math.abs(interval - lastInterval) <= 8) {
            sameStreak++;
        } else {
            sameStreak = 0;
        }
        lastInterval = interval;

        if (sameStreak >= 10) {
            buffer++;
            if (buffer > 3 && TriggerH.hasEvidence(player)) {
                flagAndAlert("streak=" + sameStreak + " interval=" + interval);
            }
            sameStreak = 8;
        } else {
            buffer = Math.max(0, buffer - 0.15);
            reward();
        }
    }
}
