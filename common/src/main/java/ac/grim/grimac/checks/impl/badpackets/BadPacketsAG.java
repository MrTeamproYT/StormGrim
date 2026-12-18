package ac.grim.grimac.checks.impl.badpackets;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.reflection.GeyserUtil;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;

import java.util.Locale;

@CheckData(name = "BadPacketsAG", stableKey = "grim.badpackets.invalid_window", description = "Clicked in a window that is not open", experimental = true)
public class BadPacketsAG extends Check implements PacketReceiveListener {
    private double buffer;

    public BadPacketsAG(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;
        if (event.isCancelled()) return;

        // ViaRewind can remap 1.7 window clicks in ways we cannot validate reliably.
        if (player.getClientVersion().isOlderThan(ClientVersion.V_1_8)) return;
        if (player.gamemode == GameMode.SPECTATOR) return;
        if (player.compensatedEntities.self == null || player.compensatedEntities.self.isDead) {
            buffer = 0;
            return;
        }
        if (player.packetStateData.lastPacketWasTeleport) return;
        if (System.currentTimeMillis() - player.joinTime < 5000
                || !player.getSetbackTeleportUtil().hasAcceptedSpawnTeleport) {
            buffer = 0;
            return;
        }
        if (GeyserUtil.isBedrockPlayer(player.user.getUUID())) return;

        final WrapperPlayClientClickWindow click;
        try {
            click = new WrapperPlayClientClickWindow(event);
        } catch (Throwable ignored) {
            return;
        }

        int windowId = click.getWindowId();
        if (player.inventory.isKnownWindow(windowId)
                || player.inventory.isRecentlyClosedWindow(windowId)) {
            buffer = Math.max(0, buffer - 0.5);
            reward();
            return;
        }

        buffer = Math.min(buffer + 1.0, 4.0);
        if (buffer > 2.0) {
            flag(String.format(Locale.ROOT,
                    "window=%d open=%d serverOpen=%d lastClosed=%d",
                    windowId, player.inventory.openWindowID,
                    player.inventory.serverOpenWindowID, player.inventory.lastClosedWindowID));
            buffer = 1.0;
        }
    }
}
