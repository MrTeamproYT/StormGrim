package ac.grim.grimac.events.packets;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.manager.HoloManager;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Read-only observer: tracks other plugins' armor-stand holograms above players so
 * StormGrim's own hologram can stack above them. Never modifies any packet.
 */
public class HoloStackListener extends PacketListenerAbstract {
    private final Map<Integer, double[]> stands = new ConcurrentHashMap<>(); // entityId -> {x,y,z}

    public HoloStackListener() { super(PacketListenerPriority.LOWEST); }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getUser() == null) return;
        GrimPlayer viewer = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(event.getUser());
        if (viewer == null) return;

        if (event.getPacketType() == PacketType.Play.Server.SPAWN_ENTITY) {
            WrapperPlayServerSpawnEntity spawn = new WrapperPlayServerSpawnEntity(event);
            if (spawn.getEntityType() != EntityTypes.ARMOR_STAND) return;
            Vector3d pos = spawn.getPosition();
            stands.put(spawn.getEntityId(), new double[]{pos.getX(), pos.getY(), pos.getZ()});
            check(viewer, spawn.getEntityId(), pos.getX(), pos.getY(), pos.getZ());
        } else if (event.getPacketType() == PacketType.Play.Server.ENTITY_TELEPORT) {
            WrapperPlayServerEntityTeleport tp = new WrapperPlayServerEntityTeleport(event);
            double[] old = stands.get(tp.getEntityId());
            if (old == null) return;
            Vector3d pos = tp.getPosition();
            stands.put(tp.getEntityId(), new double[]{pos.getX(), pos.getY(), pos.getZ()});
            check(viewer, tp.getEntityId(), pos.getX(), pos.getY(), pos.getZ());
        } else if (event.getPacketType() == PacketType.Play.Server.DESTROY_ENTITIES) {
            for (int id : new WrapperPlayServerDestroyEntities(event).getEntityIds()) stands.remove(id);
        }
    }

    private void check(GrimPlayer viewer, int standId, double x, double y, double z) {
        for (GrimPlayer target : GrimAPI.INSTANCE.getPlayerDataManager().getEntries()) {
            if (target == null || target.platformPlayer == null) continue;
            if (target.user == null || target.user.getUUID() == null) continue;
            if (target.user.getUUID().equals(viewer.user.getUUID())) continue;
            UUID viewerUuid = viewer.user.getUUID();
            UUID targetUuid = target.user.getUUID();
            boolean nearXZ = Math.abs(x - target.x) <= 1.2 && Math.abs(z - target.z) <= 1.2;
            boolean above = y >= target.y + 0.5 && y <= target.y + 8.0;
            if (nearXZ && above) {
                HoloManager.INSTANCE.noteOtherHolo(viewerUuid, targetUuid, y);
            } else if (above && y < target.y + 0.5) {
                // ignore stands below the player; do not wipe existing note on unrelated move
            }
        }
    }
}
