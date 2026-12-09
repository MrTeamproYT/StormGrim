package ac.grim.grimac.command.commands;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

public class GrimSpoof implements BuildableCommand {
    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(
                commandManager.commandBuilder("grim", "grimac")
                        .literal("spoof")
                        .permission("grim.spoof")
                        .handler(this::handleSpoof)
        );
    }

    private void handleSpoof(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        File settings = resolveSettingsFile();
        if (settings == null || !settings.exists()) {
            sender.sendMessage(MessageUtil.miniMessage(MessageUtil.replacePlaceholders(sender,
                    GrimAPI.INSTANCE.getConfigManager().getConfig().getStringElse("prefix", "&bGroundedGrim &8>") + " &cSpoof settings file not found.")));
            return;
        }

        try {
            String text = new String(Files.readAllBytes(settings.toPath()), StandardCharsets.UTF_8);
            boolean enable = !isEnabled(text);

            Map<String, String> values = new LinkedHashMap<>();
            values.put("entity-health", bool(enable));
            values.put("health-value", "20.0");
            values.put("health-spread", "6.0");
            values.put("health-fake-damage", bool(enable));
            values.put("max-health", bool(enable));
            values.put("health-scoreboard", bool(enable));
            values.put("health-scoreboard-strict", bool(enable));
            values.put("entity-ping", bool(enable));
            values.put("ping-value", "100");
            values.put("ping-spread", "60");
            values.put("ping-round", bool(enable));
            values.put("absorption", bool(enable));
            values.put("mob-health", bool(enable));
            values.put("other-attributes", bool(enable));
            values.put("potion-effects", bool(enable));
            values.put("keep-particles", "true");
            values.put("parse-colors", bool(enable));
            values.put("replace-item-names", bool(enable));
            values.put("ground-item-names", bool(enable));
            values.put("name-plain-items", bool(enable));
            values.put("equipment-names", bool(enable));
            values.put("name-plain-equipment", bool(enable));
            values.put("strip-enchantments", bool(enable));
            values.put("potion-items", bool(enable));
            values.put("equipment-durability", bool(enable));
            values.put("equipment-count", bool(enable));
            values.put("server-brand", bool(enable));
            values.put("server-brand-value", "vanilla");
            values.put("item-attributes", bool(enable));
            values.put("hidden-mob-names", bool(enable));
            values.put("replace-mob-names", bool(enable));
            values.put("name-plain-mobs", bool(enable));
            values.put("entity-gamemode", bool(enable));
            values.put("gamemode-value", "creative");
            values.put("spectator-gamemode", bool(enable));
            values.put("vanished-team-entries", bool(enable));
            values.put("fake-staff", bool(enable));
            values.put("fake-staff-random-names", "true");
            values.put("hide-players-behind-walls", bool(enable));
            values.put("keep-player-nametags", "true");
            values.put("hide-items-behind-walls", bool(enable));
            values.put("hide-chests-behind-walls", bool(enable));
            values.put("fake-players-behind-walls", bool(enable));
            values.put("fake-players-copy-equipment", "true");
            values.put("fake-players-random-names", "true");
            values.put("anti-killaura-gamemode", bool(enable));
            values.put("anti-killaura-gamemode-value", "creative");
            values.put("anti-killaura-ping", bool(enable));
            values.put("anti-killaura-ping-value", "5");
            values.put("anti-killaura-staff-team", "false");
            values.put("anti-killaura-staff-prefix", "&8[&cMOD&8] ");
            values.put("anti-killaura-staff-team-name", "grim_ak");
            values.put("anti-killaura-invisible", bool(enable));

            String updated = text;
            for (Map.Entry<String, String> entry : values.entrySet()) {
                updated = replaceKey(updated, entry.getKey(), yamlValue(entry.getValue()));
            }

            Files.write(settings.toPath(), updated.getBytes(StandardCharsets.UTF_8));
            final boolean finalEnable = enable;
            GrimAPI.INSTANCE.getExternalAPI().reloadAsync().exceptionally(throwable -> false)
                    .thenAccept(success -> {
                        String state = finalEnable ? "&aenabled" : "&cdisabled";
                        String msg = success
                                ? GrimAPI.INSTANCE.getConfigManager().getConfig().getStringElse("prefix", "&bGroundedGrim &8>") + " &fSpoof " + state + "&f."
                                : GrimAPI.INSTANCE.getConfigManager().getConfig().getStringElse("prefix", "&bGroundedGrim &8>") + " &cSpoof file updated but reload failed.";
                        sender.sendMessage(MessageUtil.miniMessage(MessageUtil.replacePlaceholders(sender, msg)));
                    });
        } catch (Exception e) {
            sender.sendMessage(MessageUtil.miniMessage(MessageUtil.replacePlaceholders(sender,
                    GrimAPI.INSTANCE.getConfigManager().getConfig().getStringElse("prefix", "&bGroundedGrim &8>") + " &cFailed to toggle spoof.")));
            e.printStackTrace();
        }
    }

    private boolean isEnabled(String text) {
        return text.contains("entity-health: true");
    }

    private String bool(boolean value) {
        return value ? "true" : "false";
    }

    private String yamlValue(String value) {
        if (value.equals("true") || value.equals("false") || value.matches("-?\\d+(\\.\\d+)?")) return value;
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private String replaceKey(String text, String key, String value) {
        String pattern = "(?m)^(\\s*" + java.util.regex.Pattern.quote(key) + ":\\s*)([^\\r\\n#]+)";
        if (java.util.regex.Pattern.compile(pattern).matcher(text).find()) {
            return text.replaceAll(pattern, "$1" + java.util.regex.Matcher.quoteReplacement(value));
        }
        return appendKey(text, key, value);
    }

    private String appendKey(String text, String key, String value) {
        String eol = text.contains("\r\n") ? "\r\n" : "\n";
        int spoof = text.indexOf("spoof:");
        if (spoof < 0) return text;
        int insert = text.indexOf(eol, spoof);
        String line = "    " + key + ": " + value + eol;
        if (insert < 0) return text + eol + line;
        return text.substring(0, insert + eol.length()) + line + text.substring(insert + eol.length());
    }

    private File resolveSettingsFile() {
        File[] candidates = new File[]{
                new File("plugins/StormGrim/spoof/settings.yml"),
                new File("plugins/GrimAC/spoof/settings.yml"),
                new File("plugins/stormgrim/spoof/settings.yml")
        };
        for (File file : candidates) {
            if (file.exists()) return file;
        }
        File plugins = new File("plugins");
        File[] dirs = plugins.listFiles(File::isDirectory);
        if (dirs != null) {
            for (File dir : dirs) {
                File file = new File(dir, "spoof/settings.yml");
                if (file.exists()) return file;
            }
        }
        return candidates[0];
    }
}
