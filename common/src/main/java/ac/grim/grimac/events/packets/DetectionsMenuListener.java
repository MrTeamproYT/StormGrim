package ac.grim.grimac.events.packets;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.manager.DetectionsMenuManager;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerCloseWindow;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerOpenWindow;

/** Keeps the virtual detections menu interactive and cleans it up on close/quit. */
public class DetectionsMenuListener extends PacketListenerAbstract {
    public DetectionsMenuListener() { super(PacketListenerPriority.LOWEST); }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getUser() == null) return;
        GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
        if (player == null) return;
        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
            if (!DetectionsMenuManager.INSTANCE.isMenuWindow(player, click.getWindowId())) return;
            event.setCancelled(true);
            int windowId = click.getWindowId();
            int slot = click.getSlot();
            GrimAPI.INSTANCE.getScheduler().getGlobalRegionScheduler().execute(
                    GrimAPI.INSTANCE.getGrimPlugin(),
                    () -> DetectionsMenuManager.INSTANCE.handleClick(player, windowId, slot));
        } else if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            DetectionsMenuManager.INSTANCE.handleClose(player);
        }
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getUser() == null) return;
        GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
        if (player == null) return;
        if (event.getPacketType() == PacketType.Play.Server.OPEN_WINDOW) {
            WrapperPlayServerOpenWindow window = new WrapperPlayServerOpenWindow(event);
            if (!DetectionsMenuManager.INSTANCE.isMenuWindow(player, window.getContainerId())) {
                DetectionsMenuManager.INSTANCE.handleClose(player);
            }
        } else if (event.getPacketType() == PacketType.Play.Server.CLOSE_WINDOW) {
            WrapperPlayServerCloseWindow close = new WrapperPlayServerCloseWindow(event);
            DetectionsMenuManager.INSTANCE.handleServerClose(player, close.getWindowId());
        }
    }
}
