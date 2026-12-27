package ac.grim.grimac.checks.impl.movement;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.item.type.ItemType;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.InteractionHand;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUseItem;
import org.jetbrains.annotations.NotNull;

@CheckData(name = "LagAbuse", stableKey = "grim.movement.lag_abuse", description = "Detected repeated pulse blink lag gaps, pingspike/FakeLag bursts and wind-charge boost abuse", experimental = true, setback = 0)
public class LagAbuse extends Check implements PacketReceiveListener {
    private long lastFlyingMs = -1L;
    private int pulses;
    private long windowStartMs;
    private long lastPulseMs;
    private boolean pendingPulse;
    private long pendingGap;
    private int burstMoves;

    private int windChargeBurst;
    private long firstWindChargeMs;
    private long lastWindChargeBoostAt;

    private boolean blinkPending;
    private long blinkGap;
    private long blinkStartMs;
    private int blinkPackets;
    private double blinkDistance;
    private int blinkSkew;
    private long lastBlinkGap;
    private long lastBlinkStart;
    private long lastBlinkNoSkewInterval;
    private int blinkNoSkewStreak;
    private long lastBlinkNoSkewFlagAt;
    private int blinkPulses;
    private long blinkWindowStart;
    private long lastBlinkFlagAt;

    private double lastFlyingX;
    private double lastFlyingZ;
    private long lastRegularGap;
    private long lastRegularStart;
    private long lastInterval;
    private long lastRegularFlagAt;
    private int regularStreak;
    private int regularBeforeAttack;
    private long serverStallUntil;
    private long lastServerStallCheck;

    private double boostThreshold = 1.2D;
    private long burstWindowMs = 800L;
    private long boostWindowMs = 1000L;
    private int windChargesNeeded = 3;
    private long blinkMinGapMs = 100L;
    private long blinkMaxGapMs = 1500L;
    private int blinkMinPackets = 4;
    private double blinkMinDistance = 0.6D;
    private int blinkMinSkew = 3;
    private int blinkPulsesNeeded = 3;

    public LagAbuse(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(@NotNull ConfigManager config) {
        boostThreshold = config.getDoubleElse("LagAbuse.wind-charge-boost-threshold", 1.2D);
        burstWindowMs = config.getLongElse("LagAbuse.wind-charge-burst-window-ms", 800L);
        boostWindowMs = config.getLongElse("LagAbuse.wind-charge-boost-window-ms", 1000L);
        windChargesNeeded = config.getIntElse("LagAbuse.wind-charges-needed", 3);
        blinkMinGapMs = config.getLongElse("LagAbuse.blink-min-gap-ms", 100L);
        blinkMaxGapMs = config.getLongElse("LagAbuse.blink-max-gap-ms", 1500L);
        blinkMinPackets = config.getIntElse("LagAbuse.blink-min-packets", 4);
        blinkMinDistance = config.getDoubleElse("LagAbuse.blink-min-distance", 0.6D);
        blinkMinSkew = config.getIntElse("LagAbuse.blink-min-skew", 3);
        blinkPulsesNeeded = config.getIntElse("LagAbuse.blink-pulses-needed", 3);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.USE_ITEM) {
            trackWindCharge(event);
            return;
        }
        if (!WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) return;

        long now = System.currentTimeMillis();
        if (lastFlyingMs < 0L) {
            lastFlyingMs = now;
            lastFlyingX = player.x;
            lastFlyingZ = player.z;
            return;
        }

        long gap = now - lastFlyingMs;
        lastFlyingMs = now;

        if (player.packetStateData.lastPacketWasTeleport
                || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate
                || player.inVehicle()
                || player.compensatedEntities.self.isDead
                || player.isFlying
                || player.gamemode == com.github.retrooper.packetevents.protocol.player.GameMode.SPECTATOR
                || !player.getSetbackTeleportUtil().hasAcceptedSpawnTeleport
                || player.getSetbackTeleportUtil().insideUnloadedChunk()
                || player.getSetbackTeleportUtil().blockOffsets
                || now - player.joinTime < 8000L) {
            resetWindow();
            return;
        }

        checkWindChargeBoost(now, gap);
        checkBlink(now, gap);
        checkRegularLag(now, gap);

        if (gap >= 200L && gap <= 1500L) {
            if (now - player.lastTransactionReceived.get() <= 5000L) {
                pendingPulse = true;
                pendingGap = gap;
                burstMoves = 0;
            }
            return;
        }

        if (gap < 100L) {
            if (pendingPulse) {
                boolean moved = (player.x - player.lastX) * (player.x - player.lastX) + (player.z - player.lastZ) * (player.z - player.lastZ) > 0.0001;
                if (moved) burstMoves++;
                if (burstMoves >= 3) {
                    pendingPulse = false;
                    if (windowStartMs == 0L || now - windowStartMs > 25000L) {
                        windowStartMs = now;
                        pulses = 0;
                    }
                    if (now - lastPulseMs >= 250L) {
                        pulses++;
                        lastPulseMs = now;
                        if (pulses >= 5 && flagAndAlert("pulses=" + pulses + " gap=" + pendingGap + "ms burst=" + burstMoves)) {
                            pulses = 2;
                            windowStartMs = now;
                        }
                    }
                }
            }
            if (pulses > 0 && now - lastPulseMs > 8000L) {
                pulses = Math.max(0, pulses - 1);
            }
            return;
        }

        pendingPulse = false;
        burstMoves = 0;
    }

    private boolean serverStallActive(long now) {
        if (now < serverStallUntil) return true;
        if (now - lastServerStallCheck < 200L) return false;
        lastServerStallCheck = now;
        long ping = player.getTransactionPing();
        long rtt = player.getKeepAlivePing();
        boolean serverLag = ac.grim.grimac.GrimAPI.INSTANCE.getPlatformServer().getTPS() < 18.5;
        boolean networkStall = ping > 250L || (rtt > 0L && rtt > 250L);
        if (serverLag || networkStall) serverStallUntil = now + 1500L;
        return serverLag || networkStall;
    }

    private void checkBlink(long now, long gap) {
        if (serverStallActive(now)) return;
        if (player.packetStateData.lastPacketWasTeleport) {
            blinkPending = false;
            blinkPackets = 0;
            blinkDistance = 0.0D;
            return;
        }

        int skew = player.lastTransactionSent.get() - player.lastTransactionReceived.get();

        if (gap >= blinkMinGapMs && gap <= blinkMaxGapMs
                && (skew >= blinkMinSkew || gap >= 200L)) {
            blinkPending = true;
            blinkGap = gap;
            blinkStartMs = now;
            blinkPackets = 0;
            blinkDistance = 0.0D;
            blinkSkew = skew;
            return;
        }

        if (!blinkPending) return;
        if (now - blinkStartMs > 120L) {
            blinkPending = false;
            blinkPackets = 0;
            blinkDistance = 0.0D;
            return;
        }

        double dx = player.x - lastFlyingX;
        double dz = player.z - lastFlyingZ;
        blinkDistance += Math.hypot(dx, dz);
        blinkPackets++;
        lastFlyingX = player.x;
        lastFlyingZ = player.z;

        if (blinkPackets >= blinkMinPackets && blinkDistance >= blinkMinDistance) {
            blinkPending = false;
            if (skew < blinkMinSkew) {
                long interval = lastBlinkStart > 0L ? blinkStartMs - lastBlinkStart : 0L;
                boolean steadyDuration = lastBlinkGap > 0L && Math.abs(blinkGap - lastBlinkGap) <= 50L;
                boolean steadyInterval = interval > 0L && interval <= 2000L
                        && lastBlinkNoSkewInterval > 0L && Math.abs(interval - lastBlinkNoSkewInterval) <= 80L;
                blinkNoSkewStreak = steadyDuration && steadyInterval ? blinkNoSkewStreak + 1 : 0;
                lastBlinkGap = blinkGap;
                lastBlinkStart = blinkStartMs;
                lastBlinkNoSkewInterval = interval;
                if (blinkNoSkewStreak >= 2 && now - lastBlinkNoSkewFlagAt >= 4000L
                        && flagAndAlert("blink/no-skew pulses=" + (blinkNoSkewStreak + 1)
                        + " gap=" + blinkGap + "ms interval=" + interval + "ms"
                        + " burst=" + blinkPackets + " dist=" + String.format(java.util.Locale.ROOT, "%.2f", blinkDistance))) {
                    lastBlinkNoSkewFlagAt = now;
                    blinkNoSkewStreak = 0;
                }
            }
            if (blinkWindowStart == 0L || now - blinkWindowStart > 5000L) {
                blinkWindowStart = now;
                blinkPulses = 0;
            }
            blinkPulses++;
            if (blinkPulses >= blinkPulsesNeeded && now - lastBlinkFlagAt >= 2000L
                    && flagAndAlert("blink/pingspike pulses=" + blinkPulses + " gap=" + blinkGap + "ms"
                    + " burst=" + blinkPackets + " dist=" + String.format(java.util.Locale.ROOT, "%.2f", blinkDistance)
                    + " skew=" + blinkSkew)) {
                lastBlinkFlagAt = now;
                blinkPulses = 0;
                blinkWindowStart = now;
            }
            blinkPackets = 0;
            blinkDistance = 0.0D;
        }
    }

    private void checkRegularLag(long now, long gap) {
        if (serverStallActive(now)) return;
        if (gap < blinkMinGapMs || gap > blinkMaxGapMs) return;
        int skew = player.lastTransactionSent.get() - player.lastTransactionReceived.get();

        long interval = lastRegularStart > 0L ? now - lastRegularStart : 0L;
        boolean sameDuration = lastRegularGap > 0L && Math.abs(gap - lastRegularGap) <= 25L;
        boolean steadyInterval = lastInterval > 0L && interval > 0L
                && Math.abs(interval - lastInterval) <= 40L;
        boolean attackFollows = player.lastAttackTime > 0L
                && player.lastAttackTime - now >= -400L && player.lastAttackTime - now <= 150L;
        if (skew < blinkMinSkew && !(attackFollows && gap >= 200L)) {
            regularStreak = 0;
            regularBeforeAttack = 0;
            lastRegularGap = gap;
            lastRegularStart = now;
            lastInterval = interval;
            return;
        }

        if (sameDuration && steadyInterval) {
            regularStreak++;
        } else {
            regularStreak = sameDuration ? 1 : 0;
        }
        if (player.lastAttackTime == 0L || now - player.lastAttackTime > 3000L) {
            regularBeforeAttack = 0;
        }
        lastInterval = interval;
        lastRegularGap = gap;
        lastRegularStart = now;

        // Synthetic stall ending right before an attack (PingSpike pulse mode).
        long untilAttack = player.lastAttackTime - now;
        if (untilAttack >= -400L && untilAttack <= 150L) regularBeforeAttack++;

        if (regularStreak >= 3 || (skew >= blinkMinSkew && regularBeforeAttack >= 4 && gap >= 200L)) {
            if (now - lastRegularFlagAt >= 3000L && flagAndAlert("regular-lag streak=" + regularStreak
                    + " gap=" + gap + "ms interval=" + interval + "ms beforeAttack=" + regularBeforeAttack
                    + " skew=" + skew)) {
                lastRegularFlagAt = now;
                regularStreak = 0;
                regularBeforeAttack = 0;
            }
        }
    }

    private void trackWindCharge(PacketReceiveEvent event) {
        if (player.compensatedEntities.self == null || player.compensatedEntities.self.isDead) return;
        if (player.gamemode == com.github.retrooper.packetevents.protocol.player.GameMode.CREATIVE
                || player.gamemode == com.github.retrooper.packetevents.protocol.player.GameMode.SPECTATOR) return;
        if (player.isFlying || player.inVehicle() || player.isGliding || player.wasGliding) return;
        if (player.wasTouchingWater || player.wasTouchingLava || player.isSwimming || player.isClimbing) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;

        WrapperPlayClientUseItem use = new WrapperPlayClientUseItem(event);
        ItemType type = use.getHand() == InteractionHand.OFF_HAND
                ? player.inventory.getOffHand().getType()
                : player.inventory.getHeldItem().getType();
        if (type != ItemTypes.WIND_CHARGE) return;

        // The boost-abuse clients aim almost straight down (pitch ~86-87) to launch themselves upward.
        // A legit wind-charge jump looks forward/up and never needs 3 charges stacked into one lag gap.
        if (player.pitch < 80.0F) return;

        long now = System.currentTimeMillis();
        if (firstWindChargeMs == 0L || now - firstWindChargeMs > burstWindowMs) {
            firstWindChargeMs = now;
            windChargeBurst = 0;
        }
        windChargeBurst++;
    }

    private void checkWindChargeBoost(long now, long gap) {
        if (windChargeBurst <= 0 || firstWindChargeMs == 0L) return;
        if (now - firstWindChargeMs > burstWindowMs) {
            windChargeBurst = 0;
            firstWindChargeMs = 0L;
            return;
        }
        if (windChargeBurst < windChargesNeeded) return;
        if (lastWindChargeBoostAt > 0L && now - lastWindChargeBoostAt < 3000L) return;

        // Must coincide with an artificial 200-1500ms flying gap: this is the FP guard.
        // A legit wind-charge combo never needs a stalled, desynced flying stream.
        boolean lagPulse = pendingPulse || (gap >= 200L && gap <= 1500L);
        // FP guard: an artificial flying gap is REQUIRED. A legit wind-charge combo has no stall.
        if (!lagPulse) return;
        if (serverStallActive(now)) return;
        if (player.lastTransactionReceived.get() <= 0L
                || now - player.lastTransactionReceived.get() > 5000L) return;

        if (player.onGround || player.lastOnGround) return;
        double motionY = player.actualMovement == null ? 0.0D : player.actualMovement.getY();
        if (motionY <= boostThreshold) return;

        if (flagAndAlert("wind-charge-boost charges=" + windChargeBurst
                + " motionY=" + String.format(java.util.Locale.ROOT, "%.2f", motionY)
                + " pitch=" + String.format(java.util.Locale.ROOT, "%.1f", player.pitch)
                + " gap=" + (gap >= 200L ? gap : pendingGap) + "ms")) {
            lastWindChargeBoostAt = now;
            windChargeBurst = 0;
            firstWindChargeMs = 0L;
            if (shouldModifyPackets() && !isNoSetbackPermission()) {
                windChargeBurst = 0;
                firstWindChargeMs = 0L;
            }
        }
    }

    private void resetWindow() {
        pulses = 0;
        windowStartMs = 0L;
        lastPulseMs = 0L;
        pendingPulse = false;
        pendingGap = 0L;
        burstMoves = 0;
        windChargeBurst = 0;
        firstWindChargeMs = 0L;
        blinkPending = false;
        blinkPackets = 0;
        blinkDistance = 0.0D;
        blinkPulses = 0;
        blinkWindowStart = 0L;
        lastBlinkGap = 0L;
        lastBlinkStart = 0L;
        lastBlinkNoSkewInterval = 0L;
        blinkNoSkewStreak = 0;
        lastRegularGap = 0L;
        lastRegularStart = 0L;
        lastInterval = 0L;
        regularStreak = 0;
        regularBeforeAttack = 0;
    }
}
