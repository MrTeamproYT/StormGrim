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
    private int lastSlot = Integer.MIN_VALUE;
    private boolean streakHasJump;

    public ChestStealer(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            handleClose();
            return;
        }
        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;
        WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
        if (!player.hasInventoryOpen || click.getWindowId() == 0) {
            reset();
            return;
        }
        WrapperPlayClientClickWindow.WindowClickType type = click.getWindowClickType();
        boolean relevant = type == WrapperPlayClientClickWindow.WindowClickType.QUICK_MOVE
                || type == WrapperPlayClientClickWindow.WindowClickType.PICKUP
                || type == WrapperPlayClientClickWindow.WindowClickType.PICKUP_ALL
                || type == WrapperPlayClientClickWindow.WindowClickType.THROW
                || type == WrapperPlayClientClickWindow.WindowClickType.QUICK_CRAFT;
        if (!relevant) {
            reward();
            return;
        }

        long now = System.currentTimeMillis();
        if (windowStart == 0 || now - windowStart > 1000L) {
            windowStart = now;
            totalClicks = 0;
            fastClicks = 0;
            streakHasJump = false;
        }
        totalClicks++;

        int slot = click.getSlot();
        long delta = lastClickAt > 0 ? now - lastClickAt : 1000L;

        if (lastClickAt > 0 && delta < 5L) {
            lastSlot = slot;
            return;
        }
        lastClickAt = now;

        boolean dragStep = isDragStep(lastSlot, slot, 9);
        lastSlot = slot;

        if (delta < 40L) {
            fastClicks++;
            if (!dragStep) streakHasJump = true;
            buffer += 1.25;
        } else if (delta < 70L) {
            fastClicks++;
            if (!dragStep) streakHasJump = true;
            buffer += 0.75;
        } else if (delta < 100L) {
            buffer += 0.25;
        } else {
            buffer = Math.max(0, buffer - 0.5);
            fastClicks = Math.max(0, fastClicks - 1);
            if (fastClicks == 0) streakHasJump = false;
        }

        if (totalClicks >= 8 && fastClicks >= 6 && streakHasJump && buffer > 5.0) {
            if (flagAndAlert(String.format(Locale.ROOT, "dt=%dms fast=%d total=%d type=%s slot=%d buf=%.2f", delta, fastClicks, totalClicks, type, slot, buffer))) {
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
                streakHasJump = false;
            }
        }

        if (buffer > 10.0) buffer = 10.0;
    }

    private static boolean isDragStep(int fromSlot, int toSlot, int width) {
        if (fromSlot == Integer.MIN_VALUE || toSlot < 0 || fromSlot < 0 || width <= 0) return false;
        int dRow = Math.abs((fromSlot / width) - (toSlot / width));
        int dCol = Math.abs((fromSlot % width) - (toSlot % width));
        return Math.max(dRow, dCol) <= 2;
    }

    private void handleClose() {
        long now = System.currentTimeMillis();
        boolean quickCloseBurst = windowStart > 0 && now - windowStart <= 1200L;
        if (quickCloseBurst && totalClicks >= 6 && fastClicks >= 5 && buffer >= 3.5) {
            if (flagAndAlert(String.format(Locale.ROOT, "closeBurst fast=%d total=%d buf=%.2f windowMs=%d", fastClicks, totalClicks, buffer, (now - windowStart)))) {
                player.blockInventoryInteractions();
            }
            buffer = 1.5;
            fastClicks = 0;
            totalClicks = 0;
            windowStart = 0;
            lastSlot = Integer.MIN_VALUE;
            streakHasJump = false;
            return;
        }
        reset();
    }

    private void reset() {
        buffer = Math.max(0, buffer - 0.5);
        fastClicks = 0;
        totalClicks = 0;
        windowStart = 0;
        lastSlot = Integer.MIN_VALUE;
        streakHasJump = false;
    }
}
