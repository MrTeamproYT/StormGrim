package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;

import java.util.Locale;

@CheckData(name = "ChestStealer", setback = 0, description = "Fast container item stealing", experimental = true)
public class ChestStealer extends InventoryCheck {
    private double buffer;
    private long lastClickAt;
    private int fastClicks;
    private int totalClicks;
    private long windowStart;

    public ChestStealer(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;
        if (!player.hasInventoryOpen) {
            reset();
            return;
        }

        WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
        WrapperPlayClientClickWindow.WindowClickType type = click.getWindowClickType();
        boolean relevant = type == WrapperPlayClientClickWindow.WindowClickType.QUICK_MOVE
                || type == WrapperPlayClientClickWindow.WindowClickType.PICKUP
                || type == WrapperPlayClientClickWindow.WindowClickType.PICKUP_ALL
                || type == WrapperPlayClientClickWindow.WindowClickType.THROW;
        if (!relevant) {
            reward();
            return;
        }

        long now = System.currentTimeMillis();
        if (windowStart == 0 || now - windowStart > 1000L) {
            windowStart = now;
            totalClicks = 0;
            fastClicks = 0;
        }
        totalClicks++;

        long delta = lastClickAt > 0 ? now - lastClickAt : 1000L;
        lastClickAt = now;

        if (delta < 40L) {
            fastClicks++;
            buffer += 1.25;
        } else if (delta < 70L) {
            fastClicks++;
            buffer += 0.75;
        } else if (delta < 100L) {
            buffer += 0.25;
        } else {
            buffer = Math.max(0, buffer - 0.5);
            fastClicks = Math.max(0, fastClicks - 1);
        }

        if (totalClicks >= 8 && fastClicks >= 6 && buffer > 5.0) {
            if (flagAndAlert(String.format(Locale.ROOT, "dt=%dms fast=%d total=%d type=%s slot=%d buf=%.2f", delta, fastClicks, totalClicks, type, click.getSlot(), buffer))) {
                if (shouldModifyPackets()) {
                    event.setCancelled(true);
                    player.onPacketCancel();
                    player.inventory.needResend = true;
                }
                closeInventory();
                player.blockInventoryInteractions();
                buffer = 2.0;
                fastClicks = 0;
                totalClicks = 0;
                windowStart = now;
            }
        }

        if (buffer > 10.0) buffer = 10.0;
    }

    private void reset() {
        buffer = Math.max(0, buffer - 0.5);
        fastClicks = 0;
        totalClicks = 0;
        windowStart = 0;
    }
}
