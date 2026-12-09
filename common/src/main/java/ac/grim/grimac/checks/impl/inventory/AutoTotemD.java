package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;

import java.util.Locale;

@CheckData(name = "AutoTotemD", description = "Fast totem pickup to offhand swaps", experimental = true)
public class AutoTotemD extends InventoryCheck {
    private static final int OFFHAND_SLOT = 45;
    private static final long MAX_PICKUP_TO_OFFHAND_MS = 180L;
    private static final long DUPLICATE_CLICK_MS = 60L;

    private long lastTotemPickupAt;
    private long lastFlagAt;
    private double buffer;

    public AutoTotemD(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.compensatedEntities.self.isDead) return;
        if (!player.hasInventoryOpen || player.packetStateData.lastPacketWasTeleport) return;

        WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
        if (click.getWindowId() != 0) return;
        int slot = click.getSlot();
        if (slot < 0) return;

        ItemStack clicked = safeSlot(slot);
        ItemStack carried = click.getCarriedItemStack();
        boolean clickedTotem = isTotem(clicked);
        boolean carriedTotem = isTotem(carried);
        long now = System.currentTimeMillis();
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
        if (delta < 25L || delta > MAX_PICKUP_TO_OFFHAND_MS) {
            buffer = Math.max(0, buffer - 0.1);
            reward();
            return;
        }

        if (now - lastFlagAt < DUPLICATE_CLICK_MS) return;
        buffer += 1.0;
        if (buffer > 1.0 && flagAndAlert(String.format(Locale.ROOT, "delta=%dms slot=%d type=%s", delta, slot, type))) {
            lastFlagAt = now;
            if (shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
                player.inventory.needResend = true;
            }
            closeInventory();
            buffer = 0.75;
        }
    }

    private ItemStack safeSlot(int slot) {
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
