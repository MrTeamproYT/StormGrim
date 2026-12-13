package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.checks.type.PostPredictionListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import com.github.retrooper.packetevents.protocol.player.GameMode;

@CheckData(name = "InventoryQ", setback = 1, decay = 0.25, description = "Sprinting while inventory was open", experimental = true)
public class InventoryQ extends InventoryCheck implements PostPredictionListener {
    private int ticks;
    private long openTime;
    private boolean wasOpen;

    public InventoryQ(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;
        long now = System.currentTimeMillis();
        boolean open = player.hasInventoryOpen || player.inventory.openWindowID != 0 || player.isInventoryInteractionRecent(150);
        if (!open) {
            wasOpen = false;
            ticks = Math.max(0, ticks - 1);
            reward();
            return;
        }
        if (!wasOpen) {
            openTime = player.hasInventoryOpen ? player.lastInventoryOpen : now;
            wasOpen = true;
            ticks = 0;
        }
        if (player.serverOpenedInventoryThisTick) return;
        if (now - openTime < 300) return;
        if (now - player.joinTime < 5000) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (player.wasTouchingWater || player.wasTouchingLava) return;
        if (player.isFlying || player.wasFlying || player.isGliding || player.wasGliding || player.isSwimming || player.isClimbing) return;
        if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident() || player.firstBreadKB != null || player.firstBreadExplosion != null) return;
        if (player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(10)) return;
        if (isPushUncertain()) return;

        if (!player.isSprinting) {
            ticks = Math.max(0, ticks - 1);
            reward();
            return;
        }

        ticks++;
        if (ticks > 20 && flagAndAlert("ticks=" + ticks)) {
            if (!isNoSetbackPermission()) {
                closeInventory();
            }
        }
    }
}
