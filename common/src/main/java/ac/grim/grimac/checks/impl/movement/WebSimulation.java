package ac.grim.grimac.checks.impl.movement;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PostPredictionListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import org.jetbrains.annotations.NotNull;

@CheckData(name = "WebSimulation", configName = "WebSimulation", description = "Simulation while in cobweb", experimental = true, decay = 0.05)
public class WebSimulation extends Check implements PostPredictionListener {
    private double offsetToFlag;
    private double bestOffset = 1;
    private double buffer;

    public WebSimulation(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;

        if (!isWebStuck()) {
            buffer = Math.max(0, buffer - 0.25);
            bestOffset = 1;
            return;
        }

        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (System.currentTimeMillis() - player.joinTime < 5000) return;
        if (player.isFlying || player.wasFlying || player.isGliding || player.wasGliding || player.isSwimming) return;
        if (player.wasTouchingWater || player.wasTouchingLava) return;
        if (player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(3)) return;
        if (player.uncertaintyHandler.influencedByBouncyBlock()) return;
        if (player.uncertaintyHandler.isSteppingNearShulker) return;
        if (player.uncertaintyHandler.lastFlyingStatusChange.hasOccurredSince(10)) return;
        if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident()) return;

        if (bestOffset > offsetToFlag) {
            buffer += bestOffset > Math.max(offsetToFlag * 3, 0.08) ? 2.0 : 1.0;
            if (buffer > 8) {
                if (flagAndAlert("offset=" + String.format(java.util.Locale.ROOT, "%.4f", bestOffset))) {
                    buffer = Math.min(buffer, 10);
                }
            }
        } else {
            buffer = Math.max(0, buffer - 0.2);
            reward();
        }
        bestOffset = 1;
    }

    public void handlePredictionAnalysis(double offset) {
        if (isWebStuck()) {
            bestOffset = Math.min(bestOffset, offset);
        }
    }

    private boolean isWebStuck() {
        return player.stuckSpeedMultiplier.getX() < 0.3 && player.stuckSpeedMultiplier.getY() < 0.1 && player.stuckSpeedMultiplier.getZ() < 0.3;
    }

    @Override
    public void onReload(@NotNull ConfigManager config) {
        offsetToFlag = config.getDoubleElse(getConfigName() + ".threshold", 0.0125);
    }
}
