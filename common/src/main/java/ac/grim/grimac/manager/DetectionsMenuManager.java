package ac.grim.grimac.manager;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.AbstractCheck;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemLore;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemType;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.nbt.NBTCompound;
import com.github.retrooper.packetevents.protocol.nbt.NBTInt;
import com.github.retrooper.packetevents.protocol.nbt.NBTIntArray;
import com.github.retrooper.packetevents.protocol.nbt.NBTList;
import com.github.retrooper.packetevents.protocol.nbt.NBTString;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.TextureProperty;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerCloseWindow;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerOpenWindow;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;
import io.github.retrooper.packetevents.adventure.serializer.gson.GsonComponentSerializer;
import io.github.retrooper.packetevents.adventure.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fully configurable detections menu with clickable/takeable items and rich lore.
 * Everything (titles, lore, slots, materials, commands, weights) is loaded from menu.yml.
 */
public final class DetectionsMenuManager {
    public static final DetectionsMenuManager INSTANCE = new DetectionsMenuManager();

    private static final int MENU_SIZE = 54;
    private static final int PAGE_SIZE = 45;
    private static final GsonComponentSerializer GSON = GsonComponentSerializer.gson();
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private final Map<UUID, OpenMenu> menus = new ConcurrentHashMap<>();
    private final AtomicInteger windowIds = new AtomicInteger(121);
    private volatile long lastLoad = -1L;

    // Configurable values
    private String title = "&c&lSTORMGRIM &8| &7Detections";
    private String profileTitle = "&c&lSTORMGRIM &8| &f%player%";
    private boolean enabled = true;
    private int refreshMs = 500;
    private String headName = "&f%player%";
    private List<String> headLore = List.of(
            "&8&m------------------------",
            "&7Detections: &f%total%",
            "&7Aim: &b%aim%% &8| &7Move: &b%move%%",
            "&8&m------------------------",
            "%checks%",
            "&8&m------------------------",
            "&a▸ &7Left-click: inspect profile");
    private String detectionLine = "  &8%check% &f&l%count%";
    private String emptyLine = "  &7No detections";
    private String simulationKey = "Simulation";
    private double simulationWeight = 0.25D;
    private int maxChecks = 8;
    private String barFull = "█", barEmpty = "░";
    private int barSize = 20;
    private String closeName = "&c&lClose";
    private String prevName = "&7◀ Previous";
    private String nextName = "&7Next ▶";
    private String backName = "&7◀ Back";
    private final Map<String, ButtonConfig> buttons = new ConcurrentHashMap<>();

    private DetectionsMenuManager() {
        buttons.put("main-close", new ButtonConfig(49, "BARRIER", "&c&lClose", List.of("&7Close the menu"), "close", ""));
        buttons.put("main-prev", new ButtonConfig(51, "ARROW", "&7◀ Previous", List.of(), "prev", ""));
        buttons.put("main-next", new ButtonConfig(52, "ARROW", "&7Next ▶", List.of(), "next", ""));
        buttons.put("profile-back", new ButtonConfig(45, "ARROW", "&7◀ Back", List.of(), "main", ""));
        buttons.put("profile-close", new ButtonConfig(53, "BARRIER", "&c&lClose", List.of(), "close", ""));
        buttons.put("profile-kick", new ButtonConfig(19, "DIAMOND_SWORD", "&c&lKick (Animated)",
                List.of("&7Animated sculk kick", "&8Left-click to execute"), "command", "grim animationpunish %target% kick none Cheating chains"));
        buttons.put("profile-ban", new ButtonConfig(21, "IRON_BARS", "&c&lBan (Animated)",
                List.of("&7Permanent animated ban", "&8Left-click to execute"), "command", "grim animationpunish %target% ban permanent Cheating chains"));
        buttons.put("profile-tempban", new ButtonConfig(23, "CLOCK", "&6&lTempban (Animated)",
                List.of("&7Temporary animated ban", "&8Left-click to execute"), "command", "grim animationpunish %target% tempban 7d Cheating chains"));
        buttons.put("profile-alerts", new ButtonConfig(29, "BELL", "&b&lToggle Alerts",
                List.of("&7Show/hide cheat alerts"), "command", "grim alerts %target%"));
        buttons.put("profile-verbose", new ButtonConfig(31, "BOOK", "&b&lToggle Verbose",
                List.of("&7Show/hide all flags"), "command", "grim verbose %target%"));
        buttons.put("profile-holo", new ButtonConfig(33, "NAME_TAG", "&b&lToggle Holo",
                List.of("&7Show/hide Aim/Move hologram"), "command", "grim holo"));
    }

    public void configure(Map<String, Object> cfg) {
        if (cfg == null) return;
        enabled = bool(cfg, "enabled", enabled);
        refreshMs = (int) num(cfg, "refresh-ms", refreshMs);
        title = str(cfg, "title", title);
        profileTitle = str(cfg, "profile-title", profileTitle);
        headName = str(cfg, "head-name", headName);
        if (cfg.get("head-lore") instanceof List<?> l) {
            headLore = new ArrayList<>();
            for (Object o : l) headLore.add(String.valueOf(o));
        }
        detectionLine = str(cfg, "detection-line", detectionLine);
        emptyLine = str(cfg, "empty-line", emptyLine);
        simulationKey = str(cfg, "simulation-key", simulationKey);
        simulationWeight = num(cfg, "simulation-weight", simulationWeight);
        maxChecks = (int) num(cfg, "max-checks", maxChecks);
        barFull = str(cfg, "bar-full", barFull);
        barEmpty = str(cfg, "bar-empty", barEmpty);
        barSize = (int) num(cfg, "bar-size", barSize);
        closeName = str(cfg, "close-name", closeName);
        prevName = str(cfg, "prev-name", prevName);
        nextName = str(cfg, "next-name", nextName);
        backName = str(cfg, "back-name", backName);
        if (cfg.get("buttons") instanceof Map<?, ?> bm) {
            for (Map.Entry<?, ?> be : bm.entrySet()) {
                if (be.getValue() instanceof Map<?, ?> b) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    for (Map.Entry<?, ?> e : b.entrySet()) m.put(String.valueOf(e.getKey()), e.getValue());
                    buttons.put(String.valueOf(be.getKey()), ButtonConfig.from(m, buttons.get(String.valueOf(be.getKey()))));
                }
            }
        }
    }

    private static String str(Map<String, Object> c, String k, String d) {
        Object v = c.get(k);
        return v == null ? d : String.valueOf(v);
    }
    private static double num(Map<String, Object> c, String k, double d) {
        Object v = c.get(k);
        if (v instanceof Number n) return n.doubleValue();
        try { return Double.parseDouble(String.valueOf(v)); } catch (Exception ignored) { return d; }
    }
    private static boolean bool(Map<String, Object> c, String k, boolean d) {
        Object v = c.get(k);
        if (v instanceof Boolean b) return b;
        return v == null ? d : Boolean.parseBoolean(String.valueOf(v));
    }

    private void loadConfigIfNeeded() {
        long now = System.currentTimeMillis();
        if (now - lastLoad < 5000L) return;
        lastLoad = now;
        try {
            File file = new File(GrimAPI.INSTANCE.getGrimPlugin().getDataFolder(), "menu.yml");
            if (!file.exists()) {
                file.getParentFile().mkdirs();
                Files.write(file.toPath(), defaultConfig().getBytes(StandardCharsets.UTF_8));
            }
            Map<String, Object> cfg = GrimAPI.INSTANCE.getConfigManager().getConfig().getMapElse("menu", new LinkedHashMap<>());
            // menu.yml overrides config.yml menu section
            if (file.exists()) {
                for (String raw : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
                    String line = raw.trim();
                    if (line.isEmpty() || line.startsWith("#") || !line.contains(":")) continue;
                    int idx = line.indexOf(':');
                    String key = line.substring(0, idx).trim();
                    String value = line.substring(idx + 1).trim();
                    if ((value.startsWith("\"") && value.endsWith("\"")) || (value.startsWith("'") && value.endsWith("'")))
                        value = value.substring(1, value.length() - 1);
                    if (!key.startsWith("buttons.") && !key.equals("head-lore") && !key.startsWith("  ")) {
                        cfg.put(key, value);
                    }
                }
            }
            configure(cfg);
        } catch (Exception ignored) {}
    }

    private static String defaultConfig() {
        StringBuilder sb = new StringBuilder();
        sb.append("# StormGrim /grim menu configuration\n");
        sb.append("enabled: true\nrefresh-ms: 500\n");
        sb.append("title: \"&c&lSTORMGRIM &8| &7Detections\"\n");
        sb.append("profile-title: \"&c&lSTORMGRIM &8| &f%player%\"\n");
        sb.append("head-name: \"&f%player%\"\n");
        sb.append("detection-line: \"  &8%check% &f&l%count%\"\n");
        sb.append("empty-line: \"  &7No detections\"\n");
        sb.append("simulation-key: \"Simulation\"\nsimulation-weight: 0.25\nmax-checks: 8\n");
        sb.append("bar-full: \"█\"\nbar-empty: \"░\"\nbar-size: 20\n");
        sb.append("close-name: \"&c&lClose\"\nprev-name: \"&7◀ Previous\"\nnext-name: \"&7Next ▶\"\n");
        sb.append("\n# Head lore placeholders: %player%, %total%, %aim%, %move%, %checks%, %bar%\n");
        sb.append("head-lore:\n");
        sb.append("  - \"&8&m------------------------\"\n");
        sb.append("  - \"&7Detections: &f%total%\"\n");
        sb.append("  - \"&7Aim: &b%aim%% &8| &7Move: &b%move%%\"\n");
        sb.append("  - \"&8&m------------------------\"\n");
        sb.append("  - \"%checks%\"\n");
        sb.append("  - \"&8&m------------------------\"\n");
        sb.append("  - \"&a▸ &7Left-click: inspect profile\"\n");
        return sb.toString();
    }

    public void open(SenderLike sender, int page) {
        loadConfigIfNeeded();
        if (!enabled || sender == null) return;
        if (!sender.isPlayer()) { sendText(sender); return; }
        GrimPlayer viewer = player(sender.uuid());
        if (viewer == null || viewer.platformPlayer == null) { sendText(sender); return; }
        int pages = Math.max(1, (countPlayers() + PAGE_SIZE - 1) / PAGE_SIZE);
        int safePage = Math.min(Math.max(0, page), pages - 1);
        OpenMenu menu = new OpenMenu(false, null, safePage, nextWindowId());
        menus.put(viewer.getUniqueId(), menu);
        viewer.user.sendPacket(new WrapperPlayServerOpenWindow(menu.windowId, 5, legacy(title(safePage, pages))));
        refresh(viewer, menu);
    }

    public void openProfile(GrimPlayer viewer, UUID target) {
        if (viewer == null || viewer.platformPlayer == null || target == null) return;
        OpenMenu menu = new OpenMenu(true, target, 0, nextWindowId());
        menus.put(viewer.getUniqueId(), menu);
        GrimPlayer p = player(target);
        String t = profileTitle.replace("%player%", p == null ? shortId(target) : p.getName());
        viewer.user.sendPacket(new WrapperPlayServerOpenWindow(menu.windowId, 5, legacy(t)));
        refresh(viewer, menu);
    }

    public boolean isMenuWindow(GrimPlayer viewer, int windowId) {
        if (viewer == null) return false;
        OpenMenu menu = menus.get(viewer.getUniqueId());
        return menu != null && menu.windowId == windowId;
    }

    public void handleClick(GrimPlayer viewer, int windowId, int slot) {
        if (viewer == null) return;
        OpenMenu menu = menus.get(viewer.getUniqueId());
        if (menu == null || windowId != menu.windowId) return;
        MenuAction action = menu.actions.get(slot);
        if (action == null) return;
        switch (action.type) {
            case CLOSE -> close(viewer, menu);
            case MAIN -> open(new SenderLike(viewer), action.page);
            case PROFILE -> openProfile(viewer, action.target);
            case COMMAND -> {
                if (action.command != null && !action.command.isBlank()) {
                    String safeTarget = safeConsoleName(nameOf(action.target));
                    dispatch(viewer, action.command.replace("%target%", safeTarget));
                }
                refresh(viewer, menu);
            }
        }
    }

    private static final String SAFE_NAME_REGEX = "[A-Za-z0-9_\\u00C0-\\u024F\\u0400-\\u04FF\\u4E00-\\u9FFF\\uAC00-\\uD7AF]{1,32}";

    private static String sanitizeToken(String value) {
        if (value == null) return "";
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\n' || c == '\r' || c == '\t' || c == ';' || c == '|' || c == '&'
                    || c == '$' || c == '`' || c == '%' || c == '"' || c == '\'' || c == '\\'
                    || c == '<' || c == '>' || c == '{' || c == '}' || c < 0x20 || c == 0x7F) {
                sb.append(' ');
            } else {
                sb.append(c);
            }
        }
        return sb.toString().trim().replaceAll("\\s+", " ");
    }

    private static String safeConsoleName(String value) {
        String safe = sanitizeToken(value);
        return safe.matches(SAFE_NAME_REGEX) ? safe : "";
    }

    private static void dispatch(GrimPlayer viewer, String cmd) {
        String safeViewer = safeConsoleName(viewer.user == null ? null : viewer.user.getName());
        if (safeViewer.isEmpty()) return;
        String safeCmd = cmd.replace("%viewer%", safeViewer);
        if (safeCmd.indexOf('%') >= 0) return;
        try {
            GrimAPI.INSTANCE.getPlatformServer().dispatchCommand(
                    GrimAPI.INSTANCE.getPlatformServer().getConsoleSender(), safeCmd);
        } catch (Exception ignored) {}
    }

    private String nameOf(UUID uuid) {
        GrimPlayer p = player(uuid);
        return p == null ? shortId(uuid) : String.valueOf(p.user.getName());
    }

    public void handleClose(GrimPlayer viewer) { if (viewer != null) menus.remove(viewer.getUniqueId()); }

    public void handleServerClose(GrimPlayer viewer, int windowId) {
        if (viewer == null) return;
        OpenMenu menu = menus.get(viewer.getUniqueId());
        if (menu != null && menu.windowId == windowId) menus.remove(viewer.getUniqueId(), menu);
    }

    public void onQuit(UUID uuid) { if (uuid != null) menus.remove(uuid); }

    public void tick(long now) {
        if (menus.isEmpty()) return;
        for (Map.Entry<UUID, OpenMenu> e : new ArrayList<>(menus.entrySet())) {
            GrimPlayer viewer = player(e.getKey());
            if (viewer == null || viewer.platformPlayer == null) { menus.remove(e.getKey()); continue; }
            OpenMenu menu = e.getValue();
            if (now - menu.lastRefreshAt < refreshMs) continue;
            if (menus.get(e.getKey()) != menu) continue;
            refresh(viewer, menu);
        }
    }

    private void refresh(GrimPlayer viewer, OpenMenu menu) {
        if (viewer == null || menu == null || menus.get(viewer.getUniqueId()) != menu) return;
        List<ItemStack> contents = new ArrayList<>(Collections.nCopies(MENU_SIZE, ItemStack.EMPTY));
        Map<Integer, MenuAction> actions = new ConcurrentHashMap<>();
        if (menu.profile) buildProfile(viewer, menu, contents, actions);
        else buildMain(viewer, menu, contents, actions);
        menu.actions = actions;
        menu.lastRefreshAt = System.currentTimeMillis();
        viewer.user.sendPacket(new WrapperPlayServerWindowItems(menu.windowId, ++menu.stateId, contents, ItemStack.EMPTY));
    }

    private void buildMain(GrimPlayer viewer, OpenMenu menu, List<ItemStack> contents, Map<Integer, MenuAction> actions) {
        List<Score> scores = scores();
        int pages = Math.max(1, (scores.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.min(menu.page, pages - 1);
        menu.page = page;
        int start = page * PAGE_SIZE;
        for (int i = 0; i < PAGE_SIZE && start + i < scores.size(); i++) {
            Score s = scores.get(start + i);
            GrimPlayer target = player(s.uuid);
            String name = target == null ? s.name : target.getName();
            List<String> lore = headLoreFor(s);
            contents.set(i, head(viewer, target, name, headName.replace("%player%", name), lore));
            actions.put(i, MenuAction.profile(s.uuid));
        }
        applyButtons(viewer, menu.target, contents, actions, false, page, pages, null);
    }

    private void buildProfile(GrimPlayer viewer, OpenMenu menu, List<ItemStack> contents, Map<Integer, MenuAction> actions) {
        GrimPlayer target = player(menu.target);
        String name = target == null ? shortId(menu.target) : target.getName();
        Score s = scoreOf(target, menu.target, name);
        contents.set(4, head(viewer, target, name, headName.replace("%player%", name), headLoreFor(s)));
        actions.put(4, MenuAction.profile(menu.target));
        applyButtons(viewer, menu.target, contents, actions, true, 0, 1, name);
    }

    private void applyButtons(GrimPlayer viewer, @Nullable UUID target, List<ItemStack> contents,
                              Map<Integer, MenuAction> actions, boolean profile, int page, int pages, String targetName) {
        for (Map.Entry<String, ButtonConfig> be : buttons.entrySet()) {
            ButtonConfig b = be.getValue();
            if (b.slot < 0 || b.slot >= MENU_SIZE) continue;
            if (profile != be.getKey().startsWith("profile-")) continue;
            String nm = b.name.replace("%player%", targetName == null ? "" : targetName)
                    .replace("%page%", String.valueOf(page + 1)).replace("%pages%", String.valueOf(pages));
            List<String> lore = new ArrayList<>();
            for (String l : b.lore) lore.add(l.replace("%player%", targetName == null ? "" : targetName));
            ItemType type = typeOf(b.material);
            contents.set(b.slot, item(viewer, type, nm, lore));
            actions.put(b.slot, switch (b.action) {
                case "close" -> MenuAction.close();
                case "main", "prev" -> MenuAction.main(b.action.equals("prev") ? Math.max(0, page - 1) : 0);
                case "next" -> MenuAction.main(Math.min(pages - 1, page + 1));
                default -> MenuAction.command(b.command, target);
            });
        }
        if (!profile && page > 0 && !actions.containsKey(51)) {
            contents.set(51, item(viewer, ItemTypes.ARROW, prevName, List.of("&7" + (page + 1) + "/" + pages)));
            actions.put(51, MenuAction.main(page - 1));
        }
        if (!profile && page + 1 < pages && !actions.containsKey(52)) {
            contents.set(52, item(viewer, ItemTypes.ARROW, nextName, List.of("&7" + (page + 2) + "/" + pages)));
            actions.put(52, MenuAction.main(page + 1));
        }
    }

    private List<String> headLoreFor(Score s) {
        String checksBlock = s.checks.isEmpty() ? emptyLine : joinChecks(s.checks);
        String bar = bar((int) Math.min(100, Math.round(100 * (1 - Math.exp(-s.total / 20.0)))));
        List<String> out = new ArrayList<>();
        for (String line : headLore) {
            out.add(line.replace("%player%", s.name)
                    .replace("%total%", String.valueOf((int) Math.round(s.total)))
                    .replace("%aim%", String.valueOf((int) Math.round(s.aim)))
                    .replace("%move%", String.valueOf((int) Math.round(s.move)))
                    .replace("%checks%", checksBlock)
                    .replace("%bar%", bar));
        }
        return out;
    }

    private String joinChecks(List<CheckScore> checks) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (CheckScore c : checks) {
            if (n++ >= maxChecks) break;
            sb.append(detectionLine.replace("%check%", c.name).replace("%count%", String.valueOf((int) c.count)));
            if (n < Math.min(maxChecks, checks.size())) sb.append('\n');
        }
        return sb.toString();
    }

    private String bar(int percent) {
        int filled = (int) Math.round(percent / 100.0 * barSize);
        StringBuilder sb = new StringBuilder("&8[");
        for (int i = 0; i < barSize; i++) sb.append(i < filled ? (percent >= 70 ? "&c" : percent >= 35 ? "&e" : "&a") + barFull : "&8" + barEmpty);
        return sb.append("&8]").toString();
    }

    private List<Score> scores() {
        List<Score> out = new ArrayList<>();
        for (GrimPlayer p : GrimAPI.INSTANCE.getPlayerDataManager().getEntries()) {
            if (p == null || p.platformPlayer == null) continue;
            out.add(scoreOf(p, p.getUniqueId(), p.getName()));
        }
        out.sort(Comparator.comparingDouble((Score s) -> s.total).reversed());
        return out;
    }

    private Score scoreOf(GrimPlayer p, UUID uuid, String name) {
        if (p == null) return new Score(uuid, name, 0, 0, 0, List.of());
        List<CheckScore> checks = checks(p);
        double total = 0, aim = 0, move = 0;
        for (CheckScore c : checks) {
            total += c.weighted;
            if (c.aim) aim += c.count; else move += c.count;
        }
        return new Score(uuid, name, total, 100 * (1 - Math.exp(-aim / 22.0)),
                100 * (1 - Math.exp(-move / 22.0)), checks);
    }

    private List<CheckScore> checks(GrimPlayer p) {
        List<CheckScore> out = new ArrayList<>();
        if (p == null || p.checkManager == null || p.checkManager.checks == null) return out;
        for (AbstractCheck c : p.checkManager.checks) {
            if (!(c instanceof Check check)) continue;
            double v = check.getViolations();
            if (v <= 0) continue;
            String name = check.getCheckName();
            double weight = name.equalsIgnoreCase(simulationKey) ? simulationWeight : 1.0D;
            boolean aim = name.startsWith("Aim") || name.startsWith("Aura") || name.startsWith("Trigger")
                    || name.startsWith("Hitboxes") || name.startsWith("Reach") || name.startsWith("Behavior")
                    || name.startsWith("AutoClicker") || name.startsWith("AutoCrystal");
            out.add(new CheckScore(name, v, v * weight, aim));
        }
        out.sort(Comparator.comparingDouble((CheckScore c) -> c.weighted).reversed());
        return out;
    }

    private int countPlayers() {
        int n = 0;
        for (GrimPlayer p : GrimAPI.INSTANCE.getPlayerDataManager().getEntries()) {
            if (p != null && p.platformPlayer != null) n++;
        }
        return n;
    }

    private GrimPlayer player(UUID uuid) { return GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(uuid); }

    private void sendText(SenderLike sender) {
        sender.sendMessage("&c&lSTORMGRIM &8| &7Detections:");
        for (Score s : scores()) {
            sender.sendMessage("&7" + s.name + " &8- Aim: &b" + (int) s.aim + "% &8| Move: &b" + (int) s.move + "%");
        }
    }

    private void close(GrimPlayer viewer, OpenMenu menu) {
        menus.remove(viewer.getUniqueId(), menu);
        viewer.user.sendPacket(new WrapperPlayServerCloseWindow(menu.windowId));
    }

    private String title(int page, int pages) {
        return page <= 0 ? title : title + " &8(&7" + (page + 1) + "/" + pages + "&8)";
    }

    private int nextWindowId() {
        int v = windowIds.getAndIncrement();
        if (v > 199) { windowIds.set(121); v = 121; }
        return v;
    }

    private static Component legacy(String text) {
        return LEGACY.deserialize(text == null ? "" : text.replace('\u00A7', '&'));
    }

    private static String shortId(UUID uuid) { return uuid == null ? "Unknown" : uuid.toString().substring(0, 8); }

    private static ItemType typeOf(String material) {
        if (material == null) return ItemTypes.PAPER;
        String key = material.trim().toLowerCase(Locale.ROOT);
        ItemType t = ItemTypes.getByName(key);
        if (t == null && !key.contains(":")) t = ItemTypes.getByName("minecraft:" + key);
        return t == null ? ItemTypes.PAPER : t;
    }

    private static ItemStack item(GrimPlayer viewer, ItemType type, String name, List<String> lore) {
        return build(viewer, type, name, lore, null);
    }

    private static ItemStack head(GrimPlayer viewer, @Nullable GrimPlayer target, String playerName, String name, List<String> lore) {
        UserProfile profile = target == null ? null : target.user.getProfile();
        if (viewer != null && viewer.getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_20_5)) {
            return build(viewer, ItemTypes.PLAYER_HEAD, name, lore, profile);
        }
        ItemStack stack = build(viewer, ItemTypes.PLAYER_HEAD, name, lore, profile);
        if (profile == null) {
            NBTCompound tag = stack.getOrCreateTag();
            tag.setTag("SkullOwner", new NBTString(playerName == null ? "Steve" : playerName));
        }
        return stack;
    }

    private static ItemStack build(GrimPlayer viewer, ItemType type, String name, List<String> lore, UserProfile profile) {
        ClientVersion version = viewer == null ? null : viewer.getClientVersion();
        List<String> flat = new ArrayList<>();
        if (lore != null) for (String line : lore) for (String part : line.split("\n", -1)) flat.add(part);
        if (version != null && version.isNewerThanOrEquals(ClientVersion.V_1_20_5)) {
            List<Component> lc = new ArrayList<>();
            for (String s : flat) lc.add(legacy(s));
            return ItemStack.builder().type(type).amount(1).version(version)
                    .component(ComponentTypes.CUSTOM_NAME, legacy(name))
                    .component(ComponentTypes.LORE, new ItemLore(lc)).build();
        }
        NBTCompound root = new NBTCompound();
        NBTCompound display = new NBTCompound();
        display.setTag("Name", new NBTString(GSON.serialize(legacy(name))));
        NBTList<NBTString> loreTags = NBTList.createStringList();
        for (String s : flat) loreTags.addTag(new NBTString(GSON.serialize(legacy(s))));
        display.setTag("Lore", loreTags);
        root.setTag("display", display);
        root.setTag("HideFlags", new NBTInt(63));
        if (profile != null) {
            NBTCompound owner = new NBTCompound();
            owner.setTag("Id", new NBTIntArray(uuidInts(profile.getUUID())));
            owner.setTag("Name", new NBTString(profile.getName() == null ? "Player" : profile.getName()));
            NBTCompound properties = new NBTCompound();
            NBTList<NBTCompound> textures = NBTList.createCompoundList();
            for (TextureProperty property : profile.getTextureProperties()) {
                if (property == null || !"textures".equals(property.getName())) continue;
                NBTCompound texture = new NBTCompound();
                texture.setTag("Value", new NBTString(property.getValue()));
                if (property.getSignature() != null && !property.getSignature().isEmpty())
                    texture.setTag("Signature", new NBTString(property.getSignature()));
                textures.addTag(texture);
            }
            properties.setTag("textures", textures);
            owner.setTag("Properties", properties);
            root.setTag("SkullOwner", owner);
        }
        return ItemStack.builder().type(type).amount(1).nbt(root).version(version).build();
    }

    private static int[] uuidInts(UUID uuid) {
        if (uuid == null) return new int[]{0, 0, 0, 0};
        long m = uuid.getMostSignificantBits(), l = uuid.getLeastSignificantBits();
        return new int[]{(int) (m >> 32), (int) m, (int) (l >> 32), (int) l};
    }

    public static final class SenderLike {
        private final ac.grim.grimac.platform.api.sender.Sender sender;
        private final UUID uuid;
        public SenderLike(GrimPlayer p) { this.sender = p.platformPlayer.getSender(); this.uuid = p.getUniqueId(); }
        public SenderLike(ac.grim.grimac.platform.api.sender.Sender s) { this.sender = s; this.uuid = s.getUniqueId(); }
        public boolean isPlayer() { return sender.isPlayer(); }
        public UUID uuid() { return uuid; }
        public void sendMessage(String text) { sender.sendMessage(legacy(text)); }
    }

    private record Score(UUID uuid, String name, double total, double aim, double move, List<CheckScore> checks) {}
    private record CheckScore(String name, double count, double weighted, boolean aim) {}

    private enum ActionType { CLOSE, MAIN, PROFILE, COMMAND }
    private static final class MenuAction {
        private final ActionType type; private final UUID target; private final int page; private final String command;
        private MenuAction(ActionType type, UUID target, int page, String command) {
            this.type = type; this.target = target; this.page = page; this.command = command;
        }
        static MenuAction close() { return new MenuAction(ActionType.CLOSE, null, 0, null); }
        static MenuAction main(int p) { return new MenuAction(ActionType.MAIN, null, Math.max(0, p), null); }
        static MenuAction profile(UUID t) { return new MenuAction(ActionType.PROFILE, t, 0, null); }
        static MenuAction command(String c, UUID t) { return new MenuAction(ActionType.COMMAND, t, 0, c); }
    }
    private static final class OpenMenu {
        private final boolean profile; private final UUID target; private int page;
        private final int windowId; private int stateId; private volatile long lastRefreshAt;
        private volatile Map<Integer, MenuAction> actions = Map.of();
        private OpenMenu(boolean profile, UUID target, int page, int windowId) {
            this.profile = profile; this.target = target; this.page = page; this.windowId = windowId;
        }
    }
    private static final class ButtonConfig {
        final int slot; final String material, name, action, command; final List<String> lore;
        ButtonConfig(int slot, String material, String name, List<String> lore, String action, String command) {
            this.slot = slot; this.material = material; this.name = name; this.lore = lore;
            this.action = action; this.command = command;
        }
        static ButtonConfig from(Map<String, Object> m, ButtonConfig def) {
            int slot = def == null ? 0 : def.slot;
            if (m.containsKey("slot")) slot = (int) num(m, "slot", slot);
            return new ButtonConfig(slot,
                    str(m, "material", def == null ? "PAPER" : def.material),
                    str(m, "name", def == null ? "&7Button" : def.name),
                    m.get("lore") instanceof List<?> l ? l.stream().map(String::valueOf).toList() : (def == null ? List.of() : def.lore),
                    str(m, "action", def == null ? "close" : def.action),
                    str(m, "command", def == null ? "" : def.command));
        }
    }
}
