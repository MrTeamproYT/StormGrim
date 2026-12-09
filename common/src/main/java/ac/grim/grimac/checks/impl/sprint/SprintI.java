package ac.grim.grimac.checks.impl.sprint;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PostPredictionListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.GameMode;

@CheckData(name = "SprintI", configName = "SprintI", description = "Sprinting backwards", experimental = true, decay = 0.05)
public class SprintI extends Check implements PostPredictionListener {
    private double buffer;
    private long sprintStartTime = 0;
    private boolean wasSprintingLastTick = false;

    public SprintI(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;

        if (player.isSprinting && !wasSprintingLastTick) {
            sprintStartTime = System.currentTimeMillis();
        }
        wasSprintingLastTick = player.isSprinting;

        if (!player.isSprinting) {
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }

        if (System.currentTimeMillis() - sprintStartTime < 500) {
            return;
        }

        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (player.getSetbackTeleportUtil().insideUnloadedChunk()) return;
        if (System.currentTimeMillis() - player.joinTime < 5000) return;
        if (player.getClientVersion().isOlderThan(ClientVersion.V_1_8)) return;
        if (player.isFlying || player.wasFlying || player.isGliding || player.wasGliding || player.isSwimming || player.isClimbing) return;
        if (player.wasTouchingWater || player.wasTouchingLava) return;
        if (player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(10)) return;
        if (player.uncertaintyHandler.influencedByBouncyBlock()) return;
        if (player.uncertaintyHandler.isSteppingNearShulker) return;
        if (player.uncertaintyHandler.isSteppingOnIce || player.uncertaintyHandler.wasAffectedByStuckSpeed()) return;
        if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident()) return;
        if (player.firstBreadKB != null || player.firstBreadExplosion != null) return;
        if (player.stuckSpeedMultiplier.getX() < 0.99 || player.stuckSpeedMultiplier.getZ() < 0.99) return;
        if (player.horizontalCollision || player.verticalCollision) return;
        if (player.packetStateData.horseInteractCausedForcedRotation) return;


        double dx = player.x - player.lastX;
        double dz = player.z - player.lastZ;
        double speed = Math.hypot(dx, dz);
        if (speed < 0.18) {
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }

        double yawRad = Math.toRadians(player.yaw);
        double lookX = -Math.sin(yawRad);
        double lookZ = Math.cos(yawRad);
        double dot = (dx * lookX + dz * lookZ) / speed;

        if (dot < -0.75 && player.isSprinting && player.lastSprinting) {
            buffer++;
            if (buffer > 12) {
                if (flagAndAlert("dot=" + String.format(java.util.Locale.ROOT, "%.3f", dot) + " speed=" + String.format(java.util.Locale.ROOT, "%.3f", speed))) {
                    setbackIfAboveSetbackVL();
                }
                buffer = 8.0;
            }
        } else {
            buffer = Math.max(0, buffer - 0.35);
            reward();
        }
    }
}
