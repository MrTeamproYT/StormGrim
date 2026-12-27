package ac.grim.grimac.checks.impl.elytra;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;

import java.util.Locale;

@CheckData(name = "SwapIllegal", stableKey = "grim.elytra.swap_illegal", experimental = true, description = "Illegal elytra chestplate swap")
public class SwapIllegal extends InventoryCheck {
    private static final int WINDOW_PLAYER = 0;
    private static final int SLOT_CHESTPLATE = 6;
    private static final int SIZE = 12;
    private final long[] times = new long[SIZE];
    private int index;
    private int count;
    private double buffer;
    private int lastClickSlot = -1;
    private long lastClickAt;
    private WrapperPlayClientClickWindow.WindowClickType lastClickType;
    private final long[] equipIntervals = new long[8];
    private int equipIntervalIndex;
    private int equipIntervalCount;
    private long lastEquipAt;
    private long lastMoveAt;
    private long lastStopAt;
    private int noStopMoveSamples;
    private long lastElytraPickupAt;
    private int lastElytraPickupSlot = -1;
    private boolean digging;
    private Vector3i diggingPos;
    private long diggingStartMs;
    private long lastHeldItemChangeAt;
    private double crystalSwapBuffer;

    public SwapIllegal(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.HELD_ITEM_CHANGE) {
            lastHeldItemChangeAt = System.currentTimeMillis();
            return;
        }
        // ElytraSwap/BreachSwap: releaseAttack/STOP_SPRINTING bundled with a reflective slot change.
        // A legit player does not toggle sprint in the same tick as swapping the hotbar item.
        if (event.getPacketType() == PacketType.Play.Client.ENTITY_ACTION) {
            WrapperPlayClientEntityAction action = new WrapperPlayClientEntityAction(event);
            if ((action.getAction() == WrapperPlayClientEntityAction.Action.STOP_SPRINTING
                    || action.getAction() == WrapperPlayClientEntityAction.Action.START_SPRINTING)
                    && lastHeldItemChangeAt > 0L) {
                long delta = System.currentTimeMillis() - lastHeldItemChangeAt;
                lastHeldItemChangeAt = -1L; // consume — one slot change must not feed repeated sprint toggles
                if (delta >= 0 && delta <= 120L) {
                    crystalSwapBuffer += 0.5;
                    if (crystalSwapBuffer > 2.0 && flagAndAlert("swap-sprint dt=" + delta + "ms")) {
                        crystalSwapBuffer = 1.0;
                    }
                }
            }
            return;
        }
        if (event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
            if (interact.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK) {
                ac.grim.grimac.utils.data.packetentity.PacketEntity entity = player.compensatedEntities.entityMap.get(interact.getEntityId());
                if (entity != null && entity.getType() == EntityTypes.END_CRYSTAL && lastHeldItemChangeAt > 0) {
                    long delta = System.currentTimeMillis() - lastHeldItemChangeAt;
                    if (delta >= 0 && delta <= 50L) {
                        crystalSwapBuffer += 1.0;
                        if (crystalSwapBuffer > 2.0 && flagAndAlert("crystal-swap attack dt=" + delta + "ms")) {
                            if (shouldModifyPackets()) {
                                event.setCancelled(true);
                                player.onPacketCancel();
                            }
                            player.dropHeldEndCrystals();
                            crystalSwapBuffer = 1.0;
                        }
                    } else {
                        crystalSwapBuffer = Math.max(0, crystalSwapBuffer - 0.25);
                    }
                }
            }
            return;
        }
        if (event.getPacketType() == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT || event.getPacketType() == PacketType.Play.Client.USE_ITEM) {
            if (lastHeldItemChangeAt > 0) {
                ItemStack main = player.inventory.getHeldItem();
                ItemStack off = player.inventory.getOffHand();
                boolean holdingCrystal = (main != null && main.getType() == ItemTypes.END_CRYSTAL) || (off != null && off.getType() == ItemTypes.END_CRYSTAL);
                if (holdingCrystal) {
                    long delta = System.currentTimeMillis() - lastHeldItemChangeAt;
                    if (delta >= 0 && delta <= 50L) {
                        crystalSwapBuffer += 1.0;
                        if (crystalSwapBuffer > 2.0 && flagAndAlert("crystal-swap place dt=" + delta + "ms")) {
                            if (shouldModifyPackets()) {
                                event.setCancelled(true);
                                player.onPacketCancel();
                            }
                            player.dropHeldEndCrystals();
                            crystalSwapBuffer = 1.0;
                        }
                    } else {
                        crystalSwapBuffer = Math.max(0, crystalSwapBuffer - 0.25);
                    }
                }
            }
            return;
        }
        if (event.getPacketType() == PacketType.Play.Client.PLAYER_DIGGING) {
            WrapperPlayClientPlayerDigging dig = new WrapperPlayClientPlayerDigging(event);
            DiggingAction action = dig.getAction();
            if (action == DiggingAction.START_DIGGING) {
                digging = true;
                diggingPos = dig.getBlockPosition();
                diggingStartMs = System.currentTimeMillis();
            } else if (action == DiggingAction.CANCELLED_DIGGING || action == DiggingAction.FINISHED_DIGGING) {
                digging = false;
                diggingPos = null;
            }
            return;
        }
        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;

        WrapperPlayClientClickWindow wrapper = new WrapperPlayClientClickWindow(event);
        if (wrapper.getWindowId() != WINDOW_PLAYER) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.compensatedEntities.self.isDead) return;
        if (player.inventoryContextActive() && player.inventory.serverOpenWindowID != 0) return;

        long nowClick = System.currentTimeMillis();
        WrapperPlayClientClickWindow.WindowClickType clickTypeNow = wrapper.getWindowClickType();
        double dx = player.x - player.lastX;
        double dz = player.z - player.lastZ;
        double horizontal = Math.hypot(dx, dz);
        boolean movingNow = horizontal > 0.03D;
        if (movingNow) {
            noStopMoveSamples++;
            lastMoveAt = nowClick;
        } else {
            if (nowClick - lastMoveAt > 250L) {
                noStopMoveSamples = 0;
                lastStopAt = nowClick;
            } else {
                noStopMoveSamples = Math.max(0, noStopMoveSamples - 1);
            }
        }
        boolean suspiciousOrder = false;
        long sinceLastClick = nowClick - lastClickAt;
        if (lastClickAt > 0 && sinceLastClick >= 0 && sinceLastClick <= 120L) {
            boolean quickMoveThenPickup = lastClickType == WrapperPlayClientClickWindow.WindowClickType.QUICK_MOVE
                    && (clickTypeNow == WrapperPlayClientClickWindow.WindowClickType.PICKUP || clickTypeNow == WrapperPlayClientClickWindow.WindowClickType.PICKUP_ALL);
            boolean pickupThenQuickMove = (lastClickType == WrapperPlayClientClickWindow.WindowClickType.PICKUP || lastClickType == WrapperPlayClientClickWindow.WindowClickType.PICKUP_ALL)
                    && clickTypeNow == WrapperPlayClientClickWindow.WindowClickType.QUICK_MOVE;
            boolean touchesChest = wrapper.getSlot() == SLOT_CHESTPLATE || lastClickSlot == SLOT_CHESTPLATE;
            suspiciousOrder = touchesChest && (quickMoveThenPickup || pickupThenQuickMove);
        }
        lastClickType = clickTypeNow;
        lastClickSlot = wrapper.getSlot();
        lastClickAt = nowClick;

        boolean chestIsElytra = player.inventory.getChestplate().getType() == ItemTypes.ELYTRA;
        ItemStack carried = wrapper.getCarriedItemStack();
        boolean carriedIsElytra = carried != null && carried.getType() == ItemTypes.ELYTRA;
        int slot = wrapper.getSlot();
        WrapperPlayClientClickWindow.WindowClickType clickType = wrapper.getWindowClickType();
        boolean directChestClick = slot == SLOT_CHESTPLATE && (chestIsElytra || carriedIsElytra);
        boolean quickMoveElytraEquip = false;
        boolean hotbarSwapElytra = false;
        if (slot == SLOT_CHESTPLATE && !directChestClick && clickType == WrapperPlayClientClickWindow.WindowClickType.SWAP) {
            int button = wrapper.getButton();
            if (button >= 0 && button <= 8) {
                try {
                    ItemStack hotbar = player.inventory.menu.getSlot(36 + button).getItem();
                    hotbarSwapElytra = hotbar != null && hotbar.getType() == ItemTypes.ELYTRA;
                } catch (Exception ignored) {
                }
            } else if (button == 40) {
                try {
                    ItemStack offhand = player.inventory.menu.getSlot(45).getItem();
                    hotbarSwapElytra = offhand != null && offhand.getType() == ItemTypes.ELYTRA;
                } catch (Exception ignored) {
                }
            }
        }
        if (!directChestClick && !quickMoveElytraEquip && slot >= 0 && slot != SLOT_CHESTPLATE
                && clickType == WrapperPlayClientClickWindow.WindowClickType.QUICK_MOVE) {
            try {
                ItemStack clicked = player.inventory.menu.getSlot(slot).getItem();
                quickMoveElytraEquip = clicked != null && clicked.getType() == ItemTypes.ELYTRA;
            } catch (Exception ignored) {
            }
        }
        boolean suspiciousChestOrder = suspiciousOrder && (chestIsElytra || carriedIsElytra);
        if (!suspiciousChestOrder) {
            try {
                if (suspiciousOrder && slot >= 0 && player.inventory.menu.getSlot(slot).getItem() != null
                        && player.inventory.menu.getSlot(slot).getItem().getType() == ItemTypes.ELYTRA) {
                    suspiciousChestOrder = true;
                }
            } catch (Exception ignored) {
            }
        }
        boolean armorSlot = slot >= 5 && slot <= 8;
        boolean armorEquipCandidate = false;
        if (clickType == WrapperPlayClientClickWindow.WindowClickType.QUICK_MOVE && slot >= 0) {
            try {
                ItemStack clicked = player.inventory.menu.getSlot(slot).getItem();
                if (clicked != null && isArmorItem(clicked)) {
                    armorEquipCandidate = true;
                }
            } catch (Exception ignored) {
            }
        } else if (clickType == WrapperPlayClientClickWindow.WindowClickType.SWAP && armorSlot) {
            int button = wrapper.getButton();
            if (button >= 0 && button <= 8) {
                try {
                    ItemStack hotbar = player.inventory.menu.getSlot(36 + button).getItem();
                    if (hotbar != null && isArmorItem(hotbar)) armorEquipCandidate = true;
                } catch (Exception ignored) {
                }
            } else if (button == 40) {
                try {
                    ItemStack offhand = player.inventory.menu.getSlot(45).getItem();
                    if (offhand != null && isArmorItem(offhand)) armorEquipCandidate = true;
                } catch (Exception ignored) {
                }
            }
        } else if (clickType == WrapperPlayClientClickWindow.WindowClickType.PICKUP || clickType == WrapperPlayClientClickWindow.WindowClickType.PICKUP_ALL) {
            boolean sourceArmor = false;
            try {
                if (slot >= 0) {
                    ItemStack clicked = player.inventory.menu.getSlot(slot).getItem();
                    sourceArmor = clicked != null && isArmorItem(clicked);
                }
            } catch (Exception ignored) {
            }
            if (armorSlot || sourceArmor) {
                if ((carried != null && isArmorItem(carried)) || sourceArmor || isArmorSlotItem(slot)) {
                    armorEquipCandidate = true;
                }
            }
        }
        boolean silentArmorEquip = armorEquipCandidate && !player.inventoryContextActive();
        boolean clickedNonEmpty = false;
        try {
            if (slot >= 0) {
                ItemStack clicked = player.inventory.menu.getSlot(slot).getItem();
                clickedNonEmpty = clicked != null && !clicked.isEmpty();
            }
        } catch (Exception ignored) {
        }
        boolean nonArmorSwap = false;
        if (!player.inventoryContextActive() && slot >= 0 && clickedNonEmpty) {
            if (clickType == WrapperPlayClientClickWindow.WindowClickType.SWAP) {
                int button = wrapper.getButton();
                nonArmorSwap = (button >= 0 && button <= 8) || button == 40;
            } else if (clickType == WrapperPlayClientClickWindow.WindowClickType.QUICK_MOVE
                    || clickType == WrapperPlayClientClickWindow.WindowClickType.PICKUP
                    || clickType == WrapperPlayClientClickWindow.WindowClickType.PICKUP_ALL) {
                nonArmorSwap = true;
            }
        }




        boolean silentItemSwap = nonArmorSwap && !player.inventoryContextActive();

        boolean recentElytraPickup = lastElytraPickupAt > 0 && (nowClick - lastElytraPickupAt) <= 700L && lastElytraPickupSlot != slot;
        if (!directChestClick && !quickMoveElytraEquip && !hotbarSwapElytra && !suspiciousChestOrder && !armorEquipCandidate && !silentItemSwap) {
            if (clickType == WrapperPlayClientClickWindow.WindowClickType.PICKUP || clickType == WrapperPlayClientClickWindow.WindowClickType.PICKUP_ALL) {
                try {
                    ItemStack clicked = slot >= 0 ? player.inventory.menu.getSlot(slot).getItem() : null;
                    boolean clickedElytra = clicked != null && clicked.getType() == ItemTypes.ELYTRA;
                    boolean carriedElytra = carried != null && carried.getType() == ItemTypes.ELYTRA;
                    if (clickedElytra || carriedElytra) {
                        lastElytraPickupAt = nowClick;
                        lastElytraPickupSlot = slot;
                        times[index] = nowClick;
                        index = (index + 1) % SIZE;
                        if (count < SIZE) count++;
                    }
                } catch (Exception ignored) {
                }
            }
            return;
        }

        long now = System.currentTimeMillis();
        times[index] = now;
        index = (index + 1) % SIZE;
        if (count < SIZE) count++;

        int recent1500 = 0;
        int recent400 = 0;
        int recent3000 = 0;
        for (int i = 0; i < count; i++) {
            long dt = now - times[i];
            if (dt <= 1500L) recent1500++;
            if (dt <= 400L) recent400++;
            if (dt <= 3000L) recent3000++;
        }

        boolean airborne = player.isGliding || player.wasGliding || !player.onGround || !player.lastOnGround;
        boolean equipAction = (quickMoveElytraEquip || hotbarSwapElytra || (directChestClick && (carriedIsElytra || chestIsElytra)) || suspiciousChestOrder);
        boolean elytraSilentEquip = silentArmorEquip && (carriedIsElytra || chestIsElytra);
        if (!elytraSilentEquip && silentArmorEquip) {
            try {
                if (slot >= 0) {
                    ItemStack clicked = player.inventory.menu.getSlot(slot).getItem();
                    elytraSilentEquip = clicked != null && clicked.getType() == ItemTypes.ELYTRA;
                }
            } catch (Exception ignored) {
            }
        }

        boolean armorEquipAction = equipAction || armorEquipCandidate || silentItemSwap;
        long interval = lastEquipAt > 0 ? now - lastEquipAt : -1L;
        if (armorEquipAction) {
            if (interval > 0 && interval < 15000L) {
                equipIntervals[equipIntervalIndex] = interval;
                equipIntervalIndex = (equipIntervalIndex + 1) % equipIntervals.length;
                if (equipIntervalCount < equipIntervals.length) equipIntervalCount++;
            }
            lastEquipAt = now;
        }

        double mean = 0.0;
        double sd = 0.0;
        if (equipIntervalCount >= 3) {
            for (int i = 0; i < equipIntervalCount; i++) mean += equipIntervals[i];
            mean /= equipIntervalCount;
            double variance = 0.0;
            for (int i = 0; i < equipIntervalCount; i++) {
                double d = equipIntervals[i] - mean;
                variance += d * d;
            }
            sd = Math.sqrt(variance / equipIntervalCount);
        }

        boolean inventoryMoving = player.inventoryContextActive() && movingNow && noStopMoveSamples >= 2;
        boolean sprintNoStopSwap = movingNow && player.isSprinting && noStopMoveSamples >= 2 && armorEquipAction;
        boolean noStopInventorySwap = player.inventoryContextActive() && movingNow && noStopMoveSamples >= 3 && armorEquipAction;
        boolean inhumanFast = interval > 0 && interval < 120L && armorEquipAction && movingNow;
        boolean inhumanVeryFast = interval > 0 && interval < 60L && armorEquipAction;
        boolean inhumanConsistent = equipIntervalCount >= 4 && mean > 0 && mean < 450.0 && sd < 45.0 && armorEquipAction;
        boolean perfectTiming = equipIntervalCount >= 3 && interval > 0 && interval < 200L && sd < 20.0 && armorEquipAction;
        boolean noPauseLong = armorEquipAction && movingNow && lastStopAt > 0 && (now - lastStopAt) > 1500L;
        boolean inventoryNoPause = armorEquipAction && player.inventoryContextActive() && movingNow && lastStopAt > 0 && (now - lastStopAt) > 800L;
        boolean recentPickupSequence = recentElytraPickup && (directChestClick || quickMoveElytraEquip || hotbarSwapElytra || silentArmorEquip || suspiciousChestOrder);
        boolean fastPickupSequence = recentPickupSequence && lastElytraPickupAt > 0 && (nowClick - lastElytraPickupAt) <= 250L;
        if (recentPickupSequence) {
            lastElytraPickupAt = 0L;
            lastElytraPickupSlot = -1;
        }
        boolean diggingWhileSwap = digging && armorEquipAction && diggingPos != null && (nowClick - diggingStartMs) <= 5000L;

        boolean elytraAction = equipAction || elytraSilentEquip;
        boolean rapidBurst = recent400 >= 2 || recent1500 >= 3 || recent3000 >= 4;
        boolean illegal = false;
        String reason = "";

        if (equipAction || elytraSilentEquip) {
            player.lastElytraEquipAt = System.currentTimeMillis();
        }
        if (!illegal) {
            if (armorEquipAction) {
                boolean calmInventoryEquip = player.inventoryContextActive() && !movingNow && !player.isSprinting && !airborne && !noPauseLong;
                boolean strongContext = suspiciousChestOrder || silentArmorEquip || silentItemSwap
                        || noStopInventorySwap || sprintNoStopSwap || inhumanConsistent || perfectTiming
                        || inventoryNoPause || inhumanVeryFast || inhumanFast || inventoryMoving
                        || diggingWhileSwap
                        || (fastPickupSequence && !calmInventoryEquip && (!player.inventoryContextActive() || movingNow || player.isSprinting));
                boolean strong = strongContext;
                if (!strong && calmInventoryEquip && !recentPickupSequence && !suspiciousChestOrder) {


                    buffer = Math.max(0, buffer + 0.1);
                    reward();
                    return;
                }
                double gain = 0.75;
                if (silentArmorEquip || silentItemSwap) gain = 2.0;
                if (nonArmorSwap && !silentItemSwap) gain = Math.max(gain, 1.25);
                if (suspiciousChestOrder) gain = Math.max(gain, 2.0);
                if (quickMoveElytraEquip || hotbarSwapElytra) gain = Math.max(gain, 1.25);
                if (recentPickupSequence && !calmInventoryEquip) gain += 0.5;
                if (fastPickupSequence && !calmInventoryEquip) gain += 0.75;
                if (diggingWhileSwap) gain += 1.5;
                if (inventoryMoving) gain += 0.75;
                if (noStopInventorySwap) gain += 1.25;
                if (sprintNoStopSwap) gain += 0.75;
                if (inhumanFast) gain += 0.75;
                if (inhumanVeryFast) gain += 1.0;
                if (inhumanConsistent) gain += 1.5;
                if (perfectTiming) gain += 1.25;
                if (noPauseLong) gain += 0.5;
                if (inventoryNoPause) gain += 1.0;
                if (movingNow && player.inventoryContextActive()) gain += 0.25;
                if (player.isSprinting && armorEquipAction) gain += 0.25;
                if (!calmInventoryEquip) {
                    boolean verticalMoving = player.actualMovement != null && Math.abs(player.actualMovement.getY()) > 0.03D;
                    boolean gated = movingNow || verticalMoving || player.isSprinting || player.inventoryContextActive();
                    if (airborne && gated) gain += 0.5;
                    if (rapidBurst && gated) gain += 0.5;
                    if (recent1500 >= 3 && gated) gain += 0.25;
                    if (recent3000 >= 4 && gated) gain += 0.25;
                }
                buffer += gain;
                try {
                    reason = "equip";
                    if (nonArmorSwap) reason = "swap";
                    if (airborne) reason = "airborne";
                    if (rapidBurst) reason = "rapid";
                    if (hotbarSwapElytra) reason = "hotbar-swap";
                    if (quickMoveElytraEquip) reason = "quick-move";
                    if (fastPickupSequence) reason = "fast-seq";
                    if (inhumanFast) reason = "fast";
                    if (inhumanVeryFast) reason = "very-fast";
                    if (perfectTiming) reason = "perfect";
                    if (inhumanConsistent) reason = "consistent";
                    if (inventoryNoPause) reason = "no-pause";
                    if (noStopInventorySwap) reason = "no-stop";
                    if (diggingWhileSwap) reason = "digging";
                    if (silentArmorEquip) reason = "silent-armor";
                    if (suspiciousChestOrder) reason = "order";
                    if (silentItemSwap) reason = "silent-swap";
                } catch (Exception ignored) {
                    reason = "equip";
                }
                if (buffer > 1.5 || strong) {
                    illegal = true;
                } else {
                    reward();
                    return;
                }
            } else {
                buffer = Math.max(0, buffer - 0.25);
                reward();
                return;
            }
        } else {
            buffer++;
        }

        if (illegal) {
            boolean alerted = flagAndAlert("reason=" + reason
                    + " swaps1500=" + recent1500
                    + " swaps400=" + recent400
                    + " swaps3000=" + recent3000
                    + " gliding=" + player.isGliding
                    + " ground=" + player.onGround
                    + " sprint=" + player.isSprinting
                    + " moving=" + movingNow
                    + " noStop=" + noStopMoveSamples
                    + " inv=" + player.inventoryContextActive()
                    + " seq=" + recentPickupSequence
                    + " digging=" + diggingWhileSwap
                    + " interval=" + interval
                    + " mean=" + (long) mean
                    + " sd=" + (long) sd
                    + " buf=" + String.format(Locale.ROOT, "%.2f", buffer));
            if (shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
                player.inventory.needResend = true;
                closeInventory();
                if (elytraAction || suspiciousChestOrder) {
                    player.dropElytraFromChestplate();
                }
            }
            player.blockInventoryInteractions();
            if (!alerted) {
                reward();
            }
        }
    }

    private boolean isArmorItem(ItemStack item) {
        if (item == null) return false;
        if (item.getType() == ItemTypes.ELYTRA) return true;
        String name = String.valueOf(item.getType().getName().getKey()).toLowerCase(Locale.ROOT);
        return name.endsWith("_helmet") || name.endsWith("_chestplate") || name.endsWith("_leggings") || name.endsWith("_boots")
                || name.equals("carved_pumpkin") || name.equals("turtle_helmet");
    }

    private boolean isArmorSlotItem(int slot) {
        try {
            ItemStack item = player.inventory.menu.getSlot(slot).getItem();
            return isArmorItem(item);
        } catch (Exception ignored) {
            return false;
        }
    }
}
