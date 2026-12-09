package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.combat.TriggerUtil;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

@CheckData(name = "TriggerC", configName = "Trigger", description = "Checks for robotic attack cadence", experimental = true, decay = 0.05)
public class TriggerC extends Check implements PacketReceiveListener {

    private boolean playersOnly = true;
    private int windowSize = 12;
    private long minSpread = 50;
    private long maxSpread = 160;
    private long maxJitter = 12;

    private final long[] intervals = new long[20];
    private int count;
    private long lastAttackMs;
    private double buffer;
    private int ticksSinceAttack;

    public TriggerC(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(ConfigManager config) {
        playersOnly = config.getBooleanElse("Trigger.c.players-only", true);
        windowSize = config.getIntElse("Trigger.c.sample-size", 12);
        minSpread = config.getIntElse("Trigger.c.min-spread", 50);
        maxSpread = config.getIntElse("Trigger.c.max-spread", 160);
        maxJitter = config.getIntElse("Trigger.c.max-jitter", 12);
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
        if (player.inVehicle()) return;
        if (System.currentTimeMillis() - player.joinTime < 5000) return;

        if (ticksSinceAttack <= 3) {
            ticksSinceAttack = 0;
            lastAttackMs = System.currentTimeMillis();
            return;
        }
        ticksSinceAttack = 0;

        if (playersOnly) {
            PacketEntity entity = TriggerUtil.getLivingTarget(player, entityId, true);
            if (entity == null) return;
        }

        long now = System.currentTimeMillis();
        long interval = now - lastAttackMs;
        lastAttackMs = now;

        if (interval > 2000 || interval < 1) {
            count = 0;
            buffer = Math.max(0, buffer - 0.5);
            return;
        }

        if (count < intervals.length) {
            intervals[count++] = interval;
        }

        if (count >= windowSize) {
            long min = intervals[0];
            long max = intervals[0];
            long jitter = 0;
            for (int i = 1; i < count; i++) {
                if (intervals[i] < min) min = intervals[i];
                if (intervals[i] > max) max = intervals[i];
                long diff = intervals[i] - intervals[i - 1];
                jitter += diff < 0 ? -diff : diff;
            }
            long spread = max - min;
            long avgJitter = jitter / (count - 1);

            if (spread >= minSpread && spread <= maxSpread && avgJitter <= maxJitter) {
                if (++buffer > 7 && TriggerH.hasEvidence(player)) {
                    flagAndAlert("spread=" + spread + "ms jitter=" + avgJitter + "ms");
                }
            } else {
                buffer = Math.max(0, buffer - 0.35);
                reward();
            }

            count = 0;
        }
    }
}
