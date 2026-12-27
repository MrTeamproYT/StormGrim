package ac.grim.grimac.checks.impl.movement;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PostPredictionListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import org.jetbrains.annotations.NotNull;

@CheckData(name = "NoSlow", stableKey = "grim.movement.noslow", description = "Was not slowed while using an item", setback = 5)
public class NoSlow extends Check implements PostPredictionListener {
    // The player sends that they switched items the next tick if they switch from an item that can be used
    // to another item that can be used.  What the fuck Mojang.  Affects 1.8 (and most likely 1.7) clients.
    public boolean didSlotChangeLastTick = false;
    private double offsetToFlag;
    private double bestOffset = 1;
    private double buffer;
    private double flipBuffer;
    private boolean chosenFlip;
    private long grimSwapSuspicionAt = -1L;

    public NoSlow(GrimPlayer player) {
        super(player);
    }

    /** Called by NoSlowPacket when the client offhand-eats right after an F-swap (Grim Swap pattern). */
    public void markGrimSwapSuspicion(long now) {
        grimSwapSuspicionAt = now;
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        boolean flipChosen = chosenFlip;
        chosenFlip = false;
        if (!predictionComplete.isChecked()) return;

        if (flipChosen && player.packetStateData.isSlowedByUsingItem()) {
            flipBuffer += 1.0;
            if (flipBuffer > 4.0 && flagAndAlert("flip-vector ticks=" + (int) flipBuffer)) {
                flipBuffer = 0.0;
            }
        } else {
            flipBuffer = Math.max(0.0, flipBuffer - 0.5);
        }

        if (player.packetStateData.isSlowedByUsingItem()) {
            if ((player.getClientVersion().isOlderThanOrEquals(ClientVersion.V_1_8) || player.canSkipTicks()) && didSlotChangeLastTick) {
                didSlotChangeLastTick = false;
                boolean swappedWhileMoving = player.actualMovement != null
                        && (Math.abs(player.actualMovement.getX()) > 0.12 || Math.abs(player.actualMovement.getZ()) > 0.12);
                if (!swappedWhileMoving || player.getClientVersion().isOlderThanOrEquals(ClientVersion.V_1_8)) {
                    buffer = Math.max(0, buffer - 0.01);
                }
            }

            // Legit players are slowed while eating (stuckSpeedMultiplier < 0.99). Clear the
            // grim-swap suspicion, but still evaluate the measured movement offset below.
            if (player.stuckSpeedMultiplier.getX() < 0.99) {
                grimSwapSuspicionAt = -1L;
            } else if (grimSwapSuspicionAt > 0L && System.currentTimeMillis() - grimSwapSuspicionAt <= 1500L
                    && bestOffset < 1.0D && bestOffset > offsetToFlag) {
                grimSwapSuspicionAt = -1L;
                buffer += bestOffset;
                if (buffer > 0.15 && flagAndAlert("grim-swap-no-slow offset=" + String.format(java.util.Locale.ROOT, "%.4f", bestOffset))) {
                    setbackIfAboveSetbackVL();
                }
                bestOffset = 1;
                return;
            }

            if (bestOffset > offsetToFlag) {
                buffer += bestOffset;
                if (buffer > 0.15) {
                    flagAndAlertWithSetback();
                }
            } else {
                buffer = Math.max(0, buffer - 0.001);
                reward();
            }
        } else {
            buffer = 0;
        }
        bestOffset = 1;
    }

    public void handlePredictionAnalysis(double offset) {
        bestOffset = Math.min(bestOffset, offset);
    }

    public void handleChosenVector(boolean flip) {
        chosenFlip = flip;
    }

    @Override
    public void onReload(@NotNull ConfigManager config) {
        offsetToFlag = config.getDoubleElse(getConfigName() + ".threshold", 0.001);
    }
}
