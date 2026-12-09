package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

@CheckData(name = "AimInvalidPitch", stableKey = "grim.aim.invalid_pitch", description = "Sent a rotation pitch outside the vanilla -90..90 range", experimental = true)
public class AimInvalidPitch extends Check implements RotationListener {
    public AimInvalidPitch(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        float pitch = rotationUpdate.newPitch();
        if (!Float.isFinite(pitch) || Math.abs(pitch) <= 90.0F) return;
        flagAndAlert("pitch=" + pitch);
    }
}
