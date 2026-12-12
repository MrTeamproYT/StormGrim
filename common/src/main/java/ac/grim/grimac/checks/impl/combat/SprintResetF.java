package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

@CheckData(name = "SprintResetF", configName = "SprintResetF", description = "Sneak reset around attacks", experimental = true, decay = 0.05)
public class SprintResetF extends Check implements PacketReceiveListener {
    private int ticks;
    private int lastSneakToggleTick = -100;
    private int lastAttackTick = -100;
    private boolean attackSinceSneak;
    private double buffer;

    public SprintResetF(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            ticks++;
            if (ticks - lastSneakToggleTick > 8) attackSinceSneak = false;
            return;
        }
        if (event.getPacketType() == PacketType.Play.Client.ENTITY_ACTION) {
            WrapperPlayClientEntityAction action = new WrapperPlayClientEntityAction(event);
            WrapperPlayClientEntityAction.Action type = action.getAction();
            if (type == WrapperPlayClientEntityAction.Action.START_SNEAKING || type == WrapperPlayClientEntityAction.Action.STOP_SNEAKING) {
                if (shouldCount()) lastSneakToggleTick = ticks;
                return;
            }
            return;
        }
        if (event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
            if (interact.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) return;
            if (!shouldCount()) return;
            if (ticks - lastSneakToggleTick <= 1) {
                lastAttackTick = ticks;
                attackSinceSneak = true;
                buffer++;
                if (buffer > 8 && flagAndAlert("window=" + (ticks - lastSneakToggleTick))) {
                    buffer = 4;
                }
            } else {
                buffer = Math.max(0, buffer - 0.25);
                reward();
            }
        }
    }

    private boolean shouldCount() {
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return false;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return false;
        if (player.packetStateData.lastPacketWasTeleport) return false;
        if (System.currentTimeMillis() - player.joinTime < 5000) return false;
        if (player.getClientVersion().isOlderThan(ClientVersion.V_1_9)) return false;
        return !player.isClimbing && !player.wasTouchingWater && !player.wasTouchingLava && !player.isFlying;
    }
}
