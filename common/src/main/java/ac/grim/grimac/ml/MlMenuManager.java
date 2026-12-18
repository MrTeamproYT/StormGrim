package ac.grim.grimac.ml;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerCloseWindow;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerOpenWindow;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;
import io.github.retrooper.packetevents.adventure.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class MlMenuManager {
    public static final MlMenuManager INSTANCE = new MlMenuManager();

    private static final int MENU_SIZE = 54;
    private static final int PAGE_SIZE = 45;

    private final Map<UUID, OpenMenu> menus = new ConcurrentHashMap<>();
    private final AtomicInteger windowIds = new AtomicInteger(121);
    private static final long TICK_REFRESH_INTERVAL_MS = 500L;

    private MlMenuManager() {
    }

    public void openMain(Sender sender, int page) {
        if (sender == null) return;
        if (!sender.isPlayer() || sender.getPlatformPlayer() == null) {
            sendMainText(sender);
            return;
        }
        GrimPlayer viewer = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(sender.getUniqueId());
        if (viewer == null) {
            sendMainText(sender);
            return;
        }
        openMain(viewer, Math.max(0, page));
    }

    public void openProfile(Sender sender, UUID target) {
        if (sender == null || target == null) return;
        if (!sender.isPlayer() || sender.getPlatformPlayer() == null) {
            sendProfileText(sender, target);
            return;
        }
        GrimPlayer viewer = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(sender.getUniqueId());
        if (viewer == null) {
            sendProfileText(sender, target);
            return;
        }
        openProfile(viewer, target);
    }

    public void openMain(GrimPlayer viewer, int page) {
        if (viewer == null || viewer.platformPlayer == null) return;
        int pages = Math.max(1, (MlManager.INSTANCE.playerInfos().size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int safePage = Math.min(Math.max(0, page), pages - 1);
        OpenMenu menu = new OpenMenu(MenuType.MAIN, null, safePage, nextWindowId());
        menus.put(viewer.getUniqueId(), menu);
        sendOpen(viewer, menu, mainTitle(safePage));
        refresh(viewer, menu);
    }

    public void openProfile(GrimPlayer viewer, UUID target) {
        if (viewer == null || viewer.platformPlayer == null || target == null) return;
        OpenMenu menu = new OpenMenu(MenuType.PROFILE, target, 0, nextWindowId());
        menus.put(viewer.getUniqueId(), menu);
        sendOpen(viewer, menu, profileTitle(target));
        refresh(viewer, menu);
    }

    public boolean handleClick(GrimPlayer viewer, int windowId, int slot) {
        if (viewer == null) return false;
        OpenMenu menu = menus.get(viewer.getUniqueId());
        if (menu == null || windowId != menu.windowId) return false;
        MenuAction action = menu.actions.get(slot);
        if (menus.get(viewer.getUniqueId()) != menu) return false;
        if (action == null) {
            refresh(viewer, menu);
            return true;
        }
        switch (action.type) {
            case CLOSE -> close(viewer, menu);
            case MAIN -> openMain(viewer, action.page);
            case PROFILE -> openProfile(viewer, action.target);
            case COMMAND -> {
                if (action.permission != null && !action.permission.isBlank()
                        && !viewer.platformPlayer.hasPermission(action.permission)) {
                    viewer.platformPlayer.getSender().sendMessage(Component.text("No permission.", NamedTextColor.RED));
                    refresh(viewer, menu);
                    return true;
                }
                if (action.command != null && !action.command.isBlank()) {
                    String command = action.command.startsWith("/") ? action.command.substring(1) : action.command;
                    viewer.platformPlayer.getSender().performCommand(command);
                }
                if (menus.get(viewer.getUniqueId()) != menu) {
                    return true;
                }
                if (action.close) {
                    close(viewer, menu);
                } else {
                    refresh(viewer, menu);
                }
            }
        }
        return true;
    }

    public void handleClose(GrimPlayer viewer) {
        if (viewer == null) return;
        menus.remove(viewer.getUniqueId());
    }

    public void handleServerClose(GrimPlayer viewer, int windowId) {
        if (viewer == null) return;
        OpenMenu menu = menus.get(viewer.getUniqueId());
        if (menu != null && menu.windowId == windowId) {
            menus.remove(viewer.getUniqueId(), menu);
        }
    }

    public void onQuit(UUID uuid) {
        if (uuid != null) menus.remove(uuid);
    }

    public void tick(long now) {
        if (menus.isEmpty()) return;
        for (Map.Entry<UUID, OpenMenu> entry : new ArrayList<>(menus.entrySet())) {
            GrimPlayer viewer = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(entry.getKey());
            if (viewer == null || viewer.platformPlayer == null) {
                menus.remove(entry.getKey());
                continue;
            }
            OpenMenu menu = entry.getValue();
            if (now - menu.lastRefreshAt < TICK_REFRESH_INTERVAL_MS) continue;
            refresh(viewer, menu);
        }
    }

    public boolean isMenuWindow(GrimPlayer viewer, int windowId) {
        if (viewer == null) return false;
        OpenMenu menu = menus.get(viewer.getUniqueId());
        return menu != null && menu.windowId == windowId;
    }

    private void refresh(GrimPlayer viewer, OpenMenu menu) {
        if (viewer == null || menu == null) return;
        if (menus.get(viewer.getUniqueId()) != menu) return;
        List<ItemStack> contents = new ArrayList<>(Collections.nCopies(MENU_SIZE, ItemStack.EMPTY));
        Map<Integer, MenuAction> actions = new ConcurrentHashMap<>();
        if (menu.type == MenuType.MAIN) {
            buildMain(viewer, menu, contents, actions);
        } else {
            buildProfile(viewer, menu, contents, actions);
        }
        menu.actions = actions;
        menu.lastRefreshAt = System.currentTimeMillis();
        viewer.user.sendPacket(new WrapperPlayServerWindowItems(menu.windowId, ++menu.stateId, contents, ItemStack.EMPTY));
    }

    private void buildMain(GrimPlayer viewer, OpenMenu menu, List<ItemStack> contents, Map<Integer, MenuAction> actions) {
        List<MlManager.PlayerInfo> infos = MlManager.INSTANCE.playerInfos();
        int pages = Math.max(1, (infos.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.min(menu.page, pages - 1);
        menu.page = page;
        int start = page * PAGE_SIZE;
        for (int i = 0; i < PAGE_SIZE && start + i < infos.size(); i++) {
            MlManager.PlayerInfo info = infos.get(start + i);
            GrimPlayer target = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(info.uuid());
            List<String> lore = new ArrayList<>();
            lore.add("&8◆ &7Флаги: &f" + info.flags());
            lore.add("&8◆ &7За 60с: &f" + info.recentFlags());
            lore.add("&8◆ &7AVG ML: &b" + MlManager.percent(info.averageScore()) + "&7%");
            lore.add("&8◆ &7ML сейчас: &b" + MlManager.percent(info.score()) + "&7%");
            lore.add("&8◆ &7Качество данных: &f" + MlManager.percent(info.dataQuality()) + "&7%");
            lore.add("&8◆ &7Топ чек: &f" + info.topCheck());
            if (!info.teammates().isEmpty()) {
                MlManager.Teammate mate = info.teammates().get(0);
                lore.add("&7Top teammate: &f" + mate.name() + " &b" + MlManager.percent(mate.confidence()));
            }
            lore.add(""); lore.add("&a▸ Нажми, чтобы открыть профиль");
            ItemStack item = target == null
                    ? MlItems.head(viewer, info.name(), "&f" + info.name(), lore)
                    : MlItems.head(viewer, target, "&f" + info.name(), lore);
            contents.set(i, item);
            actions.put(i, MenuAction.profile(info.uuid()));
        }
        applyButtons(viewer, viewer.getName(), viewer.getUniqueId(), contents, actions, false);
        if (page > 0 && !actions.containsKey(51)) {
            contents.set(51, MlItems.item(viewer, "ARROW", "&7Previous page", List.of("&7Page " + page + "/" + pages)));
            actions.put(51, MenuAction.main(Math.max(0, page - 1)));
        }
        if (page + 1 < pages && !actions.containsKey(52)) {
            contents.set(52, MlItems.item(viewer, "ARROW", "&7Next page", List.of("&7Page " + (page + 2) + "/" + pages)));
            actions.put(52, MenuAction.main(page + 1));
        }
    }

    private void buildProfile(GrimPlayer viewer, OpenMenu menu, List<ItemStack> contents, Map<Integer, MenuAction> actions) {
        MlManager.PlayerInfo info = MlManager.INSTANCE.playerInfo(menu.target);
        GrimPlayer target = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(menu.target);
        String targetName = info != null ? info.name() : (target != null ? target.getName() : shortId(menu.target));

        List<String> headLore = new ArrayList<>();
        if (info == null) {
            headLore.add("&cPlayer is no longer online");
        } else {
            headLore.add("&7Flags: &f" + info.flags() + " &8(&7last 60s: &f" + info.recentFlags() + "&8)");
            headLore.add("&7AVG ML: &b" + MlManager.percent(info.averageScore()));
            headLore.add("&7Current ML: &b" + MlManager.percent(info.score()) + " &8(smoothed: &b" + MlManager.percent(info.smoothedScore()) + "&8)");
            headLore.add("&7Peak ML: &b" + MlManager.percent(info.peakScore()));
            headLore.add("&7Avg violation: &f" + String.format(Locale.ROOT, "%.3f", info.averageViolation()));
            headLore.add("&7Top check: &f" + info.topCheck());
            headLore.add("&7Session: &f" + duration(info.sessionMillis()));
            headLore.add("&7Attacks: &f" + info.attacks());
            headLore.add("&7Data quality: &f" + MlManager.percent(info.dataQuality()));
            if (info.dataQuality() < 60.0) {
                headLore.add("&8Low data: ML is advisory only");
            }
        }
        contents.set(4, target == null
                ? MlItems.head(viewer, targetName, "&f" + targetName, headLore)
                : MlItems.head(viewer, target, "&f" + targetName, headLore));

        List<String> detectionLore = new ArrayList<>();
        if (info == null || info.checks().isEmpty()) {
            detectionLore.add("&7No detections in this session.");
        } else {
            List<Map.Entry<String, Integer>> entries = new ArrayList<>(info.checks().entrySet());
            entries.sort(Map.Entry.<String, Integer>comparingByValue().reversed());
            for (Map.Entry<String, Integer> entry : entries) {
                detectionLore.add("&7" + entry.getKey() + ": &f" + entry.getValue());
            }
        }
        contents.set(19, MlItems.item(viewer, "BOOK", "&cDetections", detectionLore));

        MlModel model = MlManager.INSTANCE.model();
        List<String> mlLore = new ArrayList<>();
        mlLore.add("&7Current: &b" + (info == null ? "0.00%" : MlManager.percent(info.score())));
        mlLore.add("&7Average: &b" + (info == null ? "0.00%" : MlManager.percent(info.averageScore())));
        mlLore.add("&7Peak: &b" + (info == null ? "0.00%" : MlManager.percent(info.peakScore())));
        mlLore.add("&8&m----------------");
        mlLore.add("&7Model: &f" + (model.valid() ? model.architecture() : "not trained"));
        if (model.valid()) {
            mlLore.add("&7Accuracy: &f" + MlManager.percent(model.accuracy * 100.0));
            mlLore.add("&7AUC: &f" + MlManager.percent(model.auc * 100.0));
            mlLore.add("&7F1: &f" + MlManager.percent(model.f1 * 100.0));
            mlLore.add("&7Samples: &f" + model.samples);
        }
        mlLore.add("&7Dataset: &f" + MlManager.INSTANCE.sampleCount());
        contents.set(22, MlItems.item(viewer, "DIAMOND", "&bML Analytics", mlLore));

        List<String> teammateLore = new ArrayList<>();
        if (info == null || info.teammates().isEmpty()) {
            teammateLore.add("&7No suspected teammates.");
        } else {
            for (MlManager.Teammate teammate : info.teammates()) {
                teammateLore.add("&7" + teammate.name() + ": &b" + MlManager.percent(teammate.confidence()));
            }
        }
        contents.set(25, MlItems.item(viewer, "ENDER_EYE", "&dSuspected teammates", teammateLore));

        List<String> sessionLore = new ArrayList<>();
        sessionLore.add("&7Session: &f" + (info == null ? "0s" : duration(info.sessionMillis())));
        sessionLore.add("&7Attacks: &f" + (info == null ? 0 : info.attacks()));
        sessionLore.add("&7Recent flags: &f" + (info == null ? 0 : info.recentFlags()));
        sessionLore.add("&7Max violation: &f" + (info == null ? "0.000" : String.format(Locale.ROOT, "%.3f", info.maxViolation())));
        sessionLore.add("&7Model state: &f" + (MlManager.INSTANCE.training() ? "training" : "idle"));
        contents.set(31, MlItems.item(viewer, "CLOCK", "&eSession", sessionLore));

        applyButtons(viewer, targetName, menu.target, contents, actions, true);
    }

    private void applyButtons(GrimPlayer viewer, String playerName, UUID playerId, List<ItemStack> contents,
                              Map<Integer, MenuAction> actions, boolean targetMenu) {
        MlMenuConfig config = MlManager.INSTANCE.menuConfig();
        for (MlMenuConfig.Button button : config.buttons) {
            if (button == null || button.slot < 0 || button.slot >= MENU_SIZE) continue;
            if (!targetMenu && referencesTarget(button.command)) continue;
            String name = replace(button.name, playerName, playerId, viewer);
            List<String> lore = new ArrayList<>();
            for (String line : button.lore) lore.add(replace(line, playerName, playerId, viewer));
            contents.set(button.slot, MlItems.item(viewer, button.material, name, lore));
            String action = button.action == null ? "" : button.action.toLowerCase(Locale.ROOT);
            if (action.equals("close")) {
                actions.put(button.slot, MenuAction.close());
            } else if (action.equals("menu")) {
                actions.put(button.slot, MenuAction.main(0));
            } else {
                String command = replace(button.command, playerName, playerId, viewer);
                if (!command.isBlank()) {
                    actions.put(button.slot, MenuAction.command(command, button.permission, button.close));
                }
            }
        }
    }

    private void sendOpen(GrimPlayer viewer, OpenMenu menu, String title) {
        Component component = LegacyComponentSerializer.legacyAmpersand().deserialize(title);
        viewer.user.sendPacket(new WrapperPlayServerOpenWindow(menu.windowId, 5, component));
    }

    private void close(GrimPlayer viewer, OpenMenu menu) {
        menus.remove(viewer.getUniqueId(), menu);
        viewer.user.sendPacket(new WrapperPlayServerCloseWindow(menu.windowId));
    }

    private String mainTitle(int page) {
        String title = MlManager.INSTANCE.menuConfig().mainTitle;
        return page <= 0 ? title : title + " &7(" + (page + 1) + ")";
    }

    private String profileTitle(UUID target) {
        GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(target);
        String name = player == null ? shortId(target) : player.getName();
        return MlManager.INSTANCE.menuConfig().profileTitle.replace("%player%", name);
    }

    private String replace(String text, String playerName, UUID playerId, GrimPlayer viewer) {
        if (text == null) return "";
        return text.replace("%player%", playerName == null ? "" : playerName)
                .replace("%target%", playerName == null ? "" : playerName)
                .replace("%uuid%", playerId == null ? "" : playerId.toString())
                .replace("%viewer%", viewer.getName())
                .replace("{player}", playerName == null ? "" : playerName)
                .replace("{uuid}", playerId == null ? "" : playerId.toString());
    }

    private static boolean referencesTarget(String command) {
        if (command == null) return false;
        return command.contains("%player%") || command.contains("%target%") || command.contains("%uuid%")
                || command.contains("{player}") || command.contains("{uuid}");
    }

    private void sendMainText(Sender sender) {
        List<MlManager.PlayerInfo> infos = MlManager.INSTANCE.playerInfos();
        sender.sendMessage(Component.text("StormGrim ML players:", NamedTextColor.AQUA));
        for (MlManager.PlayerInfo info : infos) {
            sender.sendMessage(Component.text(info.name() + " | flags " + info.flags() + " | AVG ML "
                    + MlManager.percent(info.averageScore()), NamedTextColor.GRAY));
        }
    }

    private void sendProfileText(Sender sender, UUID target) {
        MlManager.PlayerInfo info = MlManager.INSTANCE.playerInfo(target);
        if (info == null) {
            sender.sendMessage(Component.text("Player is not online.", NamedTextColor.RED));
            return;
        }
        sender.sendMessage(Component.text(info.name() + " | flags " + info.flags() + " | AVG ML "
                + MlManager.percent(info.averageScore()), NamedTextColor.AQUA));
        for (Map.Entry<String, Integer> entry : info.checks().entrySet()) {
            sender.sendMessage(Component.text(entry.getKey() + ": " + entry.getValue(), NamedTextColor.GRAY));
        }
        for (MlManager.Teammate teammate : info.teammates()) {
            sender.sendMessage(Component.text("Teammate " + teammate.name() + ": "
                    + MlManager.percent(teammate.confidence()), NamedTextColor.GRAY));
        }
    }

    private int nextWindowId() {
        int value = windowIds.getAndIncrement();
        if (value > 199) {
            windowIds.set(121);
            value = 121;
        }
        return value;
    }

    private static String duration(long millis) {
        long seconds = Math.max(0L, millis / 1000L);
        long hours = seconds / 3600L;
        long minutes = (seconds % 3600L) / 60L;
        long rest = seconds % 60L;
        if (hours > 0) return hours + "h " + minutes + "m";
        if (minutes > 0) return minutes + "m " + rest + "s";
        return rest + "s";
    }

    private static String shortId(UUID uuid) {
        return uuid == null ? "Unknown" : uuid.toString().substring(0, 8);
    }

    private enum MenuType {
        MAIN,
        PROFILE
    }

    private static final class OpenMenu {
        private final MenuType type;
        private final UUID target;
        private int page;
        private final int windowId;
        private int stateId;
        private volatile long lastRefreshAt;
        private volatile Map<Integer, MenuAction> actions = Map.of();

        private OpenMenu(MenuType type, UUID target, int page, int windowId) {
            this.type = type;
            this.target = target;
            this.page = page;
            this.windowId = windowId;
        }
    }

    private static final class MenuAction {
        private final ActionType type;
        private final UUID target;
        private final String command;
        private final String permission;
        private final boolean close;
        private final int page;

        private MenuAction(ActionType type, UUID target, String command, String permission, boolean close, int page) {
            this.type = type;
            this.target = target;
            this.command = command;
            this.permission = permission;
            this.close = close;
            this.page = page;
        }

        private static MenuAction profile(UUID target) {
            return new MenuAction(ActionType.PROFILE, target, null, null, false, 0);
        }

        private static MenuAction main(int page) {
            return new MenuAction(ActionType.MAIN, null, null, null, false, Math.max(0, page));
        }

        private static MenuAction close() {
            return new MenuAction(ActionType.CLOSE, null, null, null, false, 0);
        }

        private static MenuAction command(String command, String permission, boolean close) {
            return new MenuAction(ActionType.COMMAND, null, command, permission, close, 0);
        }
    }

    private enum ActionType {
        CLOSE,
        MAIN,
        PROFILE,
        COMMAND
    }
}
