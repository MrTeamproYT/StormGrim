package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

import java.util.Locale;

@CheckData(name = "AimB", description = "Unnatural smooth aim", experimental = true)
public class AimB extends Check implements RotationListener {
    private double buffer;
    private float lastDy;
    private float lastDp;

    public AimB(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(RotationUpdate rotationUpdate) {
        if (player.packetStateData.lastPacketWasTeleport || player.inVehicle()) return;
        float dy = Math.abs(rotationUpdate.deltaYaw()); if (dy > 180f) dy = 360f - dy;
        float dp = Math.abs(rotationUpdate.deltaPitch());
        if (dy < 0.05f && dp < 0.05f) return;

        boolean smooth = dy > 0.2f && dp > 0.02f && Math.abs(dy - lastDy) < 0.03f && Math.abs(dp - lastDp) < 0.03f;
        boolean notTiny = dy < 8.0f && dp < 8.0f;
        if (smooth && notTiny) {
            buffer += 0.5;
            if (buffer > 6.0) {
                if (flagAndAlert(String.format(Locale.ROOT, "dy=%.3f dp=%.3f ldy=%.3f ldp=%.3f buf=%.2f", dy, dp, lastDy, lastDp, buffer))) {
                    buffer = 3.0;
                }
            }
        } else {
            buffer = Math.max(0, buffer - 0.25);
        }

        lastDy = dy;
        lastDp = dp;
    }
}
