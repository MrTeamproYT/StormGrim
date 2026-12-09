package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;

@CheckData(name = "BehaviorB", configName = "Behavior", description = "Repeated attacks with no rotation changes", experimental = true, decay = 0.05)
public class BehaviorB extends Check implements PacketReceiveListener {
    private float lastYaw;
    private float lastPitch;
    private boolean hasLast;
    private int streak;
    private double buffer;

    public BehaviorB(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY) return;
        WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
        if (interact.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.packetStateData.lastPacketWasTeleport) return;
        if (System.currentTimeMillis() - player.joinTime < 8000) return;
        if (!player.hasRotatedSinceSpawn) return;

        float yaw = player.yaw;
        float pitch = player.pitch;
        if (!hasLast) {
            lastYaw = yaw;
            lastPitch = pitch;
            hasLast = true;
            return;
        }

        boolean moving = (player.x - player.lastX) * (player.x - player.lastX) + (player.z - player.lastZ) * (player.z - player.lastZ) > 0.0035;
        boolean sameRotation = Math.abs(yaw - lastYaw) < 0.0001f && Math.abs(pitch - lastPitch) < 0.0001f;
        lastYaw = yaw;
        lastPitch = pitch;

        if (moving && sameRotation) {
            streak++;
        } else {
            streak = Math.max(0, streak - 2);
            buffer = Math.max(0, buffer - 0.35);
            return;
        }

        if (streak >= 14) {
            buffer++;
            if (buffer > 6) {
                if (flagAndAlert("streak=" + streak)) {
                    buffer = 2;
                    streak = 0;
                }
            }
        }
    }
}
