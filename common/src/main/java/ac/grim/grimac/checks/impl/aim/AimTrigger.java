package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import ac.grim.grimac.utils.nmsutil.GetBoundingBox;
import ac.grim.grimac.utils.nmsutil.ReachUtils;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;

@CheckData(name = "AimTrigger", description = "Statistical triggerbot timing pattern", experimental = true, decay = 0.05)
public class AimTrigger extends Check implements RotationListener, PacketReceiveListener {
    private int targetId = -1;
    private long crosshairEnterMs;
    private long lastAttackMs;
    private int attacks;
    private int instantHits;
    private int steadyHits;
    private double buffer;

    public AimTrigger(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(RotationUpdate rotationUpdate) {
        if (!isActive()) return;
        if (targetId < 0) return;
        if (System.currentTimeMillis() - lastAttackMs > 5000L) return;
        PacketEntity entity = player.compensatedEntities.entityMap.get(targetId);
        if (entity == null || entity.isDead) return;
        if (!isLookingAt(entity, rotationUpdate.newYaw(), rotationUpdate.newPitch())) {
            crosshairEnterMs = 0L;
            return;
        }
        if (crosshairEnterMs == 0L) {
            crosshairEnterMs = System.currentTimeMillis();
        }
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY) return;
        if (!isActive()) return;
        WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
        if (interact.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) return;

        PacketEntity entity = player.compensatedEntities.entityMap.get(interact.getEntityId());
        if (entity == null || entity.isDead) return;
        if (!entity.isLivingEntity) return;

        long now = System.currentTimeMillis();
        if (interact.getEntityId() != targetId) {
            targetId = interact.getEntityId();
            crosshairEnterMs = 0L;
        }

        boolean onTarget = isLookingAt(entity, player.yaw, player.pitch);
        if (onTarget && crosshairEnterMs == 0L) crosshairEnterMs = now;
        if (!onTarget) {
            crosshairEnterMs = 0L;
            buffer = Math.max(0, buffer - 0.25);
            lastAttackMs = now;
            return;
        }

        long delay = crosshairEnterMs > 0L ? (now - crosshairEnterMs) : 9999L;
        float rot = Math.abs(player.yaw - player.lastYaw) + Math.abs(player.pitch - player.lastPitch);
        boolean smallRot = rot <= 0.35F;
        boolean instant = delay >= 0 && delay <= 120L;
        boolean steadyAim = smallRot && delay <= 250L;

        attacks++;
        if (instant) instantHits++;
        if (steadyAim) steadyHits++;

        if (instant && smallRot) {
            buffer += 1.0;
        } else if (instant) {
            buffer += 0.35;
        } else if (steadyAim) {
            buffer += 0.15;
        } else {
            buffer = Math.max(0, buffer - 0.35);
        }

        if (attacks >= 40) {
            double instantRatio = instantHits / (double) attacks;
            double steadyRatio = steadyHits / (double) attacks;
            if (buffer >= 20.0 && instantRatio >= 0.88 && steadyRatio >= 0.82) {
                if (flagAndAlert("ratio=" + pct(instantRatio) + "% steady=" + pct(steadyRatio) + "% delay=" + delay + "ms rot=" + format(rot) + " n=" + attacks)) {
                    buffer = 12.0;
                }
            }
            if (attacks >= 90) {
                attacks = 45;
                instantHits = (int) Math.round(instantHits * 0.5D);
                steadyHits = (int) Math.round(steadyHits * 0.5D);
                buffer = Math.min(buffer, 12.0D);
            }
        }

        lastAttackMs = now;
    }

    private boolean isActive() {
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return false;
        if (player.inVehicle() || player.compensatedEntities.self.isDead) return false;
        if (player.packetStateData.lastPacketWasTeleport) return false;
        return !player.isFlying;
    }

    private boolean isLookingAt(PacketEntity entity, float yaw, float pitch) {
        try {
            SimpleCollisionBox box = GetBoundingBox.getPacketEntityBoundingBox(player, entity.trackedServerPosition.getPos().x, entity.trackedServerPosition.getPos().y, entity.trackedServerPosition.getPos().z, entity).expand(0.1D);
            return ReachUtils.getMinReachToBox(player, box) <= 6.0D;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String format(float value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }

    private static int pct(double ratio) {
        return (int) Math.round(ratio * 100.0D);
    }
}
