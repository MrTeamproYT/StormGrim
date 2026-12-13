package ac.grim.grimac.checks.impl.movement;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.checks.type.PacketSendListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.platform.api.world.PlatformWorld;
import ac.grim.grimac.utils.anticheat.LogUtil;
import ac.grim.grimac.utils.chunks.Column;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
import ac.grim.grimac.utils.data.packetentity.JumpableEntity;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import ac.grim.grimac.utils.data.packetentity.PacketEntityHorse;
import ac.grim.grimac.utils.data.packetentity.PacketEntityRideable;
import ac.grim.grimac.utils.math.Location;
import ac.grim.grimac.utils.nmsutil.Collisions;
import ac.grim.grimac.utils.nmsutil.GetBoundingBox;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.potion.PotionTypes;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3i;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

@CheckData(name = "AirStuck", description = "Checks for players freezing in air without position packets", experimental = true)
public class AirStuck extends Check implements PacketReceiveListener, PacketSendListener {

    private static final double MIN_REAL_DISTANCE_SQ = 0.1 * 0.1;

    private long lastPositionTime = System.currentTimeMillis();
    private long lastFlyingTime = System.currentTimeMillis();
    private long lastSimTime = 0;
    private long lastFlagTime = 0;
    private double anchorX = Double.NaN;
    private double anchorY = Double.NaN;
    private double anchorZ = Double.NaN;
    private boolean enabled = true;
    private int maxMs = 2000;
    private int flagCooldownMs = 3000;
    private boolean debug = false;
    private com.github.retrooper.packetevents.protocol.player.GameMode lastGameMode;
    private long lastGameModeChange = 0;
    private static final long GAMEMODE_GRACE_MS = 3000L;
    private static final double MAX_CORRECT_DROP_BLOCKS = 2.0;
    private long lastYChangeTime = System.currentTimeMillis();
    private long lastYStallCheck = 0;
    private double lastYSeen = Double.NaN;
    private boolean yStallEnabled = true;
    private int yStallMs = 2000;
    private static final double Y_CHANGE_EPSILON = 1e-4;
    private static final long VEHICLE_GRACE_MS = 1500L;
    private boolean wasInVehicle = false;
    private long lastVehicleChangeTime = 0;

    public AirStuck(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(ConfigManager config) {
        enabled = config.getBooleanElse("AirStuck.enabled", true);
        maxMs = config.getIntElse("AirStuck.max-ticks", 40) * 50;
        flagCooldownMs = config.getIntElse("AirStuck.flag-cooldown-ticks", 60) * 50;
        debug = config.getBooleanElse("AirStuck.debug", false);
        yStallEnabled = config.getBooleanElse("AirStuck.y-stall-enabled", true);
        yStallMs = config.getIntElse("AirStuck.y-stall-ticks", 40) * 50;
    }

    @Override
    public void onPacketSend(com.github.retrooper.packetevents.event.PacketSendEvent event) {
        if (!enabled) return;
        trackVehicleState();
        checkTimeout();
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (!enabled) return;

        trackVehicleState();

        if (lastGameMode != player.gamemode) {
            boolean initial = lastGameMode == null;
            lastGameMode = player.gamemode;
            if (!initial) {
                lastGameModeChange = System.currentTimeMillis();
                lastPositionTime = lastGameModeChange;
                lastFlyingTime = lastGameModeChange;
                anchorX = Double.NaN;
                lastYChangeTime = lastGameModeChange;
                lastYSeen = Double.NaN;
                return;
            }
        }

        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            lastFlyingTime = System.currentTimeMillis();
            if (player.packetStateData.lastPacketWasTeleport) {
                lastPositionTime = System.currentTimeMillis();
                lastFlyingTime = System.currentTimeMillis();
                anchorX = Double.NaN;
                lastYChangeTime = System.currentTimeMillis();
                lastYSeen = Double.NaN;
                return;
            }
            WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
            if (flying.hasPositionChanged()) {
                double x = flying.getLocation().getX();
                double y = flying.getLocation().getY();
                double z = flying.getLocation().getZ();
                noteY(y);
                if (Double.isNaN(anchorX)) {
                    anchorX = x;
                    anchorY = y;
                    anchorZ = z;
                }
                double dx = x - anchorX, dy = y - anchorY, dz = z - anchorZ;
                if (dx * dx + dy * dy + dz * dz > MIN_REAL_DISTANCE_SQ) {
                    lastPositionTime = System.currentTimeMillis();
                    anchorX = x;
                    anchorY = y;
                    anchorZ = z;
                }
            } else {
                noteY(player.y);
            }
        }

        checkTimeout();
        checkVerticalStall();
    }

    private void trackVehicleState() {
        boolean inVehicle = player.inVehicle();
        long now = System.currentTimeMillis();
        if (inVehicle != wasInVehicle) {
            wasInVehicle = inVehicle;
            lastVehicleChangeTime = now;
            lastYChangeTime = now;
            lastYSeen = Double.NaN;
            anchorX = Double.NaN;
        }
        if (inVehicle) {
            lastPositionTime = now;
            lastFlyingTime = now;
            lastYChangeTime = now;
            lastYSeen = Double.NaN;
        }
    }

    private void noteY(double y) {
        long now = System.currentTimeMillis();
        if (Double.isNaN(lastYSeen)) {
            lastYSeen = y;
            lastYChangeTime = now;
            return;
        }
        if (Math.abs(y - lastYSeen) > Y_CHANGE_EPSILON) {
            lastYSeen = y;
            lastYChangeTime = now;
        }
    }

    private void resetYStallTracking() {
        lastYChangeTime = System.currentTimeMillis();
    }

    private void checkVerticalStall() {
        if (!enabled || !yStallEnabled) return;
        long now = System.currentTimeMillis();
        if (now - lastYStallCheck < 50) return;
        lastYStallCheck = now;
        if (player.inVehicle() || isVehicleGraceActive()) {
            lastYChangeTime = now;
            return;
        }
        if (Double.isNaN(lastYSeen)) return;
        if (player.onGround || player.lastOnGround) {
            lastYChangeTime = now;
            return;
        }
        if (!player.hasGravity || player.gravity <= 0) {
            lastYChangeTime = now;
            return;
        }
        long stalled = now - lastYChangeTime;
        if (stalled < yStallMs) return;
        if (now - lastFlagTime < flagCooldownMs) return;
        if (player.packetStateData.lastPacketWasTeleport) {
            lastYChangeTime = now;
            return;
        }
        if (player.getSetbackTeleportUtil().shouldBlockMovement()) {
            lastYChangeTime = now;
            return;
        }
        if (player.gamemode != com.github.retrooper.packetevents.protocol.player.GameMode.SURVIVAL
                && player.gamemode != com.github.retrooper.packetevents.protocol.player.GameMode.ADVENTURE) {
            lastYChangeTime = now;
            return;
        }
        if (isExempt()) {
            lastYChangeTime = now;
            return;
        }

        if (debug) {
            LogUtil.info(String.format("[AirStuck] y-stall %s ms=%d y=%.2f", player.getName(), stalled, lastYSeen));
        }

        if (flagAndAlert("y-stall ms=" + stalled + " y=" + String.format("%.2f", lastYSeen))) {
            lastFlagTime = now;
            lastYChangeTime = now;
        }
    }

    private void checkTimeout() {
        long now = System.currentTimeMillis();
        long elapsed = now - lastPositionTime;
        long noFlyingMs = now - lastFlyingTime;

        if (elapsed <= maxMs && noFlyingMs <= maxMs) return;
        if (isExempt()) {
            lastPositionTime = now;
            lastFlyingTime = now;
            anchorX = Double.NaN;
            return;
        }

        if (now - lastSimTime < 50) return;
        lastSimTime = now;

        if (now - lastFlagTime < flagCooldownMs) return;

        boolean noFlying = noFlyingMs > maxMs;
        Vector3d landing = findLanding(maxDrop(Math.max(elapsed, noFlyingMs)));

        if (debug) {
            LogUtil.info(String.format("[AirStuck] %s startY=%.2f landing=%s noFlying=%s",
                    player.getName(), player.y, landing, noFlying));
        }

        double dropDistance = landing == null ? Double.NaN : player.y - landing.getY();
        String detail = landing == null
                ? "ms=" + Math.max(elapsed, noFlyingMs) + " y=" + String.format("%.1f", player.y) + " landing=unknown" + (noFlying ? " no-flying" : "")
                : "ms=" + Math.max(elapsed, noFlyingMs) + " y=" + String.format("%.1f", landing.getY()) + " drop=" + String.format("%.1f", dropDistance) + (noFlying ? " no-flying" : "");
        boolean flagged = flagAndAlert(detail);
        lastFlagTime = now;
        lastPositionTime = now;
        lastFlyingTime = now;

        if (!flagged || !canCorrect() || player.platformPlayer == null) return;
        if (landing == null) return;
        scheduleDescent(landing, this::canCorrect, () -> {});
    }

    private boolean canCorrect() {
        return enabled && shouldModifyPackets() && !isNoSetbackPermission() && !isExempt();
    }

    private boolean isExempt() {
        return player.inVehicle() || isVehicleGraceActive()
                || player.uncertaintyHandler != null && player.uncertaintyHandler.lastVehicleSwitch.hasOccurredSince(10)
                || player.isFlying || player.isClimbing
                || player.isGliding || player.wasGliding || isGlidingGraceActive() || player.isInBed
                || !player.hasGravity || player.gravity <= 0
                || hasGroundSupport() || hasRideableSupport() || !hasAcknowledgedPlayerChunks()
                || hasHardEntityNearby() || isInStuckSpeed()
                || player.wasTouchingWater || player.wasTouchingLava || player.isSwimming || player.wasSwimming
                || player.compensatedEntities.self.isDead
                || player.compensatedEntities.getPotionLevelForPlayer(PotionTypes.LEVITATION).isPresent()
                || player.compensatedEntities.getPotionLevelForPlayer(PotionTypes.SLOW_FALLING).isPresent()
                || !player.getSetbackTeleportUtil().hasAcceptedSpawnTeleport
                || player.getSetbackTeleportUtil().shouldBlockMovement()
                || System.currentTimeMillis() - player.joinTime < 5000
                || System.currentTimeMillis() - lastGameModeChange < GAMEMODE_GRACE_MS;
    }

    private boolean isVehicleGraceActive() {
        return System.currentTimeMillis() - lastVehicleChangeTime < VEHICLE_GRACE_MS;
    }

    private boolean isGlidingGraceActive() {
        return player.uncertaintyHandler != null && player.uncertaintyHandler.lastGlidingChange.hasOccurredSince(10);
    }

    private boolean hasRideableSupport() {
        if (player.compensatedEntities == null || player.compensatedEntities.entityMap.isEmpty()) return false;
        SimpleCollisionBox playerBox = GetBoundingBox.getPlayerBoundingBox(player, player.x, player.y, player.z);
        SimpleCollisionBox support = playerBox.copy().expand(1.0, 0.0, 1.0).expandToCoordinate(0, -2.0, 0);
        for (PacketEntity entity : new ArrayList<>(player.compensatedEntities.entityMap.values())) {
            if (entity == null || entity.isDead || !isRideable(entity)) continue;
            if (entity.getPossibleCollisionBoxes().isIntersected(support)) return true;
        }
        return false;
    }

    private static boolean isRideable(PacketEntity entity) {
        return entity.isBoat || entity.isMinecart || entity.isHappyGhast
                || entity instanceof PacketEntityRideable
                || entity instanceof PacketEntityHorse
                || entity instanceof JumpableEntity;
    }

    public void correctElytraStall(long elapsed, BooleanSupplier shouldCorrect, Runnable onFallDistanceReset) {
        if (player.getSetbackTeleportUtil().shouldBlockMovement()) return;
        Vector3d destination = findDescent(maxDrop(elapsed), false);
        if (destination != null && player.platformPlayer != null) {
            scheduleDescent(destination, shouldCorrect, onFallDistanceReset);
        }
    }

    public boolean hasGroundSupport() {
        SimpleCollisionBox box = GetBoundingBox.getPlayerBoundingBox(player, player.x, player.y, player.z);
        if (!hasAcknowledgedChunks(box)) return false;
        List<SimpleCollisionBox> collisions = new ArrayList<>();
        Collisions.getCollisionBoxes(player, box.copy().expandToCoordinate(0, -0.03, 0), collisions, false);
        return collisions.stream().anyMatch(obstacle -> obstacle.collideY(box, -0.03) > -0.03);
    }

    private boolean hasAcknowledgedPlayerChunks() {
        return hasAcknowledgedChunks(GetBoundingBox.getPlayerBoundingBox(player, player.x, player.y, player.z));
    }

    private boolean hasHardEntityNearby() {
        if (player.uncertaintyHandler == null) return false;
        return player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(10)
                || player.uncertaintyHandler.isSteppingNearShulker
                || player.uncertaintyHandler.isSteppingNearScaffolding
                || player.uncertaintyHandler.isSteppingNearBubbleColumn
                || player.uncertaintyHandler.isOrWasNearGlitchyBlock;
    }

    private boolean isInStuckSpeed() {
        return player.stuckSpeedMultiplier != null
                && (player.stuckSpeedMultiplier.getX() < 0.99 || player.stuckSpeedMultiplier.getY() < 0.99);
    }

    private double maxDrop(long elapsed) {
        double drop = 0;
        double velocityY = 0;
        int ticks = (int) Math.min(elapsed / 50L, 200L);
        for (int i = 0; i < ticks; i++) {
            velocityY = (velocityY - player.gravity) * 0.98;
            drop -= velocityY;
        }
        return Math.min(drop, 256.0);
    }

    private void scheduleDescent(Vector3d landing, BooleanSupplier shouldCorrect, Runnable onFallDistanceReset) {
        var platformPlayer = player.platformPlayer;
        PlatformWorld world = platformPlayer.getWorld();
        Vector3d start = new Vector3d(player.x, player.y, player.z);
        double toleranceSquared = Math.pow(player.getMovementThreshold() + SimpleCollisionBox.COLLISION_EPSILON, 2);
        Map<Vector3i, Integer> blocks = captureBlocks(landing);
        Location destination = new Location(world, landing.x, landing.y, landing.z, player.yaw, player.pitch);

        GrimAPI.INSTANCE.getScheduler().getEntityScheduler().execute(
                platformPlayer, GrimAPI.INSTANCE.getGrimPlugin(), () -> {
                    // The server task may run after movement, a world change or a block update.
                    if (!shouldCorrect.getAsBoolean() || platformPlayer.isDead() || platformPlayer.isFlying() || platformPlayer.getVehicle() != null
                            || !world.equals(platformPlayer.getWorld())
                            || start.distanceSquared(platformPlayer.getPosition()) > toleranceSquared
                            || !matchesBlocks(world, blocks)) return;
                    platformPlayer.resetFallDistance();
                    onFallDistanceReset.run();
                    platformPlayer.teleportAsync(destination);
                }, null, 0);
    }

    @Nullable Vector3d findLanding(double maxDrop) {
        return findDescent(maxDrop, true);
    }

    private @Nullable Vector3d findDescent(double maxDrop, boolean requireLanding) {
        maxDrop = Math.min(maxDrop, player.y - player.compensatedWorld.getMinHeight() - 2);
        if (!Double.isFinite(maxDrop) || maxDrop <= 0) return null;

        SimpleCollisionBox startBox = GetBoundingBox.getPlayerBoundingBox(player, player.x, player.y, player.z);
        double velX = player.predictedVelocity.isJump() ? player.predictedVelocity.vector.getX() : player.actualMovement.getX();
        double velY = Math.min(0.0, player.actualMovement.getY());
        double velZ = player.predictedVelocity.isJump() ? player.predictedVelocity.vector.getZ() : player.actualMovement.getZ();
        if (!Double.isFinite(velX)) velX = 0;
        if (!Double.isFinite(velY)) velY = 0;
        if (!Double.isFinite(velZ)) velZ = 0;

        SimpleCollisionBox sweep = startBox.copy().expandToCoordinate(velX * 20, -maxDrop, velZ * 20);
        if (!hasAcknowledgedChunks(sweep)) return null;

        double x = player.x;
        double y = player.y;
        double z = player.z;
        double gravity = Math.max(0.0, player.gravity);
        int ticks = (int) Math.min(200L, Math.max(1L, Math.ceil(maxDrop / 0.1)));
        boolean landed = false;

        for (int i = 0; i < ticks; i++) {
            velY = (velY - gravity) * 0.98F;
            if (Math.abs(velY) < 0.003D) velY = 0;
            double moveX = velX;
            double moveY = velY;
            double moveZ = velZ;

            SimpleCollisionBox startStepBox = GetBoundingBox.getPlayerBoundingBox(player, x, y, z);
            SimpleCollisionBox stepSweep = startStepBox.copy().expandToCoordinate(moveX, Math.min(0, moveY) - 0.1, moveZ);
            List<SimpleCollisionBox> collisions = new ArrayList<>();
            Collisions.getCollisionBoxes(player, stepSweep, collisions, false);
            if (collisions.stream().anyMatch(obstacle -> obstacle.isIntersected(startStepBox))) return null;

            SimpleCollisionBox box = startStepBox;
            for (SimpleCollisionBox obstacle : collisions) moveY = obstacle.collideY(box, moveY);
            box = box.offset(0, moveY, 0);
            for (SimpleCollisionBox obstacle : collisions) moveX = obstacle.collideX(box, moveX);
            box = box.offset(moveX, 0, 0);
            for (SimpleCollisionBox obstacle : collisions) moveZ = obstacle.collideZ(box, moveZ);
            box = box.offset(0, 0, moveZ);

            x += moveX;
            y += moveY;
            z += moveZ;

            boolean collidedY = Math.abs(moveY - velY) > 1.0E-5 && velY < 0;
            boolean collidedX = Math.abs(moveX - velX) > 1.0E-5;
            boolean collidedZ = Math.abs(moveZ - velZ) > 1.0E-5;
            if (collidedX) velX = 0;
            if (collidedZ) velZ = 0;
            velX *= 0.91F;
            velZ *= 0.91F;

            if (collidedY) {
                landed = true;
                break;
            }
            if ((player.y - y) >= maxDrop) break;
        }

        if (requireLanding && !landed) return null;
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return null;
        SimpleCollisionBox finalBox = GetBoundingBox.getPlayerBoundingBox(player, x, y, z);
        List<SimpleCollisionBox> finalCollisions = new ArrayList<>();
        Collisions.getCollisionBoxes(player, finalBox.copy().expand(0.01), finalCollisions, false);
        if (finalCollisions.stream().anyMatch(obstacle -> obstacle.isIntersected(finalBox))) return null;
        return new Vector3d(x, y, z);
    }

    private boolean hasAcknowledgedChunks(SimpleCollisionBox box) {
        int minChunkX = ((int) Math.floor(box.minX - SimpleCollisionBox.COLLISION_EPSILON) - 1) >> 4;
        int maxChunkX = ((int) Math.floor(box.maxX + SimpleCollisionBox.COLLISION_EPSILON) + 1) >> 4;
        int minChunkZ = ((int) Math.floor(box.minZ - SimpleCollisionBox.COLLISION_EPSILON) - 1) >> 4;
        int maxChunkZ = ((int) Math.floor(box.maxZ + SimpleCollisionBox.COLLISION_EPSILON) + 1) >> 4;
        for (int x = minChunkX; x <= maxChunkX; x++) {
            for (int z = minChunkZ; z <= maxChunkZ; z++) {
                Column column = player.compensatedWorld.getChunk(x, z);
                if (column == null || column.transaction() >= player.lastTransactionReceived.get()) return false;
            }
        }

        return true;
    }

    static @Nullable Double findLandingY(SimpleCollisionBox box, double maxDrop, List<SimpleCollisionBox> collisions) {
        return findLandingY(box, maxDrop, collisions, true);
    }

    private static @Nullable Double findLandingY(SimpleCollisionBox box, double maxDrop, List<SimpleCollisionBox> collisions, boolean requireLanding) {
        // collideY clips motion from outside an obstacle; it cannot recover a box already inside one.
        if (collisions.stream().anyMatch(obstacle -> obstacle.isIntersected(box))) return null;
        double movementY = -maxDrop;
        for (SimpleCollisionBox obstacle : collisions) movementY = obstacle.collideY(box, movementY);
        if ((requireLanding && movementY <= -maxDrop) || movementY >= -0.01) return null;
        SimpleCollisionBox landing = box.copy().offset(0, movementY, 0);
        if (collisions.stream().anyMatch(obstacle -> obstacle.isIntersected(landing))) return null;
        return landing.minY;
    }

    private Map<Vector3i, Integer> captureBlocks(Vector3d landing) {
        SimpleCollisionBox box = GetBoundingBox.getPlayerBoundingBox(player, player.x, player.y, player.z);
        Map<Vector3i, Integer> blocks = new HashMap<>();
        for (int x = (int) Math.floor(box.minX - SimpleCollisionBox.COLLISION_EPSILON) - 1;
             x <= (int) Math.floor(box.maxX + SimpleCollisionBox.COLLISION_EPSILON) + 1; x++) {
            for (int z = (int) Math.floor(box.minZ - SimpleCollisionBox.COLLISION_EPSILON) - 1;
                 z <= (int) Math.floor(box.maxZ + SimpleCollisionBox.COLLISION_EPSILON) + 1; z++) {
                for (int y = (int) Math.floor(landing.y - SimpleCollisionBox.COLLISION_EPSILON) - 1;
                     y <= (int) Math.floor(box.maxY + SimpleCollisionBox.COLLISION_EPSILON) + 1; y++) {
                    blocks.put(new Vector3i(x, y, z), player.compensatedWorld.getBlock(x, y, z).getGlobalId());
                }
            }
        }
        return blocks;
    }

    static boolean matchesBlocks(PlatformWorld world, Map<Vector3i, Integer> blocks) {
        for (Map.Entry<Vector3i, Integer> entry : blocks.entrySet()) {
            Vector3i pos = entry.getKey();
            if (!world.isChunkLoaded(pos.x >> 4, pos.z >> 4)
                    || world.getBlockAt(pos.x, pos.y, pos.z).getGlobalId() != entry.getValue()) return false;
        }
        return true;
    }
}
