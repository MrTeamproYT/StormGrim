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

@CheckData(name = "SprintResetB", configName = "SprintResetB", description = "Fast sprint reset around attacks", experimental = true, decay = 0.05)
public class SprintResetB extends Check implements PacketReceiveListener {
    private int ticks;
    private int lastStopSprintTick = -100;
    private int lastAttackTick = -100;
    private int lastFlagTick = -100;
    private boolean attackSinceStop;
    private double buffer;
    private int recentCycles;

    public SprintResetB(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            ticks++;
            if (ticks - lastStopSprintTick > 8) {
                attackSinceStop = false;
            }
            if (ticks - lastFlagTick > 40) {
                recentCycles = Math.max(0, recentCycles - 1);
                lastFlagTick = ticks;
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.ENTITY_ACTION) {
            WrapperPlayClientEntityAction action = new WrapperPlayClientEntityAction(event);
            WrapperPlayClientEntityAction.Action type = action.getAction();
            if (type == WrapperPlayClientEntityAction.Action.STOP_SPRINTING) {
                if (shouldCount() && (player.isSprinting || player.lastSprinting)) {
                    lastStopSprintTick = ticks;
                    attackSinceStop = false;
                } else {
                    attackSinceStop = false;
                }
                return;
            }

            if (type == WrapperPlayClientEntityAction.Action.START_SPRINTING) {
                int window = ticks - lastStopSprintTick;
                boolean cycle = attackSinceStop && ticks - lastAttackTick <= 2 && window >= 1 && window <= 3;
                if (cycle && shouldCount()) {
                    recentCycles++;
                    buffer += (recentCycles >= 6 ? 1.25 : 0.75);
                    if (buffer > 40 && recentCycles >= 10) {
                        if (flagAndAlert("window=" + window + " cycles=" + recentCycles)) {
                            buffer = 20;
                            recentCycles = 4;
                        }
                    }
                } else {
                    buffer = Math.max(0, buffer - 1.0);
                    if (window > 6) recentCycles = Math.max(0, recentCycles - 1);
                    reward();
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
