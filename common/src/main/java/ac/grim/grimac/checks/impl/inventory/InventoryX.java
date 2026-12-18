package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.item.type.ItemType;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;

import java.util.Locale;

@CheckData(name = "InventoryX", description = "Used throwable/firework right after silent inventory swap", experimental = true)
public class InventoryX extends InventoryCheck {
    private long lastInventoryClickAt;
    private int lastInventoryClickSlot = -1;
    private long inventoryOpenAt;
    private double buffer;

    public InventoryX(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport) return;

        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
            if (click.getWindowId() != 0) return;
            lastInventoryClickAt = System.currentTimeMillis();
            lastInventoryClickSlot = click.getSlot();
            if (player.hasInventoryOpen && inventoryOpenAt == 0) inventoryOpenAt = lastInventoryClickAt;
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            long now = System.currentTimeMillis();
            boolean longSession = inventoryOpenAt != 0 && now - inventoryOpenAt > 1000L;
            inventoryOpenAt = 0;
            if (!longSession) {
                buffer = 0.0;
            } else {
                buffer = Math.max(0, buffer - 0.5);
            }
            return;
        }

        if (event.getPacketType() != PacketType.Play.Client.USE_ITEM) return;
        if (System.currentTimeMillis() - player.joinTime < 5000) return;

        ItemType main = player.inventory.getHeldItem().getType();
        ItemType off = player.inventory.getOffHand().getType();
        if (!isThrowableOrFirework(main) && !isThrowableOrFirework(off)) return;

        long now = System.currentTimeMillis();
        long sinceClick = now - lastInventoryClickAt;
        if (sinceClick < 0L || sinceClick > 450L) {
            buffer = Math.max(0, buffer - 0.05);
            return;
        }

        long openDuration = inventoryOpenAt == 0 ? 0L : now - inventoryOpenAt;
        boolean shortSession = openDuration > 0L && openDuration < 900L;
        if (!shortSession) {
            buffer = Math.max(0, buffer - 0.05);
            return;
        }

        buffer += 1.0;
        if (buffer > 2.0 && flagAndAlert(String.format(Locale.ROOT, "sinceClick=%dms open=%dms slot=%d", sinceClick, openDuration, lastInventoryClickSlot))) {
            if (shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
                player.inventory.needResend = true;
            }
            closeInventory();
            buffer = 1.0;
        }
    }

    private static boolean isThrowableOrFirework(ItemType type) {
        return type == ItemTypes.ENDER_PEARL
                || type == ItemTypes.FIREWORK_ROCKET
                || type == ItemTypes.EGG
                || type == ItemTypes.SNOWBALL
                || type == ItemTypes.SPLASH_POTION
                || type == ItemTypes.LINGERING_POTION
                || type == ItemTypes.EXPERIENCE_BOTTLE;
    }
}
