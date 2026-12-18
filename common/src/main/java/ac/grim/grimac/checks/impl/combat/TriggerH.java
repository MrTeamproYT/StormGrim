package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
import ac.grim.grimac.utils.combat.TriggerUtil;
import ac.grim.grimac.utils.data.Pair;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import ac.grim.grimac.utils.math.Vector3dm;
import ac.grim.grimac.utils.nmsutil.ReachUtils;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemType;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.protocol.world.BlockFace;
import com.github.retrooper.packetevents.protocol.world.Location;
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfo;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnPlayer;
import net.kyori.adventure.text.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

@CheckData(name = "TriggerH", configName = "Trigger", description = "Attacks an invisible combat bait entity", experimental = true, decay = 0.05)
public class TriggerH extends Check implements PacketReceiveListener {
    private static final AtomicInteger BAIT_IDS = new AtomicInteger(2_100_000_000);

    private static volatile boolean globallyDisabled = false;

    public static void setGloballyDisabled(boolean disabled) {
        globallyDisabled = disabled;
    }

    public static boolean isGloballyDisabled() {
        return globallyDisabled;
    }
    private boolean enabled = true;
    private boolean debug = false;
    private boolean weaponOnly = true;
    private double distance = 2.4;
    private long lifetimeMs = 900L;
    private long respawnMs = 1200L;
    private int hitsToFlag = 5;
    private long hitWindowMs = 5000L;

    private Bait bait;
    private long nextSpawnMs;
    private long lastSwingMs;
    private long lastBaitHitMs;
    private int baitHits;
    private long firstBaitHitMs;

    public TriggerH(GrimPlayer player) {
        super(player);
    }

    public static boolean hasEvidence(GrimPlayer player) {
        TriggerH check = player.checkManager.get(TriggerH.class);
        return check != null && check.hasRecentBaitHit();
    }

    @Override
    public void onReload(ConfigManager config) {
        enabled = config.getBooleanElse("Trigger.h.enabled", true);
        debug = config.getBooleanElse("Trigger.h.debug", false);
        weaponOnly = config.getBooleanElse("Trigger.h.weapon-only", true);
        distance = config.getDoubleElse("Trigger.h.distance", 2.4);
        lifetimeMs = Math.max(200L, Math.min(3000L, config.getIntElse("Trigger.h.lifetime-ms", 900)));
        respawnMs = Math.max(250L, Math.min(5000L, config.getIntElse("Trigger.h.respawn-ms", 1200)));
        hitsToFlag = Math.max(2, Math.min(10, config.getIntElse("Trigger.h.hits", 5)));
        hitWindowMs = Math.max(1000L, Math.min(30000L, config.getIntElse("Trigger.h.window-ms", 8000)));
        if (!enabled) despawn();
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.ANIMATION
                || event.getPacketType() == PacketType.Play.Client.PUNCH) {
            lastSwingMs = System.currentTimeMillis();
            return;
        }

        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            tickBait();
            return;
        }

        int entityId = TriggerUtil.getAttackEntityId(event);
        if (entityId == -1 || !isBait(entityId)) return;
        handleBaitAttack(entityId);
        event.setCancelled(true);
        player.onPacketCancel();
    }

    public boolean isBait(int entityId) {
        return bait != null && bait.entityId == entityId;
    }

    public boolean hasRecentBaitHit() {
        return lastBaitHitMs != 0L && System.currentTimeMillis() - lastBaitHitMs <= 15000L;
    }

    public boolean handleBaitAttack(int entityId) {
        if (!isBait(entityId)) return false;

        long now = System.currentTimeMillis();
        despawn();
        nextSpawnMs = now + Math.max(150L, respawnMs);
        lastBaitHitMs = now;

        if (firstBaitHitMs == 0L || now - firstBaitHitMs > hitWindowMs) {
            firstBaitHitMs = now;
            baitHits = 0;
        }
        baitHits++;

        if (debug) {
            ac.grim.grimac.utils.anticheat.LogUtil.info("[TriggerH] " + player.user.getName()
                    + " bait hit=" + baitHits + " entityId=" + entityId);
        }

        if (baitHits >= hitsToFlag) {
            String data = "hits=" + baitHits + " window=" + (now - firstBaitHitMs) + "ms";
            if (flagAndAlert(data)) {
                baitHits = 0;
                firstBaitHitMs = 0L;
            }
        }
        return true;
    }

    private void tickBait() {
        if (globallyDisabled || !enabled || player.disableGrim || player.platformPlayer == null || player.compensatedWorld == null) {
            if (globallyDisabled && bait != null) despawn();
            return;
        }
        if (player.inVehicle()) return;
        long now = System.currentTimeMillis();
        if (now - player.joinTime < 5000L) return;

        if (bait != null) {
            if (now - bait.spawnedAt > lifetimeMs || now - lastSwingMs < 250L) {
                despawn();
                nextSpawnMs = now + respawnMs;
            }
            return;
        }

        if (now < nextSpawnMs || now - player.lastAttackTime > 3000L || player.hasInventoryOpen) return;
        if (now - lastSwingMs > 700L) return;
        if (now - lastSwingMs < 120L) return;
        if (player.gamemode == GameMode.SPECTATOR || player.gamemode == GameMode.CREATIVE) return;
        if (weaponOnly && !isHoldingWeapon()) return;
        if (player.packetStateData.isSlowedByUsingItem()) return;
        if (player.isSwimming || player.wasSwimming || player.wasTouchingWater || player.wasTouchingLava) return;
        if (player.compensatedEntities.self.isDead) return;
        if (isHoldingCrystal()) return;
        spawnBait(now);
    }

    private void spawnBait(long now) {
        Vector3dm look = ReachUtils.getLook(player, player.yaw, player.pitch);
        double eyeX = player.x;
        double eyeY = player.y + player.getEyeHeight();
        double eyeZ = player.z;
        boolean realTargetOnRay = hasRealTargetOnRay();
        if (!realTargetOnRay) {
            double bodyX = eyeX + look.getX() * distance;
            double bodyY = eyeY + look.getY() * distance;
            double bodyZ = eyeZ + look.getZ() * distance;
            double feetY = bodyY - 1.62D;
            if (trySpawnBait(bodyX, bodyY, feetY, bodyZ, now, 4.0D)) return;
        }

        double horizontal = Math.hypot(look.getX(), look.getZ());
        double rightX;
        double rightZ;
        if (horizontal > 1.0E-4D) {
            rightX = -look.getZ() / horizontal;
            rightZ = look.getX() / horizontal;
        } else {
            rightX = 1.0D;
            rightZ = 0.0D;
        }
        double along = Math.min(distance, 1.8D);
        for (double side : new double[]{1.2D, -1.2D, 1.8D, -1.8D}) {
            double bodyX = eyeX + look.getX() * along + rightX * side;
            double bodyY = eyeY + look.getY() * along;
            double bodyZ = eyeZ + look.getZ() * along + rightZ * side;
            double feetY = bodyY - 1.62D;
            if (trySpawnBait(bodyX, bodyY, feetY, bodyZ, now, 0.25D)) return;
        }
    }

    private boolean trySpawnBait(double bodyX, double bodyY, double bodyZ, double feetY, long now, double nearbyDistanceSq) {
        if (!isAir(bodyX, bodyY, bodyZ) || !isAir(bodyX, feetY, bodyZ) || !isAir(bodyX, feetY + 1.7D, bodyZ)) return false;
        if (hasNearbyEntity(bodyX, feetY + 0.9D, bodyZ, nearbyDistanceSq)) return false;

        int entityId = BAIT_IDS.getAndUpdate(value -> value >= 2_140_000_000 ? 2_100_000_000 : value + 1);
        String name = "B" + Long.toUnsignedString(ThreadLocalRandom.current().nextLong() & 0xFFFFFFFFL, 36);
        if (name.length() > 16) name = name.substring(0, 16);
        Bait created = new Bait(entityId, UUID.randomUUID(), name, bodyX, feetY, bodyZ, now);
        if (!sendSpawn(created)) return false;
        bait = created;
        if (debug) {
            ac.grim.grimac.utils.anticheat.LogUtil.info("[TriggerH] " + player.user.getName()
                    + " bait spawn id=" + entityId + " at " + String.format(Locale.ROOT, "%.2f %.2f %.2f", bodyX, feetY, bodyZ));
        }
        return true;
    }

    private boolean sendSpawn(Bait created) {
        Object nativePlayer = player.platformPlayer.getNative();
        if (nativePlayer == null) return false;
        UserProfile profile = new UserProfile(created.uuid, created.name);
        WrapperPlayServerPlayerInfo.PlayerData data = new WrapperPlayServerPlayerInfo.PlayerData(
                Component.text(created.name), profile, GameMode.CREATIVE, 0);
        boolean infoSent = false;
        try {
            PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer,
                    new WrapperPlayServerPlayerInfo(WrapperPlayServerPlayerInfo.Action.ADD_PLAYER, data));
            infoSent = true;
            PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer,
                    new WrapperPlayServerSpawnPlayer(created.entityId, created.uuid,
                            new Location(created.x, created.y, created.z, 0f, 0f)));
            List<EntityData<?>> meta = new ArrayList<>();
            meta.add(new EntityData(0, EntityDataTypes.BYTE, (byte) 0x20));
            PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer,
                    new WrapperPlayServerEntityMetadata(created.entityId, meta));
            return true;
        } catch (Exception exception) {
            if (infoSent) {
                try {
                    PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer,
                            new WrapperPlayServerDestroyEntities(created.entityId));
                    PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer,
                            new WrapperPlayServerPlayerInfo(WrapperPlayServerPlayerInfo.Action.REMOVE_PLAYER, data));
                } catch (Exception ignored) {
                }
            }
            return false;
        }
    }

    private void despawn() {
        Bait removed = bait;
        if (removed == null) return;
        bait = null;
        if (player.platformPlayer == null) return;
        Object nativePlayer = player.platformPlayer.getNative();
        if (nativePlayer == null) return;
        try {
            PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer,
                    new WrapperPlayServerDestroyEntities(removed.entityId));
            UserProfile profile = new UserProfile(removed.uuid, removed.name);
            WrapperPlayServerPlayerInfo.PlayerData data = new WrapperPlayServerPlayerInfo.PlayerData(
                    Component.text(removed.name), profile, GameMode.CREATIVE, 0);
            PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer,
                    new WrapperPlayServerPlayerInfo(WrapperPlayServerPlayerInfo.Action.REMOVE_PLAYER, data));
        } catch (Exception ignored) {
        }
    }

    private boolean isHoldingWeapon() {
        ItemStack held = player.inventory.getHeldItem();
        if (held == null) return false;
        ItemType type = held.getType();
        if (type == null) return false;
        return type.hasAttribute(ItemTypes.ItemAttribute.SWORD)
                || type.hasAttribute(ItemTypes.ItemAttribute.AXE)
                || type == ItemTypes.TRIDENT;
    }

    private boolean isHoldingCrystal() {
        ItemStack main = player.inventory.getHeldItem();
        ItemStack off = player.inventory.getOffHand();
        return (main != null && main.getType() == ItemTypes.END_CRYSTAL)
                || (off != null && off.getType() == ItemTypes.END_CRYSTAL);
    }

    private boolean hasRealTargetOnRay() {
        Vector3dm look = ReachUtils.getLook(player, player.yaw, player.pitch);
        double eyeX = player.x;
        double eyeY = player.y + player.getEyeHeight();
        double eyeZ = player.z;
        double reach = Math.max(3.0D, distance + 0.6D);
        Vector3d start = new Vector3d(eyeX, eyeY, eyeZ);
        Vector3d end = new Vector3d(eyeX + look.getX() * reach, eyeY + look.getY() * reach, eyeZ + look.getZ() * reach);

        for (PacketEntity entity : player.compensatedEntities.entityMap.values()) {
            if (entity == null || !entity.isLivingEntity || entity.isDead || !entity.canHit()) continue;
            UUID uuid = entity.getUuid();
            if (uuid != null && uuid.equals(player.uuid)) continue;
            SimpleCollisionBox box = entity.getPossibleCollisionBoxes();
            if (box == null || box.isNull()) continue;
            Pair<Vector3d, BlockFace> hit = ReachUtils.calculateIntercept(box, start, end);
            if (hit.first() != null) return true;
        }
        return false;
    }

    private boolean hasNearbyEntity(double x, double y, double z) {
        return hasNearbyEntity(x, y, z, 4.0D);
    }

    private boolean hasNearbyEntity(double x, double y, double z, double distanceSq) {
        for (PacketEntity entity : player.compensatedEntities.entityMap.values()) {
            if (entity == null || !entity.isLivingEntity || entity.isDead || !entity.canHit()) continue;
            UUID uuid = entity.getUuid();
            if (uuid != null && uuid.equals(player.uuid)) continue;
            SimpleCollisionBox box = entity.getPossibleCollisionBoxes();
            if (box == null || box.isNull()) continue;
            double dx = x - (box.minX + box.maxX) / 2.0D;
            double dy = y - (box.minY + box.maxY) / 2.0D;
            double dz = z - (box.minZ + box.maxZ) / 2.0D;
            if (dx * dx + dy * dy + dz * dz < distanceSq) return true;
        }
        return false;
    }

    private boolean isAir(double x, double y, double z) {
        WrappedBlockState state = player.compensatedWorld.getBlock(
                (int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
        return state != null && state.getType().isAir();
    }

    private static final class Bait {
        private final int entityId;
        private final UUID uuid;
        private final String name;
        private final double x;
        private final double y;
        private final double z;
        private final long spawnedAt;

        private Bait(int entityId, UUID uuid, String name, double x, double y, double z, long spawnedAt) {
            this.entityId = entityId;
            this.uuid = uuid;
            this.name = name;
            this.x = x;
            this.y = y;
            this.z = z;
            this.spawnedAt = spawnedAt;
        }
    }
}
