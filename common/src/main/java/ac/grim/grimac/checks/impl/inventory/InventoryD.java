package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.checks.type.PostPredictionListener;
import ac.grim.grimac.events.packets.PacketWorldBorder;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import ac.grim.grimac.utils.data.VehicleData;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;

import java.util.StringJoiner;

@CheckData(name = "InventoryD", stableKey = "grim.inventory.open_move", setback = 1, decay = 0.25)
public class InventoryD extends InventoryCheck implements PostPredictionListener {
    private int horseJumpVerbose;
    private double buffer;
    private long lastJumpTime;
    private long inventoryOpenTime;
    private boolean wasInventoryOpen;
    private long lastOffhandSwapAt;
    private long openGraceMs = 300L;
    private long jumpGraceMs = 500L;
    private double groundMoveThreshold = 0.05D;
    private double airMoveThreshold = 0.12D;
    private double groundBufferThreshold = 5.0D;
    private double airBufferThreshold = 10.0D;
    private double worldBorderMargin = 1.0D;
    private final long[] movingCloseAt = new long[12];
    private int movingCloseIndex;
    private int movingCloseCount;
    private int openMoveTicks;

    public InventoryD(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(ConfigManager config) {
        openGraceMs = config.getLongElse("InventoryD.open-grace-ms", 300L);
        jumpGraceMs = config.getLongElse("InventoryD.jump-grace-ms", 500L);
        groundMoveThreshold = config.getDoubleElse("InventoryD.ground-move-threshold", 0.05D);
        airMoveThreshold = config.getDoubleElse("InventoryD.air-move-threshold", 0.12D);
        groundBufferThreshold = config.getDoubleElse("InventoryD.ground-buffer", 5.0D);
        airBufferThreshold = config.getDoubleElse("InventoryD.air-buffer", 10.0D);
        worldBorderMargin = config.getDoubleElse("InventoryD.world-border-margin", 1.0D);
        if (openGraceMs < 0L) openGraceMs = 0L;
        if (openGraceMs > 1000L) openGraceMs = 1000L;
        if (jumpGraceMs < 0L) jumpGraceMs = 0L;
        if (jumpGraceMs > 1000L) jumpGraceMs = 1000L;
        if (groundMoveThreshold < 0.05D) groundMoveThreshold = 0.05D;
        if (airMoveThreshold < 0.05D) airMoveThreshold = 0.05D;
        if (groundBufferThreshold < 1.0D) groundBufferThreshold = 1.0D;
        if (airBufferThreshold < 1.0D) airBufferThreshold = 1.0D;
        if (worldBorderMargin < 0.0D) worldBorderMargin = 0.0D;
        if (worldBorderMargin > 8.0D) worldBorderMargin = 8.0D;
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (event.getPacketType() == PacketType.Play.Client.PLAYER_DIGGING) {
            WrapperPlayClientPlayerDigging dig = new WrapperPlayClientPlayerDigging(event);
            if (dig.getAction() == DiggingAction.SWAP_ITEM_WITH_OFFHAND) {
                lastOffhandSwapAt = System.currentTimeMillis();
            }
        }
        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            WrapperPlayClientCloseWindow close = new WrapperPlayClientCloseWindow(event);
            if (!isRealClose(close.getWindowId())) return;
            long now = System.currentTimeMillis();
            boolean recentClick = player.recentInventoryClick(100L);
            double horizontal = Math.hypot(player.x - player.lastX, player.z - player.lastZ);
            boolean openMoveConfirmed = openMoveTicks >= 2;
            boolean recentOffhandSwap = lastOffhandSwapAt > 0L && now - lastOffhandSwapAt <= 300L;
            boolean quickCycle = singleQuickOpenClickClose(now);
            if (quickCycle) {
                buffer = Math.max(0, buffer - 0.5);
                openMoveTicks = 0;
            }
            boolean movingClose = recentClick && horizontal > groundMoveThreshold
                    && openMoveConfirmed && !recentOffhandSwap && !quickCycle && !isPushUncertain();
            if (movingClose) {
                movingCloseAt[movingCloseIndex] = now;
                movingCloseIndex = (movingCloseIndex + 1) % movingCloseAt.length;
                if (movingCloseCount < movingCloseAt.length) movingCloseCount++;
                int recentCycles = 0;
                long earliest = Long.MAX_VALUE;
                for (int i = 0; i < movingCloseCount; i++) {
                    if (now - movingCloseAt[i] <= 15000L) {
                        recentCycles++;
                        if (movingCloseAt[i] < earliest) earliest = movingCloseAt[i];
                    }
                }
                long span = recentCycles > 0 ? now - earliest : 0L;
                boolean rapidCycles = recentCycles >= 6
                        && span <= 4000L
                        && span <= 1000L * (recentCycles - 1);
                boolean periodicCycles = recentCycles >= 8
                        && span <= 15000L
                        && span <= 2000L * (recentCycles - 1);
                if ((rapidCycles || periodicCycles)
                        && flagAndAlert("close-moving-cycles cycles=" + recentCycles + " span=" + span
                        + (periodicCycles && !rapidCycles ? " periodic" : " rapid"))) {
                    player.blockInventoryInteractions();
                    movingCloseCount = 0;
                    buffer = 0;
                }
            }
            if (recentClick && buffer > 6.0D && !quickCycle && !isPushUncertain()) {
                if (flagAndAlert("close-moving")) {
                    player.blockInventoryInteractions();
                }
                buffer = 0;
            }
            if (!inventoryCycleSuspicious(now)) {
                buffer = 0;
                openMoveTicks = 0;
                wasInventoryOpen = false;
            }
        }
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;

        long now = System.currentTimeMillis();
        boolean pendingClose = inventoryClosePending();
        boolean suspiciousCycle = inventoryCycleSuspicious(now);
        boolean inventoryContext = suspiciousCycle
                || (inventoryContextActive() && !pendingClose);

        if (!inventoryContext) {
            wasInventoryOpen = false;
            horseJumpVerbose = 0;
            buffer = Math.max(0, buffer - (pendingClose ? 0.1 : 0.25));
            reward();
            return;
        }

        if (!wasInventoryOpen) {
            inventoryOpenTime = effectiveInventoryOpenTime(now);
            openMoveTicks = 0;
            wasInventoryOpen = true;
        }

        if (predictionComplete.getData().isTeleport() ||
                player.getSetbackTeleportUtil().blockOffsets ||
                player.packetStateData.lastPacketWasTeleport ||
                player.wasTouchingWater || player.wasTouchingLava ||
                player.isFlying || player.wasFlying || player.isGliding || player.wasGliding || player.isSwimming || player.isClimbing ||
                player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident() ||
                player.firstBreadKB != null || player.firstBreadExplosion != null ||
                player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(10) ||
                player.uncertaintyHandler.influencedByBouncyBlock() ||
                player.uncertaintyHandler.isSteppingOnSlime ||
                player.uncertaintyHandler.wasSteppingOnSlime ||
                player.uncertaintyHandler.isSteppingOnHoney ||
                player.uncertaintyHandler.isSteppingOnIce ||
                isPushUncertain() ||
                player.checkManager.get(PacketWorldBorder.class).isNearBorder(player.x, player.z, worldBorderMargin) ||
                (now - player.lastBlockPlaceUseItem < 80L && !player.recentInventoryClick(150L)) ||
                now - player.joinTime < 3000) {
            buffer = decayOnExempt(buffer, 0.25D);
            return;
        }

        if (now - inventoryOpenTime < openGraceMs) {
            buffer = decayOnExempt(buffer, 0.25D);
            return;
        }
        if (lastOffhandSwapAt > 0L && now - lastOffhandSwapAt <= 300L) {
            buffer = decayOnExempt(buffer, 0.25D);
            return;
        }
        if (singleQuickOpenClickClose(now)) {
            buffer = Math.max(0, buffer - 0.5);
            openMoveTicks = 0;
            return;
        }
        if (player.getTransactionPing() > 250L) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        boolean airborne = !player.onGround || !player.lastOnGround;
        if (player.predictedVelocity.isJump() && player.lastOnGround) {
            lastJumpTime = now;
        }
        if (airborne && now - lastJumpTime < jumpGraceMs) {
            buffer = decayOnExempt(buffer, 0.1D);
            return;
        }

        boolean inVehicle = player.inVehicle();
        boolean isJumping;
        boolean isMoving;

        if (inVehicle) {
            VehicleData vehicle = player.vehicleData;
            isJumping = !vehicle.pendingJumps.isEmpty() && horseJumpVerbose++ >= 1;
            isMoving = vehicle.nextVehicleForward != 0 || vehicle.nextVehicleHorizontal != 0;
        } else {
            double dx = player.x - player.lastX;
            double dz = player.z - player.lastZ;
            isJumping = false;
            isMoving = Math.hypot(dx, dz) > (airborne ? airMoveThreshold : groundMoveThreshold);
        }

        double moveHorizontal = Math.hypot(player.x - player.lastX, player.z - player.lastZ);
        if (!inVehicle && slowedMovementExempt(moveHorizontal)) {
            buffer = decayOnExempt(buffer, 0.25D);
            return;
        }

        if (!isMoving && !isJumping) {
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }

        buffer++;
        if (openMoveTicks < 20) openMoveTicks++;
        if (buffer > (airborne ? airBufferThreshold : groundBufferThreshold) && flag()) {
            if (!isNoSetbackPermission())
                closeInventory();

            StringJoiner joiner = new StringJoiner(" ");
            if (isMoving) joiner.add("moving");
            if (isJumping) joiner.add("jumping");
            if (inVehicle) joiner.add("inVehicle");
            alert(joiner.toString());
        }
    }
}
