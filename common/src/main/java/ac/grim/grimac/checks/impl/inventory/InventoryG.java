package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClientStatus;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;

@CheckData(name = "InventoryG", stableKey = "grim.inventory.entity_action_open", setback = 3, description = "Sent a entity action packet while inventory is open", experimental = true)
public class InventoryG extends InventoryCheck {
    private boolean clientInventoryOpen;
    private double buffer;

    public InventoryG(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (player.packetStateData.lastPacketWasTeleport) return;
        super.onPacketReceive(event);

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

        if (event.getPacketType() == PacketType.Play.Client.ENTITY_ACTION) {
            WrapperPlayClientEntityAction wrapper = new WrapperPlayClientEntityAction(event);
            WrapperPlayClientEntityAction.Action action = wrapper.getAction();

            if (action == WrapperPlayClientEntityAction.Action.STOP_SNEAKING
                    || action == WrapperPlayClientEntityAction.Action.STOP_SPRINTING
                    || action == WrapperPlayClientEntityAction.Action.START_SNEAKING) {
                return;
            }
            if (player.inVehicle() || player.isFlying || player.isGliding) return;

            if (player.hasInventoryOpen || clientInventoryOpen) {
                if (++buffer > 2 && flagAndAlert() && !isNoSetbackPermission()) {
                    closeInventory();
                    buffer = 1;
                }
            } else {
                buffer = Math.max(0, buffer - 0.25);
                reward();
            }
        }
    }
}
