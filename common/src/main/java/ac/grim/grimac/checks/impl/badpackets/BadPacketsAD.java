package ac.grim.grimac.checks.impl.badpackets;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientSteerVehicle;

@CheckData(name = "BadPacketsAD", stableKey = "grim.badpackets.invalid_steer", description = "Invalid steer vehicle values", experimental = true)
public class BadPacketsAD extends Check implements PreViaPacketReceiveListener {
    private static final Verbose V = Verbose.of("f={f32} s={f32}");

    public BadPacketsAD(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPreViaPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.STEER_VEHICLE) return;
        WrapperPlayClientSteerVehicle steer = new WrapperPlayClientSteerVehicle(event);
        float forward = steer.getForward();
        float sideways = steer.getSideways();
        if (Float.isFinite(forward) && Float.isFinite(sideways) && Math.abs(forward) <= 1.0f && Math.abs(sideways) <= 1.0f) {
            reward();
            return;
        }
        if (flag(V.write(verbose()).f32(forward).f32(sideways)) && shouldModifyPackets()) {
            event.setCancelled(true);
            player.onPacketCancel();
        }
    }
}
