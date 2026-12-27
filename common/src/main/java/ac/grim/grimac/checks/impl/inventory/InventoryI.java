package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.checks.type.PostPredictionListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClientStatus;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;

import java.util.StringJoiner;

@CheckData(name = "InventoryI", setback = 1, decay = 0.25, description = "Moved while player inventory was open", experimental = true)
public class InventoryI extends InventoryCheck implements PostPredictionListener {
    private boolean clientInventoryOpen;
    private double buffer;
    private long lastJumpTime;
    private long inventoryOpenTime;
    private long lastOpenAt;
    private long lastOffhandSwapAt;
    private boolean wasInventoryOpen;

    public InventoryI(GrimPlayer player) {
        super(player);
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
        if (!player.inventoryContextActive() && !player.hasInventoryOpen) {
            clientInventoryOpen = false;
            buffer = 0;
            wasInventoryOpen = false;
        }
        if (event.getPacketType() == PacketType.Play.Client.CLIENT_STATUS) {
            WrapperPlayClientClientStatus status = new WrapperPlayClientClientStatus(event);
            if (status.getAction() == WrapperPlayClientClientStatus.Action.OPEN_INVENTORY_ACHIEVEMENT) {
                if (!clientInventoryOpen) lastOpenAt = System.currentTimeMillis();
                clientInventoryOpen = true;
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
            if (isKnownWindow(click.getWindowId()) && isPlayerInventoryWindow(click.getWindowId())
                    && player.inventory.acceptsClicks(click.getWindowId())
                    && click.getWindowClickType() != WrapperPlayClientClickWindow.WindowClickType.UNKNOWN
                    && click.getSlot() >= -999
                    && click.getSlot() < player.inventory.menu.getSlots().size()) {
                long now = System.currentTimeMillis();
                if (!clientInventoryOpen) lastOpenAt = now;
                clientInventoryOpen = true;

                if (now - player.joinTime >= 5000L && !player.packetStateData.lastPacketWasTeleport
                        && !player.getSetbackTeleportUtil().blockOffsets
                        && player.gamemode != GameMode.CREATIVE && player.gamemode != GameMode.SPECTATOR
                        && !player.inVehicle() && !player.isInBed && player.compensatedEntities.self != null
                        && !player.compensatedEntities.self.isDead
                        && !player.wasTouchingWater && !player.wasTouchingLava
                        && !player.isFlying && !player.wasFlying && !player.isGliding && !player.wasGliding
                        && !player.isSwimming && !player.isClimbing
                        && !player.predictedVelocity.isKnockback() && !player.predictedVelocity.isExplosion()
                        && !player.predictedVelocity.isTrident() && player.firstBreadKB == null
                        && player.firstBreadExplosion == null
                        && !player.uncertaintyHandler.influencedByBouncyBlock()
                        && !player.uncertaintyHandler.isSteppingOnSlime
                        && !player.uncertaintyHandler.wasSteppingOnSlime
                        && !player.uncertaintyHandler.isSteppingOnHoney
                        && !player.uncertaintyHandler.isSteppingOnIce
                        && !isPushUncertain()) {
                    boolean airborne = !player.onGround || !player.lastOnGround;
                    double horizontal = Math.hypot(player.x - player.lastX, player.z - player.lastZ);
                    if (horizontal > (airborne ? 0.12 : 0.05) && now - lastOpenAt >= 250L
                            && !(lastOffhandSwapAt > 0L && now - lastOffhandSwapAt <= 300L)
                            && !singleQuickOpenClickClose(now)) {
                        buffer++;
                        if (buffer > 10 && flagAndAlert("click-moving horizontal=" + String.format(java.util.Locale.ROOT, "%.3f", horizontal))) {
                            if (shouldModifyPackets()) {
                                event.setCancelled(true);
                                player.onPacketCancel();
                                player.inventory.needResend = true;
                            }
                            if (!isNoSetbackPermission()) closeInventory();
                        }
                    } else {
                        buffer = Math.max(0, buffer - 0.35);
                    }
                }
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            WrapperPlayClientCloseWindow close = new WrapperPlayClientCloseWindow(event);
            if (isSyntheticClose() || !isRealClose(close.getWindowId())) return;
            if (player.inventory.isPlayerInventoryWindow(close.getWindowId())) {
                clientInventoryOpen = false;
                buffer = 0;
                wasInventoryOpen = false;
            }
        }
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;

        long now = System.currentTimeMillis();
        if (!clientInventoryOpen || inventoryClosePending()
                || player.inventory.openWindowID != 0 || player.inventory.serverOpenWindowID != 0
                || !player.hasInventoryOpen) {
            clientInventoryOpen = false;
            wasInventoryOpen = false;
            buffer = Math.max(0, buffer - (player.recentInventoryClick(150L) ? 0.05 : 0.25));
            reward();
            return;
        }

        if (!wasInventoryOpen) {
            inventoryOpenTime = effectiveInventoryOpenTime(now);
            wasInventoryOpen = true;
        }

        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return;
        if (predictionComplete.getData().isTeleport() || player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (player.serverOpenedInventoryThisTick) return;
        if (System.currentTimeMillis() - player.joinTime < 5000) return;
        if (player.wasTouchingWater || player.wasTouchingLava) return;
        if (player.isFlying || player.wasFlying || player.isGliding || player.wasGliding || player.isSwimming || player.isClimbing) return;
        if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident() || player.firstBreadKB != null || player.firstBreadExplosion != null) return;
        if (player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(10)) return;
        if (player.uncertaintyHandler.influencedByBouncyBlock()) return;
        if (player.uncertaintyHandler.isSteppingOnSlime || player.uncertaintyHandler.wasSteppingOnSlime
                || player.uncertaintyHandler.isSteppingOnHoney || player.uncertaintyHandler.isSteppingOnIce) return;
        if (isPushUncertain()) return;
        if (now - player.lastBlockPlaceUseItem < 80L && !player.recentInventoryClick(150L)) return;

        if (now - inventoryOpenTime < 300) {
            buffer = decayOnExempt(buffer, 0.25D);
            reward();
            return;
        }
        if (lastOffhandSwapAt > 0L && now - lastOffhandSwapAt <= 300L) {
            buffer = decayOnExempt(buffer, 0.25D);
            reward();
            return;
        }
        if (singleQuickOpenClickClose(now)) {
            buffer = decayOnExempt(buffer, 0.25D);
            reward();
            return;
        }

        boolean airborne = !player.onGround || !player.lastOnGround;
        if (player.predictedVelocity.isJump() && player.lastOnGround) {
            lastJumpTime = now;
        }
        if (airborne && now - lastJumpTime < 500) {
            buffer = decayOnExempt(buffer, 0.1D);
            return;
        }

        double dx = player.x - player.lastX;
        double dz = player.z - player.lastZ;
        double horizontal = Math.hypot(dx, dz);
        if (slowedMovementExempt(horizontal)) {
            buffer = decayOnExempt(buffer, 0.25D);
            reward();
            return;
        }
        boolean moving = horizontal > (airborne ? 0.12 : 0.05);

        if (!moving) {
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }
        if (now - lastOpenAt < 250L) {
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }

        buffer++;
        if (buffer > (airborne ? 10 : 5) && flag()) {
            if (!isNoSetbackPermission()) {
                closeInventory();
            }
            StringJoiner joiner = new StringJoiner(" ");
            joiner.add("moving");
            alert(joiner.toString());
        }
    }
}
