package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;
import com.github.retrooper.packetevents.protocol.player.GameMode;

@CheckData(name = "InventoryO", decay = 0.05, description = "Rotated while inventory was open", experimental = true)
public class InventoryO extends InventoryCheck implements RotationListener {
    private double score;
    private long windowStart;
    private long openTime;
    private boolean wasOpen;

    public InventoryO(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        boolean open = player.hasInventoryOpen || player.inventory.openWindowID != 0;
        if (!open) {
            wasOpen = false;
            score = Math.max(0, score - 0.5);
            return;
        }
        if (!wasOpen) {
            openTime = System.currentTimeMillis();
            wasOpen = true;
            score = 0;
            windowStart = System.currentTimeMillis();
        }
        if (player.serverOpenedInventoryThisTick) return;
        if (System.currentTimeMillis() - openTime < 300) return;
        if (System.currentTimeMillis() - player.joinTime < 5000) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (player.vehicleData.wasVehicleSwitch || player.packetStateData.horseInteractCausedForcedRotation) return;
        if (player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(10)) return;

        double delta = rotationUpdate.deltaYawABS() + rotationUpdate.deltaPitchABS();
        if (delta < 0.05) return;

        long now = System.currentTimeMillis();
        if (now - windowStart > 400) {
            score = 0;
            windowStart = now;
        }
        score += delta;
        if ((score > 8.0 || delta > 12.0) && flagAndAlert("delta=" + String.format(java.util.Locale.ROOT, "%.2f", delta) + " score=" + String.format(java.util.Locale.ROOT, "%.2f", score))) {
            if (!isNoSetbackPermission()) {
                closeInventory();
            }
            score = 0;
        }
    }
}
