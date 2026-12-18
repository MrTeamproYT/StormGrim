package ac.grim.grimac.command.commands;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.ml.MlManager;
import ac.grim.grimac.platform.api.command.PlayerSelector;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.player.PlatformPlayer;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.LogUtil;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import net.kyori.adventure.text.Component;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.description.Description;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class GrimRecord implements BuildableCommand {
    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        var grim = commandManager.commandBuilder("grim", "grimac");
        commandManager.command(grim
                .literal("record")
                .literal("cheat", Description.of("Record cheat-labelled ML samples"))
                .permission("grim.record")
                .required("target", arguments.singlePlayerSelectorParser())
                .handler(context -> start(context, 1)));
        commandManager.command(grim
                .literal("record")
                .literal("legit", Description.of("Record legit-labelled ML samples"))
                .permission("grim.record")
                .required("target", arguments.singlePlayerSelectorParser())
                .handler(context -> start(context, 0)));
        commandManager.command(grim
                .literal("record")
                .literal("stop", Description.of("Stop recording and report sample counts"))
                .permission("grim.record")
                .optional("target", arguments.singlePlayerSelectorParser())
                .handler(this::stop));
    }

    private void start(@NotNull CommandContext<Sender> context, int label) {
        Sender sender = context.sender();
        GrimPlayer player = resolve(sender, context.get("target"));
        if (player == null) return;
        LogUtil.info("ML recording " + (label == 1 ? "cheat" : "legit") + " for " + player.getName()
                + " started by " + sender.getName());
        sender.sendMessage(line(sender, "&a" + MlManager.INSTANCE.startRecording(player, label)));
    }

    private void stop(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        PlayerSelector selector = context.getOrDefault("target", null);
        if (selector == null) {
            int count = MlManager.INSTANCE.stopAllRecordings();
            LogUtil.info("ML recording stopped for all players by " + sender.getName() + " (" + count + " samples)");
            sender.sendMessage(line(sender, "&7Stopped all recordings. Samples captured: &f" + count));
            return;
        }
        GrimPlayer player = resolve(sender, selector);
        if (player == null) return;
        int count = MlManager.INSTANCE.stopRecording(player.getUniqueId());
        LogUtil.info("ML recording for " + player.getName() + " stopped by " + sender.getName() + " (" + count + " samples)");
        sender.sendMessage(line(sender, "&7Stopped recording &f" + player.getName() + "&7. Samples captured: &f" + count));
    }

    @Nullable
    private static GrimPlayer resolve(Sender sender, PlayerSelector selector) {
        PlatformPlayer platformPlayer = selector != null && selector.getSinglePlayer() != null
                ? selector.getSinglePlayer().getPlatformPlayer() : null;
        if (platformPlayer == null) {
            sender.sendMessage(MessageUtil.getParsedComponent(sender, "player-not-found", "%prefix% &cPlayer not found!"));
            return null;
        }
        if (platformPlayer.isExternalPlayer()) {
            sender.sendMessage(MessageUtil.getParsedComponent(sender, "player-not-this-server", "%prefix% &cThis player isn't on this server!"));
            return null;
        }
        GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(platformPlayer.getUniqueId());
        if (player == null) {
            sender.sendMessage(MessageUtil.getParsedComponent(sender, "player-not-found", "%prefix% &cPlayer is exempt or offline!"));
            return null;
        }
        return player;
    }

    private static Component line(Sender sender, String text) {
        return MessageUtil.getParsedComponent(sender, "record", "%prefix% " + text);
    }
}
