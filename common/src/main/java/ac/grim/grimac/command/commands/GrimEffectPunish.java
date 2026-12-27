package ac.grim.grimac.command.commands;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.command.CommandUtils;
import ac.grim.grimac.manager.EffectPunishManager;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.description.Description;
import org.incendo.cloud.parser.standard.StringParser;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

public class GrimEffectPunish implements BuildableCommand {
    private static final SuggestionProvider<Sender> ACTION_SUGGESTIONS =
            CommandUtils.fromStrings("kick", "ban", "tempban");
    private static final SuggestionProvider<Sender> TIME_SUGGESTIONS =
            CommandUtils.fromStrings("10m", "30m", "1h", "1d", "7d", "30d", "permanent");
    private static final SuggestionProvider<Sender> REASON_SUGGESTIONS =
            CommandUtils.fromStrings("Cheating", "AimAssist", "KillAura", "Scaffold", "NoSlow", "GuiMove", "AutoTotem");
    private static final SuggestionProvider<Sender> ANIMATION_SUGGESTIONS =
            CommandUtils.fromStrings(EffectPunishManager.INSTANCE.modes());

    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        registerCommand(commandManager, arguments, "animationpunish");
        registerCommand(commandManager, arguments, "effectpunish");
    }

    private void registerCommand(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments, String literal) {
        commandManager.command(commandManager.commandBuilder("grim", "grimac")
                .literal(literal, Description.of("Animated punishment with 81 particle modes"))
                .permission("grim.effectpunish")
                .required("player", StringParser.stringParser(), arguments.onlinePlayerSuggestions())
                .required("action", StringParser.stringParser(), ACTION_SUGGESTIONS)
                .optional("time", StringParser.stringParser(), TIME_SUGGESTIONS)
                .optional("reason", StringParser.stringParser(), REASON_SUGGESTIONS)
                .optional("animatemode", StringParser.stringParser(), ANIMATION_SUGGESTIONS)
                .handler(this::handle));
    }

    private static boolean isAnimationMode(String value, String[] known) {
        if (value == null) return false;
        String v = value.trim().toLowerCase(Locale.ROOT);
        for (String m : known) if (m.equals(v)) return true;
        return false;
    }

    private void handle(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        String playerName = ((String) context.get("player")).trim();
        String action = ((String) context.get("action")).trim().toLowerCase(Locale.ROOT);

        if (!action.equals("kick") && !action.equals("ban") && !action.equals("tempban")) {
            sender.sendMessage(MessageUtil.miniMessage(MessageUtil.replacePlaceholders(sender,
                    "%prefix% &cUsage: &f/grim animationpunish PLAYER kick|ban|tempban &7[TIME] [REASON] [ANIMATE]")));
            return;
        }

        String time = context.getOrDefault("time", "");
        String reason = context.getOrDefault("reason", "");
        String anim = context.getOrDefault("animatemode", "");

        // A position optional cannot be skipped: if the user passed an animation mode without
        // a reason (e.g. "ban 7d sculk"), it lands in `reason` — detect and move it to `anim`.
        String[] known = EffectPunishManager.INSTANCE.modes();
        if (anim == null || anim.isBlank()) {
            if (reason != null && isAnimationMode(reason, known)) {
                anim = reason;
                reason = "";
            } else if (time != null && isAnimationMode(time, known)) {
                anim = time;
                time = "";
            }
        }

        if (action.equals("kick")) {
            if ((reason == null || reason.isBlank()) && time != null && !time.isBlank()
                    && !isAnimationMode(time, known)) {
                reason = time;
                time = "";
            }
        }

        GrimPlayer target = null;
        for (GrimPlayer p : GrimAPI.INSTANCE.getPlayerDataManager().getEntries()) {
            if (p.user != null && p.user.getName() != null && p.user.getName().equalsIgnoreCase(playerName)) {
                target = p;
                break;
            }
        }
        if (target == null) {
            sender.sendMessage(MessageUtil.miniMessage(MessageUtil.replacePlaceholders(sender,
                    "%prefix% &cPlayer not found: &f" + playerName)));
            return;
        }
        if (EffectPunishManager.INSTANCE.isBusy(target.getUniqueId())) {
            sender.sendMessage(MessageUtil.miniMessage(MessageUtil.replacePlaceholders(sender,
                    "%prefix% &cEffect already running for &f" + playerName)));
            return;
        }

        EffectPunishManager.INSTANCE.start(target, action, time == null ? "" : time,
                reason == null ? "" : reason, anim == null ? "" : anim);
        sender.sendMessage(MessageUtil.miniMessage(MessageUtil.replacePlaceholders(sender,
                "%prefix% &fEffect punishment started for &b" + target.user.getName()
                        + "&f (&7" + action + (anim != null && !anim.isBlank() ? " " + anim : "") + "&f)")));
    }
}
