package ac.grim.grimac.events.packets;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.data.packetentity.PacketEntitySelf;
import ac.grim.grimac.utils.inventory.InventoryDesyncStatus;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClientStatus;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClientStatus.Action;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerOpenWindow;

public class PacketPlayerWindow extends PacketListenerAbstract {

    public PacketPlayerWindow() {
        super(PacketListenerPriority.LOW);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType()) && !event.isCancelled()) {
            GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
            if (player == null) return;

            player.inventorySession.onMove(System.currentTimeMillis(),
                    Math.hypot(player.x - player.lastX, player.z - player.lastZ));
            player.inventorySession.recordTick(player.inventoryContextActive());
            player.inventory.expireClientClaimedClose(System.currentTimeMillis());

            if (player.hasInventoryOpen && isNearNetherPortal(player)) {
                handleInventoryClose(player, InventoryDesyncStatus.NETHER_PORTAL);
            }
        }


        if (event.getPacketType() == PacketType.Play.Client.CLIENT_STATUS) {
            WrapperPlayClientClientStatus wrapper = new WrapperPlayClientClientStatus(event);

            if (wrapper.getAction() == Action.OPEN_INVENTORY_ACHIEVEMENT) {
                GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
                if (player == null) return;

                handleInventoryOpen(player);
            }
        }


        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW && !event.isCancelled()) {
            GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
            if (player == null) return;
            long now = System.currentTimeMillis();
            if (now < player.inventoryInteractionBlockedUntil) {

                return;
            }
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
            int windowId = click.getWindowId();
            int menuSize = player.inventory.menu == null ? 0 : player.inventory.menu.getSlots().size();
            int clickSlot = click.getSlot();



            int maxSlotExclusive = windowId == 0 ? menuSize : Math.max(menuSize, 128);
            boolean validSlot = clickSlot == -999 || (clickSlot >= -1 && clickSlot < maxSlotExclusive);
            boolean validWindow = player.inventory.isKnownWindow(windowId)
                    && player.inventory.acceptsClicks(windowId)
                    && click.getWindowClickType() != WrapperPlayClientClickWindow.WindowClickType.UNKNOWN
                    && validSlot;
            if (!validWindow) {


                if (player.inventoryDebug) {
                    ac.grim.grimac.utils.anticheat.LogUtil.info("[PlayerDebug] " + player.user.getName() + " CLICK-INVALID slot=" + click.getSlot() + " button=" + click.getButton() + " type=" + click.getWindowClickType() + " window=" + windowId + " invOpen=" + player.hasInventoryOpen + " ms=" + now);
                }
                return;
            }

            boolean openBeforeClick = player.hasInventoryOpen;
            player.inventoryOpenBeforeClick = openBeforeClick;
            player.inventoryRecentBeforeClick = player.isInventoryInteractionRecent();
            if (windowId == 0 && player.inventory.isPlayerInventoryWindow(windowId)
                    && !openBeforeClick && player.lastSelfInventoryCloseAt > 0L
                    && now - player.lastSelfInventoryCloseAt <= 250L) {
                player.recordInventoryQuickReopen(now);
            }

            player.lastInventoryClickAt = now;
            player.inventoryInteractionUntil = now + 600L;
            player.inventorySession.onClick(now, openBeforeClick, player.isConfirmedFakeCloseCycle(400L, now));
            if (player.inventoryDebug) {
                ac.grim.grimac.utils.anticheat.LogUtil.info("[PlayerDebug] " + player.user.getName() + " CLICK slot=" + click.getSlot() + " button=" + click.getButton() + " type=" + click.getWindowClickType() + " window=" + windowId + " invOpen=" + player.hasInventoryOpen + " ms=" + now);
            }





            if (PacketEvents.getAPI().getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_1_9)
                    && player.getClientVersion().isOlderThanOrEquals(ClientVersion.V_1_8)) {
                handleInventoryOpen(player);
            }

            if (player.getClientVersion().isNewerThan(ClientVersion.V_1_8)) {
                handleInventoryOpen(player);
            }
        }

        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW && !event.isCancelled()) {
            GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
            if (player == null) return;

            com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow close =
                    new com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow(event);
            int id = close.getWindowId();
            if (player.inventory.isFakeClose(id)) {
                return;
            }

            if (id != 0 && player.inventory.claimClientClose(id)) {
                handleClientClaimedContainerClose(player, id);
                return;
            }

            if (id != 0) {
                return;
            }

            handleInventoryClose(player, InventoryDesyncStatus.NOT_DESYNCED);
        }
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getPacketType() == PacketType.Play.Server.RESPAWN) {
            GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
            if (player == null) return;

            player.sendTransaction();

            player.latencyUtils.addRealTimeTask(player.lastTransactionSent.get(),
                    () -> handleInventoryClose(player, InventoryDesyncStatus.NOT_DESYNCED));
        } else if (event.getPacketType() == PacketType.Play.Server.OPEN_WINDOW) {
            WrapperPlayServerOpenWindow wrapper = new WrapperPlayServerOpenWindow(event);

            GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
            if (player == null) return;

            player.sendTransaction();

            String legacyType = wrapper.getLegacyType();
            int modernType = wrapper.getType();
            InventoryDesyncStatus inventoryDesyncStatus = getContainerDesyncStatus(player, legacyType, modernType);

            player.latencyUtils.addRealTimeTask(player.lastTransactionSent.get(),
                    () -> {
                        if (inventoryDesyncStatus == InventoryDesyncStatus.NOT_DESYNCED) {
                            handleInventoryOpen(player);
                        } else {
                            handleInventoryClose(player, inventoryDesyncStatus);
                        }
                    });
        } else if (event.getPacketType() == PacketType.Play.Server.OPEN_HORSE_WINDOW) {
            GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
            if (player == null) return;

            player.sendTransaction();

            player.latencyUtils.addRealTimeTask(player.lastTransactionSent.get(),
                    () -> handleInventoryOpen(player));
        } else if (event.getPacketType() == PacketType.Play.Server.CLOSE_WINDOW) {
            GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
            if (player == null) return;

            player.sendTransaction();



            player.latencyUtils.addRealTimeTask(player.lastTransactionSent.get(), () -> {
                player.inventoryDesyncStatus = InventoryDesyncStatus.NOT_DESYNCED;
                if (player.inventoryDebug) {
                    ac.grim.grimac.utils.anticheat.LogUtil.info("[PlayerDebug] " + player.user.getName() + " SERVER-CLOSE-CONFIRMED ms=" + System.currentTimeMillis());
                }
            });
        }
    }

    private void handleInventoryOpen(GrimPlayer player) {
        long now = System.currentTimeMillis();
        if (!player.hasInventoryOpen) {
            player.lastInventoryOpen = now;



            if (player.lastInventoryCloseAt == 0L || now - player.lastInventoryCloseAt > 1500L) {
                if (player.inventoryActivityStart == 0L || player.canResetInventoryActivity(now)) {
                    player.inventoryActivityStart = now;
                    player.inventorySession.startEpisode(now);
                }
            }
        }

        player.hasInventoryOpen = true;
        player.inventoryInteractionUntil = Math.max(player.inventoryInteractionUntil, now + 600L);
        player.inventorySession.onOpen(now);
        if (player.inventoryDebug && player.lastInventoryOpen == now) {
            ac.grim.grimac.utils.anticheat.LogUtil.info("[PlayerDebug] " + player.user.getName() + " OPEN invOpen=" + player.hasInventoryOpen + " ms=" + now);
        }
    }






    private void handleClientClaimedContainerClose(GrimPlayer player, int windowId) {


        if (player.inventoryDebug) {
            ac.grim.grimac.utils.anticheat.LogUtil.info("[PlayerDebug] " + player.user.getName() + " CLOSE-CLAIM window=" + windowId + " ms=" + System.currentTimeMillis());
        }
    }

    private void handleInventoryClose(GrimPlayer player, InventoryDesyncStatus desyncStatus) {
        long now = System.currentTimeMillis();
        boolean selfInventoryClose = player.inventory.openWindowID == 0
                && player.inventory.serverOpenWindowID == 0;
        player.lastInventoryCloseAt = now;
        if (selfInventoryClose) {
            if (player.lastInventoryClickAt > 0L && now - player.lastInventoryClickAt <= 120L) {
                player.recordRapidInventoryClickClose(now);
            }
            player.recordSelfInventoryClose(now);
        }
        player.hasInventoryOpen = false;
        player.inventorySession.onClose(now);
        player.inventory.closeActiveInventory();
        player.inventoryDesyncStatus = desyncStatus;
        if (player.inventoryDebug) {
            ac.grim.grimac.utils.anticheat.LogUtil.info("[PlayerDebug] " + player.user.getName() + " CLOSE status=" + desyncStatus + " ms=" + player.lastInventoryCloseAt);
        }
    }

    public InventoryDesyncStatus getContainerDesyncStatus(GrimPlayer player, String legacyType, int modernType) {

        if (player.getClientVersion().isOlderThanOrEquals(ClientVersion.V_1_8) &&
                ("minecraft:beacon".equals(legacyType) || modernType == 8)) {
            return player.inventoryDesyncStatus = InventoryDesyncStatus.BEACON;
        }

        if (isNearNetherPortal(player)) {
            return player.inventoryDesyncStatus = InventoryDesyncStatus.NETHER_PORTAL;
        }

        return player.inventoryDesyncStatus = InventoryDesyncStatus.NOT_DESYNCED;
    }

    public boolean isNearNetherPortal(GrimPlayer player) {

        if (player.getClientVersion().isOlderThanOrEquals(ClientVersion.V_1_12_1) &&
                player.pointThreeEstimator.isNearNetherPortal) {
            PacketEntitySelf playerEntity = player.compensatedEntities == null ? null : player.compensatedEntities.self;
            if (playerEntity == null) return false;

            return !playerEntity.inVehicle() && playerEntity.passengers.isEmpty();
        }

        return false;
    }
}
