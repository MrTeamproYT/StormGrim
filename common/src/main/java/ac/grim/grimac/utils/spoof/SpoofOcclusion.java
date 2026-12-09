package ac.grim.grimac.utils.spoof;

import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.collisions.HitboxData;
import ac.grim.grimac.utils.collisions.datatypes.CollisionBox;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
import ac.grim.grimac.utils.data.BlockHitData;
import ac.grim.grimac.utils.math.Vector3dm;

import ac.grim.grimac.utils.nmsutil.Materials;
import ac.grim.grimac.utils.nmsutil.ReachUtils;
import ac.grim.grimac.utils.nmsutil.WorldRayTrace;
import com.github.retrooper.packetevents.protocol.world.BlockFace;
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import com.github.retrooper.packetevents.protocol.world.states.type.StateType;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3i;
import ac.grim.grimac.utils.data.Pair;

import java.util.ArrayList;
import java.util.List;

public final class SpoofOcclusion {
    private SpoofOcclusion() {
    }

    public static boolean isVisible(GrimPlayer viewer, SimpleCollisionBox body, SimpleCollisionBox nameTag, boolean keepNameTag) {
        Vector3d eye = new Vector3d(viewer.x, viewer.y + viewer.getEyeHeight(), viewer.z);
        List<Vector3d> origins = cameraOrigins(viewer, eye);
        List<Vector3d> points = samplePoints(body);

        boolean anyUnknown = false;
        for (Vector3d origin : origins) {
            for (Vector3d point : points) {
                OcclusionResult result = trace(viewer, origin, point, null);
                if (result == OcclusionResult.VISIBLE) return true;
                if (result == OcclusionResult.UNKNOWN) anyUnknown = true;
            }
        }
        if (!anyUnknown) return false;
        if (keepNameTag && nameTag != null) {
            List<Vector3d> tagPoints = samplePoints(nameTag);
            for (Vector3d origin : origins) {
                for (Vector3d point : tagPoints) {
                    OcclusionResult result = trace(viewer, origin, point, null);
                    if (result == OcclusionResult.VISIBLE) return true;
                }
            }
        }
        return false;
    }

    public static boolean isPointVisible(GrimPlayer viewer, Vector3d point, Vector3i ignoreBlock) {
        Vector3d eye = new Vector3d(viewer.x, viewer.y + viewer.getEyeHeight(), viewer.z);
        return trace(viewer, eye, point, ignoreBlock) != OcclusionResult.OCCLUDED;
    }

    private static List<Vector3d> samplePoints(SimpleCollisionBox box) {
        double minX = box.minX;
        double minY = box.minY;
        double minZ = box.minZ;
        double maxX = box.maxX;
        double maxY = box.maxY;
        double maxZ = box.maxZ;
        double midX = (minX + maxX) * 0.5;
        double midY = (minY + maxY) * 0.5;
        double midZ = (minZ + maxZ) * 0.5;
        List<Vector3d> points = new ArrayList<>(15);
        points.add(new Vector3d(midX, midY, midZ));
        points.add(new Vector3d(minX, minY, minZ));
        points.add(new Vector3d(minX, minY, maxZ));
        points.add(new Vector3d(minX, maxY, minZ));
        points.add(new Vector3d(minX, maxY, maxZ));
        points.add(new Vector3d(maxX, minY, minZ));
        points.add(new Vector3d(maxX, minY, maxZ));
        points.add(new Vector3d(maxX, maxY, minZ));
        points.add(new Vector3d(maxX, maxY, maxZ));
        points.add(new Vector3d(midX, minY, midZ));
        points.add(new Vector3d(midX, maxY, midZ));
        points.add(new Vector3d(midX, midY, minZ));
        points.add(new Vector3d(midX, midY, maxZ));
        points.add(new Vector3d(minX, midY, midZ));
        points.add(new Vector3d(maxX, midY, midZ));
        return points;
    }

    private static List<Vector3d> cameraOrigins(GrimPlayer viewer, Vector3d eye) {
        List<Vector3d> origins = new ArrayList<>(5);
        origins.add(eye);
        double yawRad = Math.toRadians(viewer.yaw);
        double dx = -Math.sin(yawRad);
        double dz = Math.cos(yawRad);
        origins.add(new Vector3d(eye.x - dx * 3.0, eye.y + 0.5, eye.z - dz * 3.0));
        origins.add(new Vector3d(eye.x - dx * 3.0 + dz * 1.5, eye.y + 0.5, eye.z - dz * 3.0 - dx * 1.5));
        origins.add(new Vector3d(eye.x - dx * 3.0 - dz * 1.5, eye.y + 0.5, eye.z - dz * 3.0 + dx * 1.5));
        origins.add(new Vector3d(eye.x, Math.min(eye.y + 2.5, eye.y + 3.0), eye.z));
        return origins;
    }

    private static OcclusionResult trace(GrimPlayer viewer, Vector3d start, Vector3d end, Vector3i ignoreBlock) {
        if (!viewer.compensatedWorld.isChunkLoaded((int) Math.floor(start.x) >> 4, (int) Math.floor(start.z) >> 4)) {
            return OcclusionResult.UNKNOWN;
        }
        if (!viewer.compensatedWorld.isChunkLoaded((int) Math.floor(end.x) >> 4, (int) Math.floor(end.z) >> 4)) {
            return OcclusionResult.UNKNOWN;
        }
        BlockHitData hit = WorldRayTrace.traverseBlocks(viewer, start, end, (state, x, y, z) -> {
            if (ignoreBlock != null && ignoreBlock.x == x && ignoreBlock.y == y && ignoreBlock.z == z) return null;
            if (!isOccluding(state)) return null;
            CollisionBox box = HitboxData.getBlockHitbox(viewer, null, viewer.getClientVersion(), state, false, x, y, z);
            List<SimpleCollisionBox> boxes = new ArrayList<>();
            box.downCast(boxes);
            for (SimpleCollisionBox simple : boxes) {
                Pair<Vector3d, BlockFace> intercept = ReachUtils.calculateIntercept(simple, start, end);
                if (intercept.first() != null) {
                    Vector3d hitPos = intercept.first();
                    return new BlockHitData(new Vector3i(x, y, z), new Vector3dm(hitPos.x, hitPos.y, hitPos.z), intercept.second(), state);
                }
            }
            return null;
        });
        return hit == null ? OcclusionResult.VISIBLE : OcclusionResult.OCCLUDED;
    }

    public static boolean isOccluding(WrappedBlockState state) {
        StateType type = state.getType();
        if (type.isAir()) return false;
        if (Materials.isGlassBlock(type) || Materials.isGlassPane(type)) return false;
        if (type == StateTypes.WATER || type == StateTypes.LAVA) return false;
        if (type == StateTypes.ICE || type == StateTypes.BLUE_ICE || type == StateTypes.FROSTED_ICE || type == StateTypes.PACKED_ICE) return false;
        if (type == StateTypes.COBWEB || type == StateTypes.SLIME_BLOCK || type == StateTypes.HONEY_BLOCK) return false;
        if (type == StateTypes.IRON_BARS || type == StateTypes.CHAIN) return false;
        String name = String.valueOf(type.getName()).toUpperCase(java.util.Locale.ROOT);
        if (name.contains("PORTAL") || name.endsWith("_SIGN") || name.endsWith("_WALL_SIGN")) return false;
        if (name.contains("GLASS")) return false;
        if (name.contains("LEAVES")) return false;
        return state.getType().isBlocking();
    }

    private enum OcclusionResult {
        VISIBLE,
        OCCLUDED,
        UNKNOWN
    }
}
