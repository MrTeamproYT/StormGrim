package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

import java.util.Locale;

/**
 * Detects smooth aim assistants (AimAssist / legit aura): a long tail of tiny, exponentially
 * decaying corrections toward a target. Big mouse drags and vanilla GCD quantisation are excluded.
 */
@CheckData(name = "AimC", description = "Aim assist smooth motor corrections", experimental = true)
public class AimC extends Check implements RotationListener {
    private double buffer;
    private double decayBuffer;

    private float lastStepYaw;
    private float lastStepPitch;
    private int sameDirTicks;
    private int decayTicks;
    private int idleTicks;
    private boolean initialized;

    private double stepThreshold = 0.01;
    private double maxMicroStep = 2.5;
    private int ticksNeeded = 12;
    private int decayNeeded = 4;
    private double bufferToFlag = 5.0;
    private long attackWindowMs = 1500L;

    public AimC(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(ConfigManager config) {
        stepThreshold = config.getDoubleElse("AimC.step-threshold", 0.01);
        maxMicroStep = config.getDoubleElse("AimC.max-micro-step", 2.5);
        ticksNeeded = config.getIntElse("AimC.ticks-needed", 12);
        decayNeeded = config.getIntElse("AimC.decay-needed", 4);
        bufferToFlag = config.getDoubleElse("AimC.buffer-to-flag", 5.0);
        attackWindowMs = config.getLongElse("AimC.attack-window-ms", 1500L);
    }

    @Override
    public void process(RotationUpdate rotationUpdate) {
        if (player.packetStateData.lastPacketWasTeleport || player.inVehicle()) return;
        if (player.compensatedEntities.self == null || player.compensatedEntities.self.isDead) return;

        float dy = rotationUpdate.deltaYaw();
        if (dy > 180f) dy -= 360f;
        if (dy < -180f) dy += 360f;
        float dp = rotationUpdate.deltaPitch();
        float ady = Math.abs(dy);
        float adp = Math.abs(dp);

        if (!initialized) {
            initialized = true;
            lastStepYaw = dy;
            lastStepPitch = dp;
            return;
        }

        // Only tiny corrections count. A normal mouse drag (dy 5-30 deg) resets everything —
        // this is the FP guard that the old version missed.
        boolean micro = (ady > stepThreshold || adp > stepThreshold) && ady <= maxMicroStep && adp <= maxMicroStep;
        if (!micro) {
            idleTicks++;
            if (ady > maxMicroStep || adp > maxMicroStep || idleTicks > 4) {
                sameDirTicks = 0;
                decayTicks = 0;
                buffer = Math.max(0, buffer - 0.6);
                decayBuffer = Math.max(0, decayBuffer - 0.6);
            }
            lastStepYaw = dy;
            lastStepPitch = dp;
            return;
        }
        idleTicks = 0;

        boolean sameDir = (dy * lastStepYaw > 0) || (dp * lastStepPitch > 0);
        float prevMag = Math.max(Math.abs(lastStepYaw), Math.abs(lastStepPitch));
        float curMag = Math.max(ady, adp);

        if (sameDir && curMag <= prevMag) {
            sameDirTicks++;
            if (prevMag > stepThreshold && curMag > stepThreshold && curMag < prevMag) {
                decayTicks++;
                decayBuffer += 0.35;
            }
        } else {
            sameDirTicks = Math.max(0, sameDirTicks - 3);
            decayTicks = Math.max(0, decayTicks - 2);
            decayBuffer = Math.max(0, decayBuffer - 0.5);
        }

        // Require a real, recent attack. AimAssist usually links TriggerBot, so attacks are present;
        // a pure look-around without combat never flags.
        long sinceAttack = player.lastAttackTime > 0L
                ? System.currentTimeMillis() - player.lastAttackTime : Long.MAX_VALUE;
        boolean nearAttack = sinceAttack >= 0 && sinceAttack <= attackWindowMs;

        if (nearAttack && sameDirTicks >= ticksNeeded && decayTicks >= decayNeeded && decayBuffer >= 2.0) {
            buffer += 0.6;
            if (buffer >= bufferToFlag && flagAndAlert(String.format(Locale.ROOT,
                    "dy=%.3f dp=%.3f same=%d decay=%d atkMs=%d buf=%.2f",
                    dy, dp, sameDirTicks, decayTicks, sinceAttack, buffer))) {
                buffer = bufferToFlag * 0.5;
            }
        } else {
            buffer = Math.max(0, buffer - 0.25);
        }

        lastStepYaw = dy;
        lastStepPitch = dp;
    }
}
