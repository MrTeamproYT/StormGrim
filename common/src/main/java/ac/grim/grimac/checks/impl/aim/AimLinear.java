package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

@CheckData(name = "AimLinear", stableKey = "grim.aim.linear", description = "Linear rotation acceleration during combat", experimental = true)
public class AimLinear extends Check implements RotationListener {
    private float lastDeltaYaw;
    private float lastAccel;
    private int buffer;

    public AimLinear(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (player.packetStateData.lastPacketWasTeleport || player.inVehicle()) {
            buffer = 0;
            return;
        }

        if (System.currentTimeMillis() - player.lastAttackTime > 500L) {
            buffer = Math.max(0, buffer - 1);
            return;
        }

        float deltaYaw = rotationUpdate.deltaYaw();
        float accel = deltaYaw - lastDeltaYaw;
        if (Math.abs(deltaYaw) < 1.0F) {
            buffer = Math.max(0, buffer - 1);
            lastDeltaYaw = deltaYaw;
            lastAccel = accel;
            return;
        }

        if (accel == lastAccel && Math.abs(accel) > 0.001F) {
            if (++buffer > 8 && flagAndAlert("accel=" + accel)) {
                buffer = 5;
            }
        } else {
            buffer = Math.max(0, buffer - 1);
        }

        lastDeltaYaw = deltaYaw;
        lastAccel = accel;
    }
}
