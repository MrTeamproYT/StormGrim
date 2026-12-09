package ac.grim.grimac.events.packets;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.ml.MlManager;
import ac.grim.grimac.ml.MlMenuManager;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerCloseWindow;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerCollectItem;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerOpenWindow;

public class MlPacketListener extends PacketListenerAbstract {

    public MlPacketListener() {
        super(PacketListenerPriority.LOWEST);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getUser() == null) return;
        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
            if (player == null) return;
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
            int windowId = click.getWindowId();
            int slot = click.getSlot();
            MlManager.INSTANCE.onWindowClick(player);
            if (MlMenuManager.INSTANCE.isMenuWindow(player, windowId)) {
                event.setCancelled(true);
                GrimAPI.INSTANCE.getScheduler().getGlobalRegionScheduler().execute(
                        GrimAPI.INSTANCE.getGrimPlugin(),
                        () -> MlMenuManager.INSTANCE.handleClick(player, windowId, slot));
            }
        } else if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
            if (player != null) MlMenuManager.INSTANCE.handleClose(player);
        } else if (event.getPacketType() == PacketType.Play.Client.PLAYER_DIGGING) {
            GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
            if (player == null) return;
            WrapperPlayClientPlayerDigging digging = new WrapperPlayClientPlayerDigging(event);
            if (digging.getAction() == DiggingAction.DROP_ITEM || digging.getAction() == DiggingAction.DROP_ITEM_STACK) {
                MlManager.INSTANCE.onDrop(player);
            }
        }
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getUser() == null) return;
        if (event.getPacketType() == PacketType.Play.Server.OPEN_WINDOW) {
            GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
            if (player == null) return;
            WrapperPlayServerOpenWindow window = new WrapperPlayServerOpenWindow(event);
            if (!MlMenuManager.INSTANCE.isMenuWindow(player, window.getContainerId())) {
                MlManager.INSTANCE.onWindowOpen(player, isContainerWindow(window.getType(), event.getServerVersion()));
                MlMenuManager.INSTANCE.handleClose(player);
            }
        } else if (event.getPacketType() == PacketType.Play.Server.CLOSE_WINDOW) {
            GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
            if (player == null) return;
            MlMenuManager.INSTANCE.handleServerClose(player, new WrapperPlayServerCloseWindow(event).getWindowId());
        } else if (event.getPacketType() == PacketType.Play.Server.COLLECT_ITEM) {
            GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
            if (player == null) return;
            WrapperPlayServerCollectItem collect = new WrapperPlayServerCollectItem(event);
            if (collect.getCollectorEntityId() == player.entityID) {
                MlManager.INSTANCE.onPickup(player);
            }
        }
    }

    private static boolean isContainerWindow(int type, ServerVersion version) {
        if (type >= 0 && type <= 5) return true;
        if (version.isOlderThan(ServerVersion.V_1_17)) return type == 14 || type == 15;
        return type == 16 || type == 17;
    }
}
