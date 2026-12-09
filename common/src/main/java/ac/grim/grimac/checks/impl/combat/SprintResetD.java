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

@CheckData(name = "SprintResetD", configName = "SprintResetD", description = "Fixed sprint restore delay after attacks", experimental = true, decay = 0.05)
public class SprintResetD extends Check implements PacketReceiveListener {
    private int ticks;
    private int lastStopSprintTick = -100;
    private int lastAttackTick = -100;
    private boolean attackSinceStop;
    private int lastDelay = -100;
    private double buffer;

    public SprintResetD(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            ticks++;
            if (ticks - lastStopSprintTick > 8) attackSinceStop = false;
            return;
        }
        if (event.getPacketType() == PacketType.Play.Client.ENTITY_ACTION) {
            WrapperPlayClientEntityAction action = new WrapperPlayClientEntityAction(event);
            if (action.getAction() == WrapperPlayClientEntityAction.Action.STOP_SPRINTING) {
                if (player.isSprinting || player.lastSprinting) {
                    lastStopSprintTick = ticks;
                }
                attackSinceStop = false;
                return;
            }
            if (action.getAction() == WrapperPlayClientEntityAction.Action.START_SPRINTING) {
                if (attackSinceStop && shouldCount()) {
                    int delay = ticks - lastAttackTick;
                    if (delay >= 0 && delay <= 3 && delay == lastDelay) {
                        buffer++;
                        if (buffer > 8) {
                            flagAndAlert("delay=" + delay);
                        }
                    } else {
                        buffer = Math.max(0, buffer - 0.5);
                        reward();
                    }
                    lastDelay = delay;
                } else {
                    lastDelay = -100;
                }
                attackSinceStop = false;
            }
            return;
        }
        if (event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
            if (interact.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) return;
            if (!shouldCount()) return;
            if (ticks - lastStopSprintTick <= 3) {
                lastAttackTick = ticks;
                attackSinceStop = true;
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
