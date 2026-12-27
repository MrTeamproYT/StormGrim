package ac.grim.grimac.manager;

import ac.grim.grimac.GrimAPI;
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
    private volatile String linePlayer = "&c&l{player}";
    private volatile String lineAim = "&7Aim: &f{aim}% &8| &7Move: &f{move}%";
    private volatile String lineChecks = "&8Top: &7{checks}";
    private volatile boolean showChecks = false;
    private volatile int maxChecks = 3;
    private volatile int aimScale = 22;
    private volatile int moveScale = 22;
    private volatile int colorYellow = 35;
    private volatile int colorRed = 70;
    private volatile String barFull = "█";
    private volatile String barEmpty = "░";
    private volatile int barSize = 10;
    private volatile boolean stackAboveOthers = true;
    private volatile double extraAboveOthers = 0.6;
    private final Map<UUID, Map<UUID, Double>> otherHoloTop = new ConcurrentHashMap<>();

    public void noteOtherHolo(UUID viewer, UUID target, double y) {
        if (!stackAboveOthers || viewer == null || target == null) return;
        otherHoloTop.computeIfAbsent(viewer, k -> new ConcurrentHashMap<>())
                .merge(target, y, Math::max);
    }

    public void forgetOtherHolo(UUID viewer, UUID target) {
        Map<UUID, Double> m = otherHoloTop.get(viewer);
        if (m != null) m.remove(target);
    }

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
        otherHoloTop.remove(uuid);
        for (Map.Entry<UUID, ViewerState> entry : viewers.entrySet()) {
            remove(entry.getKey(), entry.getValue(), uuid);
            Map<UUID, Double> m = otherHoloTop.get(entry.getKey());
            if (m != null) m.remove(uuid);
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
        double baseY = heightOffset;
        if (stackAboveOthers) {
            Map<UUID, Double> other = otherHoloTop.get(viewer.getUniqueId());
            Double top = other == null ? null : other.get(target.getUniqueId());
            if (top != null && top > target.y + 0.5) {
                baseY = Math.max(baseY, (top - target.y) + extraAboveOthers);
            }
        }
        for (int i = 0; i < lines.size(); i++) {
            int id = entityIds.get(i);
            double x = target.x;
            double y = target.y + baseY - i * lineSpacing;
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
        double[] scores = categoryScores(target);
        int aimPercent = (int) Math.max(0, Math.min(100, Math.round(scores[0])));
        int movePercent = (int) Math.max(0, Math.min(100, Math.round(scores[1])));
        int total = Math.max(aimPercent, movePercent);
        String aimColor = aimPercent >= colorRed ? "\u00A7c" : aimPercent >= colorYellow ? "\u00A7e" : "\u00A7a";
        String moveColor = movePercent >= colorRed ? "\u00A7c" : movePercent >= colorYellow ? "\u00A7e" : "\u00A7a";
        String bar = bar(total);
        String name = target == null ? "Unknown" : String.valueOf(target.user.getName());
        String checks = topChecks(target);

        if (!linePlayer.isBlank()) lines.add(colorize(replace(linePlayer, name, aimPercent, movePercent, aimColor, moveColor, bar, checks, color, anim)));
        if (!lineAim.isBlank()) lines.add(colorize(replace(lineAim, name, aimPercent, movePercent, aimColor, moveColor, bar, checks, color, anim)));
        if (showChecks && !checks.isBlank() && !lineChecks.isBlank())
            lines.add(colorize(replace(lineChecks, name, aimPercent, movePercent, aimColor, moveColor, bar, checks, color, anim)));
        return lines;
    }

    private static String replace(String template, String name, int aim, int move,
                                  String aimColor, String moveColor, String bar, String checks,
                                  String color, String anim) {
        if (template == null) return "";
        return template.replace("{player}", name).replace("%player%", name)
                .replace("{aim}", String.valueOf(aim)).replace("%aim%", String.valueOf(aim))
                .replace("{move}", String.valueOf(move)).replace("%move%", String.valueOf(move))
                .replace("{aim_color}", aimColor).replace("%aim_color%", aimColor)
                .replace("{move_color}", moveColor).replace("%move_color%", moveColor)
                .replace("{bar}", bar).replace("%bar%", bar)
                .replace("{checks}", checks).replace("%checks%", checks)
                .replace("{color}", color).replace("%color%", color)
                .replace("{anim}", anim).replace("%anim%", anim);
    }

    private String bar(int percent) {
        int filled = (int) Math.round(percent / 100.0 * barSize);
        StringBuilder sb = new StringBuilder("&8[");
        String c = percent >= colorRed ? "&c" : percent >= colorYellow ? "&e" : "&a";
        for (int i = 0; i < barSize; i++) sb.append(i < filled ? c + barFull : "&8" + barEmpty);
        return sb.append("&8]").toString();
    }

    private String topChecks(GrimPlayer target) {
        if (target == null || target.checkManager == null || target.checkManager.checks == null) return "";
        List<String> found = new ArrayList<>();
        for (ac.grim.grimac.api.AbstractCheck value : target.checkManager.checks) {
            if (!(value instanceof ac.grim.grimac.checks.Check check)) continue;
            double vl = check.getViolations();
            if (vl > 0) found.add(check.getCheckName() + "&8(&c" + (int) vl + "&8)");
        }
        found.sort(String::compareToIgnoreCase);
        return String.join("&7, ", found.subList(0, Math.min(maxChecks, found.size())));
    }

    private double[] categoryScores(GrimPlayer target) {
        double aim = 0.0, move = 0.0;
        if (target != null && target.checkManager != null && target.checkManager.checks != null) {
            for (ac.grim.grimac.api.AbstractCheck value : target.checkManager.checks) {
                if (!(value instanceof ac.grim.grimac.checks.Check check)) continue;
                double vl = check.getViolations();
                if (vl <= 0) continue;
                String n = check.getCheckName();
                if (n.startsWith("Aim") || n.startsWith("Aura") || n.startsWith("Trigger")
                        || n.startsWith("Hitboxes") || n.startsWith("Reach") || n.startsWith("Behavior")
                        || n.startsWith("AutoClicker") || n.startsWith("AutoCrystal")) {
                    aim += vl;
                } else if (n.startsWith("Simulation") || n.startsWith("WebSimulation")
                        || n.startsWith("NoSlow") || n.startsWith("Timer") || n.startsWith("Speed")
                        || n.startsWith("Flight") || n.startsWith("AirStuck") || n.startsWith("LagAbuse")
                        || n.startsWith("NoFall") || n.startsWith("Phase") || n.startsWith("Sprint")
                        || n.startsWith("Elytra") || n.startsWith("Strafe") || n.startsWith("Vehicle")) {
                    move += vl;
                }
            }
        }
        return new double[]{100.0 * (1.0 - Math.exp(-aim / Math.max(1.0, aimScale))),
                100.0 * (1.0 - Math.exp(-move / Math.max(1.0, moveScale)))};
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
                            "# StormGrim /grim holo configuration",
                            "enabled: true",
                            "update-ticks: 1",
                            "height-offset: 2.35",
                            "line-spacing: 0.28",
                            "window-ms: 600000",
                            "recent-flag-ms: 5000",
                            "orange-flags: 3",
                            "red-flags: 8",
                            "# Placeholders: {player} %player% {aim} %aim% {move} %move%",
                            "# {aim_color} %aim_color% {move_color} %move_color% {bar} %bar%",
                            "# {checks} %checks% {color} %color% {anim} %anim%",
                            "line-player: \"&c&l{player}\"",
                            "line-aim: \"&7Aim: &f{aim}% &8| &7Move: &f{move}%\"",
                            "line-checks: \"&8Top: &7{checks}\"",
                            "show-checks: false",
                            "max-checks: 3",
                            "aim-scale: 22",
                            "move-scale: 22",
                            "color-yellow: 35",
                            "color-red: 70",
                            "bar-full: \"█\"",
                            "bar-empty: \"░\"",
                            "bar-size: 10",
                            "stack-above-others: true",
                            "extra-above-others: 0.6"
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
                    case "line-player" -> linePlayer = value;
                    case "line-aim" -> lineAim = value;
                    case "line-checks" -> lineChecks = value;
                    case "show-checks" -> showChecks = Boolean.parseBoolean(value);
                    case "max-checks" -> maxChecks = Math.max(0, Integer.parseInt(value));
                    case "aim-scale" -> aimScale = Math.max(1, Integer.parseInt(value));
                    case "move-scale" -> moveScale = Math.max(1, Integer.parseInt(value));
                    case "color-yellow" -> colorYellow = Math.max(0, Math.min(100, Integer.parseInt(value)));
                    case "color-red" -> colorRed = Math.max(0, Math.min(100, Integer.parseInt(value)));
                    case "bar-full" -> barFull = value;
                    case "bar-empty" -> barEmpty = value;
                    case "bar-size" -> barSize = Math.max(1, Math.min(40, Integer.parseInt(value)));
                    case "stack-above-others" -> stackAboveOthers = Boolean.parseBoolean(value);
                    case "extra-above-others" -> extraAboveOthers = Math.max(0.1, Double.parseDouble(value));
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
