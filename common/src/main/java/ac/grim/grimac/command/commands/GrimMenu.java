package ac.grim.grimac.command.commands;

import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.ml.MlMenuManager;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.description.Description;
import org.incendo.cloud.parser.standard.IntegerParser;
import org.jetbrains.annotations.NotNull;

public class GrimMenu implements BuildableCommand {
    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(commandManager.commandBuilder("grim", "grimac")
                .literal("menu", Description.of("Open the live player analytics menu"))
                .permission("grim.menu")
                .optional("page", IntegerParser.integerParser(1, 999))
                .handler(this::handle));
    }

    private void handle(@NotNull CommandContext<Sender> context) {
        int page = context.getOrDefault("page", 1) - 1;
        MlMenuManager.INSTANCE.openMain(context.sender(), page);
    }
}
