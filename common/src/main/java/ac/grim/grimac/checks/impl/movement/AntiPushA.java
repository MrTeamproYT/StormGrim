package ac.grim.grimac.checks.impl.movement;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PostPredictionListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import ac.grim.grimac.utils.team.EntityPredicates;
import ac.grim.grimac.utils.team.EntityTeam;
import ac.grim.grimac.utils.team.TeamHandler;
import com.github.retrooper.packetevents.protocol.player.GameMode;

@CheckData(name = "AntiPushA", description = "Ignores entity push", experimental = true, decay = 0.05)
public class AntiPushA extends Check implements PostPredictionListener {
    private double buffer;
    private int overlapTicks;
    private double lastOverlap;
    private int noSeparationTicks;
    private int deepOverlapTicks;
    private int centerLockTicks;

    public AntiPushA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;
        if (player.inVehicle() || player.isFlying || player.wasFlying || player.isGliding || player.isSwimming) return;
        if (player.wasTouchingWater || player.wasTouchingLava || player.isInBed) return;
        if (player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate) return;
        if (player.compensatedEntities.self.inVehicle()) return;
        if (player.gamemode == GameMode.SPECTATOR || player.gamemode == GameMode.CREATIVE) return;
        if (System.currentTimeMillis() - player.joinTime < 8000) return;
        if (player.getSetbackTeleportUtil().blockOffsets) return;
        if (player.isClimbing || player.riptideSpinAttackTicks >= 0) return;
        if (player.likelyKB != null || player.firstBreadExplosion != null) {
            decay();
            return;
        }
        if (player.getTransactionPing() > 250) {
            decay();
            return;
        }
        if (player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(3)
                || player.uncertaintyHandler.influencedByBouncyBlock()
                || player.uncertaintyHandler.isSteppingOnSlime
                || player.uncertaintyHandler.wasSteppingOnSlime
                || player.uncertaintyHandler.wasAffectedByStuckSpeed()) {
            decay();
            return;
        }
        if (player.horizontalCollision) {
            decay();
            return;
        }

        SimpleCollisionBox self = player.boundingBox;
        if (self == null) {
            decay();
            return;
        }

        TeamHandler teamHandler = player.checkManager.get(TeamHandler.class);
        EntityTeam playerTeam = teamHandler != null ? teamHandler.getPlayerTeam() : null;
        if (playerTeam != null && playerTeam.getCollisionRule() == com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.CollisionRule.NEVER) {
            decay();
            return;
        }
        int collisions = 0;
        double maxOverlap = 0.0;
        double minCenterDist = Double.MAX_VALUE;
        for (PacketEntity entity : player.compensatedEntities.entityMap.values()) {
            if (!entity.isPushable()) continue;
            if (entity.isBoat) continue;
            SimpleCollisionBox box = entity.getPossibleCollisionBoxes();
            if (box == null || !self.isCollided(box)) continue;
            EntityTeam entityTeam = teamHandler != null ? teamHandler.getEntityTeam(entity) : null;
            if (!EntityPredicates.canBePushedBy(entityTeam, playerTeam)) continue;

            double overlapX = Math.min(self.maxX, box.maxX) - Math.max(self.minX, box.minX);
            double overlapZ = Math.min(self.maxZ, box.maxZ) - Math.max(self.minZ, box.minZ);
            if (overlapX <= 0.03 || overlapZ <= 0.03) continue;
            maxOverlap = Math.max(maxOverlap, Math.min(overlapX, overlapZ));
            double selfCenterX = (self.minX + self.maxX) * 0.5;
            double selfCenterZ = (self.minZ + self.maxZ) * 0.5;
            double otherCenterX = (box.minX + box.maxX) * 0.5;
            double otherCenterZ = (box.minZ + box.maxZ) * 0.5;
            double cdx = selfCenterX - otherCenterX;
            double cdz = selfCenterZ - otherCenterZ;
            minCenterDist = Math.min(minCenterDist, Math.sqrt(cdx * cdx + cdz * cdz));
            collisions++;
        }

        if (collisions == 0 || maxOverlap < 0.08) {
            decay();
            return;
        }

        overlapTicks++;
        if (maxOverlap >= lastOverlap - 0.01) {
            noSeparationTicks++;
        } else {
            noSeparationTicks = Math.max(0, noSeparationTicks - 1);
        }
        if (maxOverlap >= 0.18) deepOverlapTicks++; else deepOverlapTicks = Math.max(0, deepOverlapTicks - 1);
        if (minCenterDist < 0.35) centerLockTicks++; else centerLockTicks = Math.max(0, centerLockTicks - 1);
        lastOverlap = maxOverlap;

        double dx = player.x - player.lastX;
        double dz = player.z - player.lastZ;
        double horizontalSq = dx * dx + dz * dz;
        double horizontal = Math.sqrt(horizontalSq);
        boolean moving = horizontalSq > 0.0004;
        boolean sprinting = player.isSprinting;
        boolean jumping = !player.onGround || !player.lastOnGround;
        boolean sneaking = player.isSneaking;
        boolean still = horizontalSq < 0.0001;
        boolean nearlyStill = horizontalSq < 0.0016;

        int requiredTicks = moving ? 18 : 28;
        if (collisions > 1) requiredTicks -= 2;
        if (deepOverlapTicks >= 8) requiredTicks -= 1;
        if (centerLockTicks >= 8) requiredTicks -= 1;
        if (still && deepOverlapTicks >= 10) requiredTicks -= 2;
        requiredTicks = Math.max(14, requiredTicks);
        if (overlapTicks < requiredTicks || noSeparationTicks < Math.max(10, requiredTicks - 4)) {
            buffer = Math.max(0, buffer - 0.20);
            return;
        }
        if (collisions <= 1 && still) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        double speedWeight = 0.0;
        if (moving) {
            double normal = sneaking ? 0.08 : (sprinting ? 0.26 : 0.2);
            if (jumping && sprinting) normal = 0.3;
            else if (jumping) normal = 0.22;
            if (horizontal >= normal) speedWeight += 0.10;
            if (horizontal >= normal + 0.08) speedWeight += 0.10;
        }

        double weight = (moving ? 0.15 : 0.10) + Math.min(0.20, maxOverlap * 0.20) + speedWeight;
        if (collisions > 1) weight += 0.10 + Math.min(0.10, (collisions - 1) * 0.05);
        if (deepOverlapTicks >= 8) weight += 0.05;
        if (centerLockTicks >= 8 && moving) weight += 0.10;
        if (nearlyStill && deepOverlapTicks >= 8 && centerLockTicks >= 8 && collisions > 1) weight += 0.10;
        if (jumping && still && overlapTicks >= 12) weight += 0.0;
        if (sprinting && moving && noSeparationTicks >= 12) weight += 0.05;
        if (noSeparationTicks >= 16 && maxOverlap >= 0.20 && moving) weight += 0.10;

        double offset = predictionComplete.getOffset();
        boolean pushExpected = player.uncertaintyHandler.pushRange != null && !player.uncertaintyHandler.pushRange.isEmpty();
        double expectedPush = pushExpected ? Math.max(Math.max(player.uncertaintyHandler.pushRange.maxX, -player.uncertaintyHandler.pushRange.minX),
                Math.max(player.uncertaintyHandler.pushRange.maxZ, -player.uncertaintyHandler.pushRange.minZ)) : 0.0;
        boolean simulationMismatch = pushExpected && noSeparationTicks >= 12 && deepOverlapTicks >= 10
                && moving
                && horizontal <= Math.max(0.02, expectedPush * 0.20)
                && offset > Math.max(0.06, expectedPush * 0.75);
        if (simulationMismatch) {
            weight += 0.25;
            buffer += 0.75;
            if (buffer > 8.0 && flagAndAlert("sim ticks=" + overlapTicks + " sep=" + noSeparationTicks + " deep=" + deepOverlapTicks
                    + " center=" + centerLockTicks + " overlap=" + fmt(maxOverlap) + " c=" + collisions + " cd=" + fmt(minCenterDist)
                    + " spd=" + fmt(horizontal) + " expected=" + fmt(expectedPush) + " off=" + fmt(offset))) {
                setbackIfAboveSetbackVL();
                buffer = 4.0;
                return;
            }
        }

        buffer += weight;
        if (buffer > 12.0) {
            if (flagAndAlert("ticks=" + overlapTicks + " sep=" + noSeparationTicks + " deep=" + deepOverlapTicks + " center=" + centerLockTicks
                    + " overlap=" + fmt(maxOverlap) + " c=" + collisions + " cd=" + fmt(minCenterDist) + " spd=" + fmt(horizontal)
                    + " spr=" + sprinting + " jump=" + jumping + " snk=" + sneaking)) {
                setbackIfAboveSetbackVL();
                buffer = 6.0;
            } else {
                buffer = Math.min(buffer, 12.0);
            }
        }
    }

    private void decay() {
        overlapTicks = Math.max(0, overlapTicks - 1);
        noSeparationTicks = Math.max(0, noSeparationTicks - 1);
        if (overlapTicks == 0) lastOverlap = 0;
        buffer = Math.max(0, buffer - 0.25);
    }

    private static String fmt(double value) {
        return String.format(java.util.Locale.ROOT, "%.3f", value);
    }
}
