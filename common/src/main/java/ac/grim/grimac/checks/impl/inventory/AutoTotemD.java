package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;

import java.util.Locale;

@CheckData(name = "AutoTotemD", description = "Fast totem pickup to offhand swaps", experimental = true)
public class AutoTotemD extends InventoryCheck {
    private static final int OFFHAND_SLOT = 45;
    private static final long MAX_PICKUP_TO_OFFHAND_MS = 180L;
    private static final long DUPLICATE_CLICK_MS = 60L;

    private long lastTotemPickupAt;
    private long lastFlagAt;
    private double buffer;
    private final long[] swapIntervals = new long[8];
    private int swapIntervalIndex;
    private int swapIntervalCount;
    private long lastOffhandSwapAt;
    private long lastMoveAt;
    private long lastStopAt;
    private int noStopMoveSamples;
    private boolean digging;
    private Vector3i diggingPos;
    private long diggingStartMs;

    public AutoTotemD(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.PLAYER_DIGGING) {
            WrapperPlayClientPlayerDigging dig = new WrapperPlayClientPlayerDigging(event);
            DiggingAction action = dig.getAction();
            if (action == DiggingAction.START_DIGGING) {
                digging = true;
                diggingPos = dig.getBlockPosition();
                diggingStartMs = System.currentTimeMillis();
            } else if (action == DiggingAction.CANCELLED_DIGGING || action == DiggingAction.FINISHED_DIGGING) {
                digging = false;
                diggingPos = null;
            }
        }
        super.onPacketReceive(event);
        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport) return;
        if (isPushUncertain()) return;

        WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
        if (click.getWindowId() != 0) return;
        if (player.inventory.menu instanceof ac.grim.grimac.utils.inventory.inventory.NotImplementedMenu) return;
        if (player.inventory.menu.getSlots().isEmpty()) return;
        int slot = click.getSlot();
        if (slot < 0 || slot >= player.inventory.menu.getSlots().size()) return;

        long now = System.currentTimeMillis();
        double horizontal = Math.hypot(player.x - player.lastX, player.z - player.lastZ);
        boolean movingNow = horizontal > 0.03D;
        if (movingNow) {
            noStopMoveSamples++;
            lastMoveAt = now;
        } else if (now - lastMoveAt > 250L) {
            noStopMoveSamples = 0;
            lastStopAt = now;
        } else {
            noStopMoveSamples = Math.max(0, noStopMoveSamples - 1);
        }

        ItemStack clicked = safeSlot(slot);
        ItemStack carried = click.getCarriedItemStack();
        boolean clickedTotem = isTotem(clicked);
        boolean carriedTotem = isTotem(carried);
        WrapperPlayClientClickWindow.WindowClickType type = click.getWindowClickType();
        boolean offhandSwapAction = type == WrapperPlayClientClickWindow.WindowClickType.SWAP && (slot == OFFHAND_SLOT || click.getButton() == 40);

        if (slot != OFFHAND_SLOT && !offhandSwapAction) {
            if ((isPickup(type) || type == WrapperPlayClientClickWindow.WindowClickType.QUICK_MOVE) && (clickedTotem || carriedTotem)) {
                lastTotemPickupAt = now;
            } else if (carriedTotem) {
                lastTotemPickupAt = now;
            } else {
                buffer = Math.max(0, buffer - 0.01);
            }
            return;
        }

        boolean offhandTotemAction = clickedTotem || carriedTotem;
        if (!offhandTotemAction) {
            buffer = Math.max(0, buffer - 0.05);
            return;
        }
        if (lastTotemPickupAt == 0) {
            buffer = Math.max(0, buffer - 0.05);
            return;
        }

        long delta = now - lastTotemPickupAt;
        lastTotemPickupAt = 0;

        boolean noStopInventorySwap = movingNow && noStopMoveSamples >= 3;
        boolean sprintNoStopSwap = noStopInventorySwap && player.isSprinting;
        boolean inhumanFast = delta < 120L;
        boolean inhumanVeryFast = delta < 60L;

        long interval = lastOffhandSwapAt > 0 ? now - lastOffhandSwapAt : -1L;
        if (interval > 0 && interval < 5000L) {
            swapIntervals[swapIntervalIndex] = interval;
            swapIntervalIndex = (swapIntervalIndex + 1) % swapIntervals.length;
            if (swapIntervalCount < swapIntervals.length) swapIntervalCount++;
        }
        lastOffhandSwapAt = now;

        double mean = 0.0;
        double sd = 0.0;
        if (swapIntervalCount >= 3) {
            for (int i = 0; i < swapIntervalCount; i++) mean += swapIntervals[i];
            mean /= swapIntervalCount;
            double variance = 0.0;
            for (int i = 0; i < swapIntervalCount; i++) {
                double d = swapIntervals[i] - mean;
                variance += d * d;
            }
            sd = Math.sqrt(variance / swapIntervalCount);
        }
        boolean consistent = swapIntervalCount >= 4 && mean > 0 && mean < 350.0 && sd < 35.0;
        boolean perfect = swapIntervalCount >= 3 && interval > 0 && interval < 180.0 && sd < 20.0;
        boolean noPauseLong = movingNow && lastStopAt > 0 && (now - lastStopAt) > 800L;
        boolean diggingWhileSwap = digging && diggingPos != null && (now - diggingStartMs) <= 5000L;

        if (delta < 25L || delta > MAX_PICKUP_TO_OFFHAND_MS) {
            if (noStopInventorySwap && inhumanFast) {
                buffer += 1.25;
            } else {
                buffer = Math.max(0, buffer - 0.1);
                reward();
                return;
            }
        } else {
            buffer += 1.0;
        }

        if (noStopInventorySwap) buffer += 0.75;
        if (sprintNoStopSwap) buffer += 0.5;
        if (inhumanVeryFast) buffer += 0.5;
        if (consistent) buffer += 1.25;
        if (perfect) buffer += 1.0;
        if (noPauseLong) buffer += 0.75;
        if (diggingWhileSwap) buffer += 1.25;

        if (now - lastFlagAt < DUPLICATE_CLICK_MS) return;
        boolean strong = noStopInventorySwap || consistent || perfect || diggingWhileSwap || (sprintNoStopSwap && inhumanFast) || (noPauseLong && inhumanFast);
        if ((buffer > 1.5 || strong) && flagAndAlert(String.format(Locale.ROOT,
                "delta=%dms slot=%d type=%s moving=%s sprint=%s noStop=%d inv=%s digging=%s interval=%d mean=%d sd=%d buf=%.2f",
                delta, slot, type, movingNow, player.isSprinting, noStopMoveSamples, player.hasInventoryOpen, diggingWhileSwap, interval, (long) mean, (long) sd, buffer))) {
            lastFlagAt = now;
            if (shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
                player.inventory.needResend = true;
            }
            closeInventory();
            player.blockInventoryInteractions();
            buffer = Math.max(0.75, buffer - 1.0);
        } else if (buffer > 2.5) {
            buffer = 2.5;
        }
    }

    private ItemStack safeSlot(int slot) {
        if (slot < 0 || slot >= player.inventory.menu.getSlots().size()) return null;
        try {
            return player.inventory.menu.getSlot(slot).getItem();
        } catch (Exception ignored) {
            return null;
        }
    }

    private static boolean isPickup(WrapperPlayClientClickWindow.WindowClickType type) {
        return type == WrapperPlayClientClickWindow.WindowClickType.PICKUP
                || type == WrapperPlayClientClickWindow.WindowClickType.PICKUP_ALL;
    }

    private static boolean isTotem(ItemStack item) {
        return item != null && item.getType() == ItemTypes.TOTEM_OF_UNDYING;
    }
}
