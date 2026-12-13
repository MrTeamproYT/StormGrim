package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;

@CheckData(name = "InventoryV", description = "Queued inventory click bursts", experimental = true)
public class InventoryV extends InventoryCheck {
    private final Deque<Long> deltas = new ArrayDeque<>();
    private long lastClickAt;
    private long movedWithOpenAt;
    private double buffer;

    public InventoryV(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            buffer = Math.max(0, buffer - 0.5);
            return;
        }

        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;
        WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
        if (click.getWindowId() != player.inventory.openWindowID && click.getWindowId() != 0) return;
        if (click.getSlot() < 0) return;
        if (player.gamemode == com.github.retrooper.packetevents.protocol.player.GameMode.CREATIVE
                || player.gamemode == com.github.retrooper.packetevents.protocol.player.GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.compensatedEntities.self.isDead) return;
        if (isPushUncertain()) return;

        boolean open = player.hasInventoryOpen || player.isInventoryInteractionRecent(150);
        long now = System.currentTimeMillis();
        double dx = player.x - player.lastX;
        double dz = player.z - player.lastZ;
        boolean moving = (dx * dx + dz * dz) > 0.0001 || player.isSprinting;
        if (open && moving) {
            movedWithOpenAt = now;
        }

        if (!open || player.packetStateData.lastPacketWasTeleport) {
            deltas.clear();
            lastClickAt = 0;
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        if (lastClickAt == 0) {
            lastClickAt = now;
            return;
        }

        long delta = now - lastClickAt;
        lastClickAt = now;
        if (delta < 0 || delta > 500L) {
            deltas.clear();
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        deltas.addLast(delta);
        while (deltas.size() > 8) deltas.pollFirst();
        if (deltas.size() < 5) return;

        long recentMove = now - movedWithOpenAt;
        if (recentMove > 1500L) {
            buffer = Math.max(0, buffer - 0.1);
            return;
        }

        int tiny = 0;
        long max = 0;
        long sum = 0;
        for (long d : deltas) {
            if (d <= 25L) tiny++;
            if (d > max) max = d;
            sum += d;
        }
        double mean = sum / (double) deltas.size();

        if (tiny >= 5 && mean <= 20.0 && max <= 45L) {
            buffer += 1.0;
            if (buffer > 2.0 && flagAndAlert(String.format(Locale.ROOT, "tiny=%d mean=%.1f max=%d n=%d moveMs=%d", tiny, mean, max, deltas.size(), recentMove))) {
                if (shouldModifyPackets()) {
                    event.setCancelled(true);
                    player.onPacketCancel();
                    player.inventory.needResend = true;
                }
                closeInventory();
                buffer = 1.0;
            }
        } else {
            buffer = Math.max(0, buffer - 0.25);
            reward();
        }
    }
}
