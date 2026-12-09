package ac.grim.grimac.checks.impl.elytra;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;

@CheckData(name = "ElytraK", description = "Started gliding too soon after elytra swap", experimental = true)
public class ElytraK extends Check implements PacketReceiveListener {
    private double buffer;

    public ElytraK(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.ENTITY_ACTION) return;
        WrapperPlayClientEntityAction action = new WrapperPlayClientEntityAction(event);
        if (action.getAction() != WrapperPlayClientEntityAction.Action.START_FLYING_WITH_ELYTRA) return;
        if (player.gamemode == GameMode.SPECTATOR || player.gamemode == GameMode.CREATIVE) return;
        if (player.compensatedEntities.self.isDead || player.inVehicle() || player.isInBed) return;
        if (player.packetStateData.lastPacketWasTeleport) return;

        boolean open = player.hasInventoryOpen;
        long sinceEquip = System.currentTimeMillis() - player.lastElytraEquipAt;
        boolean recentEquip = sinceEquip >= 0 && sinceEquip <= 4000L;

        if (open) {
            buffer += 2.0;
            if (flagAndAlert("open sinceEquip=" + sinceEquip + "ms")) {
                block(event);
            }
            return;
        }

        if (!recentEquip) {
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }

        double gain;
        if (sinceEquip < 200L) gain = 4.0;
        else if (sinceEquip < 800L) gain = 3.0;
        else if (sinceEquip < 1500L) gain = 2.0;
        else if (sinceEquip < 2500L) gain = 0.75;
        else gain = 0.25;
        buffer += gain;

        double threshold = sinceEquip < 1500L ? 1.0 : 2.5;
        if (buffer > threshold && flagAndAlert("sinceEquip=" + sinceEquip + "ms buf=" + String.format(java.util.Locale.ROOT, "%.2f", buffer))) {
            block(event);
            buffer = Math.min(buffer, 2.0);
        }
    }

    private void block(PacketReceiveEvent event) {
        if (shouldModifyPackets()) {
            event.setCancelled(true);
            player.onPacketCancel();
        }
        player.elytraBlockedUntil = System.currentTimeMillis() + 1000L;
        player.getSetbackTeleportUtil().executeNonSimulatingForceResync();
    }
}
