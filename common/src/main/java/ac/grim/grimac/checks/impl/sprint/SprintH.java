package ac.grim.grimac.checks.impl.sprint;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.checks.type.PostPredictionListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;

@CheckData(name = "SprintH", configName = "SprintH", description = "Stopped sprinting without slowing down", experimental = true)
public class SprintH extends Check implements PacketReceiveListener, PostPredictionListener {
    private boolean stopSeen;
    private double speedBefore;
    private double buffer;

    public SprintH(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.ENTITY_ACTION) return;
        WrapperPlayClientEntityAction action = new WrapperPlayClientEntityAction(event);
        if (action.getAction() == WrapperPlayClientEntityAction.Action.STOP_SPRINTING) {
            stopSeen = player.isSprinting && player.lastSprinting && !player.inVehicle() && !player.isInBed;
            speedBefore = Math.hypot(player.x - player.lastX, player.z - player.lastZ);
        } else if (action.getAction() == WrapperPlayClientEntityAction.Action.START_SPRINTING) {
            stopSeen = false;
        }
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;
        if (!stopSeen) return;
        stopSeen = false;

        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (System.currentTimeMillis() - player.joinTime < 5000) return;
        if (player.getClientVersion().isOlderThan(ClientVersion.V_1_9)) return;
        if (player.isFlying || player.wasFlying || player.isGliding || player.wasGliding || player.isSwimming || player.isClimbing) return;
        if (player.wasTouchingWater || player.wasTouchingLava) return;
        if (player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(3)) return;
        if (player.uncertaintyHandler.influencedByBouncyBlock()) return;
        if (player.uncertaintyHandler.isSteppingNearShulker) return;
        if (player.uncertaintyHandler.lastFlyingStatusChange.hasOccurredSince(10)) return;
        if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident()) return;
        if (player.uncertaintyHandler.lastGlidingChange.hasOccurredSince(10)) return;

        double speedAfter = Math.hypot(player.x - player.lastX, player.z - player.lastZ);
        if (speedBefore < 0.22 || speedAfter < 0.22) {
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }

        if (player.isSprinting) {
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }

        double drop = speedBefore - speedAfter;
        if (drop <= 0.002 && speedAfter >= speedBefore * 0.985) {
            buffer++;
            if (buffer > 10) {
                flagAndAlert("before=" + String.format(java.util.Locale.ROOT, "%.4f", speedBefore) + " after=" + String.format(java.util.Locale.ROOT, "%.4f", speedAfter));
            }
        } else {
            buffer = Math.max(0, buffer - 0.5);
            reward();
        }
    }
}
