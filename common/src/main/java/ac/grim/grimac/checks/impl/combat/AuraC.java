package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;

import java.util.Locale;

@CheckData(name = "AuraC", description = "Aim snap on attack", experimental = true)
public class AuraC extends Check implements PacketReceiveListener {
    private float lastDeltaYaw;
    private float lastDeltaPitch;
    private long lastRotAt;
    private double buffer;

    public AuraC(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.PLAYER_ROTATION || event.getPacketType() == PacketType.Play.Client.PLAYER_POSITION_AND_ROTATION) {
            float dy = Math.abs(player.yaw - player.lastYaw);
            float dp = Math.abs(player.pitch - player.lastPitch);
            if (dy > 180f) dy = 360f - dy;
            lastDeltaYaw = dy;
            lastDeltaPitch = dp;
            lastRotAt = System.currentTimeMillis();
            return;
        }

        if (event.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY) return;
        WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
        if (interact.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) return;
        if (player.inVehicle() || player.packetStateData.lastPacketWasTeleport) return;

        long now = System.currentTimeMillis();
        if (now - lastRotAt > 150L) {
            buffer = Math.max(0, buffer - 0.1);
            return;
        }

        float dy = lastDeltaYaw;
        float dp = lastDeltaPitch;
        float delta = Math.max(dy, dp);
        boolean snap = delta >= 20.0f && dp <= 30.0f;
        boolean bigSnap = delta >= 35.0f;
        boolean smallAfter = Math.abs(player.yaw - player.lastYaw) < 0.2f && Math.abs(player.pitch - player.lastPitch) < 0.2f;

        if (snap && (bigSnap || smallAfter)) {
            buffer += bigSnap ? 1.25 : 0.75;
            if (buffer > 2.5) {
                if (flagAndAlert(String.format(Locale.ROOT, "dy=%.2f dp=%.2f d=%.2f after=%s buf=%.2f", dy, dp, delta, smallAfter, buffer))) {
                    buffer = 1.25;
                }
            }
        } else {
            buffer = Math.max(0, buffer - 0.20);
        }
        if (buffer > 5.0) buffer = 5.0;
        lastDeltaYaw = 0;
        lastDeltaPitch = 0;
    }
}
