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
    private int rotationSamples;

    public InventoryO(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        long now = System.currentTimeMillis();
        boolean open = inventoryGuiOpen() && !inventoryClosePending();
        if (!open) {
            wasOpen = false;
            score = 0;
            rotationSamples = 0;
            return;
        }
        if (!wasOpen) {
            openTime = effectiveInventoryOpenTime(now);
            wasOpen = true;
        }
        if (player.serverOpenedInventoryThisTick) return;
        if (now - openTime < 300) return;
        if (now - player.joinTime < 5000) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (player.vehicleData != null && (player.vehicleData.wasVehicleSwitch || player.packetStateData.horseInteractCausedForcedRotation)) return;
        if (player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(10)) return;

        double delta = rotationUpdate.deltaYawABS() + rotationUpdate.deltaPitchABS();
        if (delta < 0.05) return;
        if (now - windowStart > 400) {
            score = 0;
            rotationSamples = 0;
            windowStart = now;
        }
        score += delta;
        rotationSamples++;
        if (rotationSamples >= 4 && score > 12.0
                && flagAndAlert("delta=" + String.format(java.util.Locale.ROOT, "%.2f", delta)
                + " score=" + String.format(java.util.Locale.ROOT, "%.2f", score)
                + " samples=" + rotationSamples)) {
            if (!isNoSetbackPermission()) {
                closeInventory();
            }
            score = 0;
            rotationSamples = 0;
        }
    }
}
