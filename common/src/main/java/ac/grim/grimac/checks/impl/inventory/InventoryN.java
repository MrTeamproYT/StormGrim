package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.checks.type.PostPredictionListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow;

@CheckData(name = "InventoryN", stableKey = "grim.inventory.jump_open", setback = 1, decay = 0.25, description = "Jumped while inventory was open", experimental = true)
public class InventoryN extends InventoryCheck implements PostPredictionListener {
    private double buffer;
    private long openTime;
    private boolean wasOpen;

    public InventoryN(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            WrapperPlayClientCloseWindow close = new WrapperPlayClientCloseWindow(event);
            if (!isRealClose(close.getWindowId())) return;
            boolean recentClick = player.recentInventoryClick(100L);
            if (recentClick && buffer > 0.5) {
                if (flagAndAlert("close-jump")) {
                    if (!isNoSetbackPermission()) closeInventory();
                }
                buffer = 0;
            }
            wasOpen = false;
        }
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;
        long now = System.currentTimeMillis();
        boolean open = inventoryContextActive();
        if (!open) {
            wasOpen = false;
            buffer = Math.max(0, buffer - (inventoryClosePending() ? 0.1 : 0.25));
            reward();
            return;
        }
        if (!wasOpen) {
            openTime = effectiveInventoryOpenTime(now);
            wasOpen = true;
        }
        if (player.serverOpenedInventoryThisTick) return;
        if (now - openTime < 50) return;
        if (now - player.joinTime < 5000) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (player.wasTouchingWater || player.wasTouchingLava) return;
        if (player.isFlying || player.wasFlying || player.isGliding || player.wasGliding || player.isSwimming || player.isClimbing) return;
        if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident() || player.firstBreadKB != null || player.firstBreadExplosion != null) return;
        if (player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(10)) return;
        if (player.uncertaintyHandler.influencedByBouncyBlock()) return;
        if (isPushUncertain()) return;

        boolean jumped = player.lastOnGround && !player.onGround && (player.y - player.lastY) > 0.2;
        if (!jumped) {
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }

        buffer++;
        if (buffer > 1.0 && flagAndAlert("dy=" + String.format(java.util.Locale.ROOT, "%.3f", player.y - player.lastY))) {
            if (!isNoSetbackPermission()) {
                closeInventory();
            }
        }
    }
}
