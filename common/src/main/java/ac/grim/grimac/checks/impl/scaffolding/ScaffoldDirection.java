package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.BlockPlaceCheck;
import ac.grim.grimac.checks.type.BlockPlaceListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockPlace;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.world.BlockFace;

@CheckData(name = "ScaffoldDirection", setback = 0, description = "Placed blocks against movement direction while sprinting", experimental = true)
public class ScaffoldDirection extends BlockPlaceCheck implements BlockPlaceListener {
    private double buffer;

    public ScaffoldDirection(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onBlockPlace(final BlockPlace place) {
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR || player.inVehicle() || player.isFlying || player.isGliding) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }
        if (!player.isSprinting) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }
        BlockFace face = place.getFace();
        if (face == null || face == BlockFace.UP || face == BlockFace.DOWN) return;

        double vx = player.x - player.lastX;
        double vz = player.z - player.lastZ;
        if ((vx * vx) + (vz * vz) < 0.0004) return;

        double dot = (vx * face.getModX()) + (vz * face.getModZ());
        if (dot > 0.15) {
            buffer += 1.0;
            if (buffer > 6.0 && flagAndAlert(String.format(java.util.Locale.ROOT, "dot=%.3f", dot))) {
                buffer = 4.0;
            }
        } else {
            buffer = Math.max(0, buffer - 0.25);
        }
    }
}
