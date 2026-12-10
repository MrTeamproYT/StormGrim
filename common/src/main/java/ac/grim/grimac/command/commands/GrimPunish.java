package ac.grim.grimac.command.commands;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.parser.standard.StringParser;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class GrimPunish implements BuildableCommand {
    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(
                commandManager.commandBuilder("grim", "grimac")
                        .literal("punish")
                        .permission("grim.punish")
                        .required("target", StringParser.stringParser())
                        .required("action", StringParser.greedyStringParser())
                        .handler(this::handle)
        );
    }

    private void handle(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        String targetName = context.get("target");
        String action = ((String) context.get("action")).trim();
        List<String> names = Arrays.stream(action.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        if (names.isEmpty()) return;

        GrimPlayer target = null;
        for (GrimPlayer p : GrimAPI.INSTANCE.getPlayerDataManager().getEntries()) {
            if (p.user.getName() != null && p.user.getName().equalsIgnoreCase(targetName)) {
                target = p;
                break;
            }
        }
        if (target == null) {
            sender.sendMessage(MessageUtil.miniMessage(MessageUtil.replacePlaceholders(sender, "%prefix% &cPlayer not found: &f" + targetName)));
            return;
        }

        for (String name : names) {
            runAction(target, name);
        }
        sender.sendMessage(MessageUtil.miniMessage(MessageUtil.replacePlaceholders(sender, "%prefix% &fPunish executed for &b" + target.user.getName() + "&f: &7" + action)));
    }

    private void runAction(GrimPlayer target, String name) {
        String key = name.toLowerCase(Locale.ROOT);
        String cmd;
        if (key.equals("grimkick1165") || key.equals("grimkick121")) {
            cmd = "kick " + target.user.getName() + " " + name;
        } else {
            String configured = GrimAPI.INSTANCE.getConfigManager().getConfig().getStringElse("punish-commands." + name,
                    GrimAPI.INSTANCE.getConfigManager().getConfig().getStringElse("punish-commands." + key, ""));
            cmd = (configured == null || configured.isBlank()) ? name : configured;
        }
        cmd = cmd.replace("%player%", String.valueOf(target.user.getName())).replace("%uuid%", String.valueOf(target.user.getUUID()));
        GrimAPI.INSTANCE.getPlatformServer().dispatchCommand(GrimAPI.INSTANCE.getPlatformServer().getConsoleSender(), cmd);
    }
}
