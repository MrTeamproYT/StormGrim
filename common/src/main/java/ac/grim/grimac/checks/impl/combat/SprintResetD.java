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

import java.util.Locale;

/**
 * Detects the automated sprint-reset cycle of paste's SpacetimeSprintHandler:
 * STOP_SPRINTING → ATTACK → START_SPRINTING exactly one tick later, repeated with
 * machine-consistent cadence. Legit 1-tick restores are not flagged from a single
 * occurrence or from a "same delay as last time" heuristic.
 */
@CheckData(name = "SprintResetD", configName = "SprintResetD", description = "Fixed one-tick sprint restore after attacks", experimental = true, decay = 0.05)
public class SprintResetD extends Check implements PacketReceiveListener {
    private static final int CYCLE_WINDOW_TICKS = 6;
    private static final int MIN_CYCLES = 6;
    private static final double MIN_CONSISTENCY = 0.85;

    private int ticks;
    private int lastStopSprintTick = -100;
    private int lastAttackTick = -100;
    private boolean attackSinceStop;
    private boolean stoppedForCycle;
    private int cycles;
    private int exactOneTick;
    private double buffer;

    public SprintResetD(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            ticks++;
            if (ticks - lastStopSprintTick > CYCLE_WINDOW_TICKS) {
                attackSinceStop = false;
                stoppedForCycle = false;
                lastAttackTick = -100;
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.ENTITY_ACTION) {
            WrapperPlayClientEntityAction action = new WrapperPlayClientEntityAction(event);
            if (action.getAction() == WrapperPlayClientEntityAction.Action.STOP_SPRINTING) {
                if (player.isSprinting || player.lastSprinting) {
                    lastStopSprintTick = ticks;
                    stoppedForCycle = true;
                }
                attackSinceStop = false;
                lastAttackTick = -100;
                return;
            }
            if (action.getAction() == WrapperPlayClientEntityAction.Action.START_SPRINTING) {
                if (attackSinceStop && stoppedForCycle && shouldCount()) {
                    int delay = ticks - lastAttackTick;
                    cycles++;
                    if (delay == 1) exactOneTick++;
                    boolean consistent = cycles >= MIN_CYCLES
                            && (double) exactOneTick / cycles >= MIN_CONSISTENCY;
                    if (consistent) {
                        buffer += 0.5;
                        if (buffer > 4.0 && flagAndAlert(String.format(Locale.ROOT,
                                "cycles=%d exact=%d delay=%d", cycles, exactOneTick, delay))) {
                            buffer = 2.0;
                            cycles = MIN_CYCLES;
                            exactOneTick = (int) Math.ceil(MIN_CONSISTENCY * MIN_CYCLES);
                        }
                    } else {
                        buffer = Math.max(0, buffer - 0.15);
                    }
                } else {
                    cycles = 0;
                    exactOneTick = 0;
                    buffer = Math.max(0, buffer - 0.25);
                }
                attackSinceStop = false;
                stoppedForCycle = false;
                lastAttackTick = -100;
            }
            return;
        }

        if (isAttackPacket(event)) {
            if (!shouldCount()) return;
            if (stoppedForCycle && ticks - lastStopSprintTick <= CYCLE_WINDOW_TICKS) {
                lastAttackTick = ticks;
                attackSinceStop = true;
            }
        }
    }

    private static boolean isAttackPacket(PacketReceiveEvent event) {
        com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon type = event.getPacketType();
        if (type == PacketType.Play.Client.INTERACT_ENTITY) {
            return new WrapperPlayClientInteractEntity(event).getAction()
                    == WrapperPlayClientInteractEntity.InteractAction.ATTACK;
        }
        return type == PacketType.Play.Client.ATTACK || type == PacketType.Play.Client.SPECTATE_ENTITY;
    }

    private boolean shouldCount() {
        if (player.compensatedEntities == null || player.compensatedEntities.self == null) return false;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return false;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return false;
        if (player.packetStateData.lastPacketWasTeleport
                || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate) return false;
        if (player.getSetbackTeleportUtil().shouldBlockMovement()) return false;
        if (System.currentTimeMillis() - player.joinTime < 5000) return false;
        if (player.getClientVersion().isOlderThan(ClientVersion.V_1_9)) return false;
        return !player.isClimbing && !player.wasTouchingWater && !player.wasTouchingLava
                && !player.isFlying && !player.wasFlying && !player.isGliding && !player.wasGliding;
    }
}
