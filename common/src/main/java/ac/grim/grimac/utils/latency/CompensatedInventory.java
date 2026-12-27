package ac.grim.grimac.utils.latency;

import ac.grim.grimac.checks.GrimProcessor;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.checks.type.PacketSendListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockPlace;
import ac.grim.grimac.utils.inventory.EquipmentType;
import ac.grim.grimac.utils.inventory.Inventory;
import ac.grim.grimac.utils.inventory.inventory.AbstractContainerMenu;
import ac.grim.grimac.utils.inventory.inventory.MenuType;
import ac.grim.grimac.utils.inventory.inventory.NotImplementedMenu;
import ac.grim.grimac.utils.lists.CorrectingPlayerInventoryStorage;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemType;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.InteractionHand;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCreativeInventoryAction;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUseItem;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerOpenHorseWindow;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerOpenWindow;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPlayerInventory;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;
import lombok.Getter;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;


public class CompensatedInventory extends GrimProcessor implements PacketReceiveListener, PacketSendListener {
    private static final int PLAYER_INVENTORY_CASE = -1;
    private static final int UNSUPPORTED_INVENTORY_CASE = -2;

    public final Inventory inventory;

    public AbstractContainerMenu menu;

    public boolean isPacketInventoryActive = true;
    public boolean needResend = false;
    public int stateID = 0;
    public int openWindowID = 0;



    public int serverOpenWindowID = 0;


    public int lastClosedWindowID = 0;
    private long lastClosedWindowAt = 0L;



    private int clientClaimedCloseWindowID = 0;
    private long clientClaimedCloseAt = 0L;


    private int serverClosingWindowID = 0;
    private static final long CLIENT_CLAIMED_CLOSE_TIMEOUT_MS = 1500L;



    private boolean syntheticClose = false;



    private int packetSendingInventorySize = PLAYER_INVENTORY_CASE;




    @Getter
    private ItemStack startOfTickStack = ItemStack.EMPTY;

    public CompensatedInventory(GrimPlayer player) {
        super(player);

        CorrectingPlayerInventoryStorage storage = new CorrectingPlayerInventoryStorage(player, 46);
        inventory = new Inventory(player, storage);

        menu = inventory;
    }

    /**
     * @return true if the window ID belongs to the player's own inventory.
     * A player inventory click is only valid while no container window is open.
     */
    public boolean isPlayerInventoryWindow(int windowId) {


        return windowId == 0 && serverOpenWindowID == 0;
    }

    /**
     * @return true if the window ID belongs to a container we know the server has opened.
     * This includes windows whose transaction has not been acknowledged yet.
     */
    public boolean isContainerWindow(int windowId) {
        return windowId != 0 && (windowId == openWindowID || windowId == serverOpenWindowID);
    }

    public boolean isKnownWindow(int windowId) {
        return isPlayerInventoryWindow(windowId) || isContainerWindow(windowId);
    }

    /**
     * @return true while the client closed a server-opened container but the server
     * has not confirmed the close yet. The window stays authoritative for the
     * inventory model, but checks must not treat ordinary post-close movement as
     * "moving with the GUI open".
     */
    public boolean isContainerClosePending() {
        if (clientClaimedCloseWindowID == 0 || serverOpenWindowID == 0) return false;
        if (clientClaimedCloseWindowID != serverOpenWindowID) return false;
        return System.currentTimeMillis() - clientClaimedCloseAt <= CLIENT_CLAIMED_CLOSE_TIMEOUT_MS;
    }

    public int getClientClaimedCloseWindowID() {
        return clientClaimedCloseWindowID;
    }

    /**
     * Records a client-side close of a server-opened container without clearing
     * the trusted window. Returns true when the close was recorded as pending.
     */
    public boolean claimClientClose(int windowId) {
        if (windowId == 0) return false;
        if (serverOpenWindowID == 0 || windowId != serverOpenWindowID) return false;
        if (isContainerClosePending() && clientClaimedCloseWindowID == windowId) return false;
        long now = System.currentTimeMillis();
        clientClaimedCloseWindowID = windowId;
        clientClaimedCloseAt = now;
        if (player.lastInventoryClickAt > 0L && now - player.lastInventoryClickAt <= 120L) {
            player.recordRapidInventoryClickClose(now);
        }
        player.lastInventoryCloseAt = now;
        if (player.inventorySession != null) player.inventorySession.onClose(now);
        return true;
    }

    /**
     * Expires a stale client close claim. This is the only non-server path that
     * releases the trusted window, and it is deliberately longer than a normal
     * client close -> server processing round trip.
     */
    public boolean expireClientClaimedClose(long now) {
        if (clientClaimedCloseWindowID == 0) return false;
        if (now - clientClaimedCloseAt <= CLIENT_CLAIMED_CLOSE_TIMEOUT_MS) return false;
        int closed = clientClaimedCloseWindowID;
        clientClaimedCloseWindowID = 0;
        clientClaimedCloseAt = 0L;
        if (closed == serverOpenWindowID || closed == openWindowID) {
            player.lastInventoryCloseAt = now;
            player.hasInventoryOpen = false;
            if (player.inventorySession != null) player.inventorySession.onClose(now);
            closeActiveInventory();
        }
        return true;
    }

    /**
     * @return true for a container window that was closed very recently.
     * A click can already be in flight when the client receives CLOSE_WINDOW.
     */
    public boolean isRecentlyClosedWindow(int windowId) {
        if (windowId == 0 || windowId != lastClosedWindowID) return false;
        long grace = Math.max(1000L, Math.min(5000L, player.getTransactionPing() * 2L + 500L));
        return System.currentTimeMillis() - lastClosedWindowAt <= grace;
    }

    /**
     * @return true if this CLOSE_WINDOW packet cannot belong to the window that is actually open.
     * Fake closes are a common way to hide inventory activity from packet-based checks.
     */
    public boolean isFakeClose(int windowId) {



        if (openWindowID == 0 && serverOpenWindowID == 0) {
            return windowId != 0;
        }



        if (windowId != 0 && isContainerClosePending() && windowId == clientClaimedCloseWindowID) {
            return true;
        }


        if (windowId != 0 && serverClosingWindowID != 0 && windowId == serverClosingWindowID) {
            return true;
        }




        int activeWindow = serverOpenWindowID != 0 ? serverOpenWindowID : openWindowID;

        if (windowId == 0) {


            return serverOpenWindowID != 0;
        }

        return windowId != activeWindow;
    }

    /**
     * @return true if the window is known and the client has not already
     * claimed to close it. Clicks for a pending close must not be simulated.
     */
    public boolean acceptsClicks(int windowId) {
        if (!isKnownWindow(windowId)) return false;
        return clientClaimedCloseWindowID == 0 || windowId != clientClaimedCloseWindowID;
    }

    public boolean isSyntheticClose() {
        return syntheticClose;
    }

    public void setSyntheticClose(boolean syntheticClose) {
        this.syntheticClose = syntheticClose;
    }


    private void markPlayerSlotAsChanged(int clicked) {

        if (openWindowID == 0) {
            inventory.getInventoryStorage().handleClientClaimedSlotSet(clicked);
            return;
        }



        if (menu instanceof NotImplementedMenu) return;



        int nonPlayerInvSize = menu.getSlots().size() - 36 + 9;
        int playerInvSlotclicked = clicked - nonPlayerInvSize;

        inventory.getInventoryStorage().handleClientClaimedSlotSet(playerInvSlotclicked);
    }

    public ItemStack getItemInHand(InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? getHeldItem() : getOffHand();
    }

    /**
     * Marks that the server has updated a slot by the specified ID in the specified inventory ID.
     * @param clicked the updated slot
     * @param windowID the inventory ID
     */
    private static int toInventoryStorageSlot(int slot) {
        if (slot >= 0 && slot < 9) return slot + Inventory.HOTBAR_OFFSET;
        if (slot >= 9 && slot < 36) return slot;
        if (slot >= 36 && slot < 40) return 43 - slot;
        if (slot == 40) return Inventory.SLOT_OFFHAND;
        return -1;
    }

    private void markServerForChangingSlot(int clicked, int windowID) {

        if (packetSendingInventorySize == UNSUPPORTED_INVENTORY_CASE) return;

        if (packetSendingInventorySize == PLAYER_INVENTORY_CASE || windowID == 0) {

            inventory.getInventoryStorage().handleServerCorrectSlot(clicked);
            return;
        }

        int nonPlayerInvSize = menu.getSlots().size() - 36 + 9;
        int playerInvSlotclicked = clicked - nonPlayerInvSize;

        inventory.getInventoryStorage().handleServerCorrectSlot(playerInvSlotclicked);
    }

    public ItemStack getHeldItem() {
        ItemStack item = isPacketInventoryActive || player.platformPlayer == null ? inventory.getHeldItem() :
                player.platformPlayer.getInventory().getItemInHand();
        return item == null ? ItemStack.EMPTY : item;
    }

    public ItemStack getOffHand() {
        if (PacketEvents.getAPI().getServerManager().getVersion().isOlderThan(ServerVersion.V_1_9))
            return ItemStack.EMPTY;
        ItemStack item = isPacketInventoryActive || player.platformPlayer == null ? inventory.getOffhand() :
                player.platformPlayer.getInventory().getItemInOffHand();
        return item == null ? ItemStack.EMPTY : item;
    }

    public ItemStack getHelmet() {
        ItemStack item = isPacketInventoryActive || player.platformPlayer == null ? inventory.getHelmet() :
                player.platformPlayer.getInventory().getHelmet();
        return item == null ? ItemStack.EMPTY : item;
    }

    public ItemStack getChestplate() {
        ItemStack item = isPacketInventoryActive || player.platformPlayer == null ? inventory.getChestplate() :
                player.platformPlayer.getInventory().getChestplate();
        return item == null ? ItemStack.EMPTY : item;
    }

    public ItemStack getLeggings() {
        ItemStack item = isPacketInventoryActive || player.platformPlayer == null ? inventory.getLeggings() :
                player.platformPlayer.getInventory().getLeggings();
        return item == null ? ItemStack.EMPTY : item;
    }

    public ItemStack getBoots() {
        ItemStack item = isPacketInventoryActive || player.platformPlayer == null ? inventory.getBoots() :
                player.platformPlayer.getInventory().getBoots();
        return item == null ? ItemStack.EMPTY : item;
    }

    private ItemStack getByEquipmentType(EquipmentType type) {
        return switch (type) {
            case HEAD -> getHelmet();
            case CHEST -> getChestplate();
            case LEGS -> getLeggings();
            case FEET -> getBoots();
            case OFFHAND -> getOffHand();
            case MAINHAND -> getHeldItem();
        };
    }

    public boolean hasItemType(ItemType type) {
        if (isPacketInventoryActive || player.platformPlayer == null)
            return inventory.hasItemType(type);


        for (ItemStack itemStack : player.platformPlayer.getInventory().getContents()) {
            if (itemStack != null && itemStack.getType() == type) return true;
        }
        return false;
    }

    @Override
    public void onPacketReceive(final PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.USE_ITEM) {
            WrapperPlayClientUseItem item = new WrapperPlayClientUseItem(event);

            ItemStack use = item.getHand() == InteractionHand.MAIN_HAND ? getHeldItem() : getOffHand();

            EquipmentType equipmentType = EquipmentType.getEquipmentSlotForItem(use);
            if (equipmentType != null) {
                int slot;
                switch (equipmentType) {
                    case HEAD -> slot = Inventory.SLOT_HELMET;
                    case CHEST -> slot = Inventory.SLOT_CHESTPLATE;
                    case LEGS -> slot = Inventory.SLOT_LEGGINGS;
                    case FEET -> slot = Inventory.SLOT_BOOTS;
                    default -> {
                        return;
                    }
                }

                ItemStack currentEquippedItem = getByEquipmentType(equipmentType);

                if (player.getClientVersion().isOlderThan(ClientVersion.V_1_19_4) && !currentEquippedItem.isEmpty())
                    return;


                int swapItemSlot = item.getHand() == InteractionHand.MAIN_HAND ? inventory.getSelected() + Inventory.HOTBAR_OFFSET : Inventory.SLOT_OFFHAND;



                inventory.getInventoryStorage().handleClientClaimedSlotSet(swapItemSlot);
                inventory.getInventoryStorage().setItem(swapItemSlot, currentEquippedItem);


                inventory.getInventoryStorage().handleClientClaimedSlotSet(slot);
                inventory.getInventoryStorage().setItem(slot, use);
            }
        } else if (event.getPacketType() == PacketType.Play.Client.PLAYER_DIGGING) {
            WrapperPlayClientPlayerDigging dig = new WrapperPlayClientPlayerDigging(event);


            if (player.getClientVersion().isOlderThanOrEquals(ClientVersion.V_1_8)) return;

            if (dig.getAction() == DiggingAction.DROP_ITEM) {
                ItemStack heldItem = getHeldItem();
                if (heldItem != null) {
                    heldItem.setAmount(heldItem.getAmount() - 1);
                    if (heldItem.getAmount() <= 0) {
                        heldItem = null;
                    }
                }
                inventory.setHeldItem(heldItem);
                inventory.getInventoryStorage().handleClientClaimedSlotSet(Inventory.HOTBAR_OFFSET + player.packetStateData.lastSlotSelected);
            }

            if (dig.getAction() == DiggingAction.DROP_ITEM_STACK) {
                inventory.setHeldItem(null);
                inventory.getInventoryStorage().handleClientClaimedSlotSet(Inventory.HOTBAR_OFFSET + player.packetStateData.lastSlotSelected);
            }
        } else if (event.getPacketType() == PacketType.Play.Client.HELD_ITEM_CHANGE) {
            final int slot = new WrapperPlayClientHeldItemChange(event).getSlot();


            if (slot > 8 || slot < 0) return;


            this.startOfTickStack = getHeldItem();
            inventory.setSelected(slot);
        } else if (event.getPacketType() == PacketType.Play.Client.CREATIVE_INVENTORY_ACTION) {
            WrapperPlayClientCreativeInventoryAction action = new WrapperPlayClientCreativeInventoryAction(event);
            if (player.gamemode != GameMode.CREATIVE) return;

            boolean valid = action.getSlot() >= 1 &&
                    (PacketEvents.getAPI().getServerManager().getVersion().isNewerThan(ServerVersion.V_1_8) ?
                            action.getSlot() <= 45 : action.getSlot() < 45);

            if (valid) {
                inventory.getSlot(action.getSlot()).set(action.getItemStack());
                inventory.getInventoryStorage().handleClientClaimedSlotSet(action.getSlot());
            }
        } else if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW && !event.isCancelled()) {
            if (System.currentTimeMillis() < player.inventoryInteractionBlockedUntil) {
                needResend = true;
                return;
            }
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);


            if (click.getWindowId() != openWindowID) {
                return;
            }


            if (!acceptsClicks(click.getWindowId())) {
                needResend = true;
                return;
            }


            if (menu instanceof NotImplementedMenu) {
                return;
            }


            Optional<Map<Integer, ItemStack>> slots = click.getSlots();
            slots.ifPresent(integerItemStackMap -> integerItemStackMap.keySet()
                    .forEach(s -> {
                        if (s >= 0 && s < 64) markPlayerSlotAsChanged(s);
                    }));

            int button = click.getButton();
            int slot = click.getSlot();
            WrapperPlayClientClickWindow.WindowClickType clickType = click.getWindowClickType();

            try {
                if (slot >= 0 && slot < menu.getSlots().size() && button >= 0 && button <= 40) {
                    menu.doClick(button, slot, clickType);
                }
            } catch (Exception ignored) {
                // Malformed client click must never reach the Netty event loop as an uncaught exception.
            }
        } else if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            WrapperPlayClientCloseWindow close = new WrapperPlayClientCloseWindow(event);
            if (isFakeClose(close.getWindowId())) {
                return;
            }




            if (close.getWindowId() != 0 && claimClientClose(close.getWindowId())) {
                needResend = false;
                return;
            }
            this.closeActiveInventory();
        } else if (isTickPacket(event.getPacketType())) {
            this.startOfTickStack = getHeldItem();
            this.expireClientClaimedClose(System.currentTimeMillis());
        }
    }

    public void markSlotAsResyncing(BlockPlace place) {

        if (place.hand == InteractionHand.MAIN_HAND) {
            inventory.getInventoryStorage().handleClientClaimedSlotSet(Inventory.HOTBAR_OFFSET + player.packetStateData.lastSlotSelected);
        } else {
            inventory.getInventoryStorage().handleServerCorrectSlot(Inventory.SLOT_OFFHAND);
        }
    }

    public void onBlockPlace(BlockPlace place) {
        if (player.gamemode != GameMode.CREATIVE && place.itemStack.getType() != ItemTypes.POWDER_SNOW_BUCKET) {
            markSlotAsResyncing(place);
            place.itemStack.setAmount(place.itemStack.getAmount() - 1);
        }
    }

    @Override
    public void onPacketSend(final PacketSendEvent event) {



        if (event.getPacketType() == PacketType.Play.Server.OPEN_WINDOW) {
            WrapperPlayServerOpenWindow open = new WrapperPlayServerOpenWindow(event);
            if (!event.isCancelled()) {


                long now = System.currentTimeMillis();
                if (clientClaimedCloseWindowID != 0 && now - clientClaimedCloseAt <= 250L) {
                    player.recordInventoryQuickReopen(now);
                }
                serverOpenWindowID = open.getContainerId();
                serverClosingWindowID = 0;
                clientClaimedCloseWindowID = 0;
                clientClaimedCloseAt = 0L;
            }

            MenuType menuType = MenuType.getMenuType(open.getType());

            AbstractContainerMenu newMenu;
            if (PacketEvents.getAPI().getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_1_14)) {
                newMenu = MenuType.getMenuFromID(player, inventory, menuType);
            } else {
                newMenu = MenuType.getMenuFromString(player, inventory, open.getLegacyType(), open.getLegacySlots(), open.getHorseId());
            }

            packetSendingInventorySize = newMenu instanceof NotImplementedMenu ? UNSUPPORTED_INVENTORY_CASE : newMenu.getSlots().size();



            player.latencyUtils.addRealTimeTask(player.lastTransactionSent.get(), () -> {
                openWindowID = open.getContainerId();
                menu = newMenu;
                isPacketInventoryActive = !(newMenu instanceof NotImplementedMenu);
                needResend = newMenu instanceof NotImplementedMenu;
            });
        }


        if (event.getPacketType() == PacketType.Play.Server.OPEN_HORSE_WINDOW) {
            WrapperPlayServerOpenHorseWindow open = new WrapperPlayServerOpenHorseWindow(event);
            if (!event.isCancelled()) {
                long now = System.currentTimeMillis();
                if (clientClaimedCloseWindowID != 0 && now - clientClaimedCloseAt <= 250L) {
                    player.recordInventoryQuickReopen(now);
                }
                serverOpenWindowID = open.getWindowId();
                serverClosingWindowID = 0;
                clientClaimedCloseWindowID = 0;
                clientClaimedCloseAt = 0L;
            }

            packetSendingInventorySize = UNSUPPORTED_INVENTORY_CASE;
            player.latencyUtils.addRealTimeTask(player.lastTransactionSent.get(), () -> {
                isPacketInventoryActive = false;
                needResend = true;
                openWindowID = open.getWindowId();
            });
        }


        if (event.getPacketType() == PacketType.Play.Server.CLOSE_WINDOW) {
            packetSendingInventorySize = PLAYER_INVENTORY_CASE;
            final int closingWindow = serverOpenWindowID != 0 ? serverOpenWindowID : openWindowID;
            if (!event.isCancelled()) {



                serverClosingWindowID = closingWindow;


                player.latencyUtils.addRealTimeTask(player.lastTransactionSent.get(),
                        () -> confirmServerClose(closingWindow));
            }
        }


        if (event.getPacketType() == PacketType.Play.Server.WINDOW_ITEMS) {
            WrapperPlayServerWindowItems items = new WrapperPlayServerWindowItems(event);
            stateID = items.getStateId();

            List<ItemStack> slots = items.getItems();
            for (int i = 0; i < slots.size(); i++) {
                markServerForChangingSlot(i, items.getWindowId());
            }

            final int cachedPacketInvSize = packetSendingInventorySize;
            final AtomicBoolean updatedValue = new AtomicBoolean();
            player.latencyUtils.addRealTimeTask(player.lastTransactionSent.get(), () -> {





                boolean forceUpdate = slots.size() == cachedPacketInvSize || items.getWindowId() == 0;
                if (!isPacketInventoryActive && forceUpdate) {
                    isPacketInventoryActive = true;
                    updatedValue.set(true);
                }
            });

            if (items.getWindowId() == 0) {
                player.latencyUtils.addRealTimeTask(player.lastTransactionSent.get(), () -> {
                    if (!isPacketInventoryActive) return;
                    for (int i = 0; i < slots.size() && i < inventory.getSlots().size(); i++) {
                        inventory.getSlot(i).set(slots.get(i));
                    }
                    if (items.getCarriedItem().isPresent()) {
                        inventory.setCarried(items.getCarriedItem().get());
                    }
                });
            } else {
                player.latencyUtils.addRealTimeTask(player.lastTransactionSent.get(), () -> {
                    if (!isPacketInventoryActive) return;
                    if (items.getWindowId() == openWindowID) {
                        for (int i = 0; i < slots.size(); i++) {
                            menu.getSlot(i).set(slots.get(i));
                        }
                    }
                    if (items.getCarriedItem().isPresent()) {
                        inventory.setCarried(items.getCarriedItem().get());
                    }
                });
            }

            player.latencyUtils.addRealTimeTask(player.lastTransactionSent.get(), () -> {

                if (updatedValue.get() && !menu.equals(inventory)) {
                    isPacketInventoryActive = false;
                }
            });
        }


        if (event.getPacketType() == PacketType.Play.Server.SET_PLAYER_INVENTORY) {
            WrapperPlayServerSetPlayerInventory slot = new WrapperPlayServerSetPlayerInventory(event);
            final int slotID = toInventoryStorageSlot(slot.getSlot());
            final ItemStack item = slot.getStack();
            if (slotID < 0) return;

            inventory.getInventoryStorage().handleServerCorrectSlot(slotID);

            player.latencyUtils.addRealTimeTask(player.lastTransactionSent.get(), () -> {
                if (!isPacketInventoryActive) return;
                inventory.getSlot(slotID).set(item);
            });
        }


        if (event.getPacketType() == PacketType.Play.Server.SET_SLOT) {



            WrapperPlayServerSetSlot slot = new WrapperPlayServerSetSlot(event);
            final int slotID = slot.getSlot();
            final int inventoryID = slot.getWindowId();
            final ItemStack item = slot.getItem();

            if (inventoryID == -2) {
                inventory.getInventoryStorage().handleServerCorrectSlot(slotID);
            } else if (inventoryID == 0) {
                inventory.getInventoryStorage().handleServerCorrectSlot(slotID);
            } else {
                markServerForChangingSlot(slotID, inventoryID);
            }

            stateID = slot.getStateId();

            player.latencyUtils.addRealTimeTask(player.lastTransactionSent.get(), () -> {
                if (!isPacketInventoryActive) return;
                if (inventoryID == -1) {
                    inventory.setCarried(item);
                } else if (inventoryID == -2) {
                    if (inventory.getInventoryStorage().getSize() > slotID && slotID >= 0) {
                        inventory.getInventoryStorage().setItem(slotID, item);
                    }
                } else if (inventoryID == 0) {



                    if (slotID >= 0 && slotID <= 45) {
                        inventory.getSlot(slotID).set(item);
                    }
                } else if (inventoryID == openWindowID) {
                    menu.getSlot(slotID).set(item);
                }
            });
        }
    }

    /**
     * Closes the player's currently open inventory on the client by resetting to the player's inventory.
     */
    /**
     * Applies a server CLOSE_WINDOW only after its transaction is acknowledged.
     * If a newer container was opened in the meantime, the stale close is ignored.
     */
    public void confirmServerClose(int expectedWindowID) {
        if (expectedWindowID != 0 && serverOpenWindowID != 0 && serverOpenWindowID != expectedWindowID) {
            return;
        }
        if (expectedWindowID != 0 && serverClosingWindowID != 0 && serverClosingWindowID != expectedWindowID) {
            return;
        }
        long now = System.currentTimeMillis();
        serverClosingWindowID = 0;
        clientClaimedCloseWindowID = 0;
        clientClaimedCloseAt = 0L;
        player.lastInventoryCloseAt = now;
        player.hasInventoryOpen = false;
        if (player.inventorySession != null) player.inventorySession.onClose(now);
        closeActiveInventory();
    }

    public void closeActiveInventory() {
        int closingWindow = openWindowID != 0 ? openWindowID : serverOpenWindowID;
        if (closingWindow != 0) {
            lastClosedWindowID = closingWindow;
            lastClosedWindowAt = System.currentTimeMillis();
        }
        serverClosingWindowID = 0;
        clientClaimedCloseWindowID = 0;
        clientClaimedCloseAt = 0L;
        isPacketInventoryActive = true;
        openWindowID = 0;
        serverOpenWindowID = 0;
        menu = inventory;
        menu.setCarried(ItemStack.EMPTY);
    }
}
