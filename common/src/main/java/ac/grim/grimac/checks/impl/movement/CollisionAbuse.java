package ac.grim.grimac.checks.impl.movement;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PostPredictionListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;

@CheckData(name = "CollisionAbuse", configName = "CollisionAbuse", description = "Abusing entity collisions for speed", experimental = true, setback = 3)
public class CollisionAbuse extends Check implements PostPredictionListener {
    private double buffer;

    public CollisionAbuse(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;
        if (player.inVehicle() || player.isFlying || player.isGliding || player.isSwimming || player.isClimbing) return;
        if (player.wasTouchingWater || player.wasTouchingLava || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().insideUnloadedChunk()) return;
        if (System.currentTimeMillis() - player.joinTime < 5000) return;
        if (player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(3)) return;
        if (player.uncertaintyHandler.isSteppingNearShulker) return;
        if (player.isInBed) return;

        SimpleCollisionBox box = player.boundingBox.copy().expand(0.2);
        int pushable = 0;
        int armorStands = 0;
        int boats = 0;
        int players = 0;
        for (PacketEntity entity : player.compensatedEntities.entityMap.values()) {
            if (entity == null) continue;
            if (!entity.isPushable() && !entity.isBoat && entity.getType() != EntityTypes.ARMOR_STAND) continue;
            if (!entity.getPossibleCollisionBoxes().isIntersected(box)) continue;
            pushable++;
            if (entity.getType() == EntityTypes.ARMOR_STAND) armorStands++;
            else if (entity.isBoat) boats++;
            else if (entity.getType() == EntityTypes.PLAYER) players++;
        }

        boolean armorStandCluster = armorStands >= 2;
        boolean denseCluster = pushable >= 3;
        boolean playerCluster = players >= 2 && pushable >= 2;
        if ((!armorStandCluster && !denseCluster && !playerCluster) || player.onGround) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        double horizontal = Math.hypot(player.x - player.lastX, player.z - player.lastZ);
        double limit = armorStandCluster ? 0.35 : (playerCluster ? 0.42 : 0.45);
        if (horizontal < limit) {
            buffer = Math.max(0, buffer - 0.1);
            return;
        }

        if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident()) {
            buffer = Math.max(0, buffer - 0.5);
            return;
        }
        if (player.uncertaintyHandler.lastFlyingStatusChange.hasOccurredSince(10)) return;
        if (player.uncertaintyHandler.influencedByBouncyBlock()) return;

        double increment = horizontal > limit + 0.2 ? 1.25 : 1.0;
        if (armorStands >= 3 || boats >= 2) increment += 0.25;
        buffer += increment;
        if (buffer > 6) {
            flagAndAlertWithSetback();
            buffer = 4;
        }
    }
}
