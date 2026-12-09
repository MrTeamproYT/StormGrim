package ac.grim.grimac.command.commands;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.checks.impl.combat.TriggerH;
import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.description.Description;
import org.jetbrains.annotations.NotNull;

public class GrimTrigger implements BuildableCommand {
    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        var grim = commandManager.commandBuilder("grim", "grimac");
        commandManager.command(grim
                .literal("trigger")
                .literal("off", Description.of("Disable TriggerH bait globally"))
                .permission("grim.trigger")
                .handler(context -> set(context, true)));
        commandManager.command(grim
                .literal("trigger")
                .literal("on", Description.of("Enable TriggerH bait globally"))
                .permission("grim.trigger")
                .handler(context -> set(context, false)));
        commandManager.command(grim
                .literal("trigger")
                .literal("status", Description.of("Show TriggerH bait status"))
                .permission("grim.trigger")
                .handler(this::status));
    }

    private void set(@NotNull CommandContext<Sender> context, boolean disabled) {
        TriggerH.setGloballyDisabled(disabled);
        Sender sender = context.sender();
        sender.sendMessage(line(sender, disabled ? "&cTriggerH bait disabled." : "&aTriggerH bait enabled."));
    }

    private void status(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        sender.sendMessage(line(sender, TriggerH.isGloballyDisabled() ? "&cTriggerH bait is disabled." : "&aTriggerH bait is enabled."));
    }

    private net.kyori.adventure.text.Component line(Sender sender, String message) {
        return MessageUtil.miniMessage(MessageUtil.replacePlaceholders(sender,
                GrimAPI.INSTANCE.getConfigManager().getConfig().getStringElse("prefix", "&bGroundedGrim &8>") + " " + message));
    }
}
