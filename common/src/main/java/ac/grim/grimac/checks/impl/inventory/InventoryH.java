package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;

@CheckData(name = "InventoryH", stableKey = "grim.inventory.sleep_click", description = "Clicked inventory while sleeping", experimental = true)
public class InventoryH extends InventoryCheck {
    public InventoryH(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;
        if (!player.isInBed) return;

        // Vanilla client cannot interact with container slots while sleeping.
        WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
        if (click.getWindowId() == player.inventory.openWindowID || click.getWindowId() == 0) {
            if (flagAndAlert("window=" + click.getWindowId())) {
                event.setCancelled(true);
                player.onPacketCancel();
                if (shouldModifyPackets()) {
                    player.inventory.needResend = true;
                }
                closeInventory();
            }
        }
    }
}
