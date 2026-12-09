package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

@CheckData(name = "AimInvalidYaw", description = "Sent a rotation yaw that is not a finite number", experimental = true)
public class AimInvalidYaw extends Check implements RotationListener {
    public AimInvalidYaw(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        float yaw = rotationUpdate.newYaw();
        if (Float.isFinite(yaw)) return;
        flagAndAlert("yaw=" + yaw);
    }
}
