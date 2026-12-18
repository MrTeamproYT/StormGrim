package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;

@CheckData(name = "InventoryM", setback = 1, decay = 0.25, description = "Performed digging action while inventory was open", experimental = true)
public class InventoryM extends InventoryCheck {
    private long openTime;
    private boolean wasOpen;

    public InventoryM(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(final PacketReceiveEvent event) {
        super.onPacketReceive(event);
        long now = System.currentTimeMillis();
        boolean suspiciousCycle = inventoryCycleSuspicious(now);
        boolean open = suspiciousCycle || (inventoryContextActive() && !inventoryClosePending());
        if (!open) {
            wasOpen = false;
            reward();
            return;
        }
        if (!wasOpen) {
            openTime = inventoryActivityStart(System.currentTimeMillis());
            wasOpen = true;
        }
        if (event.getPacketType() != PacketType.Play.Client.PLAYER_DIGGING) return;

        WrapperPlayClientPlayerDigging wrapper = new WrapperPlayClientPlayerDigging(event);
        DiggingAction action = wrapper.getAction();
        if (action != DiggingAction.DROP_ITEM && action != DiggingAction.DROP_ITEM_STACK && action != DiggingAction.SWAP_ITEM_WITH_OFFHAND) {
            return;
        }

        if (action == DiggingAction.SWAP_ITEM_WITH_OFFHAND && !suspiciousCycle) return;

        if (inventoryClosePending() && !suspiciousCycle) return;
        if (player.serverOpenedInventoryThisTick) return;
        if (System.currentTimeMillis() - openTime < 300) return;
        if (System.currentTimeMillis() - player.joinTime < 5000) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident() || player.firstBreadKB != null || player.firstBreadExplosion != null) return;

        if (flagAndAlert("action=" + action)) {
            if (shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
            }
            if (!isNoSetbackPermission()) {
                closeInventory();
            }
        }
    }
}
