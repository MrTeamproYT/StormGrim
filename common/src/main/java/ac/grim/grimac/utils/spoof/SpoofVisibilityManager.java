package ac.grim.grimac.utils.spoof;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnPlayer;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockChange;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfo;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEquipment;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.TextureProperty;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.protocol.world.Location;
import java.util.ArrayList;
import java.util.List;


import net.kyori.adventure.text.Component;
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import com.github.retrooper.packetevents.util.Vector3i;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SpoofVisibilityManager {
    private static final Map<UUID, ViewerState> STATES = new ConcurrentHashMap<>();
    private static volatile boolean hidePlayers;
    private static volatile boolean keepNameTags = true;
    private static volatile boolean hideItems;
    private static volatile boolean hideContainers;
    private static volatile boolean fakePlayers;
    private static volatile boolean fakeCopyEquipment = true;
    private static volatile boolean fakeRandomNames = true;
    private static volatile String fakePlayerName = "StormGrim";
    private static volatile String[] fakePlayerNames = new String[]{"xVortex", "LemonCloud", "Mira_gg", "NovaPvP", "Kira_07", "Artemix", "SunRay", "D1mka", "V1per", "NekoCat"};
    private static volatile double revealRadius = 5.0;
    private static volatile double maxDistance = 48.0;

    private SpoofVisibilityManager() {
    }

    public static void reload(ConfigManager config) {
        hidePlayers = config.getBooleanElse("spoof.hide-players-behind-walls", false);
        keepNameTags = config.getBooleanElse("spoof.keep-player-nametags", true);
        hideItems = config.getBooleanElse("spoof.hide-items-behind-walls", false);
        hideContainers = config.getBooleanElse("spoof.hide-chests-behind-walls", false);
        fakePlayers = config.getBooleanElse("spoof.fake-players-behind-walls", false);
        fakeCopyEquipment = config.getBooleanElse("spoof.fake-players-copy-equipment", true);
        fakeRandomNames = config.getBooleanElse("spoof.fake-players-random-names", true);
        fakePlayerName = config.getStringElse("spoof.fake-player-name", "StormGrim");
        String namesRaw = config.getStringElse("spoof.fake-player-names", "xVortex,LemonCloud,Mira_gg,NovaPvP,Kira_07,Artemix,SunRay,D1mka,V1per,NekoCat");
        List<String> parsed = new ArrayList<>();
        for (String part : namesRaw.split(",")) {
            String v = part.trim();
            if (!v.isEmpty()) parsed.add(v);
        }
        if (!parsed.isEmpty()) fakePlayerNames = parsed.toArray(new String[0]);
        revealRadius = config.getDoubleElse("spoof.spoof-reveal-radius", 5.0);
        maxDistance = config.getDoubleElse("spoof.spoof-max-distance", 48.0);
        restoreOnlineStates();
    }

    private static void restoreOnlineStates() {
        try {
            if (GrimAPI.INSTANCE == null || GrimAPI.INSTANCE.getPlayerDataManager() == null) return;
            for (GrimPlayer viewer : GrimAPI.INSTANCE.getPlayerDataManager().getEntries()) {
                if (viewer == null || viewer.user == null) continue;
                UUID uuid = viewer.user.getUUID();
                ViewerState state = STATES.remove(uuid);
                if (state == null) continue;
                try {
                    state.restore(viewer);
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
    }

    public static boolean enabled() {
        return hidePlayers || hideItems || hideContainers || fakePlayers;
    }

    public static boolean hidePlayers() { return hidePlayers; }
    public static boolean keepNameTags() { return keepNameTags; }
    public static boolean hideItems() { return hideItems; }
    public static boolean hideContainers() { return hideContainers; }
    public static boolean fakePlayers() { return fakePlayers; }
    public static boolean fakeCopyEquipment() { return fakeCopyEquipment; }
    public static boolean fakeRandomNames() { return fakeRandomNames; }
    public static double revealRadius() { return revealRadius; }
    public static double maxDistance() { return maxDistance; }

    public static boolean shouldHideContainer(GrimPlayer viewer, Vector3i pos) {
        double dx = viewer.x - (pos.x + 0.5);
        double dy = (viewer.y + viewer.getEyeHeight()) - (pos.y + 0.5);
        double dz = viewer.z - (pos.z + 0.5);
        double distSq = dx * dx + dy * dy + dz * dz;
        double max = maxDistance();
        if (distSq > max * max) return false;
        double reveal = revealRadius();
        if (distSq < reveal * reveal) return false;
        return !isContainerVisibleStatic(viewer, pos);
    }

    private static boolean isContainerVisibleStatic(GrimPlayer viewer, Vector3i pos) {
        if (!hasExposedSideStatic(viewer, pos)) return false;
        return SpoofOcclusion.isPointVisible(viewer, new Vector3d(pos.x + 0.5, pos.y + 0.5, pos.z + 0.5), pos)
                || SpoofOcclusion.isPointVisible(viewer, new Vector3d(pos.x + 0.2, pos.y + 0.5, pos.z + 0.2), pos)
                || SpoofOcclusion.isPointVisible(viewer, new Vector3d(pos.x + 0.8, pos.y + 0.5, pos.z + 0.8), pos)
                || SpoofOcclusion.isPointVisible(viewer, new Vector3d(pos.x + 0.5, pos.y + 0.8, pos.z + 0.5), pos)
                || SpoofOcclusion.isPointVisible(viewer, new Vector3d(pos.x + 0.5, pos.y + 0.2, pos.z + 0.5), pos);
    }

    private static boolean hasExposedSideStatic(GrimPlayer viewer, Vector3i pos) {
        int[][] dirs = new int[][]{{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
        for (int[] d : dirs) {
            WrappedBlockState s = viewer.compensatedWorld.getBlock(pos.x + d[0], pos.y + d[1], pos.z + d[2]);
            if (s == null) return true;
            if (!SpoofOcclusion.isOccluding(s)) return true;
        }
        return false;
    }

    public static ViewerState state(User user) {
        return STATES.computeIfAbsent(user.getUUID(), k -> new ViewerState());
    }

    public static ViewerState get(User user) {
        return STATES.get(user.getUUID());
    }

    public static void forget(User user) {
        STATES.remove(user.getUUID());
    }

    public static void restore(User user) {
        ViewerState state = STATES.remove(user.getUUID());
        if (state == null) return;
        GrimPlayer viewer = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(user);
        if (viewer == null) return;
        state.restore(viewer);
    }

    public static void tick(GrimPlayer viewer) {
        if (!enabled()) return;
        ViewerState state = STATES.get(viewer.user.getUUID());
        if (state == null) {
            if (!hideContainers() && !fakePlayers()) return;
            state = state(viewer.user);
        }
        long now = System.currentTimeMillis();
        if (now - state.lastTickAt < 50L) return;
        state.lastTickAt = now;
        state.tick(viewer);
    }

    public static final class ViewerState {
        public final Set<Integer> hiddenEntities = ConcurrentHashMap.newKeySet();
        public final Map<Integer, EntitySnapshot> snapshots = new ConcurrentHashMap<>();
        public final Map<Vector3i, WrappedBlockState> hiddenContainers = new ConcurrentHashMap<>();
        public final Map<Integer, FakePlayer> fakePlayers = new ConcurrentHashMap<>();
        public long nextFakeSpawn;
        public long lastTickAt;

        public void restore(GrimPlayer viewer) {
            for (Integer id : hiddenEntities) {
                EntitySnapshot snap = snapshots.get(id);
                if (snap != null) reveal(viewer, snap);
            }
            hiddenEntities.clear();
            restoreContainers(viewer);
            Object nativePlayer = viewer.platformPlayer == null ? null : viewer.platformPlayer.getNative();
            if (nativePlayer != null) clearFakePlayers(nativePlayer); else fakePlayers.clear();
        }

        public void tick(GrimPlayer viewer) {
            for (Integer id : hiddenEntities.toArray(new Integer[0])) {
                EntitySnapshot snap = snapshots.get(id);
                if (snap == null) { hiddenEntities.remove(id); continue; }
                double dx = viewer.x - snap.x;
                double dy = (viewer.y + viewer.getEyeHeight()) - (snap.y + (snap.player ? 1.62 : 0.25));
                double dz = viewer.z - snap.z;
                double distSq = dx * dx + dy * dy + dz * dz;
                double max = maxDistance();
                if (distSq > max * max) continue;
                if (distSq < revealRadius() * revealRadius() || isNowVisible(viewer, snap)) {
                    hiddenEntities.remove(id);
                    reveal(viewer, snap);
                }
            }
            Object nativePlayer = viewer.platformPlayer == null ? null : viewer.platformPlayer.getNative();
            if (nativePlayer != null && (hidePlayers() || hideItems())) {
                int checked = 0;
                for (EntitySnapshot snap : snapshots.values()) {
                    if (++checked > 256) break;
                    if (snap == null || hiddenEntities.contains(snap.entityId)) continue;
                    if (snap.player && !hidePlayers()) continue;
                    if (!snap.player && !hideItems()) continue;
                    double dx = viewer.x - snap.x;
                    double dy = (viewer.y + viewer.getEyeHeight()) - (snap.y + (snap.player ? 1.62 : 0.25));
                    double dz = viewer.z - snap.z;
                    double distSq = dx * dx + dy * dy + dz * dz;
                    double maxDist = maxDistance();
                    if (distSq < revealRadius() * revealRadius() || distSq > maxDist * maxDist) continue;
                    if (isNowVisible(viewer, snap)) continue;
                    hiddenEntities.add(snap.entityId);
                    try {
                        PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer, new WrapperPlayServerDestroyEntities(snap.entityId));
                    } catch (Exception ignored) {
                    }
                }
            }
            tickTrackedEntities(viewer);
            tickContainers(viewer);
            tickFakePlayers(viewer);
        }

        private void tickTrackedEntities(GrimPlayer viewer) {
            if (!hidePlayers() && !hideItems()) return;
            Object nativePlayer = viewer.platformPlayer == null ? null : viewer.platformPlayer.getNative();
            if (nativePlayer == null) return;
            double max = maxDistance();
            double maxSq = max * max;
            int checked = 0;
            for (Map.Entry<Integer, ac.grim.grimac.utils.data.packetentity.PacketEntity> entry : viewer.compensatedEntities.entityMap.entrySet()) {
                if (++checked > 256) break;
                Integer entityId = entry.getKey();
                ac.grim.grimac.utils.data.packetentity.PacketEntity entity = entry.getValue();
                if (entityId == null || entity == null) continue;
                if (hiddenEntities.contains(entityId) || snapshots.containsKey(entityId)) continue;
                boolean isPlayer = entity.getType() == com.github.retrooper.packetevents.protocol.entity.type.EntityTypes.PLAYER;
                boolean isItem = entity.getType() == com.github.retrooper.packetevents.protocol.entity.type.EntityTypes.ITEM;
                if (isPlayer && !hidePlayers()) continue;
                if (isItem && !hideItems()) continue;
                if (!isPlayer && !isItem) continue;
                UUID uuid = entity.getUuid();
                if (isPlayer && uuid == null) continue;
                if (uuid != null && uuid.equals(viewer.user.getUUID())) continue;
                com.github.retrooper.packetevents.util.Vector3d pos = entity.trackedServerPosition.getPos();
                if (pos == null) continue;
                double dx = viewer.x - pos.x;
                double dy = (viewer.y + viewer.getEyeHeight()) - (pos.y + (isPlayer ? 1.62 : 0.25));
                double dz = viewer.z - pos.z;
                double distSq = dx * dx + dy * dy + dz * dz;
                if (distSq < revealRadius() * revealRadius() || distSq > maxSq) continue;
                if (isItem) {
                    continue;
                }
                EntitySnapshot snap = new EntitySnapshot(entityId, uuid, pos.x, pos.y, pos.z, true);
                boolean modern = viewer.getClientVersion().isNewerThanOrEquals(com.github.retrooper.packetevents.protocol.player.ClientVersion.V_1_19_3);
                if (modern) {
                    snap.spawnPacket = new WrapperPlayServerSpawnEntity(entityId, uuid, com.github.retrooper.packetevents.protocol.entity.type.EntityTypes.PLAYER,
                            new com.github.retrooper.packetevents.protocol.world.Location(pos.x, pos.y, pos.z, 0f, 0f), 0f, 0, null);
                } else {
                    snap.spawnPacket = new WrapperPlayServerSpawnPlayer(entityId, uuid, new com.github.retrooper.packetevents.protocol.world.Location(pos.x, pos.y, pos.z, 0f, 0f));
                }
                snapshots.put(entityId, snap);
                if (isNowVisible(viewer, snap)) continue;
                hiddenEntities.add(entityId);
                try {
                    PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer, new WrapperPlayServerDestroyEntities(entityId));
                } catch (Exception ignored) {
                }
            }
        }

        private int replacementBlockId(GrimPlayer viewer, int x, int y, int z) {
            int[][] dirs = new int[][]{{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
            for (int[] d : dirs) {
                WrappedBlockState s = viewer.compensatedWorld.getBlock(x + d[0], y + d[1], z + d[2]);
                if (s == null) continue;
                String n = String.valueOf(s.getType().getName()).toUpperCase(java.util.Locale.ROOT);
                if (n.contains("AIR") || n.contains("CHEST") || n.contains("SHULKER_BOX") || n.equals("BARREL") || n.endsWith("FURNACE") || n.equals("HOPPER") || n.equals("DISPENSER") || n.equals("DROPPER") || n.equals("BREWING_STAND") || n.equals("SMOKER") || n.equals("BLAST_FURNACE") || n.equals("CRAFTER") || n.equals("DECORATED_POT") || n.equals("CHISELED_BOOKSHELF") || n.equals("JUKEBOX") || n.equals("LECTERN") || n.equals("SPAWNER") || n.equals("TRIAL_SPAWNER") || n.equals("VAULT")) continue;
                return s.getGlobalId();
            }
            return 0;
        }

        private void tickContainers(GrimPlayer viewer) {
            Object nativePlayer = viewer.platformPlayer == null ? null : viewer.platformPlayer.getNative();
            if (nativePlayer == null) return;
            for (Map.Entry<Vector3i, WrappedBlockState> entry : hiddenContainers.entrySet().toArray(new Map.Entry[0])) {
                Vector3i pos = entry.getKey();
                double dx = viewer.x - (pos.x + 0.5);
                double dy = (viewer.y + viewer.getEyeHeight()) - (pos.y + 0.5);
                double dz = viewer.z - (pos.z + 0.5);
                double distSq = dx * dx + dy * dy + dz * dz;
                double max = maxDistance();
                if (distSq > max * max) continue;
                if (isContainerVisible(viewer, pos)) {
                    hiddenContainers.remove(pos);
                    try {
                        PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer, new WrapperPlayServerBlockChange(pos, entry.getValue().getGlobalId()));
                    } catch (Exception ignored) {
                    }
                }
            }
            if (!hideContainers()) return;
            int baseX = (int) Math.floor(viewer.x);
            int baseY = (int) Math.floor(viewer.y + viewer.getEyeHeight());
            int baseZ = (int) Math.floor(viewer.z);
            int r = Math.min(24, (int) Math.ceil(maxDistance()));
            int checked = 0;
            for (int dist = 0; dist <= r; dist++) {
                for (int x = baseX - dist; x <= baseX + dist; x++) {
                    for (int z = baseZ - dist; z <= baseZ + dist; z++) {
                        if (Math.abs(x - baseX) != dist && Math.abs(z - baseZ) != dist) continue;
                        for (int y = Math.max(0, baseY - 16); y <= Math.min(255, baseY + 16); y++) {
                            if (++checked > 6000) return;
                            Vector3i pos = new Vector3i(x, y, z);
                            if (hiddenContainers.containsKey(pos)) continue;
                            WrappedBlockState state = viewer.compensatedWorld.getBlock(x, y, z);
                            if (state == null) continue;
                            String name = state.getType().getName().toString().toUpperCase(java.util.Locale.ROOT);
                            if (!isContainerType(name)) continue;
                            if (!shouldHideContainer(viewer, pos)) continue;
                            hiddenContainers.put(pos, state);
                            try {
                                PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer, new WrapperPlayServerBlockChange(pos, replacementBlockId(viewer, x, y, z)));
                            } catch (Exception ignored) {
                            }
                        }
                    }
                }
            }
        }

        private boolean isContainerType(String name) {
            return name.contains("CHEST") || name.contains("SHULKER_BOX") || name.equals("BARREL")
                    || name.endsWith("FURNACE") || name.equals("HOPPER") || name.equals("DISPENSER")
                    || name.equals("DROPPER") || name.equals("BREWING_STAND") || name.equals("SMOKER")
                    || name.equals("BLAST_FURNACE") || name.equals("CRAFTER") || name.equals("DECORATED_POT")
                    || name.equals("CHISELED_BOOKSHELF") || name.equals("JUKEBOX") || name.equals("LECTERN")
                    || name.equals("SPAWNER") || name.equals("TRIAL_SPAWNER") || name.equals("VAULT")
                    || name.equals("STRUCTURE_BLOCK") || name.equals("JIGSAW");
        }

        private boolean isContainerVisible(GrimPlayer viewer, Vector3i pos) {
            if (!hasExposedSide(viewer, pos)) return false;
            return SpoofOcclusion.isPointVisible(viewer, new Vector3d(pos.x + 0.5, pos.y + 0.5, pos.z + 0.5), pos)
                    || SpoofOcclusion.isPointVisible(viewer, new Vector3d(pos.x + 0.2, pos.y + 0.5, pos.z + 0.2), pos)
                    || SpoofOcclusion.isPointVisible(viewer, new Vector3d(pos.x + 0.8, pos.y + 0.5, pos.z + 0.8), pos)
                    || SpoofOcclusion.isPointVisible(viewer, new Vector3d(pos.x + 0.5, pos.y + 0.8, pos.z + 0.5), pos)
                    || SpoofOcclusion.isPointVisible(viewer, new Vector3d(pos.x + 0.5, pos.y + 0.2, pos.z + 0.5), pos);
        }

        private boolean hasExposedSide(GrimPlayer viewer, Vector3i pos) {
            int[][] dirs = new int[][]{{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
            for (int[] d : dirs) {
                WrappedBlockState s = viewer.compensatedWorld.getBlock(pos.x + d[0], pos.y + d[1], pos.z + d[2]);
                if (s == null) return true;
                if (!SpoofOcclusion.isOccluding(s)) return true;
            }
            return false;
        }

        private void restoreContainers(GrimPlayer viewer) {
            if (hiddenContainers.isEmpty()) return;
            Object nativePlayer = viewer.platformPlayer == null ? null : viewer.platformPlayer.getNative();
            if (nativePlayer == null) { hiddenContainers.clear(); return; }
            for (Map.Entry<Vector3i, WrappedBlockState> entry : hiddenContainers.entrySet()) {
                try {
                    PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer, new WrapperPlayServerBlockChange(entry.getKey(), entry.getValue().getGlobalId()));
                } catch (Exception ignored) {
                }
            }
            hiddenContainers.clear();
        }

        private void tickFakePlayers(GrimPlayer viewer) {
            Object nativePlayer = viewer.platformPlayer == null ? null : viewer.platformPlayer.getNative();
            if (nativePlayer == null) return;
            if (!fakePlayers()) {
                clearFakePlayers(nativePlayer);
                return;
            }
            long now = System.currentTimeMillis();
            for (FakePlayer fake : fakePlayers.values().toArray(new FakePlayer[0])) {
                double dx = viewer.x - fake.x;
                double dy = (viewer.y + viewer.getEyeHeight()) - (fake.y + 1.62);
                double dz = viewer.z - fake.z;
                double distSq = dx * dx + dy * dy + dz * dz;
                double reveal = revealRadius();
                if (distSq < reveal * reveal || isFakeVisible(viewer, fake) || now - fake.createdAt > 25000L) {
                    despawnFake(nativePlayer, fake);
                    fakePlayers.remove(fake.entityId);
                    nextFakeSpawn = Math.min(nextFakeSpawn, now + 2000L);
                }
            }
            if (fakePlayers.size() >= 2 || now < nextFakeSpawn) return;
            nextFakeSpawn = now + 8000L;
            trySpawnFake(viewer, nativePlayer);
        }

        private boolean isFakeVisible(GrimPlayer viewer, FakePlayer fake) {
            ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox body = new ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox(fake.x - 0.3, fake.y, fake.z - 0.3, fake.x + 0.3, fake.y + 1.8, fake.z + 0.3);
            ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox nameTag = new ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox(fake.x - 0.35, fake.y + 1.8, fake.z - 0.35, fake.x + 0.35, fake.y + 2.35, fake.z + 0.35);
            return SpoofOcclusion.isVisible(viewer, body, nameTag, keepNameTags());
        }

        private void trySpawnFake(GrimPlayer viewer, Object nativePlayer) {
            int baseX = (int) Math.floor(viewer.x);
            int baseY = (int) Math.floor(viewer.y);
            int baseZ = (int) Math.floor(viewer.z);
            java.util.concurrent.ThreadLocalRandom r = java.util.concurrent.ThreadLocalRandom.current();
            for (int i = 0; i < 24; i++) {
                int ox = r.nextInt(-24, 25);
                int oz = r.nextInt(-24, 25);
                int oy = r.nextInt(-10, 11);
                if (i < 6) oy = -2 - r.nextInt(8);
                if (i >= 6 && i < 10) oy = 3 + r.nextInt(8);
                if (i >= 10 && i < 14) { ox = (r.nextBoolean() ? 1 : -1) * (10 + r.nextInt(12)); oz = (r.nextBoolean() ? 1 : -1) * (10 + r.nextInt(12)); }
                double x = baseX + ox + 0.5;
                double y = Math.max(1, Math.min(250, baseY + oy));
                double z = baseZ + oz + 0.5;
                double dx = viewer.x - x;
                double dy = (viewer.y + viewer.getEyeHeight()) - (y + 1.62);
                double dz = viewer.z - z;
                double distSq = dx * dx + dy * dy + dz * dz;
                double max = maxDistance();
                if (distSq < 16 || distSq > max * max) continue;
                WrappedBlockState feet = viewer.compensatedWorld.getBlock((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
                WrappedBlockState head = viewer.compensatedWorld.getBlock((int) Math.floor(x), (int) Math.floor(y + 1), (int) Math.floor(z));
                WrappedBlockState below = viewer.compensatedWorld.getBlock((int) Math.floor(x), (int) Math.floor(y - 1), (int) Math.floor(z));
                if (feet == null || head == null || below == null) continue;
                if (feet.getType().isBlocking() || head.getType().isBlocking()) continue;
                String fn = String.valueOf(feet.getType().getName()).toUpperCase(java.util.Locale.ROOT);
                String hn = String.valueOf(head.getType().getName()).toUpperCase(java.util.Locale.ROOT);
                String bn = String.valueOf(below.getType().getName()).toUpperCase(java.util.Locale.ROOT);
                if (fn.contains("WATER") || fn.contains("LAVA") || hn.contains("WATER") || hn.contains("LAVA")) continue;
                if (bn.contains("WATER") || bn.contains("LAVA") || bn.contains("AIR") || bn.contains("SIGN") || bn.contains("TORCH")) continue;
                FakePlayer fake = new FakePlayer(2_000_000_000 - Math.abs(r.nextInt(1_000_000)), UUID.randomUUID(), x, y, z, randomName());
                if (!isFakeVisible(viewer, fake)) {
                    spawnFake(viewer, nativePlayer, fake);
                    fakePlayers.put(fake.entityId, fake);
                    return;
                }
            }
            nextFakeSpawn = System.currentTimeMillis() + 3000L;
        }

        private String randomName() {
            if (!fakeRandomNames) return fakePlayerName;
            String[] names = fakePlayerNames;
            if (names == null || names.length == 0) return fakePlayerName;
            return names[java.util.concurrent.ThreadLocalRandom.current().nextInt(names.length)];
        }

        private void spawnFake(GrimPlayer viewer, Object nativePlayer, FakePlayer fake) {
            try {
                UserProfile profile = new UserProfile(fake.uuid, fake.name);
                boolean modernInfo = viewer.getClientVersion().isNewerThanOrEquals(com.github.retrooper.packetevents.protocol.player.ClientVersion.V_1_19_3);
                boolean modernSpawn = viewer.getClientVersion().isNewerThanOrEquals(com.github.retrooper.packetevents.protocol.player.ClientVersion.V_1_20_2);
                if (modernInfo) {
                    com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.PlayerInfo info =
                            new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.PlayerInfo(
                                    profile, false, 0, GameMode.SURVIVAL, Component.text(fake.name), null);
                    PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer,
                            new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate(
                                    java.util.EnumSet.of(
                                            com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.Action.ADD_PLAYER,
                                            com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_LISTED,
                                            com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_LATENCY,
                                            com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_GAME_MODE,
                                            com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_DISPLAY_NAME),
                                    info));
                } else {
                    WrapperPlayServerPlayerInfo.PlayerData data = new WrapperPlayServerPlayerInfo.PlayerData(Component.text(fake.name), profile, GameMode.SURVIVAL, 0);
                    WrapperPlayServerPlayerInfo add = new WrapperPlayServerPlayerInfo(WrapperPlayServerPlayerInfo.Action.ADD_PLAYER, data);
                    PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer, add);
                }
                if (modernSpawn) {
                    WrapperPlayServerSpawnEntity spawn = new WrapperPlayServerSpawnEntity(fake.entityId, fake.uuid, com.github.retrooper.packetevents.protocol.entity.type.EntityTypes.PLAYER, new Location(fake.x, fake.y, fake.z, 0f, 0f), 0f, 0, null);
                    PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer, spawn);
                } else {
                    WrapperPlayServerSpawnPlayer spawn = new WrapperPlayServerSpawnPlayer(fake.entityId, fake.uuid, new Location(fake.x, fake.y, fake.z, 0f, 0f));
                    PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer, spawn);
                }
                List<EntityData<?>> meta = new ArrayList<>();
                meta.add(new EntityData(0, EntityDataTypes.BYTE, (byte) 0x00));
                PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer, new WrapperPlayServerEntityMetadata(fake.entityId, meta));
                if (fakeCopyEquipment() && viewer.inventory != null) {
                    try {
                        List<com.github.retrooper.packetevents.protocol.player.Equipment> eq = new ArrayList<>();
                        eq.add(new com.github.retrooper.packetevents.protocol.player.Equipment(com.github.retrooper.packetevents.protocol.player.EquipmentSlot.HELMET, viewer.inventory.getHelmet()));
                        eq.add(new com.github.retrooper.packetevents.protocol.player.Equipment(com.github.retrooper.packetevents.protocol.player.EquipmentSlot.CHEST_PLATE, viewer.inventory.getChestplate()));
                        eq.add(new com.github.retrooper.packetevents.protocol.player.Equipment(com.github.retrooper.packetevents.protocol.player.EquipmentSlot.LEGGINGS, viewer.inventory.getLeggings()));
                        eq.add(new com.github.retrooper.packetevents.protocol.player.Equipment(com.github.retrooper.packetevents.protocol.player.EquipmentSlot.BOOTS, viewer.inventory.getBoots()));
                        eq.add(new com.github.retrooper.packetevents.protocol.player.Equipment(com.github.retrooper.packetevents.protocol.player.EquipmentSlot.MAIN_HAND, viewer.inventory.getHeldItem()));
                        PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer, new WrapperPlayServerEntityEquipment(fake.entityId, eq));
                    } catch (Exception ignored) {
                    }
                }
            } catch (Exception ignored) {
            }
        }

        private void despawnFake(Object nativePlayer, FakePlayer fake) {
            try {
                PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer, new WrapperPlayServerDestroyEntities(fake.entityId));
            } catch (Exception ignored) {
            }
            try {
                boolean modern = false;
                try {
                    User user = PacketEvents.getAPI().getPlayerManager().getUser(nativePlayer);
                    modern = user != null && user.getClientVersion().isNewerThanOrEquals(com.github.retrooper.packetevents.protocol.player.ClientVersion.V_1_19_3);
                } catch (Exception ignored) {
                }
                if (modern) {
                    PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer, new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoRemove(fake.uuid));
                } else {
                    UserProfile profile = new UserProfile(fake.uuid, fake.name);
                    WrapperPlayServerPlayerInfo.PlayerData data = new WrapperPlayServerPlayerInfo.PlayerData(Component.text(fake.name), profile, GameMode.CREATIVE, 0);
                    PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer, new WrapperPlayServerPlayerInfo(WrapperPlayServerPlayerInfo.Action.REMOVE_PLAYER, data));
                }
            } catch (Exception ignored) {
            }
        }
        private void clearFakePlayers(Object nativePlayer) {
            if (fakePlayers.isEmpty()) return;
            for (FakePlayer fake : fakePlayers.values().toArray(new FakePlayer[0])) {
                despawnFake(nativePlayer, fake);
            }
            fakePlayers.clear();
        }

        private boolean isNowVisible(GrimPlayer viewer, EntitySnapshot snap) {
            if (snap.player) {
                if (!hidePlayers()) return true;
            } else {
                if (!hideItems()) return true;
            }
            ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox body;
            ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox nameTag = null;
            if (snap.player) {
                body = new ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox(snap.x - 0.3, snap.y, snap.z - 0.3, snap.x + 0.3, snap.y + 1.8, snap.z + 0.3);
                nameTag = new ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox(snap.x - 0.35, snap.y + 1.8, snap.z - 0.35, snap.x + 0.35, snap.y + 2.35, snap.z + 0.35);
            } else {
                body = new ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox(snap.x - 0.125, snap.y, snap.z - 0.125, snap.x + 0.125, snap.y + 0.25, snap.z + 0.125);
            }
            return SpoofOcclusion.isVisible(viewer, body, nameTag, snap.player && keepNameTags());
        }

        private void reveal(GrimPlayer viewer, EntitySnapshot snap) {
            try {
                Object nativePlayer = viewer.platformPlayer == null ? null : viewer.platformPlayer.getNative();
                if (nativePlayer == null) return;
                if (snap.spawnPacket instanceof WrapperPlayServerSpawnPlayer) {
                    WrapperPlayServerSpawnPlayer spawn = (WrapperPlayServerSpawnPlayer) snap.spawnPacket;
                    spawn.setPosition(new com.github.retrooper.packetevents.util.Vector3d(snap.x, snap.y, snap.z));
                    spawn.setYaw(snap.yaw);
                    spawn.setPitch(snap.pitch);
                    PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer, spawn);
                    PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer,
                            new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityHeadLook(snap.entityId, snap.headYaw));
                    PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer,
                            new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport(snap.entityId, new com.github.retrooper.packetevents.util.Vector3d(snap.x, snap.y, snap.z), snap.yaw, snap.pitch, false));
                } else if (snap.spawnPacket instanceof WrapperPlayServerSpawnEntity) {
                    WrapperPlayServerSpawnEntity spawn = (WrapperPlayServerSpawnEntity) snap.spawnPacket;
                    spawn.setPosition(new com.github.retrooper.packetevents.util.Vector3d(snap.x, snap.y, snap.z));
                    PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer, spawn);
                    PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer,
                            new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport(snap.entityId, new com.github.retrooper.packetevents.util.Vector3d(snap.x, snap.y, snap.z), snap.yaw, snap.pitch, false));
                }
                if (snap.metadata != null) {
                    PacketEvents.getAPI().getPlayerManager().sendPacketSilently(nativePlayer, snap.metadata);
                }
            } catch (Exception ignored) {
            }
        }
    }

    public static final class EntitySnapshot {
        public final int entityId;
        public final UUID uuid;
        public volatile double x;
        public volatile double y;
        public volatile double z;
        public volatile float yaw;
        public volatile float pitch;
        public volatile float headYaw;
        public final boolean player;
        public volatile Object spawnPacket;
        public volatile com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata metadata;

        public EntitySnapshot(int entityId, UUID uuid, double x, double y, double z, boolean player) {
            this.entityId = entityId;
            this.uuid = uuid;
            this.x = x;
            this.y = y;
            this.z = z;
            this.player = player;
        }
    }

    public static final class FakePlayer {
        public final int entityId;
        public final UUID uuid;
        public final double x;
        public final double y;
        public final double z;
        public final String name;
        public final long createdAt;
        public FakePlayer(int entityId, UUID uuid, double x, double y, double z, String name) {
            this.entityId = entityId;
            this.uuid = uuid;
            this.x = x;
            this.y = y;
            this.z = z;
            this.name = name;
            this.createdAt = System.currentTimeMillis();
        }
    }
}
