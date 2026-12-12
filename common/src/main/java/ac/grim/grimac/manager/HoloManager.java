package ac.grim.grimac.manager;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.ml.MlManager;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import io.github.retrooper.packetevents.adventure.serializer.legacy.LegacyComponentSerializer;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public class HoloManager {
    public static final HoloManager INSTANCE = new HoloManager();

    private final Map<UUID, ViewerState> viewers = new ConcurrentHashMap<>();
    private final AtomicInteger ids = new AtomicInteger(1_200_000);
    private volatile long lastLoad;
    private volatile boolean enabled = true;
    private volatile int updateTicks = 1;
    private volatile double heightOffset = 2.35;
    private volatile double lineSpacing = 0.28;
    private volatile long windowMs = 10L * 60L * 1000L;
    private volatile long recentFlagMs = 5000L;
    private volatile int orangeFlags = 3;
    private volatile int redFlags = 8;
    private volatile String prefix = "AVG ";
    private volatile String mlPrefix = "AVG ML ";
    private volatile int teammateLines = 3;
    private volatile String lineAvg = "{anim}{prefix}&f{avg}% {bar}";
    private volatile String lineMl = "&b◆ &7ML: &f{ml}%";
    private volatile String lineTeammate = "&8• &7{name} &f{chance}%";

    public boolean toggle(UUID viewer) {
        loadConfigIfNeeded();
        ViewerState state = viewers.get(viewer);
        if (state != null && state.mode != Mode.OFF) {
            disable(viewer);
            return false;
        }
        viewers.put(viewer, new ViewerState(Mode.ALL, null));
        return true;
    }

    public boolean setMode(UUID viewer, Mode mode, UUID target) {
        loadConfigIfNeeded();
        if (mode == Mode.OFF) {
            disable(viewer);
            return false;
        }
        viewers.put(viewer, new ViewerState(mode, target));
        return true;
    }

    public void disable(UUID viewer) {
        ViewerState state = viewers.remove(viewer);
        if (state == null) return;
        for (List<Integer> ids : state.entityIds.values()) {
            for (int id : ids) destroy(viewer, id);
        }
        state.entityIds.clear();
    }

    public void onTick() {
        if (viewers.isEmpty()) return;
        loadConfigIfNeeded();
        if (!enabled) {
            for (UUID viewerId : new ArrayList<>(viewers.keySet())) {
                disable(viewerId);
            }
            return;
        }
        for (Map.Entry<UUID, ViewerState> entry : viewers.entrySet()) {
            UUID viewerId = entry.getKey();
            GrimPlayer viewer = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(viewerId);
            if (viewer == null || viewer.platformPlayer == null) {
                disable(viewerId);
                continue;
            }
            ViewerState state = entry.getValue();
            state.ticks++;
            if (updateTicks > 1 && (state.ticks % updateTicks) != 0) {
                continue;
            }
            Set<UUID> live = new java.util.HashSet<>();
            for (GrimPlayer target : GrimAPI.INSTANCE.getPlayerDataManager().getEntries()) {
                if (target == null || target.platformPlayer == null) continue;
                if (target.getUniqueId().equals(viewerId)) continue;
                if (state.mode == Mode.SINGLE && !target.getUniqueId().equals(state.target)) {
                    remove(viewerId, state, target.getUniqueId());
                    continue;
                }
                live.add(target.getUniqueId());
                try {
                    update(viewer, target, state);
                } catch (Exception ignored) {
                }
            }
            for (UUID tracked : new ArrayList<>(state.entityIds.keySet())) {
                if (!live.contains(tracked)) {
                    remove(viewerId, state, tracked);
                }
            }
        }
    }

    public void onQuit(UUID uuid) {
        disable(uuid);
        for (Map.Entry<UUID, ViewerState> entry : viewers.entrySet()) {
            remove(entry.getKey(), entry.getValue(), uuid);
        }
    }

    private void update(GrimPlayer viewer, GrimPlayer target, ViewerState state) {
        List<String> lines = buildLines(target);
        List<Integer> entityIds = state.entityIds.computeIfAbsent(target.getUniqueId(), k -> new ArrayList<>());
        int existing = entityIds.size();
        while (entityIds.size() < lines.size()) {
            entityIds.add(ids.incrementAndGet());
        }
        if (entityIds.size() > lines.size()) {
            for (int i = lines.size(); i < entityIds.size(); i++) {
                destroy(viewer.getUniqueId(), entityIds.get(i));
            }
            entityIds.subList(lines.size(), entityIds.size()).clear();
        }
        for (int i = 0; i < lines.size(); i++) {
            int id = entityIds.get(i);
            double x = target.x;
            double y = target.y + heightOffset - i * lineSpacing;
            double z = target.z;
            if (i >= existing) {
                spawn(viewer, id, x, y, z, lines.get(i));
            } else {
                teleport(viewer, id, x, y, z);
                metadata(viewer, id, lines.get(i));
            }
        }
    }

    private List<String> buildLines(GrimPlayer target) {
        long now = System.currentTimeMillis();
        long lastFlag = target.lastFlagTime;
        int recent = target.getRecentFlagCountForHolo(windowMs);
        String color;
        String anim;
        if (lastFlag > 0 && now - lastFlag < recentFlagMs) {
            color = "\u00A7e";
            anim = pulse(now);
        } else if (recent > redFlags) {
            color = "\u00A7c";
            anim = pulse(now);
        } else if (recent > orangeFlags) {
            color = "\u00A76";
            anim = pulse(now);
        } else {
            color = "\u00A77";
            anim = "";
        }
        List<String> lines = new ArrayList<>();
        double avg = target.getAverageViolationForHolo();
        int avgPercent = (int) Math.max(0, Math.min(100, Math.round(avg)));
        String avgColor = avgPercent >= 70 ? "\u00A7c" : avgPercent >= 35 ? "\u00A7e" : "\u00A7a";
        double ml = MlManager.INSTANCE.averageScore(target.getUniqueId());
        String mlColor = ml >= 70.0 ? "\u00A7c" : ml >= 40.0 ? "\u00A7e" : "\u00A7a";
        String bar = avgBar(avgPercent, now);
        String mlText = MlManager.percent(ml);
        lines.add(colorize(formatLine(lineAvg, color, anim, avgColor, avgPercent, bar, mlColor, mlText, "", "")));
        lines.add(colorize(formatLine(lineMl, color, anim, avgColor, avgPercent, bar, mlColor, mlText, "", "")));
        for (MlManager.Teammate teammate : MlManager.INSTANCE.teammates(target.getUniqueId(), teammateLines)) {
            lines.add(colorize(formatLine(lineTeammate, color, anim, avgColor, avgPercent, bar, mlColor, mlText, teammate.name(), MlManager.percent(teammate.confidence()))));
        }
        return lines;
    }

    private String formatLine(String template, String color, String anim, String avgColor, int avgPercent, String bar, String mlColor, String ml, String teammate, String chance) {
        String t = template == null ? "" : template;
        return t.replace("{anim}", anim)
                .replace("{prefix}", prefix)
                .replace("{ml-prefix}", mlPrefix)
                .replace("{avg_color}", avgColor)
                .replace("{avg}", String.valueOf(avgPercent))
                .replace("{bar}", bar)
                .replace("{ml_color}", mlColor)
                .replace("{ml}", ml)
                .replace("{name}", teammate == null ? "" : teammate)
                .replace("{chance}", chance == null ? "" : chance)
                .replace("{color}", color);
    }

    private String colorize(String text) {
        if (text == null || text.isEmpty()) return "";
        StringBuilder out = new StringBuilder(text.length());
        char[] chars = text.toCharArray();
        for (int i = 0; i < chars.length; i++) {
            char c = chars[i];
            if (c == '&' && i + 1 < chars.length && isColorCode(chars[i + 1])) {
                out.append('\u00A7');
                out.append(Character.toLowerCase(chars[i + 1]));
                i++;
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private boolean isColorCode(char c) {
        char l = Character.toLowerCase(c);
        return (l >= '0' && l <= '9') || (l >= 'a' && l <= 'k') || (l >= 'm' && l <= 'o') || l == 'r' || l == 'x';
    }

    private String pulse(long now) {
        return ((now / 250L) % 2L == 0L) ? "\u00A7c\u00AB " : "\u00A7c \u00BB ";
    }

    private String avgBar(int percent, long now) {
        int filled = Math.max(0, Math.min(10, (percent + 9) / 10));
        int pulse = (int) ((now / 300L) % 10L);
        StringBuilder sb = new StringBuilder();
        sb.append("\u00A78[");
        for (int i = 0; i < 10; i++) {
            if (i < filled) {
                String c = percent >= 70 ? "\u00A7c" : percent >= 35 ? "\u00A7e" : "\u00A7a";
                sb.append(i == pulse ? "\u00A7f|" : c + "|");
            } else {
                sb.append("\u00A78.");
            }
        }
        sb.append("\u00A78]");
        return sb.toString();
    }
    private void spawn(GrimPlayer viewer, int id, double x, double y, double z, String text) {
        try {
            WrapperPlayServerSpawnEntity spawn = new WrapperPlayServerSpawnEntity(id, Optional.of(UUID.randomUUID()), EntityTypes.ARMOR_STAND, new Vector3d(x, y, z), 0f, 0f, 0f, 0, Optional.empty());
            viewer.user.sendPacket(spawn);
            metadata(viewer, id, text);
        } catch (Exception ignored) {
        }
    }

    private void metadata(GrimPlayer viewer, int id, String text) {
        try {
            List<EntityData<?>> data = new ArrayList<>();
            boolean modern = viewer.getClientVersion().isNewerThanOrEquals(com.github.retrooper.packetevents.protocol.player.ClientVersion.V_1_17);
            data.add(new EntityData(0, EntityDataTypes.BYTE, (byte) 0x20));
            data.add(new EntityData(2, EntityDataTypes.OPTIONAL_ADV_COMPONENT, Optional.of(LegacyComponentSerializer.legacySection().deserialize(text))));
            data.add(new EntityData(3, EntityDataTypes.BOOLEAN, true));
            int armorStandFlagsIndex = modern ? 15 : 14;
            data.add(new EntityData(armorStandFlagsIndex, EntityDataTypes.BYTE, (byte) (0x01 | 0x10)));
            viewer.user.sendPacket(new WrapperPlayServerEntityMetadata(id, data));
        } catch (Exception ignored) {
        }
    }

    private void teleport(GrimPlayer viewer, int id, double x, double y, double z) {
        try {
            viewer.user.sendPacket(new WrapperPlayServerEntityTeleport(id, new Vector3d(x, y, z), 0f, 0f, false));
        } catch (Exception ignored) {
        }
    }

    private void destroy(UUID viewerId, int id) {
        try {
            GrimPlayer viewer = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(viewerId);
            if (viewer == null) return;
            viewer.user.sendPacket(new WrapperPlayServerDestroyEntities(id));
        } catch (Exception ignored) {
        }
    }

    private void remove(UUID viewerId, ViewerState state, UUID targetId) {
        List<Integer> entityIds = state.entityIds.remove(targetId);
        if (entityIds == null) return;
        for (int id : entityIds) destroy(viewerId, id);
    }

    private void loadConfigIfNeeded() {
        long now = System.currentTimeMillis();
        if (now - lastLoad < 5000L) return;
        lastLoad = now;
        try {
            File file = new File(GrimAPI.INSTANCE.getGrimPlugin().getDataFolder(), "holo.yml");
            if (!file.exists()) {
                try {
                    file.getParentFile().mkdirs();
                    Files.write(file.toPath(), java.util.Arrays.asList(
                            "enabled: true",
                            "update-ticks: 1",
                            "height-offset: 2.35",
                            "line-spacing: 0.28",
                            "window-ms: 600000",
                            "recent-flag-ms: 5000",
                            "orange-flags: 3",
                            "red-flags: 8",
                            "show-prefix: \"AVG \"",
                            "ml-prefix: \"AVG ML \"",
                            "teammate-lines: 3",
                            "line-avg: \"{anim}{prefix}&f{avg}% {bar}\"",
                            "line-ml: \"&b◆ &7ML: &f{ml}%\"",
                            "line-teammate: \"&8• &7{name} &f{chance}%\""
                    ), StandardCharsets.UTF_8);
                } catch (Exception ignored) {
                    return;
                }
            }
            List<String> lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
            for (String raw : lines) {
                String line = raw.trim();
                if (line.isEmpty() || line.startsWith("#") || !line.contains(":")) continue;
                int idx = line.indexOf(':');
                String key = line.substring(0, idx).trim();
                String value = line.substring(idx + 1).trim();
                if ((value.startsWith("\"") && value.endsWith("\"")) || (value.startsWith("'") && value.endsWith("'"))) {
                    value = value.substring(1, value.length() - 1);
                }
                switch (key) {
                    case "enabled" -> enabled = Boolean.parseBoolean(value);
                    case "update-ticks" -> updateTicks = Math.max(1, Integer.parseInt(value));
                    case "height-offset" -> heightOffset = Double.parseDouble(value);
                    case "line-spacing" -> lineSpacing = Math.max(0.15, Math.min(0.6, Double.parseDouble(value)));
                    case "window-ms" -> windowMs = Math.max(1000L, Long.parseLong(value));
                    case "recent-flag-ms" -> recentFlagMs = Math.max(0L, Long.parseLong(value));
                    case "orange-flags" -> orangeFlags = Math.max(0, Integer.parseInt(value));
                    case "red-flags" -> redFlags = Math.max(0, Integer.parseInt(value));
                    case "show-prefix" -> prefix = value;
                    case "ml-prefix" -> mlPrefix = value;
                    case "teammate-lines" -> teammateLines = Math.max(0, Math.min(10, Integer.parseInt(value)));
                    case "line-avg" -> lineAvg = value;
                    case "line-ml" -> lineMl = value;
                    case "line-teammate" -> lineTeammate = value;
                    default -> {
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    public enum Mode {
        OFF,
        ALL,
        SINGLE
    }

    private static final class ViewerState {
        private final Mode mode;
        private final UUID target;
        private final Map<UUID, List<Integer>> entityIds = new ConcurrentHashMap<>();
        private int ticks;

        private ViewerState(Mode mode, UUID target) {
            this.mode = mode;
            this.target = target;
        }
    }
}
