package ac.grim.grimac.events.packets;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCreativeInventoryAction;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientNameItem;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPickItem;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientWindowConfirmation;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PacketInventoryLogger extends PacketListenerAbstract {
    private static final Set<UUID> ENABLED = ConcurrentHashMap.newKeySet();
    private static final java.util.Map<UUID, File> FILES = new ConcurrentHashMap<>();
    private static final java.util.Map<UUID, Long> LAST_MS = new ConcurrentHashMap<>();

    public PacketInventoryLogger() {
        super(PacketListenerPriority.MONITOR);
    }

    public static boolean toggle(GrimPlayer player) {
        UUID uuid = player.getUniqueId();
        if (ENABLED.remove(uuid)) {
            append(player, "=== inventory packet log disabled ===");
            FILES.remove(uuid);
            LAST_MS.remove(uuid);
            return false;
        }
        File dir = new File(GrimAPI.INSTANCE.getGrimPlugin().getDataFolder(), "logs");
        if (!dir.exists()) dir.mkdirs();
        String safe = player.getName().replaceAll("[^a-zA-Z0-9_.-]", "_");
        String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(new Date());
        File file = new File(dir, "inventory-" + safe + "-" + stamp + ".log");
        FILES.put(uuid, file);
        LAST_MS.remove(uuid);
        ENABLED.add(uuid);
        append(player, "=== inventory packet log enabled for " + player.getName() + " ===");
        return true;
    }

    public static boolean isEnabled(UUID uuid) {
        return ENABLED.contains(uuid);
    }

    public static File getCurrentFile(GrimPlayer player) {
        return FILES.get(player.getUniqueId());
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
        if (player == null || !ENABLED.contains(player.getUniqueId())) return;
        PacketTypeCommon type = event.getPacketType();
        if (!isInventoryPacket(type, true)) return;
        String line = formatReceive(player, event, type);
        append(player, line);
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
        if (player == null || !ENABLED.contains(player.getUniqueId())) return;
        PacketTypeCommon type = event.getPacketType();
        if (!isInventoryPacket(type, false)) return;
        String line = formatSend(player, type);
        append(player, line);
    }

    private static boolean isInventoryPacket(PacketTypeCommon type, boolean receive) {
        if (receive) {
            return type == PacketType.Play.Client.CLICK_WINDOW
                    || type == PacketType.Play.Client.CLOSE_WINDOW
                    || type == PacketType.Play.Client.WINDOW_CONFIRMATION
                    || type == PacketType.Play.Client.CREATIVE_INVENTORY_ACTION
                    || type == PacketType.Play.Client.HELD_ITEM_CHANGE
                    || type == PacketType.Play.Client.PICK_ITEM
                    || type == PacketType.Play.Client.NAME_ITEM
                    || type == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT
                    || type == PacketType.Play.Client.USE_ITEM
                    || type == PacketType.Play.Client.EDIT_BOOK
                    || type == PacketType.Play.Client.PLUGIN_MESSAGE
                    || type == PacketType.Play.Client.PLAYER_FLYING
                    || type == PacketType.Play.Client.PLAYER_POSITION
                    || type == PacketType.Play.Client.PLAYER_ROTATION
                    || type == PacketType.Play.Client.PLAYER_POSITION_AND_ROTATION
                    || type == PacketType.Play.Client.ENTITY_ACTION
                    || type == PacketType.Play.Client.STEER_VEHICLE
                    || type == PacketType.Play.Client.PLAYER_ABILITIES;
        }
        return type == PacketType.Play.Server.OPEN_WINDOW
                || type == PacketType.Play.Server.CLOSE_WINDOW
                || type == PacketType.Play.Server.WINDOW_ITEMS
                || type == PacketType.Play.Server.SET_SLOT
                || type == PacketType.Play.Server.WINDOW_PROPERTY
                || type == PacketType.Play.Server.WINDOW_CONFIRMATION
                || type == PacketType.Play.Server.HELD_ITEM_CHANGE
                || type == PacketType.Play.Server.OPEN_HORSE_WINDOW
                || type == PacketType.Play.Server.PLAYER_ABILITIES;
    }

    private static String formatReceive(GrimPlayer player, PacketReceiveEvent event, PacketTypeCommon type) {
        String base = ts() + delta(player.getUniqueId()) + " IN " + type;
        try {
            if (type == PacketType.Play.Client.CLICK_WINDOW) {
                WrapperPlayClientClickWindow p = new WrapperPlayClientClickWindow(event);
                return base + " window=" + p.getWindowId() + " state=" + p.getStateId().orElse(-1) + " slot=" + p.getSlot() + " button=" + p.getButton() + " action=" + p.getWindowClickType() + " slots=" + p.getSlots().map(m -> m.size()).orElse(0) + " carried=" + p.getCarriedItemStack().getType().getName();
            }
            if (type == PacketType.Play.Client.CLOSE_WINDOW) {
                WrapperPlayClientCloseWindow p = new WrapperPlayClientCloseWindow(event);
                return base + " window=" + p.getWindowId();
            }
            if (type == PacketType.Play.Client.WINDOW_CONFIRMATION) {
                WrapperPlayClientWindowConfirmation p = new WrapperPlayClientWindowConfirmation(event);
                return base + " window=" + p.getWindowId() + " action=" + p.getActionId() + " accepted=" + p.isAccepted();
            }
            if (type == PacketType.Play.Client.CREATIVE_INVENTORY_ACTION) {
                WrapperPlayClientCreativeInventoryAction p = new WrapperPlayClientCreativeInventoryAction(event);
                return base + " slot=" + p.getSlot() + " item=" + p.getItemStack().getType().getName();
            }
            if (type == PacketType.Play.Client.HELD_ITEM_CHANGE) {
                WrapperPlayClientHeldItemChange p = new WrapperPlayClientHeldItemChange(event);
                return base + " slot=" + p.getSlot();
            }
            if (type == PacketType.Play.Client.PICK_ITEM) {
                WrapperPlayClientPickItem p = new WrapperPlayClientPickItem(event);
                return base + " slot=" + p.getSlot();
            }
            if (type == PacketType.Play.Client.NAME_ITEM) {
                WrapperPlayClientNameItem p = new WrapperPlayClientNameItem(event);
                return base + " name=" + p.getItemName();
            }
            if (type == PacketType.Play.Client.ENTITY_ACTION) {
                WrapperPlayClientEntityAction p = new WrapperPlayClientEntityAction(event);
                return base + " action=" + p.getAction() + " jumpBoost=" + p.getJumpBoost();
            }
            if (WrapperPlayClientPlayerFlying.isFlying(type)) {
                WrapperPlayClientPlayerFlying p = new WrapperPlayClientPlayerFlying(event);
                StringBuilder sb = new StringBuilder(base);
                if (p.hasPositionChanged()) sb.append(" pos=").append(String.format(Locale.ROOT, "%.3f,%.3f,%.3f", p.getLocation().getX(), p.getLocation().getY(), p.getLocation().getZ()));
                if (p.hasRotationChanged()) sb.append(" rot=").append(String.format(Locale.ROOT, "%.2f,%.2f", p.getLocation().getYaw(), p.getLocation().getPitch()));
                sb.append(" ground=").append(p.isOnGround());
                return sb.toString();
            }
        } catch (Exception e) {
            return base + " decode_error=" + e.getClass().getSimpleName();
        }
        return base;
    }

    private static String formatSend(GrimPlayer player, PacketTypeCommon type) {
        return ts() + delta(player.getUniqueId()) + " OUT " + type;
    }

    private static String ts() {
        return new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(new Date());
    }

    private static String delta(UUID uuid) {
        long now = System.currentTimeMillis();
        Long prev = LAST_MS.put(uuid, now);
        if (prev == null) return " delta=+0ms";
        return " delta=+" + (now - prev) + "ms";
    }

    private static synchronized void append(GrimPlayer player, String line) {
        try {
            File file = FILES.get(player.getUniqueId());
            if (file == null) {
                File dir = new File(GrimAPI.INSTANCE.getGrimPlugin().getDataFolder(), "logs");
                if (!dir.exists()) dir.mkdirs();
                String safe = player.getName().replaceAll("[^a-zA-Z0-9_.-]", "_");
                file = new File(dir, "inventory-" + safe + ".log");
                FILES.put(player.getUniqueId(), file);
            }
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try (FileWriter writer = new FileWriter(file, StandardCharsets.UTF_8, true)) {
                writer.write(line);
                writer.write('\n');
            }
        } catch (IOException ignored) {
        }
    }
}
