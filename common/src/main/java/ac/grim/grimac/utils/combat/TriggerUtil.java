package ac.grim.grimac.utils.combat;

import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;

public final class TriggerUtil {
    private TriggerUtil() {
    }

    public static int getAttackEntityId(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
            return interact.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK ? interact.getEntityId() : -1;
        }
        if (event.getPacketType() == PacketType.Play.Client.ATTACK) {
            return new WrapperPlayClientAttack(event).getEntityId();
        }
        return -1;
    }

    public static PacketEntity getEntity(GrimPlayer player, int entityId) {
        if (entityId == -1) return null;
        return player.compensatedEntities.entityMap.get(entityId);
    }

    public static PacketEntity getLivingTarget(GrimPlayer player, int entityId, boolean playersOnly) {
        PacketEntity entity = getEntity(player, entityId);
        if (entity == null || !entity.isLivingEntity || !entity.canHit()) return null;
        if (playersOnly && entity.getType() != EntityTypes.PLAYER) return null;
        return entity;
    }

    public static boolean isAttack(PacketReceiveEvent event) {
        return event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY
                || event.getPacketType() == PacketType.Play.Client.ATTACK;
    }
}
