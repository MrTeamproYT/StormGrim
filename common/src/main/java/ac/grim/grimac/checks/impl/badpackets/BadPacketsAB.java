package ac.grim.grimac.checks.impl.badpackets;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientSettings;

@CheckData(name = "BadPacketsAB", stableKey = "grim.badpackets.settings_integrity", description = "Sent invalid client settings", experimental = true)
public class BadPacketsAB extends Check implements PacketReceiveListener {
    public BadPacketsAB(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(final PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.CLIENT_SETTINGS) return;
        WrapperPlayClientSettings wrapper = new WrapperPlayClientSettings(event);

        String locale = wrapper.getLocale();
        if (locale == null || locale.isEmpty() || locale.length() > 64) {
            if (flagAndAlert("locale=" + (locale == null ? "null" : "len=" + locale.length()))) {
                event.setCancelled(true);
                player.onPacketCancel();
            }
            return;
        }

        for (int i = 0; i < locale.length(); i++) {
            char c = locale.charAt(i);
            if (Character.isISOControl(c)) {
                if (flagAndAlert("localeControl")) {
                    event.setCancelled(true);
                    player.onPacketCancel();
                }
                return;
            }
        }
    }
}
