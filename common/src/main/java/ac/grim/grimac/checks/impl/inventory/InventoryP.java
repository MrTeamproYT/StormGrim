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

@CheckData(name = "InventoryP", setback = 1, decay = 0.25, experimental = true, description = "Detected suspicious inventory movement/click patterns")
public class InventoryP extends InventoryCheck implements PostPredictionListener {
    private boolean inventoryOpen;
    private boolean movedWhileOpen;
    private int clicksThisWindow;
    private int queuedBurstTicks;
    private long lastMoveWhileOpenMs;
    private long lastClickMs;
    private long inventoryOpenTime;
    private double buffer;
    private long lastJumpTime;

    public InventoryP(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);

        if (event.getPacketType() == PacketType.Play.Client.CLIENT_STATUS) {
            WrapperPlayClientClientStatus status = new WrapperPlayClientClientStatus(event);
            if (status.getAction() == WrapperPlayClientClientStatus.Action.OPEN_INVENTORY_ACHIEVEMENT) {
                if (!inventoryOpen) inventoryOpenTime = System.currentTimeMillis();
                inventoryOpen = true;
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
            boolean playerInventoryClick = click.getWindowId() == 0 && player.inventory.openWindowID == 0;
            boolean containerClick = player.inventory.openWindowID != 0 && click.getWindowId() == player.inventory.openWindowID;
            if (!playerInventoryClick && !containerClick) {
                return;
            }
            if (!inventoryOpen) inventoryOpenTime = System.currentTimeMillis();
            inventoryOpen = true;
            clicksThisWindow++;
            long now = System.currentTimeMillis();
            long sinceMove = now - lastMoveWhileOpenMs;
            long sinceClick = now - lastClickMs;
            lastClickMs = now;

            if (!movedWhileOpen || sinceMove > 1200L) return;
            if (now - inventoryOpenTime < 300) return;
            if (player.isFlying || player.wasFlying || player.isGliding || player.wasGliding || player.inVehicle()) return;
            if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
            if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident() || player.firstBreadKB != null || player.firstBreadExplosion != null) return;
            if ((!player.onGround || !player.lastOnGround) && player.predictedVelocity.isJump() && player.lastOnGround) return;

            boolean suspiciousBurst = clicksThisWindow >= 3 && sinceMove <= 350L;
            boolean suspiciousRhythm = sinceClick > 0 && sinceClick <= 80L && sinceMove <= 500L;

            if (suspiciousBurst || suspiciousRhythm) {
                queuedBurstTicks = Math.min(8, queuedBurstTicks + (suspiciousBurst ? 3 : 2));
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            WrapperPlayClientCloseWindow close = new WrapperPlayClientCloseWindow(event);
            if (close.getWindowId() == 0 || player.inventory.openWindowID == 0 || close.getWindowId() == player.inventory.openWindowID) {
                inventoryOpen = false;
                movedWhileOpen = false;
                clicksThisWindow = 0;
                queuedBurstTicks = 0;
                lastMoveWhileOpenMs = 0L;
            }
        }
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;
        long now = System.currentTimeMillis();
        if (!inventoryOpen && player.inventory.openWindowID == 0) {
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }
        if (player.inventory.openWindowID != 0 || inventoryOpen) {
            if (!inventoryOpen) {
                inventoryOpen = true;
                inventoryOpenTime = player.hasInventoryOpen ? player.lastInventoryOpen : now;
            }
        }
        if (!inventoryOpen) {
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (player.serverOpenedInventoryThisTick) return;
        if (now - player.joinTime < 5000) return;
        if (player.packetStateData.isSlowedByUsingItem()) return;
        if (player.wasTouchingWater || player.wasTouchingLava) return;
        if (player.isFlying || player.wasFlying || player.isGliding || player.wasGliding || player.isSwimming || player.isClimbing) return;
        if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident() || player.firstBreadKB != null || player.firstBreadExplosion != null) return;
        if (player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(10)) return;
        if (player.uncertaintyHandler.influencedByBouncyBlock()) return;
        if (isPushUncertain()) return;
        if (now - inventoryOpenTime < 300) return;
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

        if (moving) {
            movedWhileOpen = true;
            lastMoveWhileOpenMs = System.currentTimeMillis();
        } else {
            buffer = Math.max(0, buffer - 0.25);
            reward();
        }

        if (queuedBurstTicks > 0 && movedWhileOpen) {
            queuedBurstTicks--;
            buffer++;
            if (buffer > (airborne ? 6 : 3) && flag()) {
                if (!isNoSetbackPermission()) {
                    closeInventory();
                }
                StringJoiner joiner = new StringJoiner(" ");
                joiner.add("clicks=" + clicksThisWindow);
                joiner.add("sinceMove=" + (System.currentTimeMillis() - lastMoveWhileOpenMs) + "ms");
                alert(joiner.toString());
            }
        } else if (queuedBurstTicks <= 0) {
            buffer = Math.max(0, buffer - 0.1);
        }
    }
}
