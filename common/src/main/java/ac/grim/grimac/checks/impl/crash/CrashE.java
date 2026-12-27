package ac.grim.grimac.checks.impl.crash;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientSettings;

@CheckData(name = "CrashE", stableKey = "grim.crash.low_view_distance", description = "Sent a client view distance outside the valid range")
public class CrashE extends Check implements PacketReceiveListener {
    private static final Verbose V = Verbose.of("distance={sint}");

    public CrashE(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(final PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.CLIENT_SETTINGS) {
            WrapperPlayClientSettings wrapper = new WrapperPlayClientSettings(event);
            int viewDistance = wrapper.getViewDistance();
            // Vanilla clamps to 2..32. Values outside this range are invalid and can stress server logic.
            if (viewDistance < 2 || viewDistance > 32) {
                if (flagAndAlert(V.write(verbose()).sint(viewDistance)) && shouldModifyPackets()) {
                    wrapper.setViewDistance(Math.max(2, Math.min(32, viewDistance)));
                    event.setCancelled(true);
                    player.onPacketCancel();
                }
            }
        }
    }

}
