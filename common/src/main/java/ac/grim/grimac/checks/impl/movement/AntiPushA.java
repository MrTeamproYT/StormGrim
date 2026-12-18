package ac.grim.grimac.checks.impl.movement;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PostPredictionListener;
import ac.grim.grimac.platform.api.player.PlatformPlayer;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.predictionengine.EntityPushSimulator;
import ac.grim.grimac.predictionengine.UncertaintyHandler;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import ac.grim.grimac.utils.lists.EvictingQueue;
import ac.grim.grimac.utils.math.EntityPushMath;
import ac.grim.grimac.utils.nmsutil.Collisions;
import ac.grim.grimac.utils.reflection.GeyserUtil;
import ac.grim.grimac.utils.team.EntityPredicates;
import ac.grim.grimac.utils.team.EntityTeam;
import ac.grim.grimac.utils.team.TeamHandler;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.CollisionRule;

import java.util.Locale;

/**
 * Detects clients that ignore entity pushing.
 *
 * <p>The check deliberately only handles a narrow, high-confidence case: a
 * stationary player is overlapping exactly one moving player entity, the
 * prediction engine expects a meaningful push, and the client did not move at
 * all. Multiple nearby entities are skipped because pushes in opposite
 * directions can legitimately cancel each other out.</p>
 */
@CheckData(name = "AntiPushA", stableKey = "grim.movement.anti_push",
        description = "Ignores entity push", experimental = true, decay = 0.05, setback = -1)
public class AntiPushA extends Check implements PostPredictionListener {
    private static final int REQUIRED_TICKS = 15;
    private static final int CLEAN_RESET_TICKS = 5;
    // Player push is at most ~0.039 per axis at the collision edge. Smaller
    // pushes are ignored because they are too close to normal position noise.
    private static final double MIN_EXPECTED_PUSH = 0.015;
    private static final double MAX_STILL_MOVEMENT = 0.01;
    private static final double MIN_TARGET_SPEED = 0.02;
    private static final double MIN_VERTICAL_OVERLAP = 0.10;
    private static final double MIN_HORIZONTAL_OVERLAP = 0.08;

    private PacketEntity target;
    private int sustainedTicks;
    private int cleanTicks;
    private boolean flaggedEpisode;

    public AntiPushA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked() || !canCheck()) {
            reset();
            return;
        }

        SimpleCollisionBox self = player.boundingBox;
        if (self == null) {
            reset();
            return;
        }

        // EntityPushSimulator already knows whether this client/server pair
        // supports entity pushing. A non-empty range also proves that the push
        // was part of this tick's prediction.
        EntityPushSimulator.PushRange range = player.uncertaintyHandler.pushRange;
        if (range == null || range.isEmpty() || range.entityCount != 1) {
            cleanTick();
            return;
        }

        Candidate candidate = findCandidate(self);
        if (candidate == null) {
            cleanTick();
            return;
        }

        // Use the actual centre-to-centre push, not the midpoint of the
        // simulator range: the range always includes zero as a legal no-push
        // value, so its midpoint is only half of the real push.
        double selfX = (self.minX + self.maxX) * 0.5;
        double selfZ = (self.minZ + self.maxZ) * 0.5;
        double expectedX = EntityPushMath.pushX(selfX, selfZ, candidate.x, candidate.z);
        double expectedZ = EntityPushMath.pushZ(selfX, selfZ, candidate.x, candidate.z);
        double expectedPush = Math.hypot(expectedX, expectedZ);
        if (expectedPush < MIN_EXPECTED_PUSH) {
            cleanTick();
            return;
        }

        // Confirm that the simulator saw this same push. The range is widened
        // for tick-skip/interpolation uncertainty, hence the small tolerance.
        if (!withinRange(expectedX, range.minX, range.maxX)
                || !withinRange(expectedZ, range.minZ, range.maxZ)) {
            cleanTick();
            return;
        }

        double dx = player.x - player.lastX;
        double dz = player.z - player.lastZ;
        double actualMovement = Math.hypot(dx, dz);

        // Any real movement disproves an ignored push. This is deliberately
        // strict: a legitimate client moves on the very first pushed tick.
        if (actualMovement > MAX_STILL_MOVEMENT) {
            reset();
            return;
        }

        // Modern clients expose the movement input directly. Pressing W into
        // another player must not be treated as an ignored push.
        if (player.supportsEndTickPreVia() && player.packetStateData.knownInput.moving()) {
            reset();
            return;
        }

        double offset = predictionComplete.getOffset();
        if (target != candidate.entity) {
            target = candidate.entity;
            sustainedTicks = 0;
            flaggedEpisode = false;
        }
        cleanTicks = 0;
        sustainedTicks++;

        if (sustainedTicks < REQUIRED_TICKS || flaggedEpisode) {
            return;
        }

        String verbose = "ticks=" + sustainedTicks
                + " exp=" + fmt(expectedPush)
                + " actual=" + fmt(actualMovement)
                + " off=" + fmt(offset)
                + " targetSpeed=" + fmt(candidate.speed)
                + " overlap=" + fmt(candidate.overlap);
        if (flag(verbose)) {
            // One alert per sustained contact episode. The state is reset only
            // after the entities separate, or after a real movement.
            flaggedEpisode = true;
        }
    }

    private boolean canCheck() {
        if (player.boundingBox == null) return false;
        if (player.getClientVersion().isOlderThan(ClientVersion.V_1_9)) return false;
        if (GeyserUtil.isBedrockPlayer(player.user.getUUID())) return false;
        if (!player.isTickingReliablyFor(10)) return false;

        if (player.inVehicle() || player.isFlying || player.wasFlying || player.isGliding || player.wasGliding
                || player.isSwimming || player.wasSwimming) return false;
        if (player.wasTouchingWater || player.wasTouchingLava || player.isInBed) return false;
        if (player.compensatedEntities.self.isDead) return false;
        if (player.packetStateData.lastPacketWasTeleport
                || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate) return false;
        if (player.gamemode == GameMode.SPECTATOR || player.gamemode == GameMode.CREATIVE) return false;
        if (System.currentTimeMillis() - player.joinTime < 8000) return false;
        if (player.getSetbackTeleportUtil().blockOffsets) return false;
        if (player.isClimbing || player.riptideSpinAttackTicks >= 0 || player.isRiptidePose) return false;
        if (!player.onGround || !player.lastOnGround) return false;

        if (player.likelyKB != null || player.firstBreadKB != null
                || player.firstBreadExplosion != null || player.likelyExplosions != null) return false;
        if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion()
                || player.predictedVelocity.isTrident()) return false;
        if (player.getTransactionPing() > 250) return false;
        if (player.horizontalCollision) return false;

        UncertaintyHandler uncertainty = player.uncertaintyHandler;
        if (uncertainty.lastHardCollidingLerpingEntity.hasOccurredSince(10)
                || uncertainty.lastStationaryBoatCollision.hasOccurredSince(10)
                || uncertainty.lastVehicleSwitch.hasOccurredSince(10)
                || uncertainty.lastGlidingChange.hasOccurredSince(10)
                || uncertainty.lastTeleportTicks.hasOccurredSince(10)
                || uncertainty.lastThirtyMillionHardBorder.hasOccurredSince(10)
                || uncertainty.lastShulkerBoxNearby.hasOccurredSince(10)) return false;
        if (uncertainty.influencedByBouncyBlock()
                || uncertainty.isSteppingOnSlime || uncertainty.wasSteppingOnSlime
                || uncertainty.isSteppingOnHoney || uncertainty.isSteppingOnIce
                || uncertainty.isSteppingNearBubbleColumn || uncertainty.isSteppingNearScaffolding
                || uncertainty.isSteppingNearShulker || uncertainty.isOrWasNearGlitchyBlock
                || uncertainty.wasAffectedByStuckSpeed()) return false;
        if (!uncertainty.blockPushes.isEmpty()) return false;
        if (hasPush(uncertainty.pistonX) || hasPush(uncertainty.pistonY) || hasPush(uncertainty.pistonZ)) return false;
        if (uncertainty.fishingRodPullBox != null) return false;

        // The predicted push can be cancelled by a wall or a block next to the
        // player. Only inspect the horizontal neighbourhood, excluding the
        // block the player is standing on.
        SimpleCollisionBox nearBlocks = player.boundingBox.copy();
        nearBlocks.minY += 0.05;
        nearBlocks.maxY -= 0.05;
        nearBlocks.expand(0.06, 0.0, 0.06);
        return Collisions.isEmpty(player, nearBlocks);
    }

    private Candidate findCandidate(SimpleCollisionBox self) {
        TeamHandler teamHandler = player.checkManager.get(TeamHandler.class);
        EntityTeam playerTeam = teamHandler != null ? teamHandler.getPlayerTeam() : null;
        if (playerTeam != null && playerTeam.getCollisionRule() == CollisionRule.NEVER) return null;

        Candidate found = null;
        for (PacketEntity entity : player.compensatedEntities.entityMap.values()) {
            if (entity == null || entity.isDead || entity.riding != null) continue;
            if (!EntityTypes.PLAYER.equals(entity.getType()) || !entity.isPushable()) continue;
            if (entity.getUuid() == null) continue;

            SimpleCollisionBox box = entity.getPossibleCollisionBoxes();
            if (box == null) continue;

            double verticalOverlap = Math.min(self.maxY, box.maxY) - Math.max(self.minY, box.minY);
            if (verticalOverlap < MIN_VERTICAL_OVERLAP) continue;

            double overlapX = Math.min(self.maxX, box.maxX) - Math.max(self.minX, box.minX);
            double overlapZ = Math.min(self.maxZ, box.maxZ) - Math.max(self.minZ, box.minZ);
            double overlap = Math.min(overlapX, overlapZ);
            if (overlap < MIN_HORIZONTAL_OVERLAP) continue;

            // "Possible" boxes include the old and new interpolation positions.
            // Such a box is not reliable evidence of a current overlap.
            if (entity.hasUnconfirmedInterpolation()) return null;

            EntityTeam entityTeam = teamHandler != null ? teamHandler.getEntityTeam(entity) : null;
            if (!EntityPredicates.canBePushedBy(entityTeam, playerTeam)) continue;

            // Creative/spectator players are not pushable in vanilla. A missing
            // platform player is an NPC or a stale entity, so it is not safe to
            // use as evidence either.
            PlatformPlayer other = GrimAPI.INSTANCE.getPlatformPlayerFactory().getFromUUID(entity.getUuid());
            if (other == null) continue;
            GameMode otherGameMode = other.getGameMode();
            if (otherGameMode == GameMode.CREATIVE || otherGameMode == GameMode.SPECTATOR) continue;
            if (GeyserUtil.isBedrockPlayer(entity.getUuid())) continue;

            double targetSpeed = Math.hypot(entity.interpVelEstimate[0], entity.interpVelEstimate[2]);
            if (targetSpeed < MIN_TARGET_SPEED) continue;

            // Require exactly one candidate. Two overlapping players can push
            // in opposite directions and legitimately cancel the movement.
            if (found != null) return null;
            found = new Candidate(entity, overlap, targetSpeed,
                    (box.minX + box.maxX) * 0.5, (box.minZ + box.maxZ) * 0.5);
        }
        return found;
    }

    private static boolean withinRange(double value, double min, double max) {
        return value >= min - 0.03 && value <= max + 0.03;
    }

    private static boolean hasPush(EvictingQueue<Double> values) {
        for (double value : values) {
            if (value != 0.0) return true;
        }
        return false;
    }

    private void cleanTick() {
        if (++cleanTicks >= CLEAN_RESET_TICKS) {
            reset();
        }
    }

    private void reset() {
        target = null;
        sustainedTicks = 0;
        cleanTicks = 0;
        flaggedEpisode = false;
    }

    private static String fmt(double value) {
        return String.format(Locale.ROOT, "%.3f", value);
    }

    private static final class Candidate {
        private final PacketEntity entity;
        private final double overlap;
        private final double speed;
        private final double x;
        private final double z;

        private Candidate(PacketEntity entity, double overlap, double speed, double x, double z) {
            this.entity = entity;
            this.overlap = overlap;
            this.speed = speed;
            this.x = x;
            this.z = z;
        }
    }
}
