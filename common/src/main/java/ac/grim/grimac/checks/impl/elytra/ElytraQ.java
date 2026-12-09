package ac.grim.grimac.checks.impl.elytra;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PostPredictionListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import ac.grim.grimac.utils.nmsutil.BlockUtil;
import com.github.retrooper.packetevents.protocol.potion.PotionTypes;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;

@CheckData(name = "ElytraQ", description = "Suspiciously stable or repeating elytra vertical motion", experimental = true, decay = 0.05, setback = 3)
public class ElytraQ extends Check implements PostPredictionListener {
    private static final int WINDOW = 10;
    private final double[] deltasY = new double[WINDOW];
    private final double[] deltasXZ = new double[WINDOW];
    private int index;
    private int count;
    private double buffer;

    public ElytraQ(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;

        if (!player.isGliding && !player.wasGliding) {
            reset();
            return;
        }

        if (player.packetStateData.lastPacketWasTeleport
                || player.wasTouchingWater
                || player.wasSwimming
                || player.onGround
                || player.lastOnGround
                || player.isFlying
                || player.verticalCollision
                || player.horizontalCollision
                || player.inVehicle()
                || player.isClimbing
                || player.packetStateData.tryingToRiptide
                || player.predictedVelocity.isKnockback()
                || player.predictedVelocity.isExplosion()
                || player.compensatedEntities.getSlowFallingAmplifier().isPresent()
                || player.compensatedEntities.getPotionLevelForPlayer(PotionTypes.LEVITATION).isPresent()
                || BlockUtil.isPlayerInBlockType(player, StateTypes.BUBBLE_COLUMN)
                || player.uncertaintyHandler.wasAffectedByStuckSpeed()
                || player.getTransactionPing() > 500
                || player.fireworks.getMaxFireworksAppliedPossible() > 0) {
            reset();
            return;
        }

        double deltaX = player.x - player.lastX;
        double deltaY = player.y - player.lastY;
        double deltaZ = player.z - player.lastZ;
        double deltaXZ = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);

        deltasY[index] = deltaY;
        deltasXZ[index] = deltaXZ;
        index = (index + 1) % WINDOW;
        if (count < WINDOW) count++;

        if (count < WINDOW) return;

        double minY = Double.POSITIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double minXZ = Double.POSITIVE_INFINITY;
        double maxXZ = Double.NEGATIVE_INFINITY;
        double sumAbsYDeltaChange = 0.0;
        double prevY = deltasY[(index) % WINDOW];
        for (int i = 0; i < WINDOW; i++) {
            double dy = deltasY[i];
            double dxz = deltasXZ[i];
            if (dy < minY) minY = dy;
            if (dy > maxY) maxY = dy;
            if (dxz < minXZ) minXZ = dxz;
            if (dxz > maxXZ) maxXZ = dxz;
            if (i > 0) {
                sumAbsYDeltaChange += Math.abs(dy - prevY);
            }
            prevY = dy;
        }

        double yRange = maxY - minY;
        double xzRange = maxXZ - minXZ;
        double avgXZ = 0.0;
        for (int i = 0; i < WINDOW; i++) avgXZ += deltasXZ[i];
        avgXZ /= WINDOW;

        boolean moving = avgXZ > 0.08;
        boolean stableY = yRange <= 0.004 && Math.abs(maxY) > 0.0015 && Math.abs(minY) > 0.0015;
        boolean repeatingY = yRange > 0.015 && yRange <= 0.12 && sumAbsYDeltaChange >= 0.12 && hasRepeatingPattern();
        boolean suspicious = moving && repeatingY && xzRange <= Math.max(0.06, avgXZ * 0.20);

        if (suspicious) {
            buffer++;
            if (buffer > 14) {
                if (flagAndAlert(String.format("y=[%.3f..%.3f] yr=%.3f avgXZ=%.3f xzr=%.3f rep=%s", minY, maxY, yRange, avgXZ, xzRange, repeatingY))) {
                    setbackIfAboveSetbackVL();
                }
                buffer = 8;
            }
        } else {
            buffer = Math.max(0, buffer - 0.5);
            reward();
        }
    }

    private boolean hasRepeatingPattern() {
        int matches = 0;
        for (int i = 0; i < WINDOW; i++) {
            double a = deltasY[i];
            boolean found = false;
            for (int j = 0; j < WINDOW; j++) {
                if (i == j) continue;
                if (Math.abs(a - deltasY[j]) <= 0.01) {
                    found = true;
                    break;
                }
            }
            if (found) matches++;
        }
        return matches >= 8;
    }

    private void reset() {
        index = 0;
        count = 0;
        buffer = 0;
    }
}
