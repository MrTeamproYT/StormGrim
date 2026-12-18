package ac.grim.grimac.checks.type;

import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerCloseWindow;
import org.jetbrains.annotations.MustBeInvokedByOverriders;

public class InventoryCheck extends BlockPlaceCheck implements PacketReceiveListener {

    protected static final long NONE = Long.MAX_VALUE;

    protected long closeTransaction = NONE;
    protected int closePacketsToSkip;
    private boolean closingInventory;

    public InventoryCheck(GrimPlayer player) {
        super(player);
    }

    @Override
    protected void onFlag() {
        if (violations >= 1.0) {
            player.blockInventoryInteractions();
        }
    }



    private long quickEpisodeId = -1L;
    private boolean quickEpisodeAllowed;

    protected boolean singleQuickOpenClickClose(long now) {
        if (player.inventorySession == null) return false;
        long id = player.inventorySession.episodeId();
        if (quickEpisodeId != id) {
            quickEpisodeId = id;
            long begin = Math.max(player.inventorySession.startAt(), player.inventorySession.lastOpenAt());
            long click = player.inventorySession.lastClickAt();
            long close = player.inventorySession.lastCloseAt();
            quickEpisodeAllowed = begin > 0L && click >= begin && now - begin <= 400L
                    && (close <= 0L || (close >= click && close - begin <= 400L));
        }
        return quickEpisodeAllowed && now - Math.max(player.inventorySession.startAt(),
                player.inventorySession.lastOpenAt()) <= 400L;
    }

    protected boolean slowedMovementExempt(double horizontal) {
        return player.packetStateData.isSlowedByUsingItem() && horizontal <= 0.08D;
    }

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




    protected boolean isContainerWindow(int windowId) {
        return player.inventory.isContainerWindow(windowId);
    }

    protected boolean isPlayerInventoryWindow(int windowId) {
        return player.inventory.isPlayerInventoryWindow(windowId);
    }

    protected boolean isKnownWindow(int windowId) {
        return player.inventory.isKnownWindow(windowId);
    }


    protected boolean isRealClose(int windowId) {
        return !player.inventory.isFakeClose(windowId);
    }



    protected boolean isSyntheticClose() {
        return closingInventory || player.inventory.isSyntheticClose();
    }


    protected long inventoryActivityStart(long fallback) {
        return player.inventoryActivityStart > 0L ? player.inventoryActivityStart : fallback;
    }


    protected long effectiveInventoryOpenTime(long now) {
        if (player.inventorySession != null && player.inventorySession.startAt() > 0L) {
            return player.inventorySession.startAt();
        }
        return inventoryActivityStart(player.lastInventoryOpen > 0L
                ? player.lastInventoryOpen
                : (player.lastInventoryClickAt > 0L ? player.lastInventoryClickAt : now));
    }

    protected boolean inventoryContextActive() {

        if (player.inventoryContextActive()) return true;
        if (player.hasInventoryOpen && !inventoryClosePending()) return true;
        return inventoryCycleSuspicious(System.currentTimeMillis());
    }

    protected boolean inventoryGuiOpen() {
        if (inventoryClosePending()) return false;
        return player.hasInventoryOpen
                || player.inventory.openWindowID != 0
                || player.inventory.serverOpenWindowID != 0;
    }

    protected boolean recentInventoryClick(long windowMs) {
        if (player.recentInventoryClick(windowMs)) return true;
        return player.lastInventoryClickAt > 0L
                && System.currentTimeMillis() - player.lastInventoryClickAt <= windowMs;
    }

    /**
     * Applies a suspicion-preserving decay for a tick that was skipped due to a
     * legitimate exemption. Repeated exempt ticks reduce the decay rate based on
     * the exempt share of the episode, and a small suspicion carry is never wiped
     * by one exemption.
     */
    protected double decayOnExempt(double buffer, double requestedDecay) {
        if (buffer <= 0.0D) return 0.0D;
        if (player.inventorySession == null) {
            return Math.max(0.0D, buffer - requestedDecay * 0.5D);
        }
        player.inventorySession.recordExemption();
        double ratio = player.inventorySession.exemptRatio();
        double factor = ratio > 0.75D ? 0.15D : (ratio > 0.5D ? 0.35D : 0.5D);
        double floor = Math.min(buffer, 0.05D);
        return Math.max(floor, buffer - requestedDecay * factor);
    }

    protected boolean inventoryClosePending() {
        return player.inventoryContainerClosePending();
    }

    protected boolean inventoryCycleSuspicious(long now) {
        return player.inventoryCycleSuspicious(now);
    }

    @Override
    @MustBeInvokedByOverriders
    public void onPacketReceive(final PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            long now = System.currentTimeMillis();



            if (now < player.inventoryInteractionBlockedUntil) {
                player.inventory.needResend = true;
                if (shouldModifyPackets()) {
                    event.setCancelled(true);
                    player.onPacketCancel();
                }
                return;
            }

            if (closeTransaction != NONE) {
                player.inventory.needResend = true;
                if (shouldModifyPackets()) {
                    event.setCancelled(true);
                    player.onPacketCancel();
                }
            }
        } else if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {



            if (closeTransaction != NONE && closePacketsToSkip > 0) {
                closePacketsToSkip--;
            }
        }
    }

    public void closeInventory() {
        if (closeTransaction != NONE || closingInventory) {
            return;
        }

        closingInventory = true;
        try {


            int windowId = player.inventory.openWindowID != 0
                    ? player.inventory.openWindowID
                    : player.inventory.serverOpenWindowID;

            player.user.writePacket(new WrapperPlayServerCloseWindow(windowId));




            long now = System.currentTimeMillis();
            boolean selfInventoryClose = player.inventory.openWindowID == 0
                    && player.inventory.serverOpenWindowID == 0;
            player.lastInventoryCloseAt = now;
            if (selfInventoryClose) {
                player.recordSelfInventoryClose(now);
            }
            player.hasInventoryOpen = false;
            if (player.inventorySession != null) player.inventorySession.onClose(now);
            player.inventory.closeActiveInventory();
            player.inventoryDesyncStatus = ac.grim.grimac.utils.inventory.InventoryDesyncStatus.NOT_DESYNCED;

            player.sendTransaction();

            int transaction = player.lastTransactionSent.get();
            closeTransaction = transaction;
            closePacketsToSkip = 0;
            player.latencyUtils.addRealTimeTask(transaction, () -> {
                if (closeTransaction == transaction) {
                    closeTransaction = NONE;
                    closePacketsToSkip = 0;
                }
            });

            player.user.flushPackets();
        } finally {
            closingInventory = false;
        }
    }
}
