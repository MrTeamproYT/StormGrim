package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.checks.CheckData;


import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;

@CheckData(name = "AutoCrystalA", description = "Attacked end crystal while inventory was open", experimental = true)
public class AutoCrystalA extends InventoryCheck {
    private double buffer;

    public AutoCrystalA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (event.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY) return;
        WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
        if (interact.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) return;

        PacketEntity entity = player.compensatedEntities.entityMap.get(interact.getEntityId());
        if (entity == null || entity.getType() != EntityTypes.END_CRYSTAL) return;

        if (!player.inventoryContextActive()) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (System.currentTimeMillis() - player.joinTime < 5000L) return;

        buffer += 1.0;
        if (buffer > 1.0 && flagAndAlert("inventoryOpen")) {
            if (shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
                player.inventory.needResend = true;
            }
            closeInventory();
            player.dropHeldEndCrystals();
            buffer = 0.5;
        }
    }
}
