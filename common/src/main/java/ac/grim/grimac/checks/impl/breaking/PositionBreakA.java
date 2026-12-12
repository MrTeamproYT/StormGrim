package ac.grim.grimac.checks.impl.breaking;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.impl.verbose.VerboseCodecs;
import ac.grim.grimac.checks.type.BlockBreakListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockBreak;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
import ac.grim.grimac.utils.math.Vector3dm;
import ac.grim.grimac.utils.nmsutil.ReachUtils;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;

@CheckData(name = "PositionBreakA", stableKey = "grim.breaking.position_break_a", description = "Tried to break a block face from an impossible eye position")
public class PositionBreakA extends Check implements BlockBreakListener {
    private static final Verbose V = Verbose.of("action={digging}, face={face}");
    private double buffer;

    public PositionBreakA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onBlockBreak(BlockBreak blockBreak) {
        if (player.inVehicle()
                || blockBreak.action == DiggingAction.CANCELLED_DIGGING
                || blockBreak.block.getType() == StateTypes.REDSTONE_WIRE
        ) return;

        SimpleCollisionBox combined = blockBreak.getCombinedBox();

        final double[] possibleEyeHeights = player.getPossibleEyeHeights();
        double minEyeHeight = Double.MAX_VALUE;
        double maxEyeHeight = Double.MIN_VALUE;
        for (double height : possibleEyeHeights) {
            minEyeHeight = Math.min(minEyeHeight, height);
            maxEyeHeight = Math.max(maxEyeHeight, height);
        }

        SimpleCollisionBox eyePositions = new SimpleCollisionBox(player.x, player.y + minEyeHeight, player.z, player.x, player.y + maxEyeHeight, player.z);
        if (!player.packetStateData.didLastMovementIncludePosition || player.canSkipTicks()) {
            eyePositions.expand(player.getMovementThreshold());
        }

        // If the player is inside a block, then they can ray trace through the block and hit the other side of the block
        if (eyePositions.isIntersected(combined)) {
            return;
        }

        // So now we have the player's possible eye positions
        // So then look at the face that the player has clicked
        boolean impossibleFace = switch (blockBreak.face) {
            case NORTH -> eyePositions.minZ > combined.minZ; // Z- face
            case SOUTH -> eyePositions.maxZ < combined.maxZ; // Z+ face
            case EAST -> eyePositions.maxX < combined.maxX; // X+ face
            case WEST -> eyePositions.minX > combined.minX; // X- face
            case UP -> eyePositions.maxY < combined.maxY; // Y+ face
            case DOWN -> eyePositions.minY > combined.minY; // Y- face
            default -> false;
        };

        boolean raytraceMiss = false;
        if (!impossibleFace) {
            double movementThreshold = !player.packetStateData.didLastMovementIncludePosition || player.canSkipTicks() ? player.getMovementThreshold() : 0;
            raytraceMiss = !canRaytraceHitBlock(combined, minEyeHeight, maxEyeHeight, movementThreshold);
        }

        if (impossibleFace) {
            float rotDelta = Math.abs(player.yaw - player.lastYaw) + Math.abs(player.pitch - player.lastPitch);
            buffer += rotDelta > 20.0f ? 0.75 : 1.0;
            double need = rotDelta > 20.0f ? 5.0 : 3.0;
            if (buffer > need && flag(V.write(verbose())
                    .uint(VerboseCodecs.enumId(blockBreak.action))
                    .uint(VerboseCodecs.enumId(blockBreak.face)))) {
                if (shouldModifyPackets()) {
                    blockBreak.cancel();
                }
                buffer = need / 2.0;
            }
        } else {
            buffer = Math.max(0, buffer - (raytraceMiss ? 0.10 : 0.75));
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
