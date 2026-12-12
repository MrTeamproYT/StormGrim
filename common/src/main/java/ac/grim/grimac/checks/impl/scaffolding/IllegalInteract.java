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

@CheckData(name = "IllegalInteract", stableKey = "grim.scaffolding.illegal_interact", setback = 0, description = "Interacting with blocks out of sight", experimental = true)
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
        if (impossibleFace) {
            float rotDelta = Math.abs(player.yaw - player.lastYaw) + Math.abs(player.pitch - player.lastPitch);
            buffer += rotDelta > 20.0f ? 0.75 : 1.0;
            double need = rotDelta > 20.0f ? 5.0 : 3.0;
            if (buffer > need && flagAndAlert(String.format(Locale.ROOT, "face=%s hit=%s pos=%d,%d,%d type=%s", place.getFace(), hit, place.position.getX(), place.position.getY(), place.position.getZ(), place.getPlacedAgainstMaterial()))) {
                if (shouldModifyPackets() && shouldCancel()) {
                    place.resync();
                }
                buffer = need / 2.0;
            }
        } else {
            buffer = Math.max(0, buffer - (hit ? 0.75 : 0.15));
        }
    }

    private boolean canRaytraceHitBlock(SimpleCollisionBox combined, double minEyeHeight, double maxEyeHeight, double movementThreshold) {
        SimpleCollisionBox target = combined.copy().expand(0.2 + Math.min(0.15, movementThreshold));
        double[] eyeHeights = new double[]{minEyeHeight, maxEyeHeight, (minEyeHeight + maxEyeHeight) * 0.5, player.getEyeHeight()};
        java.util.List<Vector3dm> looks = new java.util.ArrayList<>(ReachUtils.getPossibleLookDirs(player));
        looks.addAll(getInterpolatedLookDirs());
        double[] xs = new double[]{player.x - movementThreshold, player.x, player.x + movementThreshold, player.lastX, player.lastX - movementThreshold, player.lastX + movementThreshold};
        double[] zs = new double[]{player.z - movementThreshold, player.z, player.z + movementThreshold, player.lastZ, player.lastZ - movementThreshold, player.lastZ + movementThreshold};
        double[] yBases = new double[]{player.y, player.lastY};
        for (Vector3dm look : looks) {
            for (double yBase : yBases) {
                for (double eye : eyeHeights) {
                    double ey = yBase + eye;
                    for (double x : xs) {
                        for (double z : zs) {
                            if (ReachUtils.calculateIntercept(target, x, ey, z, x + look.getX() * 7.0, ey + look.getY() * 7.0, z + look.getZ() * 7.0).first() != null) {
                                return true;
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    private java.util.List<Vector3dm> getInterpolatedLookDirs() {
        java.util.List<Vector3dm> dirs = new java.util.ArrayList<>(16);
        float yaw = player.yaw;
        float pitch = player.pitch;
        float lastYaw = player.lastYaw;
        float lastPitch = player.lastPitch;
        float dYaw = yaw - lastYaw;
        float dPitch = pitch - lastPitch;
        float adYaw = Math.abs(dYaw);
        float adPitch = Math.abs(dPitch);
        if (adYaw < 0.001f && adPitch < 0.001f) {
            dirs.add(ReachUtils.getLook(player, yaw + 0.1f, pitch));
            dirs.add(ReachUtils.getLook(player, yaw - 0.1f, pitch));
            dirs.add(ReachUtils.getLook(player, yaw, pitch + 0.1f));
            dirs.add(ReachUtils.getLook(player, yaw, pitch - 0.1f));
            return dirs;
        }
        for (float t : new float[]{0.15f, 0.35f, 0.5f, 0.65f, 0.85f}) {
            dirs.add(ReachUtils.getLook(player, lastYaw + dYaw * t, lastPitch + dPitch * t));
        }
        float maxDelta = Math.max(adYaw, adPitch);
        if (maxDelta >= 20f) {
            dirs.add(ReachUtils.getLook(player, yaw, lastPitch));
            dirs.add(ReachUtils.getLook(player, lastYaw, pitch));
        }
        float pad = Math.min(2.0f, Math.max(0.35f, maxDelta * 0.15f));
        dirs.add(ReachUtils.getLook(player, yaw + pad, pitch));
        dirs.add(ReachUtils.getLook(player, yaw - pad, pitch));
        dirs.add(ReachUtils.getLook(player, yaw, pitch + pad));
        dirs.add(ReachUtils.getLook(player, yaw, pitch - pad));
        dirs.add(ReachUtils.getLook(player, lastYaw + pad, lastPitch));
        dirs.add(ReachUtils.getLook(player, lastYaw - pad, lastPitch));
        dirs.add(ReachUtils.getLook(player, lastYaw, lastPitch + pad));
        dirs.add(ReachUtils.getLook(player, lastYaw, lastPitch - pad));
        return dirs;
    }
}
