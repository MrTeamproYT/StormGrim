package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

@CheckData(name = "AimConstant", stableKey = "grim.aim.constant", description = "Repeated identical rotation deltas during combat", experimental = true)
public class AimConstant extends Check implements RotationListener {
    private float lastDeltaYaw;
    private float lastDeltaPitch;
    private int buffer;

    public AimConstant(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        if (player.packetStateData.lastPacketWasTeleport || player.inVehicle()) {
            buffer = 0;
            return;
        }

        long sinceAttack = System.currentTimeMillis() - player.lastAttackTime;
        if (sinceAttack > 500L) {
            buffer = Math.max(0, buffer - 1);
            return;
        }

        float deltaYaw = Math.abs(rotationUpdate.deltaYaw());
        float deltaPitch = Math.abs(rotationUpdate.deltaPitch());
        if (deltaYaw < 0.1F || deltaPitch < 0.01F) {
            buffer = Math.max(0, buffer - 1);
            lastDeltaYaw = deltaYaw;
            lastDeltaPitch = deltaPitch;
            return;
        }

        if (deltaYaw == lastDeltaYaw && deltaPitch == lastDeltaPitch) {
            if (++buffer > 6 && flagAndAlert("dyaw=" + deltaYaw + " dpitch=" + deltaPitch)) {
                buffer = 4;
            }
        } else {
            buffer = Math.max(0, buffer - 1);
        }

        lastDeltaYaw = deltaYaw;
        lastDeltaPitch = deltaPitch;
    }
}
