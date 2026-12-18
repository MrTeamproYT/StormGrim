package ac.grim.grimac.command.commands;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.ml.MlFeatures;
import ac.grim.grimac.ml.MlManager;
import ac.grim.grimac.ml.MlModel;
import ac.grim.grimac.platform.api.command.PlayerSelector;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import net.kyori.adventure.text.Component;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.description.Description;
import org.incendo.cloud.parser.standard.IntegerParser;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class GrimMl implements BuildableCommand {
    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        var grim = commandManager.commandBuilder("grim", "grimac");
        commandManager.command(grim
                .literal("ml")
                .permission("grim.ml")
                .handler(this::handleInfo));
        commandManager.command(grim
                .literal("ml")
                .literal("info", Description.of("Show ML model and dataset information"))
                .permission("grim.ml")
                .handler(this::handleInfo));
        commandManager.command(grim
                .literal("ml")
                .literal("train", Description.of("Train the ML model asynchronously"))
                .permission("grim.ml")
                .required("epochs", IntegerParser.integerParser(10, 10_000))
                .handler(this::handleTrain));
        commandManager.command(grim
                .literal("ml")
                .literal("reset", Description.of("Reset ML scores"))
                .permission("grim.ml")
                .handler(this::handleReset));
        commandManager.command(grim
                .literal("ml")
                .literal("reset", Description.of("Reset ML scores for a player"))
                .permission("grim.ml")
                .required("target", arguments.singlePlayerSelectorParser())
                .handler(this::handleResetTarget));
    }

    private void handleInfo(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        MlManager manager = MlManager.INSTANCE;
        manager.init();
        MlModel model = manager.model();
        sender.sendMessage(line(sender, "&bStormGrim ML &7| &fmodel: &b"
                + (model.valid() ? model.architecture() : "not trained")));
        sender.sendMessage(line(sender, "&7Dataset: &f" + manager.sampleCount()
                + " &7| minimum: &f" + manager.minTrainSamples()
                + " &7| path: &f" + manager.dataPath()));
        if (model.valid()) {
            sender.sendMessage(line(sender, "&7Samples: &f" + model.samples + " &7(+: &a" + model.positives
                    + "&7, -: &c" + model.negatives + "&7) | params: &f" + model.parameterCount()));
            sender.sendMessage(line(sender, "&7Accuracy: &f" + MlManager.percent(model.accuracy * 100.0)
                    + " &7| AUC: &f" + MlManager.percent(model.auc * 100.0)
                    + " &7| F1: &f" + MlManager.percent(model.f1 * 100.0)
                    + " &7| threshold: &f" + String.format(Locale.ROOT, "%.2f", model.threshold)));
            if (!model.groupSplit) {
                sender.sendMessage(line(sender, "&cValidation metrics unreliable: player-group split was not possible (need at least 2 distinct players with cheat and legitimate samples)."));
            }
            sender.sendMessage(line(sender, "&7Top features: &f" + topFeatures(model)));
            if (model.trainedAt != null && !model.trainedAt.isBlank()) {
                sender.sendMessage(line(sender, "&7Trained at: &f" + model.trainedAt));
            }
        }
        sender.sendMessage(line(sender, "&7Training: &f" + (manager.training() ? "running" : "idle")
                + " &7| last: &f" + manager.lastTraining().message()));
    }

    private void handleTrain(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        int epochs = context.get("epochs");
        boolean started = MlManager.INSTANCE.trainAsync(epochs, result -> {
            String color = result.success() ? "&a" : "&c";
            sender.sendMessage(line(sender, color + result.message()));
        });
        if (started) {
            sender.sendMessage(line(sender, "&7Training started asynchronously with &f" + epochs + " &7epochs."));
        } else {
            sender.sendMessage(line(sender, "&cTraining is already running."));
        }
    }

    private void handleReset(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        int count = MlManager.INSTANCE.resetAll();
        sender.sendMessage(line(sender, "&aML scores reset for &f" + count + "&a tracked players."));
    }

    private void handleResetTarget(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        PlayerSelector selector = context.get("target");
        ac.grim.grimac.platform.api.player.PlatformPlayer platformPlayer = selector != null && selector.getSinglePlayer() != null
                ? selector.getSinglePlayer().getPlatformPlayer() : null;
        if (platformPlayer == null || platformPlayer.isExternalPlayer()) {
            sender.sendMessage(line(sender, "&cPlayer not found."));
            return;
        }
        GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(platformPlayer.getUniqueId());
        if (player == null) {
            sender.sendMessage(line(sender, "&cPlayer is exempt or offline."));
            return;
        }
        MlManager.INSTANCE.reset(player.getUniqueId());
        sender.sendMessage(line(sender, "&aML score reset for &f" + platformPlayer.getName() + "&a."));
    }

    private static String topFeatures(MlModel model) {
        double[] importance = model.featureImportance();
        List<Map.Entry<Integer, Double>> entries = new ArrayList<>();
        for (int i = 0; i < importance.length; i++) {
            entries.add(Map.entry(i, importance[i]));
        }
        entries.sort((first, second) -> Double.compare(second.getValue(), first.getValue()));
        List<String> names = new ArrayList<>();
        for (int i = 0; i < Math.min(6, entries.size()); i++) {
            Map.Entry<Integer, Double> entry = entries.get(i);
            names.add(MlFeatures.name(entry.getKey()) + " (" + String.format(Locale.ROOT, "%.2f", entry.getValue()) + ")");
        }
        return String.join(", ", names);
    }

    private static Component line(Sender sender, String text) {
        return MessageUtil.getParsedComponent(sender, "ml", "%prefix% " + text);
    }
}
