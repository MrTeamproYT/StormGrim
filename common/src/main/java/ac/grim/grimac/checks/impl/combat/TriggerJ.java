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

@CheckData(name = "TriggerJ", configName = "Trigger", description = "Tracks moving targets without moving the aim", experimental = true, decay = 0.05)
public class TriggerJ extends Check implements PacketReceiveListener {
    private boolean playersOnly = true;
    private boolean debug = false;
    private double minAngle = 14.0D;
    private double maxLookDelta = 0.8D;
    private long maxIntervalMs = 1200L;
    private int samples = 6;

    private int lastTargetId = -1;
    private double lastTargetX;
    private double lastTargetY;
    private double lastTargetZ;
    private double lastEyeX;
    private double lastEyeY;
    private double lastEyeZ;
    private float lastYaw;
    private float lastPitch;
    private long lastAttackMs;
    private double buffer;

    public TriggerJ(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(ConfigManager config) {
        playersOnly = config.getBooleanElse("Trigger.j.players-only", true);
        debug = config.getBooleanElse("Trigger.j.debug", false);
        minAngle = config.getDoubleElse("Trigger.j.min-angle", 14.0D);
        maxLookDelta = config.getDoubleElse("Trigger.j.max-look-delta", 0.8D);
        maxIntervalMs = config.getIntElse("Trigger.j.max-interval-ms", 1200);
        samples = config.getIntElse("Trigger.j.samples", 6);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (!TriggerH.hasEvidence(player)) buffer = 0.0D;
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
        double eyeX = player.x;
        double eyeY = player.y + player.getEyeHeight();
        double eyeZ = player.z;

        if (lastTargetId == entityId && now - lastAttackMs <= maxIntervalMs) {
            double angle = angleBetween(lastEyeX, lastEyeY, lastEyeZ, lastTargetX, lastTargetY, lastTargetZ,
                    eyeX, eyeY, eyeZ, targetX, targetY, targetZ);
            double lookDelta = yawDelta(player.yaw, lastYaw) + Math.abs(player.pitch - lastPitch);
            if (angle >= minAngle && lookDelta <= maxLookDelta) {
                if (debug) {
                    ac.grim.grimac.utils.anticheat.LogUtil.info("[TriggerJ] " + player.user.getName()
                            + " angle=" + String.format(Locale.ROOT, "%.2f", angle)
                            + " look=" + String.format(Locale.ROOT, "%.2f", lookDelta));
                }
                if (++buffer > samples && TriggerH.hasEvidence(player)) {
                    if (flagAndAlert("angle=" + String.format(Locale.ROOT, "%.1f", angle)
                            + " look=" + String.format(Locale.ROOT, "%.1f", lookDelta))) {
                        buffer = samples;
                    }
                }
            } else {
                buffer = Math.max(0.0D, buffer - 0.5D);
            }
        } else {
            buffer = Math.max(0.0D, buffer - 0.25D);
        }

        lastTargetId = entityId;
        lastTargetX = targetX;
        lastTargetY = targetY;
        lastTargetZ = targetZ;
        lastEyeX = eyeX;
        lastEyeY = eyeY;
        lastEyeZ = eyeZ;
        lastYaw = player.yaw;
        lastPitch = player.pitch;
        lastAttackMs = now;
    }

    private double angleBetween(double firstEyeX, double firstEyeY, double firstEyeZ,
                                double firstX, double firstY, double firstZ,
                                double secondEyeX, double secondEyeY, double secondEyeZ,
                                double secondX, double secondY, double secondZ) {
        Vector3dm first = new Vector3dm(firstX - firstEyeX, firstY - firstEyeY, firstZ - firstEyeZ);
        Vector3dm second = new Vector3dm(secondX - secondEyeX, secondY - secondEyeY, secondZ - secondEyeZ);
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
