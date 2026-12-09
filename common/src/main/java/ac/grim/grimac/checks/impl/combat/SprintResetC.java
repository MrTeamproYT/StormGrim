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

@CheckData(name = "SprintResetC", configName = "SprintResetC", description = "Multiple sprint toggles around one attack", experimental = true, decay = 0.05)
public class SprintResetC extends Check implements PacketReceiveListener {
    private int ticks;
    private int lastAttackTick = -100;
    private int lastStopSprintTick = -100;
    private int togglesSinceAttack;
    private boolean stopSeen;
    private double buffer;

    public SprintResetC(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            ticks++;
            if (ticks - lastAttackTick > 4) {
                togglesSinceAttack = 0;
                stopSeen = false;
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.ENTITY_ACTION) {
            WrapperPlayClientEntityAction action = new WrapperPlayClientEntityAction(event);
            WrapperPlayClientEntityAction.Action type = action.getAction();
            if (type == WrapperPlayClientEntityAction.Action.STOP_SPRINTING) {
                if (shouldCount() && ticks - lastAttackTick <= 3) {
                    stopSeen = true;
                    lastStopSprintTick = ticks;
                }
                return;
            }
            if (type == WrapperPlayClientEntityAction.Action.START_SPRINTING) {
                if (stopSeen && shouldCount() && ticks - lastAttackTick <= 4 && ticks - lastStopSprintTick <= 2) {
                    togglesSinceAttack++;
                    if (togglesSinceAttack >= 2) {
                        buffer++;
                        if (buffer > 2) {
                            flagAndAlert("toggles=" + togglesSinceAttack);
                        }
                        togglesSinceAttack = 0;
                    }
                } else {
                    buffer = Math.max(0, buffer - 0.1);
                    reward();
                }
                stopSeen = false;
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
            if (interact.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) return;
            if (!shouldCount()) return;
            lastAttackTick = ticks;
            togglesSinceAttack = 0;
            stopSeen = false;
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
