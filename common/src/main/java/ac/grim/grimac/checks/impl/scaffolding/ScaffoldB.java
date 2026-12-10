package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.BlockPlaceCheck;
import ac.grim.grimac.checks.type.BlockPlaceListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockPlace;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;

@CheckData(name = "ScaffoldB", setback = 0, description = "Suspicious below-feet scaffold rotation", experimental = true)
public class ScaffoldB extends BlockPlaceCheck implements BlockPlaceListener {
    private double buffer;
    private float lastYaw;
    private float lastPitch;
    private boolean hasLast;
    private int sameRotWindow;

    public ScaffoldB(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onBlockPlace(final BlockPlace place) {
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR
                || place.material == StateTypes.SCAFFOLDING
                || player.inVehicle() || player.isFlying || player.isGliding) {
            reset();
            return;
        }

        if (place.position == null || place.getFace() == null) {
            reset();
            return;
        }

        int belowY = (int) Math.floor(player.y) - 1;
        if (place.position.getY() > belowY) {
            reset();
            return;
        }

        double dx = player.x - player.lastX;
        double dz = player.z - player.lastZ;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        boolean moving = horizontal > 0.10;
        if (!moving) {
            reset();
            return;
        }

        float yaw = player.yaw;
        float pitch = player.pitch;
        float dyaw = Math.abs(yaw - lastYaw);
        float dpitch = Math.abs(pitch - lastPitch);
        if (dyaw > 180f) dyaw = 360f - dyaw;

        boolean sameRot = hasLast && dyaw < 0.15f && dpitch < 0.15f;
        boolean shallowPitch = pitch < 70.0f;
        boolean invalidPitch = pitch < 30.0f;
        if (sameRot) sameRotWindow++; else sameRotWindow = Math.max(0, sameRotWindow - 1);
        hasLast = true;
        lastYaw = yaw;
        lastPitch = pitch;

        double weight = 0.0;
        if (sameRot) weight += 0.45;
        if (sameRotWindow >= 2) weight += 0.20;
        if (shallowPitch) weight += 0.15;
        if (invalidPitch) weight += 0.35;
        if (!player.onGround && !player.lastOnGround) weight += 0.10;
        if (player.isSprinting) weight += 0.10;

        if (weight <= 0.0) {
            buffer = Math.max(0, buffer - 0.20);
            return;
        }

        buffer += weight;
        if (buffer > 3.5 && (sameRotWindow >= 2 || invalidPitch)) {
            if (flagAndAlert(String.format(java.util.Locale.ROOT, "dyaw=%.2f dpitch=%.2f pitch=%.1f win=%d spd=%.3f", dyaw, dpitch, pitch, sameRotWindow, horizontal))) {
                buffer = 1.75;
            } else {
                buffer = Math.min(buffer, 3.5);
            }
        }
        if (buffer > 5.0) buffer = 5.0;
    }

    private void reset() {
        buffer = Math.max(0, buffer - 0.25);
        sameRotWindow = Math.max(0, sameRotWindow - 1);
    }
}
