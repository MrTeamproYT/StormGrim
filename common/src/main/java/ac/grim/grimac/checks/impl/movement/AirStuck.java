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
import ac.grim.grimac.utils.data.VectorData;
import ac.grim.grimac.utils.data.packetentity.JumpableEntity;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import ac.grim.grimac.utils.data.packetentity.PacketEntityHorse;
import ac.grim.grimac.utils.data.packetentity.PacketEntityRideable;
import ac.grim.grimac.utils.math.Location;
import ac.grim.grimac.utils.math.Vector3dm;
import ac.grim.grimac.utils.nmsutil.Collisions;
import ac.grim.grimac.utils.nmsutil.GetBoundingBox;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.potion.PotionTypes;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3i;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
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
    private long damageCancelUntil = 0L;
    private static final long DAMAGE_CANCEL_MS = 1000L;
    private long pendingCorrectionAt = 0L;
    private double pendingCorrectionY = Double.NaN;
    private boolean pendingCorrectionDirect = false;





    private int airTicksWithoutVerticalMove = 0;




    private double hoverRefY = Double.NaN;
    private double hoverHighY = Double.NaN;
    private long hoverStartTime = 0L;



    private double shortAnchorX = Double.NaN;
    private double shortAnchorY = Double.NaN;
    private double shortAnchorZ = Double.NaN;
    private long lastShortAnchorTime = System.currentTimeMillis();
    private static final double SHORT_ANCHOR_DISTANCE_SQ = 0.5D * 0.5D;


    private static final double MAX_HOVER_PROGRESS = 1.5D;


    private static final long COMBAT_GRACE_MS = 350L;
    private static final long SMALL_LAG_GRACE_MS = 220L;
    private long lastCombatPacketAt = 0L;

    private static final long MIN_SHORT_FREEZE_MS = 120L;
    private static final long MAX_SHORT_FREEZE_MS = 600L;
    private static final long SHORT_FREEZE_BASELINE_MS = 120L;
    private static final long MIN_FAST_FREEZE_EXTRA_MS = 40L;
    private static final long MIN_FLYING_INTERVAL_SAMPLE_MS = 20L;
    private static final int FLYING_INTERVAL_SAMPLES = 20;
    private static final int MIN_FLYING_INTERVAL_SAMPLES = 8;
    private final long[] flyingIntervals = new long[FLYING_INTERVAL_SAMPLES];
    private int flyingIntervalIndex = 0;
    private int flyingIntervalFilled = 0;

    public AirStuck(GrimPlayer player) {
        super(player);
    }

    public boolean shouldCancelDamage() {
        if (!enabled) return false;
        long now = System.currentTimeMillis();
        return now <= damageCancelUntil || isPacketFreeze(now);
    }

    public boolean shouldCountPacketCancel() {
        return enabled && System.currentTimeMillis() <= damageCancelUntil;
    }

    public boolean onAttackWhilePacketFrozen() {
        long now = System.currentTimeMillis();
        if (!isPacketFreeze(now)) return false;
        damageCancelUntil = Math.max(damageCancelUntil, now + DAMAGE_CANCEL_MS);
        queueFreezeCorrection(now);
        if (now - lastFlagTime >= flagCooldownMs) {
            String detail = "attack-freeze ms=" + (now - lastFlyingTime) + " y=" + String.format("%.2f", player.y);
            if (flagAndAlert(detail)) {
                lastFlagTime = now;
            } else {
                lastFlagTime = now;
            }
        }
        return true;
    }

    private boolean isPacketFreeze(long now) {
        if (!enabled) return false;
        if (now - lastCombatPacketAt <= COMBAT_GRACE_MS) return false;
        if (player.lastAttackTime > 0L && now - player.lastAttackTime <= COMBAT_GRACE_MS) return false;
        if (now - lastFlyingTime < packetFreezeThresholdMs(now)) return false;
        if (player.lastTransReceived <= lastFlyingTime) return false;
        if (player.lastTransReceived <= 0L || now - player.lastTransReceived > 1000L) return false;
        if (isExempt()) return false;
        return isAirborneFreezeContext(now);
    }

    private boolean isAirborneFreezeContext(long now) {
        if (inventoryFreezeContext(now)) return false;
        if (player.onGround || player.lastOnGround) return false;
        if (player.gamemode != com.github.retrooper.packetevents.protocol.player.GameMode.SURVIVAL
                && player.gamemode != com.github.retrooper.packetevents.protocol.player.GameMode.ADVENTURE) return false;
        if (now - player.joinTime < 5000L) return false;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return false;
        if (!player.getSetbackTeleportUtil().hasAcceptedSpawnTeleport) return false;
        if (player.getSetbackTeleportUtil().shouldBlockMovement()) return false;
        return true;
    }

    private long shortFreezeMs() {
        if (fastFreezeTrusted(System.currentTimeMillis()) && flyingIntervalFilled >= MIN_FLYING_INTERVAL_SAMPLES) {
            long[] sorted = new long[flyingIntervalFilled];
            System.arraycopy(flyingIntervals, 0, sorted, 0, flyingIntervalFilled);
            Arrays.sort(sorted);
            long baseline = sorted[flyingIntervalFilled / 2];
            long pingHeadroom = Math.min(25L, Math.max(0L, (long) player.getTransactionPing() / 20L));
            long threshold = baseline + Math.max(MIN_FAST_FREEZE_EXTRA_MS, pingHeadroom);
            return Math.max(MIN_SHORT_FREEZE_MS, Math.min(MAX_SHORT_FREEZE_MS, threshold));
        }
        return Math.max(MIN_SHORT_FREEZE_MS, Math.min(MAX_SHORT_FREEZE_MS, Math.max(0, yStallMs) / 4));
    }

    long packetFreezeThresholdMs(long now) {
        long fallback = shortFreezeMs();
        if (!fastFreezeTrusted(now)) return fallback;
        if (flyingIntervalFilled < MIN_FLYING_INTERVAL_SAMPLES) return fallback;
        long[] sorted = new long[flyingIntervalFilled];
        System.arraycopy(flyingIntervals, 0, sorted, 0, flyingIntervalFilled);
        Arrays.sort(sorted);
        long baseline = sorted[flyingIntervalFilled / 2];
        long maxDeviation = 0L;
        for (int i = 0; i < flyingIntervalFilled; i++) {
            long deviation = Math.abs(flyingIntervals[i] - baseline);
            if (deviation > maxDeviation) maxDeviation = deviation;
        }
        long pingHeadroom = Math.min(25L, Math.max(0L, (long) player.getTransactionPing() / 20L));
        long margin = Math.max(MIN_FAST_FREEZE_EXTRA_MS, maxDeviation * 2L + pingHeadroom);
        long threshold = baseline + margin;
        if (threshold < 100L) threshold = 100L;
        return Math.min(fallback, threshold);
    }

    private boolean fastFreezeTrusted(long now) {
        if (!player.isTickingReliablyFor(3)) return false;
        if (player.lastTransReceived <= 0L || now - player.lastTransReceived > 2000L) return false;
        long rtt = player.getTransactionPing();
        return rtt >= 0L && rtt <= 100L;
    }

    void recordFlyingInterval(long gapMs, long thresholdMs) {
        if (flyingIntervals == null) return;
        if (gapMs < MIN_FLYING_INTERVAL_SAMPLE_MS || gapMs > shortFreezeMs()) return;
        if (gapMs >= thresholdMs) return;
        flyingIntervals[flyingIntervalIndex] = gapMs;
        flyingIntervalIndex = (flyingIntervalIndex + 1) % FLYING_INTERVAL_SAMPLES;
        if (flyingIntervalFilled < FLYING_INTERVAL_SAMPLES) flyingIntervalFilled++;
    }

    private void resetFlyingIntervals() {
        flyingIntervalIndex = 0;
        flyingIntervalFilled = 0;
    }

    private void checkPacketCancel(long now) {
        if (!enabled) return;
        if (now - lastFlyingTime < packetFreezeThresholdMs(now)) return;
        if (!isAirborneFreezeContext(now)) return;
        if (player.lastTransReceived <= lastFlyingTime) return;
        if (player.lastTransReceived <= 0L || now - player.lastTransReceived > 1000L) return;
        if (inventoryFreezeContext(now)) return;
        if (isExempt()) return;
        if (recentCombatOrLagGrace(now, now - lastFlyingTime)) {
            if (now - lastFlagTime < flagCooldownMs) return;
            lastFlagTime = now;
            return;
        }
        damageCancelUntil = Math.max(damageCancelUntil, now + DAMAGE_CANCEL_MS);
        queueFreezeCorrection(now);
        if (now - lastFlagTime < flagCooldownMs) return;
        String detail = "packet-cancel ms=" + (now - lastFlyingTime)
                + " trans=" + (player.lastTransReceived - lastFlyingTime)
                + " y=" + String.format("%.2f", player.y);
        if (flagAndAlert(detail)) {
            lastFlagTime = now;
        } else {
            lastFlagTime = now;
        }
    }

    private boolean inventoryGuiContext(long now) {
        if (player.inventory == null) return false;
        if (player.hasInventoryOpen || player.serverOpenedInventoryThisTick) return true;
        if (player.inventory.openWindowID != 0 || player.inventory.serverOpenWindowID != 0) return true;
        if (player.inventory.isContainerClosePending()) return true;
        return now < player.inventoryInteractionBlockedUntil;
    }

    private boolean inventoryFreezeContext(long now) {
        if (inventoryGuiContext(now)) return true;
        if (player.lastInventoryCloseAt > 0L && now - player.lastInventoryCloseAt <= 500L) return true;
        if (player.lastSelfInventoryCloseAt > 0L && now - player.lastSelfInventoryCloseAt <= 500L) return true;
        if (player.lastInventoryOpen > 0L && now - player.lastInventoryOpen <= 300L) return true;
        if (player.lastInventoryClickAt > 0L && now - player.lastInventoryClickAt <= 300L) return true;
        return player.inventorySession != null && player.inventorySession.lastOpenAt() > 0L
                && now - player.inventorySession.lastOpenAt() <= 300L;
    }

    // Recent combat or a tiny network stall must not START a new freeze flag. Existing enforcement
    // (damage cancel / correction) is left untouched, so this never reopens the gap between flags.
    private boolean recentCombatOrLagGrace(long now, long flyingGap) {
        if (lastCombatPacketAt > 0L && now - lastCombatPacketAt <= COMBAT_GRACE_MS) return true;
        if (player.lastAttackTime > 0L && now - player.lastAttackTime <= COMBAT_GRACE_MS) return true;
        if (flyingGap < SMALL_LAG_GRACE_MS && player.lastTransReceived > 0L
                && now - player.lastTransReceived <= 250L) return true;
        return false;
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
        processPendingFreezeCorrection(System.currentTimeMillis());
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (!enabled) return;

        trackVehicleState();

        if (event.getPacketType() == PacketType.Play.Client.ATTACK
                || event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY) {
            lastCombatPacketAt = System.currentTimeMillis();
        }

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
                resetVerticalFreeze();
                resetFlyingIntervals();
                return;
            }
        }

        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            long now = System.currentTimeMillis();
            processPendingFreezeCorrection(now);
            long sinceLastFlying = now - lastFlyingTime;
            long freezeThreshold = packetFreezeThresholdMs(now);
            boolean packetGap = sinceLastFlying >= freezeThreshold;
            lastFlyingTime = now;
            if (player.packetStateData.lastPacketWasTeleport) {
                lastPositionTime = System.currentTimeMillis();
                lastFlyingTime = System.currentTimeMillis();
                anchorX = Double.NaN;
                lastYChangeTime = System.currentTimeMillis();
                lastYSeen = Double.NaN;
                resetVerticalFreeze();
                resetFlyingIntervals();
                return;
            }
            if (!packetGap) {
                recordFlyingInterval(sinceLastFlying, freezeThreshold);
            }
            WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
            if (flying.hasPositionChanged()) {
                double x = flying.getLocation().getX();
                double y = flying.getLocation().getY();
                double z = flying.getLocation().getZ();
                noteY(y);
                if (packetGap) {
                    shortAnchorX = x;
                    shortAnchorY = y;
                    shortAnchorZ = z;
                    lastShortAnchorTime = now;
                } else {
                    noteShortAnchor(x, y, z, now);
                }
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
                if (packetGap) {
                    shortAnchorX = player.x;
                    shortAnchorY = player.y;
                    shortAnchorZ = player.z;
                    lastShortAnchorTime = now;
                } else {
                    noteShortAnchor(player.x, player.y, player.z, now);
                }
            }
        }

        checkPacketCancel(System.currentTimeMillis());
        checkTimeout();
        checkVerticalStall();
        processPendingFreezeCorrection(System.currentTimeMillis());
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
            resetVerticalFreeze();
            resetFlyingIntervals();
        }
        if (inVehicle) {
            lastPositionTime = now;
            lastFlyingTime = now;
            lastYChangeTime = now;
            lastYSeen = Double.NaN;
            resetVerticalFreeze();
        }
    }

    private void noteY(double y) {
        long now = System.currentTimeMillis();
        if (Double.isNaN(lastYSeen)) {
            lastYSeen = y;
            lastYChangeTime = now;
            resetVerticalFreeze();
            hoverRefY = y;
            hoverHighY = y;
            hoverStartTime = now;
            return;
        }
        if (Math.abs(y - lastYSeen) > Y_CHANGE_EPSILON) {
            lastYSeen = y;
            lastYChangeTime = now;
            airTicksWithoutVerticalMove = 0;
        } else {
            airTicksWithoutVerticalMove++;
        }





        if (Double.isNaN(hoverRefY) || hoverStartTime == 0L) {
            hoverRefY = y;
            hoverHighY = y;
            hoverStartTime = now;
        } else if (Math.abs(y - hoverRefY) > MAX_HOVER_PROGRESS) {
            hoverRefY = y;
            hoverHighY = y;
            hoverStartTime = now;
        } else if (y > hoverHighY) {

            hoverHighY = y;
        }
    }

    private void noteShortAnchor(double x, double y, double z, long now) {
        if (Double.isNaN(shortAnchorX)) {
            shortAnchorX = x;
            shortAnchorY = y;
            shortAnchorZ = z;
            lastShortAnchorTime = now;
            return;
        }
        double dx = x - shortAnchorX;
        double dy = y - shortAnchorY;
        double dz = z - shortAnchorZ;
        if (dx * dx + dy * dy + dz * dz > SHORT_ANCHOR_DISTANCE_SQ) {
            shortAnchorX = x;
            shortAnchorY = y;
            shortAnchorZ = z;
            lastShortAnchorTime = now;
        }
    }

    private void resetVerticalFreeze() {
        airTicksWithoutVerticalMove = 0;
        hoverRefY = Double.NaN;
        hoverHighY = Double.NaN;
        hoverStartTime = 0L;
        shortAnchorX = Double.NaN;
        shortAnchorY = Double.NaN;
        shortAnchorZ = Double.NaN;
        lastShortAnchorTime = System.currentTimeMillis();
    }

    private int staticAirFlagTicks() {
        return Math.max(4, Math.min(10, (int) (shortFreezeMs() / 50L)));
    }

    private void resetYStallTracking() {
        lastYChangeTime = System.currentTimeMillis();
    }

    private boolean onBoatOrIceUncertainty() {
        if (player.inVehicle() || isVehicleGraceActive() || hasRideableSupport()) return true;
        return player.uncertaintyHandler != null
                && (player.uncertaintyHandler.isSteppingOnIce
                || player.uncertaintyHandler.lastVehicleSwitch.hasOccurredSince(10)
                || player.isGliding || player.wasGliding);
    }

    private boolean shortFreezeOutOfAir() {
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().shouldBlockMovement()) return true;
        if (player.gamemode != com.github.retrooper.packetevents.protocol.player.GameMode.SURVIVAL
                && player.gamemode != com.github.retrooper.packetevents.protocol.player.GameMode.ADVENTURE) return true;
        if (isExempt()) return true;
        if (onBoatOrIceUncertainty()) return true;
        if (player.packetStateData.knownInput.moving() || player.isSprinting || player.isSneaking) return true;
        return false;
    }

    private void checkVerticalStall() {
        if (!enabled || !yStallEnabled) return;
        long now = System.currentTimeMillis();
        if (now - lastYStallCheck < 50) return;
        lastYStallCheck = now;
        if (player.inVehicle() || isVehicleGraceActive() || hasRideableSupport()) {
            resetYStallTracking();
            resetVerticalFreeze();
            return;
        }
        if (inventoryFreezeContext(now)) {
            resetYStallTracking();
            resetVerticalFreeze();
            return;
        }
        if (Double.isNaN(lastYSeen)) return;
        if (player.onGround || player.lastOnGround) {
            resetYStallTracking();
            resetVerticalFreeze();
            return;
        }
        if (!player.hasGravity || player.gravity <= 0) {
            resetYStallTracking();
            resetVerticalFreeze();
            return;
        }

        long stalled = now - lastYChangeTime;
        long hoverElapsed = hoverStartTime == 0L ? 0L : now - hoverStartTime;
        int staticTicks = staticAirFlagTicks();
        long shortFreezeWindowMs = shortFreezeMs();



        boolean shortFreeze = airTicksWithoutVerticalMove >= staticTicks
                && stalled >= shortFreezeWindowMs
                && player.lastTransReceived > 0L
                && now - player.lastTransReceived <= 1000L;
        boolean longStall = stalled >= yStallMs || hoverElapsed >= yStallMs;
        if (!shortFreeze && !longStall) return;
        if (shortFreeze && shortFreezeOutOfAir()) {
            resetYStallTracking();
            return;
        }
        if (player.packetStateData.lastPacketWasTeleport) {
            resetYStallTracking();
            resetVerticalFreeze();
            return;
        }
        if (player.getSetbackTeleportUtil().shouldBlockMovement()) {
            resetYStallTracking();
            resetVerticalFreeze();
            return;
        }
        if (player.gamemode != com.github.retrooper.packetevents.protocol.player.GameMode.SURVIVAL
                && player.gamemode != com.github.retrooper.packetevents.protocol.player.GameMode.ADVENTURE) {
            resetYStallTracking();
            resetVerticalFreeze();
            return;
        }
        if (isExempt()) {
            resetYStallTracking();
            resetVerticalFreeze();
            return;
        }

        damageCancelUntil = Math.max(damageCancelUntil, now + DAMAGE_CANCEL_MS);
        queueFreezeCorrection(now, shortFreeze);

        if (now - lastFlagTime < flagCooldownMs) return;
        if (recentCombatOrLagGrace(now, now - lastFlyingTime)) return;

        String detail;
        if (shortFreeze) {
            detail = String.format("y-freeze ticks=%d ms=%d y=%.2f",
                    airTicksWithoutVerticalMove, stalled, lastYSeen);
        } else if (hoverElapsed >= yStallMs) {
            detail = String.format("y-hover ms=%d drop=%.2f y=%.2f",
                    hoverElapsed, Math.max(0.0, hoverHighY - lastYSeen), lastYSeen);
        } else {
            detail = "y-stall ms=" + stalled + " y=" + String.format("%.2f", lastYSeen);
        }

        if (debug) {
            LogUtil.info(String.format("[AirStuck] %s %s ticks=%d hover=%dms y=%.2f",
                    player.getName(), detail, airTicksWithoutVerticalMove, hoverElapsed, lastYSeen));
        }

        if (flagAndAlert(detail)) {
            lastFlagTime = now;
        } else {
            lastFlagTime = now;
        }
    }

    private void queueFreezeCorrection(long now) {
        queueFreezeCorrection(now, false);
    }

    private void queueFreezeCorrection(long now, boolean directSetback) {
        if (!canCorrect() || player.platformPlayer == null) return;
        pendingCorrectionAt = Math.max(pendingCorrectionAt, now + DAMAGE_CANCEL_MS + 50L);
        pendingCorrectionY = player.y;
        pendingCorrectionDirect = pendingCorrectionDirect || directSetback;
    }

    private void processPendingFreezeCorrection(long now) {
        if (pendingCorrectionAt <= 0L || now < pendingCorrectionAt) return;
        if (now < damageCancelUntil) {
            pendingCorrectionAt = damageCancelUntil;
            return;
        }
        pendingCorrectionAt = 0L;
        double expectedY = pendingCorrectionY;
        pendingCorrectionY = Double.NaN;
        boolean direct = pendingCorrectionDirect;
        pendingCorrectionDirect = false;
        if (inventoryFreezeContext(now) || !canCorrect() || player.platformPlayer == null) return;
        if (player.onGround || player.lastOnGround) return;
        if (!Double.isNaN(expectedY) && Math.abs(player.y - expectedY) > 0.25D) return;
        if (direct) {
            player.getSetbackTeleportUtil().executeViolationSetback();
            return;
        }
        correctFreeze();
    }

    private void correctFreeze() {
        if (!canCorrect() || player.platformPlayer == null) return;





        double maxDrop = Math.min(64.0, Math.max(16.0, player.y - player.compensatedWorld.getMinHeight() - 2));
        Vector3d landing = findLanding(maxDrop);
        if (landing != null) {
            scheduleDescent(landing, this::canCorrect, () -> {});
            return;
        }



        player.getSetbackTeleportUtil().executeViolationSetback();
    }

    private void checkTimeout() {
        long now = System.currentTimeMillis();
        if (inventoryFreezeContext(now)) {
            lastPositionTime = now;
            lastFlyingTime = now;
            anchorX = Double.NaN;
            resetVerticalFreeze();
            return;
        }
        long elapsed = now - lastPositionTime;
        long noFlyingMs = now - lastFlyingTime;

        long shortAnchorMs = now - lastShortAnchorTime;




        boolean shortAnchorFreeze = !player.onGround && !player.lastOnGround
                && shortAnchorMs >= shortFreezeMs() && shortAnchorMs < maxMs && noFlyingMs <= 250L;

        if (elapsed <= maxMs && noFlyingMs <= maxMs && !shortAnchorFreeze) return;
        if (isExempt()) {
            lastPositionTime = now;
            lastFlyingTime = now;
            anchorX = Double.NaN;
            resetVerticalFreeze();
            return;
        }

        if (now - lastSimTime < 50) return;
        lastSimTime = now;

        boolean canAlert = now - lastFlagTime >= flagCooldownMs;

        if (shortAnchorFreeze) {
            damageCancelUntil = Math.max(damageCancelUntil, now + DAMAGE_CANCEL_MS);
            queueFreezeCorrection(now, true);
            if (!canAlert || recentCombatOrLagGrace(now, noFlyingMs)) return;
            String detail = "no-move ms=" + shortAnchorMs + " y=" + String.format("%.2f", player.y);
            if (debug) {
                LogUtil.info(String.format("[AirStuck] %s %s no-flying=%dms",
                        player.getName(), detail, noFlyingMs));
            }
            if (flagAndAlert(detail)) {
                lastFlagTime = now;
            } else {
                lastFlagTime = now;
            }
            return;
        }

        boolean noFlying = noFlyingMs > maxMs;
        Vector3d landing = findLanding(maxDrop(Math.max(elapsed, noFlyingMs)));

        damageCancelUntil = Math.max(damageCancelUntil, now + DAMAGE_CANCEL_MS);
        queueFreezeCorrection(now);

        if (!canAlert || recentCombatOrLagGrace(now, noFlyingMs)) return;

        if (debug) {
            LogUtil.info(String.format("[AirStuck] %s startY=%.2f landing=%s noFlying=%s",
                    player.getName(), player.y, landing, noFlying));
        }

        double dropDistance = landing == null ? Double.NaN : player.y - landing.getY();
        String detail = landing == null
                ? "ms=" + Math.max(elapsed, noFlyingMs) + " y=" + String.format("%.1f", player.y) + " landing=unknown" + (noFlying ? " no-flying" : "")
                : "ms=" + Math.max(elapsed, noFlyingMs) + " y=" + String.format("%.1f", landing.getY()) + " drop=" + String.format("%.1f", dropDistance) + (noFlying ? " no-flying" : "");
        if (flagAndAlert(detail)) {
            lastFlagTime = now;
        } else {
            lastFlagTime = now;
        }
    }

    private boolean canCorrect() {
        return enabled && shouldModifyPackets() && !isNoSetbackPermission() && !isExempt();
    }

    private boolean isExempt() {
        boolean uncertaintyExempt = player.uncertaintyHandler != null && (
                player.uncertaintyHandler.lastVehicleSwitch.hasOccurredSince(10)
                        || player.uncertaintyHandler.influencedByBouncyBlock()
                        || player.uncertaintyHandler.isSteppingOnSlime
                        || player.uncertaintyHandler.wasSteppingOnSlime
                        || player.uncertaintyHandler.isSteppingOnHoney
                        || player.uncertaintyHandler.isSteppingOnIce);
        return player.inVehicle() || isVehicleGraceActive()
                || uncertaintyExempt
                || (player.predictedVelocity != null && (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident()))
                || player.firstBreadKB != null || player.firstBreadExplosion != null
                || player.isFlying || player.isClimbing
                || player.riptideSpinAttackTicks > 0 || player.isRiptidePose
                || player.isGliding || player.wasGliding || isGlidingGraceActive() || player.isInBed
                || !player.hasGravity || player.gravity <= 0
                || (player.gamemode != com.github.retrooper.packetevents.protocol.player.GameMode.SURVIVAL
                && player.gamemode != com.github.retrooper.packetevents.protocol.player.GameMode.ADVENTURE)
                || hasGroundSupport() || hasRideableSupport() || !hasAcknowledgedPlayerChunks()
                || hasHardEntityNearby() || isInStuckSpeed()
                || player.powderSnowFrozenTicks > 0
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
        if (player.compensatedEntities == null || player.compensatedEntities.entityMap == null
                || player.compensatedEntities.entityMap.isEmpty()) return false;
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

        scheduleDescentStep(world, start, toleranceSquared, blocks, landing, shouldCorrect, onFallDistanceReset, 0);
    }

    private void scheduleDescentStep(PlatformWorld world, Vector3d expected, double toleranceSquared,
                                     Map<Vector3i, Integer> blocks, Vector3d landing,
                                     BooleanSupplier shouldCorrect, Runnable onFallDistanceReset, int step) {
        var platformPlayer = player.platformPlayer;
        if (platformPlayer == null) return;

        GrimAPI.INSTANCE.getScheduler().getEntityScheduler().execute(
                platformPlayer, GrimAPI.INSTANCE.getGrimPlugin(), () -> {
                    if (!shouldCorrect.getAsBoolean() || platformPlayer.isDead() || platformPlayer.isFlying() || platformPlayer.getVehicle() != null
                            || !world.equals(platformPlayer.getWorld())
                            || expected.distanceSquared(platformPlayer.getPosition()) > toleranceSquared
                            || !matchesBlocks(world, blocks)) return;

                    Vector3d current = platformPlayer.getPosition();
                    double remaining = current.y - landing.y;
                    if (remaining <= 0.05) {
                        platformPlayer.resetFallDistance();
                        onFallDistanceReset.run();
                        platformPlayer.teleportAsync(new Location(world, landing.x, landing.y, landing.z, player.yaw, player.pitch));
                        return;
                    }


                    double stepDown = Math.min(remaining, Math.max(0.35, Math.min(1.25, remaining / 4.0)));
                    double nextY = current.y - stepDown;
                    if (nextY < landing.y) nextY = landing.y;
                    Vector3d next = new Vector3d(landing.x, nextY, landing.z);
                    platformPlayer.teleportAsync(new Location(world, next.x, next.y, next.z, player.yaw, player.pitch));

                    if (nextY > landing.y + 0.05 && step < 40) {
                        scheduleDescentStep(world, next, toleranceSquared, blocks, landing, shouldCorrect, onFallDistanceReset, step + 1);
                    } else {
                        platformPlayer.resetFallDistance();
                        onFallDistanceReset.run();
                    }
                }, null, step == 0 ? 0 : 1);
    }

    @Nullable Vector3d findLanding(double maxDrop) {
        return findDescent(maxDrop, true);
    }

    private @Nullable Vector3d findDescent(double maxDrop, boolean requireLanding) {
        maxDrop = Math.min(maxDrop, player.y - player.compensatedWorld.getMinHeight() - 2);
        if (!Double.isFinite(maxDrop) || maxDrop <= 0) return null;

        SimpleCollisionBox startBox = GetBoundingBox.getPlayerBoundingBox(player, player.x, player.y, player.z);
        VectorData predicted = player.predictedVelocity;
        boolean jumping = predicted != null && predicted.isJump();
        Vector3dm movement = player.actualMovement;
        double velX = jumping ? predicted.vector.getX() : movement != null ? movement.getX() : 0.0D;
        double velY = movement != null ? Math.min(0.0, movement.getY()) : 0.0D;
        double velZ = jumping ? predicted.vector.getZ() : movement != null ? movement.getZ() : 0.0D;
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
