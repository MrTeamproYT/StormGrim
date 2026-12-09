package ac.grim.grimac.checks.impl.elytra;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;

import java.util.Locale;

@CheckData(name = "SwapIllegal", stableKey = "grim.elytra.swap_illegal", experimental = true, description = "Illegal elytra chestplate swap")
public class SwapIllegal extends InventoryCheck {
    private static final int WINDOW_PLAYER = 0;
    private static final int SLOT_CHESTPLATE = 6;
    private static final int SIZE = 6;
    private final long[] times = new long[SIZE];
    private int index;
    private int count;
    private double buffer;
    private int lastClickSlot = -1;
    private long lastClickAt;
    private WrapperPlayClientClickWindow.WindowClickType lastClickType;

    public SwapIllegal(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;

        WrapperPlayClientClickWindow wrapper = new WrapperPlayClientClickWindow(event);
        if (wrapper.getWindowId() != WINDOW_PLAYER) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.compensatedEntities.self.isDead) return;

        long nowClick = System.currentTimeMillis();
        WrapperPlayClientClickWindow.WindowClickType clickTypeNow = wrapper.getWindowClickType();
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
        boolean silentArmorEquip = false;
        if (!player.hasInventoryOpen) {
            if (clickType == WrapperPlayClientClickWindow.WindowClickType.QUICK_MOVE && slot >= 0) {
                try {
                    ItemStack clicked = player.inventory.menu.getSlot(slot).getItem();
                    if (clicked != null && isArmorItem(clicked)) {
                        silentArmorEquip = true;
                    }
                } catch (Exception ignored) {
                }
            } else if (clickType == WrapperPlayClientClickWindow.WindowClickType.SWAP && armorSlot) {
                int button = wrapper.getButton();
                if (button >= 0 && button <= 8) {
                    try {
                        ItemStack hotbar = player.inventory.menu.getSlot(36 + button).getItem();
                        if (hotbar != null && isArmorItem(hotbar)) silentArmorEquip = true;
                    } catch (Exception ignored) {
                    }
                } else if (button == 40) {
                    try {
                        ItemStack offhand = player.inventory.menu.getSlot(45).getItem();
                        if (offhand != null && isArmorItem(offhand)) silentArmorEquip = true;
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
                        silentArmorEquip = true;
                    }
                }
            }
        }

        if (!directChestClick && !quickMoveElytraEquip && !hotbarSwapElytra && !suspiciousChestOrder && !silentArmorEquip) return;

        long now = System.currentTimeMillis();
        times[index] = now;
        index = (index + 1) % SIZE;
        if (count < SIZE) count++;

        int recent1500 = 0;
        int recent400 = 0;
        for (int i = 0; i < count; i++) {
            long dt = now - times[i];
            if (dt <= 1500L) recent1500++;
            if (dt <= 400L) recent400++;
        }

        boolean airborne = player.isGliding || player.wasGliding || !player.onGround || player.fallDistance > 0.0F;
        boolean illegal = false;
        String reason = "";

        if (airborne) {
            illegal = true;
            reason = "airborne";
        } else if (recent400 >= 2 || recent1500 >= 3) {
            illegal = true;
            reason = "rapid";
        }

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
        if (equipAction || elytraSilentEquip) {
            player.lastElytraEquipAt = System.currentTimeMillis();
        }
        if (!illegal) {
            if (equipAction || silentArmorEquip) {
                boolean strong = airborne || quickMoveElytraEquip || hotbarSwapElytra || suspiciousChestOrder || silentArmorEquip;
                buffer += strong ? 2.0 : 0.75;
                reason = airborne ? "airborne" : (suspiciousChestOrder ? "order" : (silentArmorEquip ? "silent-armor" : (quickMoveElytraEquip ? "quick-move" : (hotbarSwapElytra ? "hotbar-swap" : "equip"))));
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
            boolean alerted = flagAndAlert("reason=" + reason + " swaps1500=" + recent1500 + " swaps400=" + recent400 + " gliding=" + player.isGliding + " ground=" + player.onGround);
            if (shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
                player.inventory.needResend = true;
            }
            player.elytraBlockedUntil = System.currentTimeMillis() + 1000L;
            player.isGliding = false;
            player.wasGliding = false;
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
