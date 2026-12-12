package ac.grim.grimac.events.packets;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import ac.grim.grimac.utils.spoof.SpoofOcclusion;
import ac.grim.grimac.utils.spoof.SpoofVisibilityManager;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnLivingEntity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnPlayer;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockChange;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerMultiBlockChange;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRelativeMove;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRelativeMoveAndRotation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRotation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityHeadLook;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;
import com.github.retrooper.packetevents.util.Vector3i;

import java.util.UUID;

public class PacketSpoofVisibility extends PacketListenerAbstract {
    public PacketSpoofVisibility() {
        super(PacketListenerPriority.HIGHEST);
    }

    @Override
    public boolean isPreVia() {
        return true;
    }

    public static void reload(ConfigManager config) {
        SpoofVisibilityManager.reload(config);
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (!SpoofVisibilityManager.enabled()) return;
        User user = (User) event.getUser();
        if (user == null) return;
        GrimPlayer viewer = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(user);
        if (viewer == null) return;
        if (viewer.disableGrim) return;
        if (!viewer.getSetbackTeleportUtil().hasAcceptedSpawnTeleport) return;
        if (viewer.platformPlayer == null || viewer.compensatedWorld == null) return;

        if (event.getPacketType() == PacketType.Play.Server.SPAWN_PLAYER) {
            WrapperPlayServerSpawnPlayer spawn = new WrapperPlayServerSpawnPlayer(event);
            int entityId = spawn.getEntityId();
            UUID uuid = spawn.getUUID();
            if (uuid.equals(viewer.uuid)) return;
            if (!SpoofVisibilityManager.hidePlayers()) return;
            SpoofVisibilityManager.ViewerState state = SpoofVisibilityManager.state(user);
            SpoofVisibilityManager.EntitySnapshot snap = new SpoofVisibilityManager.EntitySnapshot(entityId, uuid, spawn.getPosition().getX(), spawn.getPosition().getY(), spawn.getPosition().getZ(), true); snap.spawnPacket = spawn; snap.yaw = spawn.getYaw(); snap.pitch = spawn.getPitch(); snap.headYaw = spawn.getYaw(); state.snapshots.put(entityId, snap);
            if (shouldHide(viewer, spawn.getPosition().getX(), spawn.getPosition().getY(), spawn.getPosition().getZ(), true)) {
                state.hiddenEntities.add(entityId);
                event.setCancelled(true);
            } else {
                state.hiddenEntities.remove(entityId);
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Server.SPAWN_ENTITY) {
            WrapperPlayServerSpawnEntity spawn = new WrapperPlayServerSpawnEntity(event);
            if (spawn.getEntityType() != EntityTypes.ITEM) return;
            if (!SpoofVisibilityManager.hideItems()) return;
            int entityId = spawn.getEntityId();
            SpoofVisibilityManager.ViewerState state = SpoofVisibilityManager.state(user);
            SpoofVisibilityManager.EntitySnapshot snap = new SpoofVisibilityManager.EntitySnapshot(entityId, spawn.getUUID().orElse(null), spawn.getPosition().x, spawn.getPosition().y, spawn.getPosition().z, false); snap.spawnPacket = spawn; state.snapshots.put(entityId, snap);
            if (shouldHide(viewer, spawn.getPosition().x, spawn.getPosition().y, spawn.getPosition().z, false)) {
                state.hiddenEntities.add(entityId);
                event.setCancelled(true);
            } else {
                state.hiddenEntities.remove(entityId);
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Server.ENTITY_METADATA) {
            WrapperPlayServerEntityMetadata meta = new WrapperPlayServerEntityMetadata(event);
            SpoofVisibilityManager.ViewerState state = SpoofVisibilityManager.get(user);
            if (state != null && state.hiddenEntities.contains(meta.getEntityId())) {
                SpoofVisibilityManager.EntitySnapshot snap = state.snapshots.get(meta.getEntityId());
                if (snap != null) snap.metadata = meta;
                event.setCancelled(true);
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Server.ENTITY_RELATIVE_MOVE) {
            WrapperPlayServerEntityRelativeMove packet = new WrapperPlayServerEntityRelativeMove(event);
            SpoofVisibilityManager.ViewerState state = SpoofVisibilityManager.get(user);
            if (state != null && state.hiddenEntities.contains(packet.getEntityId())) {
                SpoofVisibilityManager.EntitySnapshot snap = state.snapshots.get(packet.getEntityId());
                if (snap != null) { snap.x += packet.getDeltaX(); snap.y += packet.getDeltaY(); snap.z += packet.getDeltaZ(); }
                event.setCancelled(true);
            }
            return;
        }
        if (event.getPacketType() == PacketType.Play.Server.ENTITY_RELATIVE_MOVE_AND_ROTATION) {
            WrapperPlayServerEntityRelativeMoveAndRotation packet = new WrapperPlayServerEntityRelativeMoveAndRotation(event);
            SpoofVisibilityManager.ViewerState state = SpoofVisibilityManager.get(user);
            if (state != null && state.hiddenEntities.contains(packet.getEntityId())) {
                SpoofVisibilityManager.EntitySnapshot snap = state.snapshots.get(packet.getEntityId());
                if (snap != null) { snap.x += packet.getDeltaX(); snap.y += packet.getDeltaY(); snap.z += packet.getDeltaZ(); snap.yaw = packet.getYaw(); snap.pitch = packet.getPitch(); }
                event.setCancelled(true);
            }
            return;
        }
        if (event.getPacketType() == PacketType.Play.Server.ENTITY_ROTATION) {
            WrapperPlayServerEntityRotation packet = new WrapperPlayServerEntityRotation(event);
            SpoofVisibilityManager.ViewerState state = SpoofVisibilityManager.get(user);
            if (state != null && state.hiddenEntities.contains(packet.getEntityId())) {
                SpoofVisibilityManager.EntitySnapshot snap = state.snapshots.get(packet.getEntityId());
                if (snap != null) { snap.yaw = packet.getYaw(); snap.pitch = packet.getPitch(); }
                event.setCancelled(true);
            }
            return;
        }
        if (event.getPacketType() == PacketType.Play.Server.ENTITY_HEAD_LOOK) {
            WrapperPlayServerEntityHeadLook packet = new WrapperPlayServerEntityHeadLook(event);
            SpoofVisibilityManager.ViewerState state = SpoofVisibilityManager.get(user);
            if (state != null && state.hiddenEntities.contains(packet.getEntityId())) {
                SpoofVisibilityManager.EntitySnapshot snap = state.snapshots.get(packet.getEntityId());
                if (snap != null) { snap.headYaw = packet.getHeadYaw(); }
                event.setCancelled(true);
            }
            return;
        }
        if (event.getPacketType() == PacketType.Play.Server.ENTITY_TELEPORT) {
            WrapperPlayServerEntityTeleport packet = new WrapperPlayServerEntityTeleport(event);
            SpoofVisibilityManager.ViewerState state = SpoofVisibilityManager.get(user);
            if (state != null && state.hiddenEntities.contains(packet.getEntityId())) {
                SpoofVisibilityManager.EntitySnapshot snap = state.snapshots.get(packet.getEntityId());
                if (snap != null) { snap.x = packet.getPosition().getX(); snap.y = packet.getPosition().getY(); snap.z = packet.getPosition().getZ(); snap.yaw = packet.getYaw(); snap.pitch = packet.getPitch(); }
                event.setCancelled(true);
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Server.BLOCK_CHANGE) {
            if (!SpoofVisibilityManager.hideContainers()) return;
            WrapperPlayServerBlockChange change = new WrapperPlayServerBlockChange(event);
            WrappedBlockState stateBlock = change.getBlockState();
            Vector3i pos = change.getBlockPosition();
            handleBlockChange(viewer, user, pos, stateBlock, change);
        }

        if (event.getPacketType() == PacketType.Play.Server.MULTI_BLOCK_CHANGE) {
            if (!SpoofVisibilityManager.hideContainers()) return;
            WrapperPlayServerMultiBlockChange multi = new WrapperPlayServerMultiBlockChange(event);
            for (WrapperPlayServerMultiBlockChange.EncodedBlock block : multi.getBlocks()) {
                WrappedBlockState stateBlock = block.getBlockState(viewer.getClientVersion());
                Vector3i pos = new Vector3i(block.getX(), block.getY(), block.getZ());
                if (!isContainer(stateBlock)) {
                    SpoofVisibilityManager.ViewerState st = SpoofVisibilityManager.get(user);
                    if (st != null) {
                        st.hiddenContainers.remove(pos);
                    }
                    continue;
                }
                double dx = viewer.x - (pos.x + 0.5);
                double dy = (viewer.y + viewer.getEyeHeight()) - (pos.y + 0.5);
                double dz = viewer.z - (pos.z + 0.5);
                double distSq = dx * dx + dy * dy + dz * dz;
                if (distSq > SpoofVisibilityManager.maxDistance() * SpoofVisibilityManager.maxDistance()) continue;
                SpoofVisibilityManager.ViewerState st = SpoofVisibilityManager.state(user);
                st.hiddenContainers.put(pos, stateBlock);
                block.setBlockState(WrappedBlockState.getByGlobalId(replacementBlockId(viewer, pos)));
            }
        }

        if (event.getPacketType() == PacketType.Play.Server.DESTROY_ENTITIES) {
            WrapperPlayServerDestroyEntities destroy = new WrapperPlayServerDestroyEntities(event);
            SpoofVisibilityManager.ViewerState state = SpoofVisibilityManager.get(user);
            if (state == null) return;
            for (int id : destroy.getEntityIds()) {
                state.hiddenEntities.remove(id);
                state.snapshots.remove(id);
            }
        }
    }

    private boolean shouldHide(GrimPlayer viewer, double x, double y, double z, boolean player) {
        double dx = viewer.x - x;
        double dy = (viewer.y + viewer.getEyeHeight()) - (y + (player ? 1.62 : 0.25));
        double dz = viewer.z - z;
        double distSq = dx * dx + dy * dy + dz * dz;
        double max = SpoofVisibilityManager.maxDistance();
        if (distSq > max * max) return false;
        double reveal = SpoofVisibilityManager.revealRadius();
        if (distSq < reveal * reveal) return false;

        SimpleCollisionBox body;
        SimpleCollisionBox nameTag = null;
        if (player) {
            body = new SimpleCollisionBox(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3);
            nameTag = new SimpleCollisionBox(x - 0.35, y + 1.8, z - 0.35, x + 0.35, y + 2.35, z + 0.35);
        } else {
            body = new SimpleCollisionBox(x - 0.125, y, z - 0.125, x + 0.125, y + 0.25, z + 0.125);
        }
        return !SpoofOcclusion.isVisible(viewer, body, nameTag, player && SpoofVisibilityManager.keepNameTags());
    }

    private void handleBlockChange(GrimPlayer viewer, User user, Vector3i pos, WrappedBlockState stateBlock, WrapperPlayServerBlockChange change) {
        SpoofVisibilityManager.ViewerState st = SpoofVisibilityManager.get(user);
        if (!isContainer(stateBlock)) {
            if (st != null) {
                st.hiddenContainers.remove(pos);
            }
            return;
        }
        double dx = viewer.x - (pos.x + 0.5);
        double dy = (viewer.y + viewer.getEyeHeight()) - (pos.y + 0.5);
        double dz = viewer.z - (pos.z + 0.5);
        double distSq = dx * dx + dy * dy + dz * dz;
        if (distSq > SpoofVisibilityManager.maxDistance() * SpoofVisibilityManager.maxDistance()) return;
        if (st == null) st = SpoofVisibilityManager.state(user);
        st.hiddenContainers.put(pos, stateBlock);
        change.setBlockState(WrappedBlockState.getByGlobalId(replacementBlockId(viewer, pos)));
    }

    private int replacementBlockId(GrimPlayer viewer, Vector3i pos) {
        int[][] dirs = new int[][]{{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
        for (int[] d : dirs) {
            WrappedBlockState s = viewer.compensatedWorld.getBlock(pos.x + d[0], pos.y + d[1], pos.z + d[2]);
            if (s == null) continue;
            String n = String.valueOf(s.getType().getName()).toUpperCase(java.util.Locale.ROOT);
            if (n.contains("AIR") || n.contains("CHEST") || n.contains("SHULKER_BOX") || n.equals("BARREL") || n.endsWith("FURNACE") || n.equals("HOPPER") || n.equals("DISPENSER") || n.equals("DROPPER") || n.equals("BREWING_STAND") || n.equals("SMOKER") || n.equals("BLAST_FURNACE")) continue;
            return s.getGlobalId();
        }
        return 0;
    }
    private boolean isContainer(WrappedBlockState state) {
        if (state == null) return false;
        String name = state.getType().getName().toString().toUpperCase(java.util.Locale.ROOT);
        return isContainerName(name);
    }

    private boolean isContainerName(String name) {
        return name.contains("CHEST") || name.contains("SHULKER_BOX") || name.equals("BARREL") || name.endsWith("FURNACE")
                || name.equals("HOPPER") || name.equals("DISPENSER") || name.equals("DROPPER") || name.equals("BREWING_STAND")
                || name.equals("SMOKER") || name.equals("BLAST_FURNACE") || name.equals("CRAFTER") || name.equals("DECORATED_POT")
                || name.equals("CHISELED_BOOKSHELF") || name.equals("JUKEBOX") || name.equals("LECTERN")
                || name.equals("SPAWNER") || name.equals("TRIAL_SPAWNER") || name.equals("VAULT")
                || name.equals("STRUCTURE_BLOCK") || name.equals("JIGSAW");
    }

    private boolean isContainerVisible(GrimPlayer viewer, Vector3i pos) {
        int[][] dirs = new int[][]{{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
        boolean exposed = false;
        for (int[] d : dirs) {
            WrappedBlockState s = viewer.compensatedWorld.getBlock(pos.x + d[0], pos.y + d[1], pos.z + d[2]);
            if (s == null || !SpoofOcclusion.isOccluding(s)) { exposed = true; break; }
        }
        if (!exposed) return false;
        com.github.retrooper.packetevents.util.Vector3d c = new com.github.retrooper.packetevents.util.Vector3d(pos.x + 0.5, pos.y + 0.5, pos.z + 0.5);
        return SpoofOcclusion.isPointVisible(viewer, c, pos)
                || SpoofOcclusion.isPointVisible(viewer, new com.github.retrooper.packetevents.util.Vector3d(pos.x + 0.2, pos.y + 0.5, pos.z + 0.2), pos)
                || SpoofOcclusion.isPointVisible(viewer, new com.github.retrooper.packetevents.util.Vector3d(pos.x + 0.8, pos.y + 0.5, pos.z + 0.8), pos)
                || SpoofOcclusion.isPointVisible(viewer, new com.github.retrooper.packetevents.util.Vector3d(pos.x + 0.5, pos.y + 0.8, pos.z + 0.5), pos)
                || SpoofOcclusion.isPointVisible(viewer, new com.github.retrooper.packetevents.util.Vector3d(pos.x + 0.5, pos.y + 0.2, pos.z + 0.5), pos);
    }


}
