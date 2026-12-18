package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.checks.type.PostPredictionListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import com.github.retrooper.packetevents.protocol.player.GameMode;

import java.util.StringJoiner;

@CheckData(name = "InventoryK", setback = 1, decay = 0.25, description = "Moving while container is open", experimental = true)
public class InventoryK extends InventoryCheck implements PostPredictionListener {
    private double buffer;
    private long lastJumpTime;
    private long openTime;
    private boolean wasOpen;

    public InventoryK(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;
        long now = System.currentTimeMillis();



        boolean containerKnown = player.inventory.openWindowID != 0 || player.inventory.serverOpenWindowID != 0;
        if (containerKnown && inventoryClosePending() && !inventoryCycleSuspicious(now)) {



            wasOpen = false;
            buffer = Math.max(0, buffer - 0.1);
            reward();
            return;
        }
        if (!containerKnown) {
            wasOpen = false;
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }

        if (!wasOpen) {
            openTime = effectiveInventoryOpenTime(now);
            wasOpen = true;
        }

        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (player.serverOpenedInventoryThisTick) return;
        if (now - player.joinTime < 5000) return;
        if (player.wasTouchingWater || player.wasTouchingLava) return;
        if (player.isFlying || player.wasFlying || player.isGliding || player.wasGliding || player.isSwimming || player.isClimbing) return;
        if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident() || player.firstBreadKB != null || player.firstBreadExplosion != null) return;
        if (player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(10)) return;
        if (player.uncertaintyHandler.influencedByBouncyBlock()) return;
        if (player.uncertaintyHandler.isSteppingOnSlime || player.uncertaintyHandler.wasSteppingOnSlime
                || player.uncertaintyHandler.isSteppingOnHoney || player.uncertaintyHandler.isSteppingOnIce) return;
        if (isPushUncertain()) return;
        if (now - player.lastBlockPlaceUseItem < 80L) return;
        if (now - openTime < 300) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }
        boolean airborne = !player.onGround || !player.lastOnGround;
        if (player.predictedVelocity.isJump() && player.lastOnGround) {
            lastJumpTime = now;
        }
        if (airborne && now - lastJumpTime < 500) {
            buffer = Math.max(0, buffer - 0.1);
            return;
        }

        double dx = player.x - player.lastX;
        double dz = player.z - player.lastZ;
        double horizontal = Math.hypot(dx, dz);
        if (slowedMovementExempt(horizontal)) {
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }
        boolean moving = horizontal > (airborne ? 0.12 : 0.05);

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
