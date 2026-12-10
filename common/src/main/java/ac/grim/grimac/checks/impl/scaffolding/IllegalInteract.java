package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.BlockPlaceCheck;
import ac.grim.grimac.checks.type.BlockPlaceListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockPlace;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
import ac.grim.grimac.utils.math.Vector3dm;
import ac.grim.grimac.utils.nmsutil.ReachUtils;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;

import java.util.Locale;

@CheckData(name = "IllegalInteract", setback = 0, description = "Interacting with blocks out of sight", experimental = true)
public class IllegalInteract extends BlockPlaceCheck implements BlockPlaceListener {
    private double buffer;

    public IllegalInteract(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onBlockPlace(final BlockPlace place) {
        if (player.inVehicle() || player.packetStateData.lastPacketWasTeleport) return;
        if (place.position == null || place.getFace() == null) return;

        SimpleCollisionBox target = new SimpleCollisionBox(place.position.getX(), place.position.getY(), place.position.getZ(), place.position.getX() + 1, place.position.getY() + 1, place.position.getZ() + 1);
        double minEyeHeight = Double.MAX_VALUE;
        double maxEyeHeight = -Double.MAX_VALUE;
        for (double h : player.getPossibleEyeHeights()) {
            minEyeHeight = Math.min(minEyeHeight, h);
            maxEyeHeight = Math.max(maxEyeHeight, h);
        }
        double movementThreshold = !player.packetStateData.didLastMovementIncludePosition || player.canSkipTicks() ? player.getMovementThreshold() : 0;
        SimpleCollisionBox eye = new SimpleCollisionBox(player.x, player.y + minEyeHeight, player.z, player.x, player.y + maxEyeHeight, player.z);
        eye.expand(movementThreshold);
        if (eye.isIntersected(target)) return;

        boolean impossibleFace = switch (place.getFace()) {
            case NORTH -> eye.minZ > target.minZ;
            case SOUTH -> eye.maxZ < target.maxZ;
            case EAST -> eye.maxX < target.maxX;
            case WEST -> eye.minX > target.minX;
            case UP -> eye.maxY < target.maxY;
            case DOWN -> eye.minY > target.minY;
            default -> false;
        };

        boolean hit = canRaytraceHitBlock(target, minEyeHeight, maxEyeHeight, movementThreshold);
        if (impossibleFace || !hit) {
            buffer += impossibleFace ? 1.0 : 0.75;
            if (buffer > 2.0 && flagAndAlert(String.format(Locale.ROOT, "face=%s hit=%s pos=%d,%d,%d type=%s", place.getFace(), hit, place.position.getX(), place.position.getY(), place.position.getZ(), place.getPlacedAgainstMaterial()))) {
                if (shouldModifyPackets() && shouldCancel()) {
                    place.resync();
                }
                buffer = 1.0;
            }
        } else {
            buffer = Math.max(0, buffer - 0.25);
        }
    }

    private boolean canRaytraceHitBlock(SimpleCollisionBox combined, double minEyeHeight, double maxEyeHeight, double movementThreshold) {
        SimpleCollisionBox target = combined.copy().expand(0.1 + Math.min(0.1, movementThreshold));
        double[] eyeHeights = new double[]{minEyeHeight, maxEyeHeight, (minEyeHeight + maxEyeHeight) * 0.5};
        for (Vector3dm look : ReachUtils.getPossibleLookDirs(player)) {
            double endX = player.x + look.getX() * 7.0;
            double endYBase = player.y + look.getY() * 7.0;
            double endZ = player.z + look.getZ() * 7.0;
            for (double eye : eyeHeights) {
                if (ReachUtils.calculateIntercept(target, player.x, player.y + eye, player.z, endX, endYBase + eye, endZ).first() != null) {
                    return true;
                }
            }
        }
        return false;
    }
}
