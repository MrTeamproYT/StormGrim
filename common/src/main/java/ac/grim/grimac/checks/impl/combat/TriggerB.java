package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.combat.TriggerUtil;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClientStatus;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow;

@CheckData(name = "TriggerB", description = "Attacked while inventory was open", setback = 3, experimental = true)
public class TriggerB extends Check implements PacketReceiveListener {
    private boolean clientInventoryOpen;
    private double buffer;

    public TriggerB(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.CLIENT_STATUS) {
            WrapperPlayClientClientStatus status = new WrapperPlayClientClientStatus(event);
            if (status.getAction() == WrapperPlayClientClientStatus.Action.OPEN_INVENTORY_ACHIEVEMENT) {
                clientInventoryOpen = true;
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow click =
                    new com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow(event);
            if (click.getWindowId() == 0) {
                clientInventoryOpen = true;
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            WrapperPlayClientCloseWindow close = new WrapperPlayClientCloseWindow(event);
            if (close.getWindowId() == 0) {
                clientInventoryOpen = false;
            }
            return;
        }

        int entityId = TriggerUtil.getAttackEntityId(event);
        if (entityId == -1) return;
        if (player.gamemode == GameMode.SPECTATOR) return;
        if (player.getClientVersion().isOlderThan(ClientVersion.V_1_9)) return;

        if (player.hasInventoryOpen || clientInventoryOpen) {
            if (++buffer > 2) {
                if (flagAndAlert("window=" + (player.hasInventoryOpen ? "container" : "player"))) {
                    buffer = 1;
                }
            }
        } else {
            buffer = Math.max(0, buffer - 0.1);
        }
    }
}
