package ac.grim.grimac.ml;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class MlMenuConfig {
    public String mainTitle = "&8StormGrim &7| &fML Players";
    public String profileTitle = "&8StormGrim &7| &f%player%";
    public List<Button> buttons = defaults();

    public static MlMenuConfig load(Path file) {
        MlMenuConfig config = new MlMenuConfig();
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(file.toAbsolutePath().getParent());
                Files.writeString(file, defaultYaml(), StandardCharsets.UTF_8);
            }
            Object parsed;
            try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                parsed = new Yaml(new SafeConstructor(new LoaderOptions())).load(reader);
            }
            if (!(parsed instanceof Map<?, ?> root)) return config;
            Object menuValue = root.get("menu");
            if (!(menuValue instanceof Map<?, ?> menu)) return config;

            config.mainTitle = text(menu.get("title"), config.mainTitle);
            config.profileTitle = text(menu.get("profile-title"), config.profileTitle);
            List<Button> loaded = new ArrayList<>();
            Object buttonsValue = menu.get("buttons");
            if (buttonsValue instanceof List<?> list) {
                for (Object value : list) {
                    if (!(value instanceof Map<?, ?> map)) continue;
                    Button button = new Button();
                    button.slot = clamp(number(map.get("slot"), 0), 0, 53);
                    button.material = text(map.get("material"), "PAPER").toUpperCase(Locale.ROOT);
                    button.name = text(map.get("name"), "&fButton");
                    button.lore = textList(map.get("lore"));
                    button.command = text(map.get("command"), "");
                    button.permission = text(map.get("permission"), "");
                    button.close = bool(map.get("close"), false);
                    button.action = text(map.get("action"), "").toLowerCase(Locale.ROOT);
                    loaded.add(button);
                }
            }
            if (!loaded.isEmpty()) config.buttons = loaded;
        } catch (Exception ignored) {
        }
        return config;
    }

    public static List<Button> defaults() {
        List<Button> buttons = new ArrayList<>();
        buttons.add(button(45, "ARROW", "&7Back", List.of("&7Return to the player list"), "", "grim.menu", false, "menu"));
        buttons.add(button(46, "PAPER", "&eAlerts", List.of("&7Toggle your alert feed"), "grim alerts", "grim.alerts", false, ""));
        buttons.add(button(47, "BOOK", "&bVerbose", List.of("&7Toggle verbose output"), "grim verbose", "grim.verbose", false, ""));
        buttons.add(button(48, "ENDER_EYE", "&dSpectate", List.of("&7Spectate %player%"), "grim spectate %player%", "grim.spectate", true, ""));
        buttons.add(button(49, "COMPASS", "&aTeleport", List.of("&7Teleport to %player%"), "tp %player%", "grim.menu.teleport", true, ""));
        buttons.add(button(50, "CLOCK", "&6History", List.of("&7Open %player% history"), "grim history %player%", "grim.history", false, ""));
        buttons.add(button(53, "BARRIER", "&cClose", List.of("&7Close this menu"), "", "", false, "close"));
        return buttons;
    }

    private static Button button(int slot, String material, String name, List<String> lore, String command,
                                 String permission, boolean close, String action) {
        Button button = new Button();
        button.slot = slot;
        button.material = material;
        button.name = name;
        button.lore = lore;
        button.command = command;
        button.permission = permission;
        button.close = close;
        button.action = action;
        return button;
    }

    public static String defaultYaml() {
        return String.join("\n", Arrays.asList(
                "settings:",
                "  enabled: true",
                "  sample-interval-ticks: 4",
                "  average-window-ms: 300000",
                "  max-samples: 200000",
                "  min-train-samples: 80",
                "  relation-distance: 28.0",
                "  relation-decay-minutes: 45",
                "  alert-enabled: true",
                "  alert-score-min: 75.0",
                "  alert-score-interval-ms: 2000",
                "  alert-avg-min: 65.0",
                "  alert-avg-interval-ms: 4000",
                "  combat-active-ms: 15000",
                "  inactive-reset-ms: 10000",
                "menu:",
                "  title: \"&8StormGrim &7| &fML Players\"",
                "  profile-title: \"&8StormGrim &7| &f%player%\"",
                "  buttons:",
                "    - slot: 45",
                "      material: ARROW",
                "      name: \"&7Back\"",
                "      lore:",
                "        - \"&7Return to the player list\"",
                "      action: menu",
                "      permission: \"grim.menu\"",
                "    - slot: 46",
                "      material: PAPER",
                "      name: \"&eAlerts\"",
                "      lore:",
                "        - \"&7Toggle your alert feed\"",
                "      command: \"grim alerts\"",
                "      permission: \"grim.alerts\"",
                "    - slot: 47",
                "      material: BOOK",
                "      name: \"&bVerbose\"",
                "      lore:",
                "        - \"&7Toggle verbose output\"",
                "      command: \"grim verbose\"",
                "      permission: \"grim.verbose\"",
                "    - slot: 48",
                "      material: ENDER_EYE",
                "      name: \"&dSpectate\"",
                "      lore:",
                "        - \"&7Spectate %player%\"",
                "      command: \"grim spectate %player%\"",
                "      permission: \"grim.spectate\"",
                "      close: true",
                "    - slot: 49",
                "      material: COMPASS",
                "      name: \"&aTeleport\"",
                "      lore:",
                "        - \"&7Teleport to %player%\"",
                "      command: \"tp %player%\"",
                "      permission: \"grim.menu.teleport\"",
                "      close: true",
                "    - slot: 50",
                "      material: CLOCK",
                "      name: \"&6History\"",
                "      lore:",
                "        - \"&7Open %player% history\"",
                "      command: \"grim history %player%\"",
                "      permission: \"grim.history\"",
                "    - slot: 53",
                "      material: BARRIER",
                "      name: \"&cClose\"",
                "      lore:",
                "        - \"&7Close this menu\"",
                "      action: close",
                ""
        ));
    }

    private static String text(Object value, String fallback) {
        return value == null ? fallback : String.valueOf(value);
    }

    private static boolean bool(Object value, boolean fallback) {
        if (value instanceof Boolean bool) return bool;
        if (value instanceof String text) return Boolean.parseBoolean(text);
        return fallback;
    }

    private static int number(Object value, int fallback) {
        if (value instanceof Number number) return number.intValue();
        if (value instanceof String text) {
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static List<String> textList(Object value) {
        if (!(value instanceof List<?> list)) return List.of();
        List<String> out = new ArrayList<>(list.size());
        for (Object item : list) out.add(String.valueOf(item));
        return out;
    }

    public static final class Button {
        public int slot;
        public String material = "PAPER";
        public String name = "&fButton";
        public List<String> lore = List.of();
        public String command = "";
        public String permission = "";
        public boolean close;
        public String action = "";
    }
}
