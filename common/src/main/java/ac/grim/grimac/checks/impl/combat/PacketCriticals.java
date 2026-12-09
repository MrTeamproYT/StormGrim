package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;

@CheckData(name = "PacketCriticals", stableKey = "grim.combat.packet_criticals", setback = 0, decay = 0.2, experimental = true, description = "Suspicious critical-hit pattern while slow falling")
public class PacketCriticals extends Check implements PacketReceiveListener {
    private double buffer;
    private double lastFallDistance;
    private double lastY;
    private int airTicks;

    private boolean playersOnly = true;
    private double maxFallDistance = 0.03;
    private int bufferThreshold = 3;

    public PacketCriticals(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(ConfigManager config) {
        playersOnly = config.getBooleanElse("PacketCriticals.players-only", true);
        maxFallDistance = config.getDoubleElse("PacketCriticals.max-fall-distance", 0.03);
        bufferThreshold = config.getIntElse("PacketCriticals.buffer", 3);
        if (maxFallDistance < 0.001) maxFallDistance = 0.001;
        if (maxFallDistance > 0.08) maxFallDistance = 0.08;
        if (bufferThreshold < 2) bufferThreshold = 2;
        if (bufferThreshold > 10) bufferThreshold = 10;
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY) return;
        WrapperPlayClientInteractEntity action = new WrapperPlayClientInteractEntity(event);
        if (action.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) return;

        if (playersOnly) {
            PacketEntity entity = player.compensatedEntities.entityMap.get(action.getEntityId());
            if (entity == null || entity.getType() != EntityTypes.PLAYER) return;
        }

        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.isFlying || player.wasFlying || player.isGliding || player.wasGliding || player.isSwimming || player.isClimbing || player.isRiptidePose || player.riptideSpinAttackTicks > 0) return;
        if (player.wasTouchingWater || player.wasTouchingLava) return;
        if (player.packetStateData.lastPacketWasTeleport) return;
        if (player.packetStateData.tryingToRiptide) return;
        if (player.getSetbackTeleportUtil().blockOffsets) return;
        if (player.stuckSpeedMultiplier.getX() < 0.99) return;
        if (player.uncertaintyHandler.influencedByBouncyBlock()) return;
        if (player.uncertaintyHandler.isSteppingOnHoney) return;
        if (player.uncertaintyHandler.lastFlyingStatusChange.hasOccurredSince(5)) return;
        if (player.firstBreadKB != null || player.likelyKB != null) return;
        if (player.firstBreadExplosion != null || player.likelyExplosions != null) return;
        if (System.currentTimeMillis() - player.joinTime < 5000) return;
        if (player.compensatedEntities.getSlowFallingAmplifier().isEmpty()) {
            decay();
            resetState();
            return;
        }

        boolean airborne = !player.onGround && !player.packetStateData.packetPlayerOnGround && !player.lastOnGround;
        double motionY = player.actualMovement == null ? 0.0 : player.actualMovement.getY();
        double y = player.y;
        double descent = lastY - y;
        boolean falling = motionY < -0.005;
        boolean spoofedFallDistance = player.fallDistance > 0.0 && player.fallDistance <= maxFallDistance;

        if (!airborne || !falling) {
            if (airborne) {
                airTicks++;
            } else {
                resetState();
            }
            decay();
            lastFallDistance = player.fallDistance;
            lastY = y;
            return;
        }

        airTicks++;
        boolean descentWithoutGrowth = descent > 0.03 && player.fallDistance <= lastFallDistance + 0.005 && spoofedFallDistance;
        boolean tinyConstantFallDistance = spoofedFallDistance && airTicks > 3 && descent > 0.0;

        if (tinyConstantFallDistance && (descentWithoutGrowth || player.fallDistance <= 0.01)) {
            buffer += descentWithoutGrowth ? 1.5 : 1.0;
            if (buffer > bufferThreshold) {
                flagAndAlert(String.format("fd=%.4f prev=%.4f dy=%.3f y=%.4f air=%d", player.fallDistance, lastFallDistance, motionY, descent, airTicks));
                buffer = Math.max(1.0, bufferThreshold - 1.0);
            }
        } else {
            decay();
        }

        lastFallDistance = player.fallDistance;
        lastY = y;
    }

    private void decay() {
        buffer = Math.max(0, buffer - 0.25);
    }

    private void resetState() {
        airTicks = 0;
        lastFallDistance = 0.0;
        lastY = player.y;
    }
}
