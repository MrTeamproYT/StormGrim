package ac.grim.grimac.command.commands;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.manager.HoloManager;
import ac.grim.grimac.platform.api.command.PlayerSelector;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.jetbrains.annotations.NotNull;

public class GrimHolo implements BuildableCommand {
    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(
                commandManager.commandBuilder("grim", "grimac")
                        .literal("holo")
                        .permission("grim.holo")
                        .handler(this::toggleAll)
        );
        commandManager.command(
                commandManager.commandBuilder("grim", "grimac")
                        .literal("holo")
                        .literal("all")
                        .permission("grim.holo")
                        .handler(this::setAll)
        );
        commandManager.command(
                commandManager.commandBuilder("grim", "grimac")
                        .literal("holo")
                        .required("target", arguments.singlePlayerSelectorParser())
                        .permission("grim.holo")
                        .handler(this::setPlayer)
        );
    }

    private void toggleAll(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        if (sender.getUniqueId() == null) return;
        boolean enabled = HoloManager.INSTANCE.toggle(sender.getUniqueId());
        reply(sender, enabled ? "&fHolo &aenabled&f (ALL)." : "&fHolo &cdisabled&f.");
    }

    private void setAll(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        if (sender.getUniqueId() == null) return;
        HoloManager.INSTANCE.setMode(sender.getUniqueId(), HoloManager.Mode.ALL, null);
        reply(sender, "&fHolo &aenabled&f (ALL, except you).");
    }

    private void setPlayer(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        if (sender.getUniqueId() == null) return;
        PlayerSelector selector = context.getOrDefault("target", null);
        if (selector == null || selector.getSinglePlayer() == null || selector.getSinglePlayer().getPlatformPlayer() == null) return;
        HoloManager.INSTANCE.setMode(sender.getUniqueId(), HoloManager.Mode.SINGLE, selector.getSinglePlayer().getPlatformPlayer().getUniqueId());
        reply(sender, "&fHolo &aenabled&f for &b" + selector.getSinglePlayer().getPlatformPlayer().getName() + "&f.");
    }

    private void reply(Sender sender, String message) {
        sender.sendMessage(MessageUtil.miniMessage(MessageUtil.replacePlaceholders(sender,
                GrimAPI.INSTANCE.getConfigManager().getConfig().getStringElse("prefix", "&bGroundedGrim &8>") + " " + message)));
    }
}
