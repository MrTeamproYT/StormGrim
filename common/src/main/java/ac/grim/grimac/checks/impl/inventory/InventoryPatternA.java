package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

@CheckData(name = "InventoryPatternA", setback = 1, decay = 0.25, experimental = true, description = "Queued inventory clicks released in a burst while moving")
public class InventoryPatternA extends InventoryCheck {
    private long lastClickTime;
    private int burstClicks;
    private double buffer;
    private boolean movedSinceOpen;
    private int moveTicksSinceOpen;

    public InventoryPatternA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);

        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            if (!player.inventoryContextActive()) {
                burstClicks = 0;
                movedSinceOpen = false;
                moveTicksSinceOpen = 0;
                buffer = Math.max(0, buffer - 0.25);
                lastClickTime = 0;
                return;
            }
            double dx = player.x - player.lastX;
            double dz = player.z - player.lastZ;
            boolean knockback = player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident() || player.firstBreadKB != null || player.firstBreadExplosion != null;
            if (!knockback && !isPushUncertain() && Math.hypot(dx, dz) > 0.05 && !player.inVehicle() && !player.isFlying && !player.wasFlying && !player.isGliding && player.onGround && player.lastOnGround) {
                moveTicksSinceOpen++;
                if (moveTicksSinceOpen >= 2) movedSinceOpen = true;
            } else {
                moveTicksSinceOpen = Math.max(0, moveTicksSinceOpen - 1);
                if (moveTicksSinceOpen == 0) movedSinceOpen = false;
            }
            if (System.currentTimeMillis() - lastClickTime > 250) {
                burstClicks = 0;
            }
            return;
        }

        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;
        if (!player.inventoryContextActive() || player.inVehicle()) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (System.currentTimeMillis() - player.joinTime < 3000) return;
        if (player.isFlying || player.wasFlying || player.isGliding || player.wasGliding) return;
        if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident() || player.firstBreadKB != null || player.firstBreadExplosion != null) return;
        if (isPushUncertain()) return;

        WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
        if (!isKnownWindow(click.getWindowId())) return;

        long now = System.currentTimeMillis();
        if (now - lastClickTime > 120) {
            burstClicks = 0;
        }
        lastClickTime = now;
        burstClicks++;

        if (burstClicks < 5 || !movedSinceOpen) {
            reward();
            buffer = Math.max(0, buffer - 0.35);
            return;
        }

        buffer += (burstClicks - 4) * 0.35;
        if (buffer > 7.0) {
            if (flagAndAlert("clicks=" + burstClicks + " moved=" + movedSinceOpen + " buf=" + (int) buffer)) {
                closeInventory();
                buffer = 3.5;
            } else {
                buffer = Math.min(buffer, 7.0);
            }
        }
    }
}
