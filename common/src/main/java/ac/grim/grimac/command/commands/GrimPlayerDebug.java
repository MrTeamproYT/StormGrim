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

public class GrimPlayerDebug implements BuildableCommand {
    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(
                commandManager.commandBuilder("grim", "grimac")
                        .literal("playerdebug")
                        .permission("grim.playerdebug")
                        .required("target", StringParser.stringParser())
                        .handler(this::handle)
        );
    }

    private void handle(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        String targetName = context.get("target");
        GrimPlayer grimPlayer = null;
        for (GrimPlayer p : GrimAPI.INSTANCE.getPlayerDataManager().getEntries()) {
            if (p.user.getName() != null && p.user.getName().equalsIgnoreCase(targetName)) {
                grimPlayer = p;
                break;
            }
        }
        if (grimPlayer == null) {
            sender.sendMessage(MessageUtil.miniMessage(MessageUtil.replacePlaceholders(sender, "%prefix% &cPlayer not found/exempt: &f" + targetName)));
            return;
        }
        grimPlayer.inventoryDebug = !grimPlayer.inventoryDebug;
        sender.sendMessage(MessageUtil.miniMessage(MessageUtil.replacePlaceholders(sender,
                "%prefix% &fPlayerDebug for &b" + grimPlayer.user.getName() + "&f: " + (grimPlayer.inventoryDebug ? "&aON" : "&cOFF"))));
    }
}
