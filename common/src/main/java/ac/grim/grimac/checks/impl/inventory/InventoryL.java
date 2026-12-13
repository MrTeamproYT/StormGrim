package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;

@CheckData(name = "InventoryL", stableKey = "grim.inventory.click_move", configName = "InventoryL", setback = 3, description = "Clicked inventory while moving", experimental = true)
public class InventoryL extends InventoryCheck {
    private double buffer;
    private long lastJumpTime;
    private long lastClickTime;
    private long inventoryOpenTime;
    private boolean wasInventoryOpen;

    public InventoryL(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(final PacketReceiveEvent event) {
        super.onPacketReceive(event);

        boolean open = player.hasInventoryOpen || player.isInventoryInteractionRecent(150);
        if (!open) {
            wasInventoryOpen = false;
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        if (!wasInventoryOpen) {
            inventoryOpenTime = player.hasInventoryOpen ? player.lastInventoryOpen : (player.lastInventoryClickAt > 0 ? player.lastInventoryClickAt : System.currentTimeMillis());
            wasInventoryOpen = true;
        }

        if (event.isCancelled()) return;
        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;
        if (closeTransaction != NONE) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (System.currentTimeMillis() - player.joinTime < 5000) return;
        if (player.isFlying || player.wasFlying || player.isGliding || player.wasGliding || player.isSwimming || player.isClimbing) return;
        if (player.wasTouchingWater || player.wasTouchingLava) return;
        if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident() || player.firstBreadKB != null || player.firstBreadExplosion != null) return;
        if (player.packetStateData.isSlowedByUsingItem()) return;
        if (player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(10)) return;
        if (player.uncertaintyHandler.influencedByBouncyBlock()) return;
        if (isPushUncertain()) return;
        if (System.currentTimeMillis() - player.lastBlockPlaceUseItem < 150L) return;

        long now = System.currentTimeMillis();
        if (now - inventoryOpenTime < 300) {
            buffer = Math.max(0, buffer - 0.35);
            reward();
            return;
        }

        lastClickTime = now;

        boolean airborne = !player.onGround || !player.lastOnGround;
        if (player.predictedVelocity.isJump() && player.lastOnGround) {
            lastJumpTime = System.currentTimeMillis();
        }
        if (airborne && System.currentTimeMillis() - lastJumpTime < 500) {
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }

        lastClickTime = now;

        double dx = player.x - player.lastX;
        double dz = player.z - player.lastZ;
        double horizontal = Math.hypot(dx, dz);
        double threshold = airborne ? 0.28 : 0.2;
        if (horizontal <= threshold) {
            buffer = Math.max(0, buffer - 0.35);
            reward();
            return;
        }

        buffer++;
        if (buffer > (airborne ? 10 : 6)) {
            if (flagAndAlert("horizontal=" + String.format(java.util.Locale.ROOT, "%.3f", horizontal))) {
                if (shouldModifyPackets()) {
                    event.setCancelled(true);
                    player.onPacketCancel();
                    player.inventory.needResend = true;
                }
                if (!isNoSetbackPermission()) {
                    closeInventory();
                }
            }
        }
    }
}
