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

import java.util.StringJoiner;

@CheckData(name = "InventoryD", setback = 1, decay = 0.25)
public class InventoryD extends InventoryCheck implements PostPredictionListener {
    private int horseJumpVerbose;
    private double buffer;
    private long lastJumpTime;
    private long inventoryOpenTime;
    private boolean wasInventoryOpen;
    private long openGraceMs = 300L;
    private long jumpGraceMs = 500L;
    private double groundMoveThreshold = 0.2D;
    private double airMoveThreshold = 0.28D;
    private double groundBufferThreshold = 5.0D;
    private double airBufferThreshold = 10.0D;
    private double worldBorderMargin = 1.0D;

    public InventoryD(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(ConfigManager config) {
        openGraceMs = config.getLongElse("InventoryD.open-grace-ms", 300L);
        jumpGraceMs = config.getLongElse("InventoryD.jump-grace-ms", 500L);
        groundMoveThreshold = config.getDoubleElse("InventoryD.ground-move-threshold", 0.2D);
        airMoveThreshold = config.getDoubleElse("InventoryD.air-move-threshold", 0.28D);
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
        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            long now = System.currentTimeMillis();
            boolean recentClick = now - player.lastInventoryClickAt <= 100L;
            if (recentClick && buffer > 1.0) {
                if (flagAndAlert("close-moving")) {
                    if (!isNoSetbackPermission()) closeInventory();
                }
                buffer = 0;
            }
            wasInventoryOpen = false;
        }
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;

        long now = System.currentTimeMillis();
        boolean inventoryContext = player.hasInventoryOpen || player.isInventoryInteractionRecent(150);

        if (!inventoryContext) {
            wasInventoryOpen = false;
            horseJumpVerbose = 0;
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }

        if (!wasInventoryOpen) {
            inventoryOpenTime = player.hasInventoryOpen ? player.lastInventoryOpen : (player.lastInventoryClickAt > 0 ? player.lastInventoryClickAt : now);
            wasInventoryOpen = true;
        }

        if (predictionComplete.getData().isTeleport() ||
                player.getSetbackTeleportUtil().blockOffsets ||
                player.packetStateData.lastPacketWasTeleport ||
                player.packetStateData.isSlowedByUsingItem() ||
                player.wasTouchingWater || player.wasTouchingLava ||
                player.isFlying || player.wasFlying || player.isGliding || player.wasGliding || player.isSwimming || player.isClimbing ||
                player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident() ||
                player.firstBreadKB != null || player.firstBreadExplosion != null ||
                player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(10) ||
                player.uncertaintyHandler.influencedByBouncyBlock() ||
                isPushUncertain() ||
                player.checkManager.get(PacketWorldBorder.class).isNearBorder(player.x, player.z, worldBorderMargin) ||
                now - player.lastBlockPlaceUseItem < 80L ||
                now - player.joinTime < 3000) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        if (now - inventoryOpenTime < openGraceMs) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        boolean airborne = !player.onGround || !player.lastOnGround;
        if (player.predictedVelocity.isJump() && player.lastOnGround) {
            lastJumpTime = now;
        }
        if (airborne && now - lastJumpTime < jumpGraceMs) {
            buffer = Math.max(0, buffer - 0.1);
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

        if (!isMoving && !isJumping) {
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }

        buffer++;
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
