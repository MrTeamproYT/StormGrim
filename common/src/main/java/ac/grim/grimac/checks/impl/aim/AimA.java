package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;

import java.util.Locale;

@CheckData(name = "AimA", description = "Aim snap on attack", experimental = true)
public class AimA extends Check implements PacketReceiveListener {
    private float lastDy;
    private float lastDp;
    private double buffer;

    public AimA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.PLAYER_ROTATION || event.getPacketType() == PacketType.Play.Client.PLAYER_POSITION_AND_ROTATION) {
            float dy = Math.abs(player.yaw - player.lastYaw);
            float dp = Math.abs(player.pitch - player.lastPitch);
            if (dy > 180f) dy = 360f - dy;
            lastDy = dy;
            lastDp = dp;
            return;
        }
        if (event.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY) return;
        WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
        if (interact.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) return;
        if (player.packetStateData.lastPacketWasTeleport || player.inVehicle()) return;

        float snap = Math.max(lastDy, lastDp);
        boolean attackSnap = snap >= 25.0f && lastDp <= 35.0f;
        if (attackSnap) {
            buffer += snap >= 45.0f ? 1.5 : 0.75;
            if (buffer > 2.5) {
                if (flagAndAlert(String.format(Locale.ROOT, "dy=%.2f dp=%.2f snap=%.2f buf=%.2f", lastDy, lastDp, snap, buffer))) {
                    buffer = 1.25;
                }
            }
        } else {
            buffer = Math.max(0, buffer - 0.2);
        }
    }
}
