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

@CheckData(name = "InventoryP", stableKey = "grim.inventory.click_move_pattern", setback = 1, decay = 0.25, experimental = true, description = "Detected suspicious inventory movement/click patterns")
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
    private long episodeStart;

    public InventoryP(GrimPlayer player) {
        super(player);
    }




    private void syncEpisode(long now) {
        long current = player.inventoryActivityStart;
        if (current > 0L && current != episodeStart) {
            episodeStart = current;
            inventoryOpenTime = current;
        }
        long lastClick = player.inventorySession.lastClickAt() > 0L ? player.inventorySession.lastClickAt() : lastClickMs;
        long lastMove = player.inventorySession.lastMoveAt() > 0L ? player.inventorySession.lastMoveAt() : lastMoveWhileOpenMs;
        if (lastClick > 0L && lastMove > 0L
                && now - lastClick > 5000L && now - lastMove > 5000L) {
            movedWhileOpen = false;
            clicksThisWindow = 0;
            queuedBurstTicks = 0;
        }
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);

        if (event.getPacketType() == PacketType.Play.Client.CLIENT_STATUS) {
            WrapperPlayClientClientStatus status = new WrapperPlayClientClientStatus(event);
            if (status.getAction() == WrapperPlayClientClientStatus.Action.OPEN_INVENTORY_ACHIEVEMENT) {
                long now = System.currentTimeMillis();
                syncEpisode(now);
                if (!inventoryOpen) {
                    inventoryOpenTime = now;
                    clicksThisWindow = 0;
                }
                inventoryOpen = true;
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
            boolean playerInventoryClick = isPlayerInventoryWindow(click.getWindowId());
            boolean containerClick = isContainerWindow(click.getWindowId());
            if (!playerInventoryClick && !containerClick) {
                return;
            }
            long now = System.currentTimeMillis();
            syncEpisode(now);
            if (!inventoryOpen) {
                inventoryOpenTime = now;
                clicksThisWindow = 0;
            }
            inventoryOpen = true;
            clicksThisWindow++;
            long sinceMove = now - lastMoveWhileOpenMs;
            long sinceClick = now - lastClickMs;
            lastClickMs = now;

            if (!movedWhileOpen || sinceMove > 1200L) return;
            if (now - inventoryActivityStart(inventoryOpenTime) < 300) return;
            if (player.isFlying || player.wasFlying || player.isGliding || player.wasGliding || player.inVehicle()) return;
            if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
            if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident() || player.firstBreadKB != null || player.firstBreadExplosion != null) return;
            if ((!player.onGround || !player.lastOnGround) && player.predictedVelocity.isJump() && player.lastOnGround) return;

            boolean suspiciousBurst = clicksThisWindow >= 4 && sinceMove <= 300L;
            boolean suspiciousRhythm = clicksThisWindow >= 3 && sinceClick > 0 && sinceClick <= 60L && sinceMove <= 400L;

            if (suspiciousBurst || suspiciousRhythm) {
                queuedBurstTicks = Math.min(8, queuedBurstTicks + (suspiciousBurst ? 3 : 2));
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            WrapperPlayClientCloseWindow close = new WrapperPlayClientCloseWindow(event);
            if (!isRealClose(close.getWindowId())) return;


            inventoryOpen = false;
            clicksThisWindow = 0;
            queuedBurstTicks = 0;
            movedWhileOpen = false;
            buffer = 0;
        }
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;
        long now = System.currentTimeMillis();
        syncEpisode(now);
        boolean suspiciousCycle = inventoryCycleSuspicious(now);
        boolean openNow = suspiciousCycle
                || (!inventoryClosePending() && (inventoryOpen || inventoryContextActive()));
        if (!openNow) {
            buffer = Math.max(0, buffer - (inventoryClosePending() ? 0.1 : 0.25));
            reward();
            return;
        }
        if (!inventoryOpen) {
            inventoryOpen = true;
            inventoryOpenTime = effectiveInventoryOpenTime(now);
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
        if (player.uncertaintyHandler.isSteppingOnSlime || player.uncertaintyHandler.wasSteppingOnSlime
                || player.uncertaintyHandler.isSteppingOnHoney || player.uncertaintyHandler.isSteppingOnIce) return;
        if (isPushUncertain()) return;
        if (now - inventoryActivityStart(inventoryOpenTime) < 300) return;
        boolean airborne = !player.onGround || !player.lastOnGround;
        if (player.predictedVelocity.isJump() && player.lastOnGround) {
            lastJumpTime = System.currentTimeMillis();
        }
        if (airborne && System.currentTimeMillis() - lastJumpTime < 500) {
            buffer = decayOnExempt(buffer, 0.25D);
            reward();
            return;
        }

        double dx = player.x - player.lastX;
        double dz = player.z - player.lastZ;
        boolean moving = Math.hypot(dx, dz) > (airborne ? 0.12 : 0.05);

        if (moving) {
            movedWhileOpen = true;
            lastMoveWhileOpenMs = System.currentTimeMillis();
        } else {
            buffer = Math.max(0, buffer - 0.25);
            reward();
        }

        if (queuedBurstTicks > 0 && movedWhileOpen && moving) {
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
        } else {
            if (queuedBurstTicks > 0 && !moving) {
                queuedBurstTicks--;
            }
            buffer = Math.max(0, buffer - 0.1);
        }
    }
}
