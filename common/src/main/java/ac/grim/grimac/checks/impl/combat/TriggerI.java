package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
import ac.grim.grimac.utils.combat.TriggerUtil;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import ac.grim.grimac.utils.math.Vector3dm;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

import java.util.Locale;

@CheckData(name = "TriggerI", configName = "Trigger", description = "Instant target switches without aim movement", experimental = true, decay = 0.05)
public class TriggerI extends Check implements PacketReceiveListener {
    private boolean playersOnly = true;
    private boolean debug = false;
    private double minAngle = 8.0D;
    private double maxLookDelta = 1.5D;
    private long maxSwitchMs = 150L;
    private int samples = 4;

    private int lastTargetId = -1;
    private double lastTargetX;
    private double lastTargetY;
    private double lastTargetZ;
    private float lastYaw;
    private float lastPitch;
    private long lastAttackMs;
    private double buffer;

    public TriggerI(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(ConfigManager config) {
        playersOnly = config.getBooleanElse("Trigger.i.players-only", true);
        debug = config.getBooleanElse("Trigger.i.debug", false);
        minAngle = config.getDoubleElse("Trigger.i.min-angle", 8.0D);
        maxLookDelta = config.getDoubleElse("Trigger.i.max-look-delta", 1.5D);
        maxSwitchMs = config.getIntElse("Trigger.i.max-switch-ms", 150);
        samples = config.getIntElse("Trigger.i.samples", 4);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) return;

        int entityId = TriggerUtil.getAttackEntityId(event);
        if (entityId == -1) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle()) return;

        PacketEntity target = TriggerUtil.getLivingTarget(player, entityId, playersOnly);
        if (target == null) return;

        long now = System.currentTimeMillis();
        SimpleCollisionBox box = target.getPossibleCollisionBoxes();
        if (box == null || box.isNull()) return;
        double targetX = (box.minX + box.maxX) / 2.0D;
        double targetY = (box.minY + box.maxY) / 2.0D;
        double targetZ = (box.minZ + box.maxZ) / 2.0D;

        if (lastTargetId != -1 && lastTargetId != entityId && now - lastAttackMs <= maxSwitchMs) {
            PacketEntity previous = player.compensatedEntities.entityMap.get(lastTargetId);
            if (previous != null && !previous.isDead) {
                double angle = angleToTargets(lastTargetX, lastTargetY, lastTargetZ, targetX, targetY, targetZ);
                double lookDelta = yawDelta(player.yaw, lastYaw) + Math.abs(player.pitch - lastPitch);
                if (angle >= minAngle && lookDelta <= maxLookDelta) {
                    if (debug) {
                        ac.grim.grimac.utils.anticheat.LogUtil.info("[TriggerI] " + player.user.getName()
                                + " angle=" + String.format(Locale.ROOT, "%.2f", angle)
                                + " look=" + String.format(Locale.ROOT, "%.2f", lookDelta)
                                + " switch=" + (now - lastAttackMs) + "ms");
                    }
                    int required = TriggerH.hasEvidence(player) ? samples : samples * 2 + 1;
                    if (++buffer > required) {
                        if (flagAndAlert("angle=" + String.format(Locale.ROOT, "%.1f", angle)
                                + " look=" + String.format(Locale.ROOT, "%.1f", lookDelta)
                                + " switch=" + (now - lastAttackMs) + "ms")) {
                            buffer = samples;
                        }
                    }
                } else {
                    buffer = Math.max(0.0D, buffer - 0.5D);
                }
            }
        } else if (now - lastAttackMs > maxSwitchMs) {
            buffer = Math.max(0.0D, buffer - 0.25D);
        }

        lastTargetId = entityId;
        lastTargetX = targetX;
        lastTargetY = targetY;
        lastTargetZ = targetZ;
        lastYaw = player.yaw;
        lastPitch = player.pitch;
        lastAttackMs = now;
    }

    private double angleToTargets(double previousX, double previousY, double previousZ,
                                  double currentX, double currentY, double currentZ) {
        double eyeX = player.x;
        double eyeY = player.y + player.getEyeHeight();
        double eyeZ = player.z;
        Vector3dm first = new Vector3dm(previousX - eyeX, previousY - eyeY, previousZ - eyeZ);
        Vector3dm second = new Vector3dm(currentX - eyeX, currentY - eyeY, currentZ - eyeZ);
        double length = first.length() * second.length();
        if (length <= 1.0E-6D) return 0.0D;
        double cosine = first.dot(second) / length;
        cosine = Math.max(-1.0D, Math.min(1.0D, cosine));
        return Math.toDegrees(Math.acos(cosine));
    }

    private double yawDelta(float first, float second) {
        double delta = Math.abs(first - second) % 360.0D;
        return delta > 180.0D ? 360.0D - delta : delta;
    }
}
