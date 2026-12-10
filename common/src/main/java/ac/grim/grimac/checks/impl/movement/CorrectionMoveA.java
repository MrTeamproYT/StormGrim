package ac.grim.grimac.checks.impl.movement;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PostPredictionListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import com.github.retrooper.packetevents.protocol.player.GameMode;

@CheckData(name = "CorrectionMoveA", description = "Suspicious movement correction during rotation/attack", experimental = true, decay = 0.05)
public class CorrectionMoveA extends Check implements PostPredictionListener {
    private double buffer;
    private int samples;
    private int perfect;
    private int streak;
    private double offsetSum;

    public CorrectionMoveA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;
        if (player.inVehicle() || player.isFlying || player.wasFlying || player.isGliding || player.isSwimming) return;
        if (player.wasTouchingWater || player.wasTouchingLava || player.isInBed) return;
        if (player.packetStateData.lastPacketWasTeleport || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate) return;
        if (player.compensatedEntities.self.inVehicle()) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.compensatedEntities.self.isDead) return;
        if (player.isClimbing || player.riptideSpinAttackTicks >= 0) return;
        if (player.likelyKB != null || player.firstBreadExplosion != null) return;
        if (player.getSetbackTeleportUtil().blockOffsets) return;
        if (System.currentTimeMillis() - player.joinTime < 8000) return;
        if (player.horizontalCollision || player.verticalCollision) {
            decay(0.75);
            return;
        }

        boolean recentAttack = System.currentTimeMillis() - player.lastAttackTime < 600;
        if (!recentAttack) {
            decay(0.35);
            return;
        }

        float deltaYaw = Math.abs(player.yaw - player.lastYaw);
        float deltaPitch = Math.abs(player.pitch - player.lastPitch);
        double horizontal = Math.hypot(player.x - player.lastX, player.z - player.lastZ);
        boolean moving = horizontal > 0.08;
        boolean strafingContext = player.isSprinting && deltaYaw > 10.0f && moving && player.onGround && player.lastOnGround;
        boolean rotated = deltaYaw > 8.0f || deltaPitch > 6.0f;

        if (!rotated || !strafingContext) {
            decay(0.2);
            return;
        }

        double offset = predictionComplete.getOffset();
        samples++;
        offsetSum += Math.min(offset, 0.05);

        if (offset <= 0.00015) {
            perfect++;
            streak++;
            buffer += 1.0 + Math.min(0.5, streak * 0.02);
        } else if (offset <= 0.001) {
            streak = Math.max(0, streak - 1);
            buffer += 0.15;
        } else if (offset > 0.01) {
            streak = 0;
            buffer = Math.max(0, buffer - 1.75);
        } else {
            streak = Math.max(0, streak - 1);
            buffer = Math.max(0, buffer - 0.5);
        }

        double mean = samples > 0 ? offsetSum / samples : 1.0;
        boolean pattern = samples >= 25 && perfect >= 18 && mean <= 0.0012;
        boolean strongStreak = streak >= 10 && mean <= 0.0025;

        if ((buffer >= 16.0 && pattern) || strongStreak) {
            if (flagAndAlert("offset=" + fmt(offset) + " mean=" + fmt(mean) + " perfect=" + perfect + "/" + samples + " streak=" + streak + " dyaw=" + fmt(deltaYaw) + " buf=" + fmt(buffer))) {
                buffer = 8.0;
                samples = Math.max(10, samples / 2);
                perfect = Math.max(5, perfect / 2);
                streak = 0;
                offsetSum = mean * samples;
            }
        }

        if (samples >= 50) {
            samples = 25;
            perfect = perfect / 2;
            offsetSum = offsetSum / 2.0;
            buffer = Math.min(buffer, 10.0);
            if (streak > 25) streak = 25;
        }
    }

    private void decay(double amount) {
        buffer = Math.max(0, buffer - amount);
        if (samples > 0) {
            samples = Math.max(0, samples - 1);
            if (perfect > samples) perfect = samples;
            offsetSum = Math.max(0, offsetSum - 0.001);
        }
        if (!((System.currentTimeMillis() - player.lastAttackTime) < 1200)) {
            streak = 0;
        }
    }

    private String fmt(double value) {
        return String.format(java.util.Locale.ROOT, "%.4f", value);
    }
}
