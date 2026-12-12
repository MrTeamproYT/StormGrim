package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.BlockPlaceCheck;
import ac.grim.grimac.checks.type.BlockPlaceListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockPlace;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;

@CheckData(name = "ScaffoldA", stableKey = "grim.scaffolding.scaffold_a", setback = 0, description = "Fast below-feet scaffold placements", experimental = true)
public class ScaffoldA extends BlockPlaceCheck implements BlockPlaceListener {
    private double buffer;
    private long lastPlaceAt;
    private int fastWindow;

    public ScaffoldA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onBlockPlace(final BlockPlace place) {
        if (!place.isBlock || player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR
                || place.material == StateTypes.SCAFFOLDING
                || player.inVehicle() || player.isFlying || player.isGliding) {
            decay();
            return;
        }

        if (place.position == null || place.getFace() == null) {
            decay();
            return;
        }

        int belowY = (int) Math.floor(player.y) - 1;
        boolean belowFeet = place.position.getY() <= belowY;
        if (!belowFeet) {
            decay();
            return;
        }

        double dx = player.x - player.lastX;
        double dz = player.z - player.lastZ;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        boolean moving = horizontal > 0.12 && !player.isSneaking;
        if (!moving) {
            decay();
            return;
        }

        long now = System.currentTimeMillis();
        long delta = lastPlaceAt > 0 ? now - lastPlaceAt : 1000L;
        lastPlaceAt = now;

        if (delta < 150L) {
            fastWindow++;
        } else {
            fastWindow = Math.max(0, fastWindow - 1);
        }

        double weight = 0.15;
        if (delta < 80L) weight += 0.20;
        if (delta < 50L) weight += 0.20;
        if (horizontal > 0.25) weight += 0.05;
        if (!player.onGround && !player.lastOnGround) weight += 0.05;
        if (player.pitch < 60.0f) weight += 0.05;

        buffer += weight;
        if (buffer > 8.0 && fastWindow >= 8 && delta < 90L) {
            if (flagAndAlert(String.format(java.util.Locale.ROOT, "dt=%dms win=%d spd=%.3f pitch=%.1f air=%s", delta, fastWindow, horizontal, player.pitch, (!player.onGround && !player.lastOnGround)))) {
                buffer = 4.0;
            } else {
                buffer = Math.min(buffer, 8.0);
            }
        }
        if (buffer > 10.0) buffer = 10.0;
    }

    private void decay() {
        buffer = Math.max(0, buffer - 0.40);
        fastWindow = Math.max(0, fastWindow - 1);
    }
}
