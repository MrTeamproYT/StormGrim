package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;

@CheckData(name = "AimSmooth", description = "Unnaturally consistent aim tracking", experimental = true)
public class AimSmooth extends Check implements RotationListener {
    private final Deque<Double> yawErrors = new ArrayDeque<>();
    private double buffer;

    public AimSmooth(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (player.inVehicle() || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport) {
            yawErrors.clear();
            buffer = Math.max(0, buffer - 0.25);
            return;
        }
        long now = System.currentTimeMillis();
        if (now - player.lastAttackTime > 800L || player.lastAttackedEntityId < 0) {
            yawErrors.clear();
            buffer = Math.max(0, buffer - 0.1);
            return;
        }
        PacketEntity target = player.compensatedEntities.getEntity(player.lastAttackedEntityId);
        if (target == null) {
            yawErrors.clear();
            return;
        }

        double dx = target.trackedServerPosition.getPos().x - player.x;
        double dz = target.trackedServerPosition.getPos().z - player.z;
        double distSq = dx * dx + dz * dz;
        if (distSq < 0.25 || distSq > 64.0) {
            yawErrors.clear();
            return;
        }

        float yawSpeed = Math.abs(rotationUpdate.deltaYawABS());
        float pitchSpeed = Math.abs(rotationUpdate.deltaPitchABS());
        if (yawSpeed < 1.5f || yawSpeed > 40.0f || pitchSpeed > 35.0f) {
            buffer = Math.max(0, buffer - 0.05);
            return;
        }

        float targetYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        double error = Math.abs(wrapAngle(targetYaw - rotationUpdate.newYaw()));
        if (error > 12.0) {
            yawErrors.clear();
            buffer = Math.max(0, buffer - 0.1);
            return;
        }

        yawErrors.addLast(error);
        while (yawErrors.size() > 10) yawErrors.pollFirst();
        if (yawErrors.size() < 8) return;

        double sum = 0;
        for (double v : yawErrors) sum += v;
        double mean = sum / yawErrors.size();
        double var = 0;
        for (double v : yawErrors) {
            double d = v - mean;
            var += d * d;
        }
        double std = Math.sqrt(var / yawErrors.size());

        if (std < 0.35 && mean < 6.0) {
            buffer += 1.0;
            if (buffer > 4.0 && flagAndAlert(String.format(Locale.ROOT, "std=%.3f mean=%.3f n=%d", std, mean, yawErrors.size()))) {
                buffer = 2.0;
            }
        } else {
            buffer = Math.max(0, buffer - 0.2);
            reward();
        }
    }

    private static float wrapAngle(float angle) {
        angle %= 360.0f;
        if (angle >= 180.0f) angle -= 360.0f;
        if (angle < -180.0f) angle += 360.0f;
        return angle;
    }
}
