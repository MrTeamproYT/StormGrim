package ac.grim.grimac.checks.impl.movement;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PostPredictionListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;

@CheckData(name = "CorrectionMoveA", description = "Suspicious movement correction during rotation/attack", experimental = true, decay = 0.05)
public class CorrectionMoveA extends Check implements PostPredictionListener {
    private double buffer;
    private int samples;

    public CorrectionMoveA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;
        if (player.inVehicle() || player.isFlying || player.isGliding || player.isSwimming) return;
        if (player.wasTouchingWater || player.wasTouchingLava || player.isInBed) return;
        if (player.packetStateData.lastPacketWasTeleport || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate) return;
        if (player.compensatedEntities.self.inVehicle()) return;
        if (System.currentTimeMillis() - player.joinTime < 8000) return;
        if (player.horizontalCollision || player.verticalCollision) {
            buffer = Math.max(0, buffer - 0.5);
            return;
        }

        boolean recentAttack = System.currentTimeMillis() - player.lastAttackTime < 600;
        if (!recentAttack) {
            buffer = Math.max(0, buffer - 0.5);
            samples = Math.max(0, samples - 1);
            return;
        }

        float deltaYaw = Math.abs(player.yaw - player.lastYaw);
        float deltaPitch = Math.abs(player.pitch - player.lastPitch);
        boolean rotated = deltaYaw > 8.0f || deltaPitch > 6.0f;
        double horizontal = (player.x - player.lastX) * (player.x - player.lastX) + (player.z - player.lastZ) * (player.z - player.lastZ);
        boolean moving = horizontal > 0.006;
        boolean strafingContext = player.isSprinting && deltaYaw > 10.0f;

        if (!rotated || !moving || !strafingContext || !player.onGround || !player.lastOnGround) {
            buffer = Math.max(0, buffer - 0.25);
            samples = Math.max(0, samples - 1);
            return;
        }

        samples++;
        double offset = predictionComplete.getOffset();
        if (offset <= 0.0002) {
            buffer += 0.75;
        } else if (offset <= 0.001) {
            buffer += 0.15;
        } else if (offset > 0.01) {
            buffer = Math.max(0, buffer - 1.25);
        } else {
            buffer = Math.max(0, buffer - 0.35);
        }

        if (samples >= 35 && buffer >= 18) {
            if (flagAndAlert("offset=" + fmt(offset) + " dyaw=" + fmt(deltaYaw) + " buf=" + fmt(buffer))) {
                buffer = 9;
                samples = 18;
            }
        }

        if (samples >= 60) {
            samples = 30;
            buffer = Math.min(buffer, 10);
        }
    }

    private String fmt(double value) {
        return String.format(java.util.Locale.ROOT, "%.4f", value);
    }
}
