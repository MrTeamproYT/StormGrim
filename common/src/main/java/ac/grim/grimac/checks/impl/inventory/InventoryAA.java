package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;

import java.util.ArrayDeque;
import java.util.Deque;

@CheckData(name = "InventoryAA", stableKey = "grim.inventory.long_move_clicks", setback = 0, decay = 0.25, experimental = true, description = "Many inventory clicks while moving over a long window")
public class InventoryAA extends InventoryCheck {
    private final Deque<Long> movingClickTimes = new ArrayDeque<>();
    private double buffer;

    public InventoryAA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (System.currentTimeMillis() - player.joinTime < 5000) return;
        if (player.isFlying || player.wasFlying || player.isGliding || player.wasGliding || player.isSwimming || player.wasSwimming) return;
        if (player.wasTouchingWater || player.wasTouchingLava) return;
        if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion()
                || player.predictedVelocity.isTrident() || player.firstBreadKB != null
                || player.firstBreadExplosion != null || player.likelyKB != null || player.likelyExplosions != null) return;
        if (player.uncertaintyHandler.influencedByBouncyBlock()
                || player.uncertaintyHandler.isSteppingOnSlime
                || player.uncertaintyHandler.wasSteppingOnSlime
                || player.uncertaintyHandler.isSteppingOnHoney
                || player.uncertaintyHandler.isSteppingOnIce) return;
        if (isPushUncertain()) return;
        if (!player.inventoryContextActive()) {
            buffer = Math.max(0, buffer - 0.25);
            movingClickTimes.clear();
            return;
        }

        WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
        if (!isKnownWindow(click.getWindowId())) return;
        if (click.getSlot() < 0) return;

        double dx = player.x - player.lastX;
        double dz = player.z - player.lastZ;
        double horizontal = Math.hypot(dx, dz);


        boolean moving = horizontal > 0.05;

        long now = System.currentTimeMillis();
        while (!movingClickTimes.isEmpty() && now - movingClickTimes.peekFirst() > 3000L) {
            movingClickTimes.pollFirst();
        }

        if (!moving) {
            buffer = Math.max(0, buffer - 0.25);
            movingClickTimes.clear();
            return;
        }

        movingClickTimes.addLast(now);
        int count = movingClickTimes.size();
        if (count < 12) {
            buffer = Math.max(0, buffer - 0.10);
            return;
        }

        buffer += 0.35 + (count - 12) * 0.08;
        if (buffer > 10.0) {
            if (flagAndAlert("count=" + count + " window=3000ms speed=" + String.format(java.util.Locale.ROOT, "%.3f", horizontal) + " buf=" + String.format(java.util.Locale.ROOT, "%.2f", buffer))) {
                closeInventory();
                buffer = 5.0;
            } else {
                reward();
            }
        }
    }
}
