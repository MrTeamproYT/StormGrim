package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerBlockPlacement;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUseItem;

@CheckData(name = "InventoryR", setback = 1, decay = 0.25, description = "Used item while inventory was open", experimental = true)
public class InventoryR extends InventoryCheck {
    private long openTime;
    private boolean wasOpen;
    private boolean useStartedBeforeOpen;

    public InventoryR(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(final PacketReceiveEvent event) {
        super.onPacketReceive(event);
        long now = System.currentTimeMillis();
        boolean open = inventoryCycleSuspicious(now) || (inventoryContextActive() && !inventoryClosePending());
        if (!open) {
            wasOpen = false;
            useStartedBeforeOpen = false;
            reward();
            return;
        }
        if (!wasOpen) {
            openTime = effectiveInventoryOpenTime(now);
            wasOpen = true;
            useStartedBeforeOpen = player.packetStateData.isSlowedByUsingItem();
        }

        boolean useItem = false;
        if (event.getPacketType() == PacketType.Play.Client.USE_ITEM) {
            useItem = true;
        } else if (event.getPacketType() == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT
                && player.getClientVersion().isOlderThan(ClientVersion.V_1_9)) {
            WrapperPlayClientPlayerBlockPlacement wrapper = new WrapperPlayClientPlayerBlockPlacement(event);
            useItem = wrapper.getFace() == com.github.retrooper.packetevents.protocol.world.BlockFace.OTHER;
        }

        if (!useItem) return;
        if (player.serverOpenedInventoryThisTick) return;
        long openFor = System.currentTimeMillis() - openTime;
        if (openFor < 50) return;
        if (System.currentTimeMillis() - player.joinTime < 5000) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (useStartedBeforeOpen && player.packetStateData.isSlowedByUsingItem()) return;
        if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident() || player.firstBreadKB != null || player.firstBreadExplosion != null) return;

        if (flagAndAlert()) {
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
