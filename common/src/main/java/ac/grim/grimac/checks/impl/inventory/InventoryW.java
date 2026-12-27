package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;

import java.util.Locale;

@CheckData(name = "InventoryW", description = "Clicked player inventory while closed", experimental = true)
public class InventoryW extends InventoryCheck {
    private double buffer;
    private long lastClickMs;

    public InventoryW(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport) return;
        if (player.hasInventoryOpen || player.serverOpenedInventoryThisTick
                || player.inventory.openWindowID != 0 || player.inventory.serverOpenWindowID != 0) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
        if (click.getWindowId() != 0) return;
        if (click.getSlot() < 0 && click.getSlot() != -999) return;

        WrapperPlayClientClickWindow.WindowClickType type = click.getWindowClickType();
        if (type == WrapperPlayClientClickWindow.WindowClickType.UNKNOWN) return;





        long now = System.currentTimeMillis();
        boolean preClose = player.inventoryRecentBeforeClick || player.inventoryOpenBeforeClick;
        boolean recentlyClosed = player.lastInventoryCloseAt > 0L
                && now - player.lastInventoryCloseAt <= 400L;
        boolean interactionWindow = player.inventoryInteractionUntil > 0L
                && now <= player.inventoryInteractionUntil;
        boolean recentClick = player.lastInventoryClickAt > 0L
                && now - player.lastInventoryClickAt <= 250L;
        boolean burstClick = lastClickMs > 0L && now - lastClickMs <= 40L;
        lastClickMs = now;
        if (preClose || recentlyClosed || interactionWindow || recentClick || burstClick
                || activeCloseTransaction() != NONE || inventoryClosePending()) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        buffer += 1.0;
        if (buffer <= 1.5) {
            return;
        }
        if (flagAndAlert(String.format(Locale.ROOT, "type=%s slot=%d button=%d", type, click.getSlot(), click.getButton()))) {
            if (shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
                player.inventory.needResend = true;
            }
            closeInventory();
            buffer = Math.min(buffer, 2.0);
        } else {
            buffer = Math.min(buffer, 4.0);
        }
    }

    @Override
    public void onReload(ac.grim.grimac.api.config.ConfigManager config) {
        super.onReload(config);
        buffer = Math.max(0, buffer - 0.25);
    }
}
