package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.BlockPlaceCheck;
import ac.grim.grimac.checks.type.BlockPlaceListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockPlace;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3i;

@CheckData(name = "ScaffoldRatio", setback = 0, description = "Suspicious scaffold block placement geometry", experimental = true)
public class ScaffoldRatio extends BlockPlaceCheck implements BlockPlaceListener {
    private double buffer;

    public ScaffoldRatio(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onBlockPlace(final BlockPlace place) {
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR
                || place.material == StateTypes.SCAFFOLDING
                || player.inVehicle() || player.isFlying || player.isGliding) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        Vector3i pos = place.position;
        if (pos == null || place.getFace() == null) return;

        Vector3d blockLoc = new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        int modX = place.getFace().getModX();
        int modY = place.getFace().getModY();
        int modZ = place.getFace().getModZ();
        Vector3d againstLoc = new Vector3d(pos.getX() - modX + 0.5, pos.getY() - modY + 0.5, pos.getZ() - modZ + 0.5);
        Vector3d playerLoc = new Vector3d(player.x, player.y, player.z);

        double yDiff = blockLoc.getY() - playerLoc.getY();
        double distancePlayerBlock = playerLoc.distance(blockLoc);
        double distancePlayerAgainst = playerLoc.distance(againstLoc) + 0.4;

        if (distancePlayerBlock >= 1.3 && distancePlayerBlock > distancePlayerAgainst && yDiff <= 0.5 && yDiff >= -2.5) {
            buffer += 1.0;
            if (buffer > 4.0 && !player.packetStateData.lastPacketWasTeleport) {
                if (flagAndAlert(String.format(java.util.Locale.ROOT, "d=%.2f ad=%.2f y=%.2f", distancePlayerBlock, distancePlayerAgainst, yDiff))) {
                    buffer = 2.0;
                }
            }
        } else {
            buffer = Math.max(0, buffer - 0.25);
        }
    }
}
