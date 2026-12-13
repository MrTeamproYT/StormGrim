package ac.grim.grimac.checks.type;

import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerCloseWindow;
import org.jetbrains.annotations.MustBeInvokedByOverriders;

public class InventoryCheck extends BlockPlaceCheck implements PacketReceiveListener {
    // Impossible transaction ID
    protected static final long NONE = Long.MAX_VALUE;

    protected long closeTransaction = NONE;
    protected int closePacketsToSkip;

    public InventoryCheck(GrimPlayer player) {
        super(player);
    }

    @Override
    protected void onFlag() {
        player.blockInventoryInteractions();
    }

    // Entity, piston and world-collision pushes move the player without any inventory input.
    // Movement-sensitive inventory checks must not treat that motion as the player walking.
    protected boolean isPushUncertain() {
        if (player.uncertaintyHandler == null || player.compensatedEntities.self == null) return false;

        if (!player.uncertaintyHandler.pushRange.isEmpty()) return true;
        if (player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(5)) return true;
        if (player.uncertaintyHandler.lastStationaryBoatCollision.hasOccurredSince(5)) return true;
        if (!player.uncertaintyHandler.blockPushes.isEmpty()) return true;

        for (double push : player.uncertaintyHandler.pistonX) {
            if (push != 0) return true;
        }
        for (double push : player.uncertaintyHandler.pistonY) {
            if (push != 0) return true;
        }
        for (double push : player.uncertaintyHandler.pistonZ) {
            if (push != 0) return true;
        }

        return false;
    }

    @Override
    @MustBeInvokedByOverriders
    public void onPacketReceive(final PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            if (System.currentTimeMillis() < player.inventoryInteractionBlockedUntil && shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
                player.inventory.needResend = true;
                return;
            }
            // Disallow any clicks if inventory is closing
            if (closeTransaction != NONE && shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
                player.inventory.needResend = true;
            }
        } else if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            // Players with high ping can close inventory faster than send transaction back
            if (closeTransaction != NONE && closePacketsToSkip-- <= 0) {
                closeTransaction = NONE;
            }
        }
    }

    public void closeInventory() {
        if (closeTransaction != NONE) {
            return;
        }

        int windowId = player.inventory.openWindowID;

        player.user.writePacket(new WrapperPlayServerCloseWindow(windowId));

        // Force close inventory on server side
        closePacketsToSkip = 1; // Sending close packet to itself, so skip it
        PacketEvents.getAPI().getProtocolManager().receivePacket(
                player.user.getChannel(), new WrapperPlayClientCloseWindow(windowId)
        );

        player.sendTransaction();

        int transaction = player.lastTransactionSent.get();
        closeTransaction = transaction;
        player.latencyUtils.addRealTimeTask(transaction, () -> {
            if (closeTransaction == transaction) {
                closeTransaction = NONE;
            }
        });

        player.user.flushPackets();
    }
}
