package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.checks.type.PostPredictionListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClientStatus;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow;

import java.util.StringJoiner;

@CheckData(name = "InventoryI", setback = 1, decay = 0.25, description = "Moved while player inventory was open", experimental = true)
public class InventoryI extends InventoryCheck implements PostPredictionListener {
    private boolean clientInventoryOpen;
    private double buffer;
    private long lastJumpTime;
    private long inventoryOpenTime;
    private boolean wasInventoryOpen;

    public InventoryI(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (event.getPacketType() == PacketType.Play.Client.CLIENT_STATUS) {
            WrapperPlayClientClientStatus status = new WrapperPlayClientClientStatus(event);
            if (status.getAction() == WrapperPlayClientClientStatus.Action.OPEN_INVENTORY_ACHIEVEMENT) {
                clientInventoryOpen = true;
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
            if (click.getWindowId() == 0 && player.inventory.openWindowID == 0) {
                clientInventoryOpen = true;
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            WrapperPlayClientCloseWindow close = new WrapperPlayClientCloseWindow(event);
            if (close.getWindowId() == 0 || player.inventory.openWindowID == 0) {
                clientInventoryOpen = false;
            }
        }
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;

        if (!clientInventoryOpen || player.inventory.openWindowID != 0) {
            wasInventoryOpen = false;
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }

        if (!wasInventoryOpen) {
            inventoryOpenTime = System.currentTimeMillis();
            wasInventoryOpen = true;
        }

        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return;
        if (predictionComplete.getData().isTeleport() || player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (player.serverOpenedInventoryThisTick) return;
        if (System.currentTimeMillis() - player.joinTime < 5000) return;
        if (player.packetStateData.isSlowedByUsingItem()) return;
        if (player.wasTouchingWater || player.wasTouchingLava) return;
        if (player.isFlying || player.wasFlying || player.isGliding || player.wasGliding || player.isSwimming || player.isClimbing) return;
        if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident() || player.firstBreadKB != null || player.firstBreadExplosion != null) return;
        if (player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(10)) return;
        if (player.uncertaintyHandler.influencedByBouncyBlock()) return;
        if (System.currentTimeMillis() - player.lastBlockPlaceUseItem < 150L) return;

        if (System.currentTimeMillis() - inventoryOpenTime < 300) {
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }

        boolean airborne = !player.onGround || !player.lastOnGround;
        if (player.predictedVelocity.isJump() && player.lastOnGround) {
            lastJumpTime = System.currentTimeMillis();
        }
        if (airborne && System.currentTimeMillis() - lastJumpTime < 500) {
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }

        double dx = player.x - player.lastX;
        double dz = player.z - player.lastZ;
        boolean moving = Math.hypot(dx, dz) > (airborne ? 0.28 : 0.2);

        if (!moving) {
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
