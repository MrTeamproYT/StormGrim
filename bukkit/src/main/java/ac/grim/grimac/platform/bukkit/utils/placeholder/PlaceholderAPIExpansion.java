package ac.grim.grimac.platform.bukkit.utils.placeholder;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.GrimUser;
import ac.grim.grimac.ml.MlManager;
import ac.grim.grimac.player.GrimPlayer;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

public class PlaceholderAPIExpansion extends PlaceholderExpansion {

    @Override
    public @NotNull String getIdentifier() {
        return "grim";
    }

    public @NotNull String getAuthor() {
        return String.join(", ", GrimAPI.INSTANCE.getGrimPlugin().getDescription().getAuthors());
    }

    @Override
    public @NotNull String getVersion() {
        return GrimAPI.INSTANCE.getExternalAPI().getGrimVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @NotNull List<String> getPlaceholders() {
        Set<String> staticReplacements = GrimAPI.INSTANCE.getExternalAPI().getStaticReplacements().keySet();
        Set<String> variableReplacements = GrimAPI.INSTANCE.getExternalAPI().getVariableReplacements().keySet();
        ArrayList<String> placeholders = new ArrayList<>(staticReplacements.size() + variableReplacements.size());
        for (String s : staticReplacements) {
            placeholders.add(s.equals("%grim_version%") ? s : "%grim_" + s.replace("%", "") + "%");
        }
        for (String s : variableReplacements) {
            placeholders.add(s.equals("%player%") ? "%grim_player%" : "%grim_player_" + s.replace("%", "") + "%");
        }
        return placeholders;
    }

    @Override
    public String onRequest(OfflinePlayer offlinePlayer, @NotNull String params) {
        if (params.equalsIgnoreCase("ml_samples")) return String.valueOf(MlManager.INSTANCE.sampleCount());
        if (params.equalsIgnoreCase("ml_training")) return String.valueOf(MlManager.INSTANCE.training());

        for (Map.Entry<String, String> entry : GrimAPI.INSTANCE.getExternalAPI().getStaticReplacements().entrySet()) {
            String key = entry.getKey().equals("%grim_version%")
                    ? "version"
                    : entry.getKey().replace("%", "");
            if (params.equalsIgnoreCase(key)) {
                return entry.getValue();
            }
        }

        if (offlinePlayer != null) {
            GrimPlayer grimPlayer = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(offlinePlayer.getUniqueId());
            if (grimPlayer != null) {
                MlManager.PlayerInfo info = MlManager.INSTANCE.playerInfo(offlinePlayer.getUniqueId());
                if (params.equalsIgnoreCase("ml_score")) return info == null ? "0.00" : String.format(Locale.ROOT, "%.2f", info.score());
                if (params.equalsIgnoreCase("ml_smoothed") || params.equalsIgnoreCase("ml_smooth")) return info == null ? "0.00" : String.format(Locale.ROOT, "%.2f", info.smoothedScore());
                if (params.equalsIgnoreCase("ml_avg") || params.equalsIgnoreCase("ml_average")) return info == null ? "0.00" : String.format(Locale.ROOT, "%.2f", info.averageScore());
                if (params.equalsIgnoreCase("ml_peak") || params.equalsIgnoreCase("ml_max")) return info == null ? "0.00" : String.format(Locale.ROOT, "%.2f", info.peakScore());
                if (params.equalsIgnoreCase("ml_flags")) return info == null ? "0" : String.valueOf(info.flags());
                if (params.equalsIgnoreCase("ml_recent_flags")) return info == null ? "0" : String.valueOf(info.recentFlags());
                if (params.equalsIgnoreCase("ml_recording")) return String.valueOf(MlManager.INSTANCE.isRecording(offlinePlayer.getUniqueId()));

                for (Map.Entry<String, Function<GrimUser, String>> entry : GrimAPI.INSTANCE.getExternalAPI().getVariableReplacements().entrySet()) {
                    String key = entry.getKey().equals("%player%")
                            ? "player"
                            : "player_" + entry.getKey().replace("%", "");
                    if (params.equalsIgnoreCase(key)) {
                        return entry.getValue().apply(grimPlayer);
                    }
                }
            }
        }

        return null;
    }
}
