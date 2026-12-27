package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.BlockBreakListener;
import ac.grim.grimac.checks.type.BlockPlaceCheck;
import ac.grim.grimac.checks.type.BlockPlaceListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockBreak;
import ac.grim.grimac.utils.anticheat.update.BlockPlace;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
import ac.grim.grimac.utils.data.Pair;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import ac.grim.grimac.utils.nmsutil.GetBoundingBox;
import ac.grim.grimac.utils.nmsutil.ReachUtils;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.world.BlockFace;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3i;

@CheckData(name = "InvalidInteract", stableKey = "grim.combat.invalid_interact", description = "Interacted with a block through a player", experimental = true, setback = 3)
public class InvalidInteract extends BlockPlaceCheck implements BlockPlaceListener, BlockBreakListener {
    private double buffer;

    public InvalidInteract(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onBlockBreak(BlockBreak blockBreak) {
        if (blockBreak.action != DiggingAction.START_DIGGING) return;
        check(blockBreak.position, "break");
    }

    @Override
    public void onBlockPlace(final BlockPlace place) {
        Vector3i pos = place.position;
        if (pos == null) return;
        check(pos, "place");
    }

    private void check(Vector3i blockPos, String type) {
        if (player.gamemode == GameMode.SPECTATOR || player.gamemode == GameMode.CREATIVE) return;
        if (player.inVehicle() || player.compensatedEntities == null || player.compensatedEntities.self == null
                || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport) return;
        if (player.getSetbackTeleportUtil().insideUnloadedChunk()) return;
        if (player.packetStateData.lastPacketWasOnePointSeventeenDuplicate) return;

        double[] eyes = player.getPossibleEyeHeights();
        double targetDistSqLimit = 36.0;
        double blockCenterX = blockPos.getX() + 0.5;
        double blockCenterY = blockPos.getY() + 0.5;
        double blockCenterZ = blockPos.getZ() + 0.5;

        // FP guard: interacting with a block right against the player's own hitbox
        // (digging under feet / hugging a wall) has ambiguous ray geometry and must not flag.
        double blockToPlayerXZSq = (blockCenterX - player.x) * (blockCenterX - player.x)
                + (blockCenterZ - player.z) * (blockCenterZ - player.z);
        if (blockToPlayerXZSq < 2.25D && Math.abs(blockCenterY - (player.y + 0.9)) < 2.0D) {
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }

        boolean anyMiss = false;
        PacketEntity hitPlayer = null;
        for (double eye : eyes) {
            double eyeX = player.x;
            double eyeY = player.y + eye;
            double eyeZ = player.z;
            double targetDistSq = distanceSquared(eyeX, eyeY, eyeZ, blockCenterX, blockCenterY, blockCenterZ);
            if (targetDistSq > targetDistSqLimit || targetDistSq < 1.0) {
                anyMiss = true;
                continue;
            }

            PacketEntity obstructing = getObstructingPlayer(eyeX, eyeY, eyeZ, blockCenterX, blockCenterY, blockCenterZ, targetDistSq);
            if (obstructing == null) {
                anyMiss = true;
                continue;
            }
            hitPlayer = obstructing;
        }

        if (anyMiss || hitPlayer == null) {
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }

        buffer++;
        if (buffer > 6) {
            if (flagAndAlert("type=" + type + " block=" + blockPos.getX() + "," + blockPos.getY() + "," + blockPos.getZ())) {
                setbackIfAboveSetbackVL();
            }
            buffer = 4;
        }
    }

    private PacketEntity getObstructingPlayer(double eyeX, double eyeY, double eyeZ, double targetX, double targetY, double targetZ, double targetDistSq) {
        PacketEntity closest = null;
        double closestDistSq = targetDistSq;

        for (PacketEntity entity : player.compensatedEntities.entityMap.values()) {
            if (entity == null || entity == player.compensatedEntities.self) continue;
            if (entity.getType() != EntityTypes.PLAYER) continue;
            if (!entity.canHit()) continue;
            if (entity.isDead) continue;

            SimpleCollisionBox box = GetBoundingBox.getPacketEntityBoundingBox(player, entity.trackedServerPosition.getPos().x, entity.trackedServerPosition.getPos().y, entity.trackedServerPosition.getPos().z, entity);
            if (box == null) continue;
            box.expand(0.1);

            if (ReachUtils.isVecInside(box, eyeX, eyeY, eyeZ)) continue;

            Pair<Vector3d, BlockFace> intercept = ReachUtils.calculateIntercept(box, eyeX, eyeY, eyeZ, targetX, targetY, targetZ);
            Vector3d hit = intercept.first();
            if (hit == null) continue;

            double distSq = distanceSquared(eyeX, eyeY, eyeZ, hit.getX(), hit.getY(), hit.getZ());
            if (distSq + 0.01 < closestDistSq && distSq + 0.0625 < targetDistSq) {
                closestDistSq = distSq;
                closest = entity;
            }
        }

        return closest;
    }

    private static double distanceSquared(double x1, double y1, double z1, double x2, double y2, double z2) {
        double dx = x1 - x2;
        double dy = y1 - y2;
        double dz = z1 - z2;
        return dx * dx + dy * dy + dz * dz;
    }
}
