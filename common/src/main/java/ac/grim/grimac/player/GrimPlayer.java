package ac.grim.grimac.player;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.AbstractCheck;
import ac.grim.grimac.api.GrimUser;
import ac.grim.grimac.api.PacketWorld;
import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.api.handler.ResyncHandler;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.impl.aim.processor.AimProcessor;
import ac.grim.grimac.checks.impl.misc.ClientBrand;
import ac.grim.grimac.checks.impl.misc.TransactionOrder;
import ac.grim.grimac.checks.impl.packetorder.PacketOrderProcessor;
import ac.grim.grimac.events.packets.CheckManagerListener;
import ac.grim.grimac.events.packets.PacketEntityReplication;
import ac.grim.grimac.events.packets.PacketInfoSpoof;
import ac.grim.grimac.manager.*;
import ac.grim.grimac.manager.player.features.FeatureManagerImpl;
import ac.grim.grimac.manager.player.handlers.DefaultResyncHandler;
import ac.grim.grimac.manager.player.handlers.NoOpResyncHandler;
import ac.grim.grimac.platform.api.player.PlatformPlayer;
import ac.grim.grimac.predictionengine.EntityFluidInteraction;
import ac.grim.grimac.predictionengine.MovementCheckRunner;
import ac.grim.grimac.predictionengine.PointThreeEstimator;
import ac.grim.grimac.predictionengine.UncertaintyHandler;
import ac.grim.grimac.manager.AttackCooldownHandler;
import ac.grim.grimac.predictionengine.blockeffects.CompensatedGeysers;
import ac.grim.grimac.predictionengine.blockeffects.PotentSulfurGeyser;
import ac.grim.grimac.predictionengine.predictions.PredictionEngine;
import ac.grim.grimac.utils.anticheat.LogUtil;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import ac.grim.grimac.utils.anticheat.update.BlockBreak;
import ac.grim.grimac.utils.change.PlayerBlockHistory;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
import ac.grim.grimac.utils.data.*;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import ac.grim.grimac.utils.data.packetentity.PacketEntityHappyGhast;
import ac.grim.grimac.utils.data.packetentity.PacketEntityNautilus;
import ac.grim.grimac.utils.data.packetentity.PacketEntitySelf;
import ac.grim.grimac.utils.data.tags.SyncedTags;
import ac.grim.grimac.utils.enums.FluidTag;
import ac.grim.grimac.utils.enums.Pose;
import ac.grim.grimac.utils.latency.*;
import ac.grim.grimac.utils.math.GrimMath;
import ac.grim.grimac.utils.math.Location;
import ac.grim.grimac.utils.math.TrigHandler;
import ac.grim.grimac.utils.math.Vector3dm;
import ac.grim.grimac.utils.nmsutil.ReachUtils;
import ac.grim.grimac.utils.nmsutil.BlockProperties;
import ac.grim.grimac.utils.nmsutil.Collisions;
import ac.grim.grimac.utils.nmsutil.GetBoundingBox;
import ac.grim.grimac.utils.nmsutil.Materials;
import ac.grim.grimac.utils.nmsutil.StuckSpeed;
import ac.grim.grimac.utils.viaversion.ViaVersionUtil;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.netty.channel.ChannelHelper;
import com.github.retrooper.packetevents.protocol.ConnectionState;
import com.github.retrooper.packetevents.protocol.attribute.Attributes;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemEquippable;
import com.github.retrooper.packetevents.protocol.entity.EntityPositionData;
import com.github.retrooper.packetevents.protocol.entity.type.EntityType;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.EquipmentSlot;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.world.BlockFace;
import com.github.retrooper.packetevents.protocol.world.dimension.DimensionType;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.*;
import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.protocol.Protocol;
import com.viaversion.viaversion.api.protocol.ProtocolPathEntry;
import com.viaversion.viaversion.api.protocol.packet.PacketTracker;
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import io.github.retrooper.packetevents.adventure.serializer.legacy.LegacyComponentSerializer;
import io.netty.channel.Channel;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.objects.Object2DoubleArrayMap;
import it.unimi.dsi.fastutil.objects.Object2DoubleMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import lombok.Getter;
import lombok.Setter;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;





public class GrimPlayer implements GrimUser {
    public final @NotNull User user;
    public final @NotNull UUID uuid;
    public int entityID;
    public @MonotonicNonNull PlatformPlayer platformPlayer;



    public final @NotNull Queue<@NotNull ShortToLongPair> transactionsSent = new ConcurrentLinkedQueue<>();
    public final @NotNull Set<@NotNull Short> didWeSendThatTrans = ConcurrentHashMap.newKeySet();
    private final @NotNull AtomicInteger transactionIDCounter = new AtomicInteger(0);
    public final @NotNull AtomicInteger lastTransactionSent = new AtomicInteger(0);
    public final @NotNull AtomicInteger lastTransactionReceived = new AtomicInteger(0);


    public final @NotNull CheckManager checkManager;
    public final @NotNull AttackCooldownHandler attackCooldown;
    public final @NotNull PunishmentManager punishmentManager;
    public final @NotNull MovementCheckRunner movementCheckRunner;
    public final @NotNull SyncedTags tagManager;

    public @NotNull Vector3dm clientVelocity = new Vector3dm();
    private @MonotonicNonNull PacketTracker viaPacketTracker;
    public final @NotNull PacketOrderProcessor packetOrderProcessor = new PacketOrderProcessor(this);
    private long transactionPing;
    public long lastTransSent;
    public long lastTransReceived;
    public volatile long lastFlagTime;
    private final java.util.ArrayDeque<Long> holoFlags = new java.util.ArrayDeque<>();
    private boolean flagDropEnabled;
    private double flagDropVelocity = 0.35D;
    private long flagDropCooldownMs = 1000L;
    private long lastFlagDropAt;
    private long playerClockAtLeast = System.nanoTime();
    public double lastWasClimbing;
    public boolean canSwimHop;
    public int riptideSpinAttackTicks;
    public int powderSnowFrozenTicks;
    public boolean hasGravity = true;
    public final long joinTime = System.currentTimeMillis();
    public volatile boolean joinGameReceived;
    public boolean playerEntityHasGravity = true;
    public @NotNull VectorData predictedVelocity = new VectorData(new Vector3dm(), VectorData.VectorType.Normal);
    public @NotNull Vector3dm actualMovement = new Vector3dm();
    public @NotNull IndexedVector3d stuckSpeedMultiplier = StuckSpeed.NONE;
    public @NotNull IndexedVector3d lastStuckSpeedMultiplier = StuckSpeed.NONE;
    public final @NotNull UncertaintyHandler uncertaintyHandler;
    public double gravity;
    public float friction;
    public double speed;
    public final @NotNull Vector3dm filterMojangStupidityOnMojangStupidity = new Vector3dm();
    public double x;
    public double y;
    public double z;
    public double lastX;
    public double lastY;
    public double lastZ;

    public float yaw;
    public float pitch;
    public float lastYaw;
    public float lastPitch;
    public boolean onGround;
    public boolean lastOnGround;
    public boolean isSneaking;
    public boolean wasSneaking;
    public boolean isSprinting;
    public boolean lastSprinting;


    public boolean lastSprintingForSpeed;
    public boolean isFlying;
    public boolean canFly;
    public boolean wasFlying;
    public boolean flyingPredictionEnabled = true;
    public double flyingPredictionTolerance = 0.05;
    public boolean isSwimming;
    public boolean wasSwimming;
    public boolean isClimbing;
    public boolean isGliding;
    public boolean wasGliding;
    public volatile long elytraBlockedUntil;
    public volatile long inventoryInteractionBlockedUntil;
    public volatile long inventoryCloseTransaction = Long.MAX_VALUE;
    public volatile long inventoryCloseTransactionSentAt;
    public volatile int inventoryClosePacketsToSkip;
    public volatile long inventoryMovementBlockedUntil;
    public long inventoryBlockMs = 2000L;
    public long lastItemReleaseTimestamp = -1L;
    public int lastItemReleaseTick = Integer.MIN_VALUE;
    public boolean inventoryDebug;

    public void blockInventoryInteractions() {
        long until = System.currentTimeMillis() + Math.max(0L, inventoryBlockMs);
        inventoryInteractionBlockedUntil = until;
        inventoryMovementBlockedUntil = until;
    }

    public void dropTotemsFromHands() {
        GrimAPI.INSTANCE.getScheduler().getEntityScheduler().run(platformPlayer, GrimAPI.INSTANCE.getGrimPlugin(), () -> {
            try {
                Object nativePlayer = platformPlayer == null ? null : platformPlayer.getNative();
                if (nativePlayer == null) return;
                Class<?> craftPlayerClass = nativePlayer.getClass();
                Object inventory = craftPlayerClass.getMethod("getInventory").invoke(nativePlayer);
                if (inventory == null) return;
                Class<?> itemStackClass = null;
                Object main = inventory.getClass().getMethod("getItemInMainHand").invoke(inventory);
                Object off = inventory.getClass().getMethod("getItemInOffHand").invoke(inventory);
                java.util.List<Object> toDrop = new java.util.ArrayList<>();
                if (main != null) {
                    itemStackClass = main.getClass();
                    Object type = main.getClass().getMethod("getType").invoke(main);
                    if (type != null && "TOTEM_OF_UNDYING".equals(String.valueOf(type))) {
                        inventory.getClass().getMethod("setItemInMainHand", itemStackClass).invoke(inventory, new Object[]{null});
                        toDrop.add(main);
                    }
                }
                if (off != null) {
                    if (itemStackClass == null) itemStackClass = off.getClass();
                    Object type = off.getClass().getMethod("getType").invoke(off);
                    if (type != null && "TOTEM_OF_UNDYING".equals(String.valueOf(type))) {
                        inventory.getClass().getMethod("setItemInOffHand", itemStackClass).invoke(inventory, new Object[]{null});
                        toDrop.add(off);
                    }
                }
                if (toDrop.isEmpty()) return;
                Object world = craftPlayerClass.getMethod("getWorld").invoke(nativePlayer);
                Object loc = craftPlayerClass.getMethod("getEyeLocation").invoke(nativePlayer);
                Object direction = loc.getClass().getMethod("getDirection").invoke(loc);
                Object normalized = direction.getClass().getMethod("normalize").invoke(direction);
                Object multiplied = normalized.getClass().getMethod("multiply", double.class).invoke(normalized, 0.35D);
                for (Object stack : toDrop) {
                    Object drop = world.getClass().getMethod("dropItemNaturally", loc.getClass(), itemStackClass).invoke(world, loc, stack);
                    if (drop != null) {
                        try {
                            drop.getClass().getMethod("setVelocity", multiplied.getClass()).invoke(drop, multiplied);
                        } catch (Exception ignored) {
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }, null);
    }

    public void dropHeldItemInLookDirection(double speed) {
        GrimAPI.INSTANCE.getScheduler().getEntityScheduler().run(platformPlayer, GrimAPI.INSTANCE.getGrimPlugin(), () -> {
            try {
                Object nativePlayer = platformPlayer == null ? null : platformPlayer.getNative();
                if (nativePlayer == null) return;
                Object inventory = invokeReflectively(nativePlayer, "getInventory");
                if (inventory == null) return;
                Object held = null;
                boolean mainHand = true;
                try {
                    held = invokeReflectively(inventory, "getItemInMainHand");
                } catch (NoSuchMethodException e) {
                    held = invokeReflectively(inventory, "getItemInHand");
                }
                if (!hasItem(held)) {
                    try {
                        held = invokeReflectively(inventory, "getItemInOffHand");
                        mainHand = false;
                    } catch (NoSuchMethodException e) {
                        held = null;
                    }
                }
                if (!hasItem(held)) return;
                if (mainHand) {
                    try {
                        invokeReflectively(inventory, "setItemInMainHand", (Object) null);
                    } catch (NoSuchMethodException e) {
                        invokeReflectively(inventory, "setItemInHand", (Object) null);
                    }
                } else {
                    invokeReflectively(inventory, "setItemInOffHand", (Object) null);
                }
                Object world = invokeReflectively(nativePlayer, "getWorld");
                Object loc = invokeReflectively(nativePlayer, "getEyeLocation");
                Object direction = invokeReflectively(loc, "getDirection");
                Object normalized = invokeReflectively(direction, "normalize");
                Object velocity = invokeReflectively(normalized, "multiply", speed);
                Object drop = invokeReflectively(world, "dropItem", loc, held);
                if (drop != null) {
                    try {
                        invokeReflectively(drop, "setVelocity", velocity);
                    } catch (Exception ignored) {
                    }
                }
            } catch (Throwable ignored) {
            }
        }, null);
    }

    private static Object invokeReflectively(Object target, String name, Object... args) throws Exception {
        Class<?>[] actualTypes = new Class<?>[args.length];
        for (int i = 0; i < args.length; i++) {
            actualTypes[i] = args[i] == null ? null : args[i].getClass();
        }
        for (java.lang.reflect.Method method : target.getClass().getMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != args.length) continue;
            Class<?>[] parameterTypes = method.getParameterTypes();
            boolean matches = true;
            for (int i = 0; i < parameterTypes.length; i++) {
                if (args[i] == null) {
                    if (parameterTypes[i].isPrimitive()) {
                        matches = false;
                        break;
                    }
                } else if (!matchesType(parameterTypes[i], actualTypes[i])) {
                    matches = false;
                    break;
                }
            }
            if (matches) return method.invoke(target, args);
        }
        throw new NoSuchMethodException(name);
    }

    private static boolean matchesType(Class<?> parameterType, Class<?> argumentType) {
        if (argumentType == null) return !parameterType.isPrimitive();
        if (parameterType.isAssignableFrom(argumentType)) return true;
        if (!parameterType.isPrimitive()) return false;
        if (parameterType == double.class) return argumentType == Double.class;
        if (parameterType == float.class) return argumentType == Float.class;
        if (parameterType == int.class) return argumentType == Integer.class;
        if (parameterType == long.class) return argumentType == Long.class;
        if (parameterType == boolean.class) return argumentType == Boolean.class;
        return false;
    }

    private static boolean hasItem(Object stack) {
        if (stack == null) return false;
        try {
            Object amount = invokeReflectively(stack, "getAmount");
            return !(amount instanceof Number) || ((Number) amount).intValue() > 0;
        } catch (Throwable ignored) {
            return true;
        }
    }

    public void dropHeldEndCrystals() {
        GrimAPI.INSTANCE.getScheduler().getEntityScheduler().run(platformPlayer, GrimAPI.INSTANCE.getGrimPlugin(), () -> {
            try {
                Object nativePlayer = platformPlayer == null ? null : platformPlayer.getNative();
                if (nativePlayer == null) return;
                Class<?> craftPlayerClass = nativePlayer.getClass();
                Object inventory = craftPlayerClass.getMethod("getInventory").invoke(nativePlayer);
                if (inventory == null) return;
                Class<?> itemStackClass = null;
                Object main = inventory.getClass().getMethod("getItemInMainHand").invoke(inventory);
                Object off = inventory.getClass().getMethod("getItemInOffHand").invoke(inventory);
                java.util.List<Object> toDrop = new java.util.ArrayList<>();
                if (main != null) {
                    itemStackClass = main.getClass();
                    Object type = main.getClass().getMethod("getType").invoke(main);
                    if (type != null && "END_CRYSTAL".equals(String.valueOf(type))) {
                        inventory.getClass().getMethod("setItemInMainHand", itemStackClass).invoke(inventory, new Object[]{null});
                        toDrop.add(main);
                    }
                }
                if (off != null) {
                    if (itemStackClass == null) itemStackClass = off.getClass();
                    Object type = off.getClass().getMethod("getType").invoke(off);
                    if (type != null && "END_CRYSTAL".equals(String.valueOf(type))) {
                        inventory.getClass().getMethod("setItemInOffHand", itemStackClass).invoke(inventory, new Object[]{null});
                        toDrop.add(off);
                    }
                }
                if (toDrop.isEmpty()) return;
                Object world = craftPlayerClass.getMethod("getWorld").invoke(nativePlayer);
                Object loc = craftPlayerClass.getMethod("getEyeLocation").invoke(nativePlayer);
                Object direction = loc.getClass().getMethod("getDirection").invoke(loc);
                Object normalized = direction.getClass().getMethod("normalize").invoke(direction);
                Object multiplied = normalized.getClass().getMethod("multiply", double.class).invoke(normalized, 0.35D);
                for (Object stack : toDrop) {
                    Object drop = world.getClass().getMethod("dropItemNaturally", loc.getClass(), itemStackClass).invoke(world, loc, stack);
                    if (drop != null) {
                        try {
                            drop.getClass().getMethod("setVelocity", multiplied.getClass()).invoke(drop, multiplied);
                        } catch (Exception ignored) {
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }, null);
    }

    public void dropElytraFromChestplate() {
        GrimAPI.INSTANCE.getScheduler().getEntityScheduler().execute(platformPlayer, GrimAPI.INSTANCE.getGrimPlugin(), () -> {
            try {
                Object nativePlayer = platformPlayer == null ? null : platformPlayer.getNative();
                if (nativePlayer == null) return;
                Class<?> craftPlayerClass = nativePlayer.getClass();
                Object inventory = craftPlayerClass.getMethod("getInventory").invoke(nativePlayer);
                if (inventory == null) return;
                Object chest = inventory.getClass().getMethod("getChestplate").invoke(inventory);
                if (chest == null) return;
                Object type = chest.getClass().getMethod("getType").invoke(chest);
                if (type == null || !"ELYTRA".equals(String.valueOf(type))) return;
                inventory.getClass().getMethod("setChestplate", chest.getClass()).invoke(inventory, new Object[]{null});
                Object eyeLoc = craftPlayerClass.getMethod("getEyeLocation").invoke(nativePlayer);
                Object loc = craftPlayerClass.getMethod("getLocation").invoke(nativePlayer);
                Object direction = loc.getClass().getMethod("getDirection").invoke(loc);
                Object normalized = direction.getClass().getMethod("normalize").invoke(direction);
                Object offset = normalized.getClass().getMethod("multiply", double.class).invoke(normalized, 0.5D);
                Object dropLoc = eyeLoc.getClass().getMethod("add", offset.getClass()).invoke(eyeLoc, offset);
                Object world = craftPlayerClass.getMethod("getWorld").invoke(nativePlayer);
                Object dropped = world.getClass().getMethod("dropItem", dropLoc.getClass(), chest.getClass()).invoke(world, dropLoc, chest);
                Object vel = direction.getClass().getMethod("normalize").invoke(direction);
                Object velScaled = vel.getClass().getMethod("multiply", double.class).invoke(vel, 0.35D);
                dropped.getClass().getMethod("setVelocity", velScaled.getClass()).invoke(dropped, velScaled);
            } catch (Throwable ignored) {
            }
        }, null, 1);
    }
    public volatile long lastElytraEquipAt;
    public boolean isRiptidePose;
    public double fallDistance;
    public @NotNull SimpleCollisionBox boundingBox = GetBoundingBox.getBoundingBoxFromPosAndSizeRaw(x, y, z, 0.6f, 1.8f);
    public @NotNull Pose pose = Pose.STANDING;
    public @NotNull Pose lastPose = Pose.STANDING;

    public boolean isSlowMovement;
    public boolean isInBed;
    public boolean lastInBed;
    public int food = 20;
    public float depthStriderLevel;
    public float sneakingSpeedMultiplier = 0.3f;
    public float flySpeed = 0.05f;
    public final @NotNull VehicleData vehicleData = new VehicleData();

    public boolean clientClaimsLastOnGround;

    public boolean wasTouchingWater;
    public boolean wasWasTouchingWater;
    public boolean wasTouchingLava;
    public boolean wasEyeInWater;
    public @Nullable FluidTag fluidOnEyes;
    public boolean softHorizontalCollision;
    public boolean horizontalCollision;
    public boolean verticalCollision;
    public boolean clientControlledVerticalCollision;






    public boolean couldSkipTick;

    public boolean skippedTickInActualMovement;

    public final @NotNull LastInstanceManager lastInstanceManager;
    public final @NotNull CompensatedFireworks fireworks;
    public final @NotNull CompensatedWorld compensatedWorld;
    public final @NotNull CompensatedGeysers compensatedGeysers;
    public final @NotNull CompensatedEntities compensatedEntities;
    public final @NotNull CompensatedDashableEntities dashableEntities;
    public final @NotNull CompensatedInventory inventory;
    public final @NotNull PacketEntityReplication packetEntityReplication = new PacketEntityReplication(this);
    public final @NotNull LatencyUtils latencyUtils = new LatencyUtils(this);
    public final @NotNull FreezeDetector freezeDetector = new FreezeDetector(this);
    public final @NotNull PointThreeEstimator pointThreeEstimator;
    public final @NotNull TrigHandler trigHandler = new TrigHandler(this);
    public final @NotNull PacketStateData packetStateData = new PacketStateData();

    public final @NotNull Vector3dm baseTickAddition = new Vector3dm();
    public final @NotNull Vector3dm baseTickWaterPushing = new Vector3dm();
    public final @NotNull Vector3dm baseTickApplied = new Vector3dm();
    public @NotNull Vector3dm startTickClientVel = new Vector3dm();
    public @Nullable VelocityData firstBreadKB;
    public @Nullable VelocityData likelyKB;
    public @Nullable VelocityData firstBreadExplosion;
    public @Nullable VelocityData likelyExplosions;
    public int minAttackSlow;
    public int maxAttackSlow;
    public @MonotonicNonNull GameMode gamemode;
    public @MonotonicNonNull DimensionType dimensionType;
    public @Nullable String worldName;
    public @MonotonicNonNull Vector3d bedPosition;
    public long lastBlockPlaceUseItem;
    public long lastBlockBreak;
    public long lastAttackTime = 0;
    public int lastAttackedEntityId = -1;
    public boolean hasRotatedSinceSpawn = false;
    public boolean hasInventoryOpen;
    public long lastInventoryOpen;
    public long lastInventoryCloseAt;
    public long lastInventoryClickAt;
    public long inventoryInteractionUntil;


    public long inventoryActivityStart;



    public boolean inventoryOpenBeforeClick;
    public boolean inventoryRecentBeforeClick;
    public long lastSelfInventoryCloseAt;


    public final InventorySessionTracker inventorySession = new InventorySessionTracker();
    private final ArrayDeque<Long> inventoryQuickReopenAt = new ArrayDeque<>();
    private final ArrayDeque<Long> inventoryRapidClickCloseAt = new ArrayDeque<>();
    private final ArrayDeque<Long> inventoryActivityResetAt = new ArrayDeque<>();

    /**
     * Canonical inventory activity window. Kept for compatibility with existing
     * checks; it now delegates to the session tracker's click time.
     */
    public boolean isInventoryInteractionRecent() {
        return recentInventoryClick(600L);
    }

    public boolean isInventoryInteractionRecent(long windowMs) {
        return recentInventoryClick(windowMs);
    }

    public boolean recentInventoryClick(long windowMs) {
        long clickAt = inventorySession.lastClickAt() > 0L ? inventorySession.lastClickAt() : lastInventoryClickAt;
        return clickAt > 0L && System.currentTimeMillis() - clickAt <= windowMs;
    }

    /**
     * @return true while the GUI context is authoritative. This is the canonical
     * predicate for checks that correlate clicks/movement with an open GUI.
     */
    public boolean inventoryContextActive() {
        long now = System.currentTimeMillis();
        if (inventory.isContainerClosePending()) {



            return inventoryCycleSuspicious(now);
        }
        if (hasInventoryOpen
                || inventory.openWindowID != 0
                || inventory.serverOpenWindowID != 0) {
            return true;
        }
        if (!recentInventoryClick(600L)) return false;



        return isConfirmedFakeCloseCycle(400L, now);
    }

    /**
     * @return true when a container close is claimed by the client but not yet
     * confirmed by the server. Movement/action checks must treat this as an
     * ordinary post-close window, not as "GUI still open".
     */
    public boolean inventoryContainerClosePending() {
        return inventory.isContainerClosePending();
    }

    public void recordSelfInventoryClose(long now) {
        lastSelfInventoryCloseAt = now;
    }

    public void recordInventoryQuickReopen(long now) {
        while (!inventoryQuickReopenAt.isEmpty() && now - inventoryQuickReopenAt.peekFirst() > 5000L) {
            inventoryQuickReopenAt.pollFirst();
        }
        inventoryQuickReopenAt.addLast(now);
        while (inventoryQuickReopenAt.size() > 8) {
            inventoryQuickReopenAt.pollFirst();
        }
    }

    public void recordRapidInventoryClickClose(long now) {
        while (!inventoryRapidClickCloseAt.isEmpty() && now - inventoryRapidClickCloseAt.peekFirst() > 5000L) {
            inventoryRapidClickCloseAt.pollFirst();
        }
        inventoryRapidClickCloseAt.addLast(now);
        while (inventoryRapidClickCloseAt.size() > 8) {
            inventoryRapidClickCloseAt.pollFirst();
        }
    }

    public int rapidInventoryClickCloseCount(long now) {
        while (!inventoryRapidClickCloseAt.isEmpty() && now - inventoryRapidClickCloseAt.peekFirst() > 5000L) {
            inventoryRapidClickCloseAt.pollFirst();
        }
        return inventoryRapidClickCloseAt.size();
    }

    public int rapidInventoryReopenCount(long now) {
        while (!inventoryQuickReopenAt.isEmpty() && now - inventoryQuickReopenAt.peekFirst() > 5000L) {
            inventoryQuickReopenAt.pollFirst();
        }
        return inventoryQuickReopenAt.size();
    }





    public boolean isRapidInventoryCycle(long graceMs, long now) {
        return lastSelfInventoryCloseAt > 0L
                && now - lastSelfInventoryCloseAt <= graceMs
                && (rapidInventoryReopenCount(now) >= 3 || rapidInventoryClickCloseCount(now) >= 3);
    }




    public boolean isConfirmedFakeCloseCycle(long graceMs, long now) {
        long lastClose = inventory.isContainerClosePending() ? lastInventoryCloseAt : lastSelfInventoryCloseAt;
        return lastClose > 0L
                && now - lastClose <= graceMs
                && rapidInventoryClickCloseCount(now) >= 3
                && rapidInventoryReopenCount(now) >= 2;
    }

    public boolean canResetInventoryActivity(long now) {
        while (!inventoryActivityResetAt.isEmpty() && now - inventoryActivityResetAt.peekFirst() > 60000L) {
            inventoryActivityResetAt.pollFirst();
        }
        if (inventoryActivityResetAt.size() >= 20) {
            return false;
        }
        inventoryActivityResetAt.addLast(now);
        return true;
    }

    /**
     * @return true if the current GUI session has a confirmed rapid fake-close
     * cycle. Used by checks to keep detecting after the client claims a close
     * without treating a normal close as an open GUI.
     */
    public boolean inventoryCycleSuspicious(long now) {
        if (inventoryContainerClosePending()) {
            return isConfirmedFakeCloseCycle(CLOSE_PENDING_SUSPICION_MS, now);
        }
        return isConfirmedFakeCloseCycle(400L, now);
    }

    private static final long CLOSE_PENDING_SUSPICION_MS = 2000L;
    public ac.grim.grimac.utils.inventory.InventoryDesyncStatus inventoryDesyncStatus = ac.grim.grimac.utils.inventory.InventoryDesyncStatus.NOT_DESYNCED;
    public final @NotNull AtomicInteger cancelledPackets = new AtomicInteger(0);
    public @NotNull MainSupportingBlockData mainSupportingBlockData = MainSupportingBlockData.AIR_OFF_GROUND;

    public boolean onlySupportedByUnconfirmedPlacement;
    public final @NotNull Object2DoubleMap<FluidTag> fluidHeight = new Object2DoubleArrayMap<>(2);

    public final double[][] possibleEyeHeights = new double[3][];
    public final @NotNull Queue<@NotNull BlockPlaceSnapshot> placeUseItemPackets = new LinkedBlockingQueue<>();
    public final @NotNull Queue<@NotNull BlockBreak> queuedBreaks = new LinkedBlockingQueue<>();
    public static final int MAX_QUEUED_BLOCK_ACTIONS = 128;

    /** Bounded queueing: a flood of place/use packets without flying must not grow without limit. */
    public boolean queuePlace(BlockPlaceSnapshot snapshot) {
        if (placeUseItemPackets.size() >= MAX_QUEUED_BLOCK_ACTIONS) {
            onPacketCancel();
            return false;
        }
        return placeUseItemPackets.add(snapshot);
    }

    public boolean queueBreak(BlockBreak blockBreak) {
        if (queuedBreaks.size() >= MAX_QUEUED_BLOCK_ACTIONS) {
            onPacketCancel();
            return false;
        }
        return queuedBreaks.add(blockBreak);
    }
    public final @NotNull PlayerBlockHistory blockHistory = new PlayerBlockHistory();
    public final @NotNull ArrayDeque<@NotNull RotationData> pendingRotations = new ArrayDeque<>();
    public final @NotNull CompensatedCameraEntity cameraEntity;
    @Getter @Setter private ResyncHandler resyncHandler = GrimAPI.INSTANCE.getConfigManager().getConfig().getBooleanElse("disable-default-resync-handler", false) ? NoOpResyncHandler.INSTANCE : new DefaultResyncHandler(this);
    @Getter private final @NotNull FeatureManagerImpl featureManager = new FeatureManagerImpl(this);
    public boolean serverOpenedInventoryThisTick;

    public boolean intersectedWithNetherPortal;

    private boolean debugPacketCancel;
    private int spamThreshold = 100;



    private static final long PACKET_SPAM_WINDOW_MS = 2000L;
    private static final long PACKET_SPAM_RESET_MS = 3000L;
    private long packetSpamWindowStart;
    private long lastPacketSpamAt;
    private boolean packetSpamKick = true;
    private boolean packetSpamAlert = true;
    private int maxTransactionTime = 60;
    @Getter private boolean ignoreDuplicatePacketRotation = true;
    @Getter @Setter private boolean experimentalChecks = false;
    @Getter private boolean cancelDuplicatePacket = true;
    @Getter @Setter private boolean exemptElytra;
    @Getter @Setter private boolean forceStuckSpeed = true;
    @Getter @Setter private boolean forceSlowMovement = true;
    @Getter private boolean resetItemUsageOnAttack;
    @Getter private boolean resetItemUsageOnItemUpdate;
    @Getter private boolean resetItemUsageOnSlotChange;
    @Getter private boolean resetItemUsageOnItemUse;

    public boolean noModifyPacketPermission;

    public boolean noSpoofPermission;
    public boolean noSetbackPermission;


    public boolean disableGrim;
    public final @NotNull ArrayDeque<@NotNull Movement> movementThisTick = new ArrayDeque<>(8);
    public final @NotNull List<@NotNull Movement> finalMovementsThisTick = new ObjectArrayList<>();
    public final @NotNull LongSet visitedBlocks = new LongOpenHashSet();
    private @MonotonicNonNull UserConnection viaUserConnection;
    public boolean wasLastPredictionCompleteChecked;
    public boolean isJumping;
    public boolean lastJumping;
    public final @NotNull EntityFluidInteraction fluidInteraction = new EntityFluidInteraction(this, FluidTag.WATER, FluidTag.LAVA);
    public boolean canFloatWhileRidden;

    public GrimPlayer(@NotNull User user) {
        this.user = Objects.requireNonNull(user, "user");
        this.uuid = Objects.requireNonNull(user.getUUID(), "uuid");
        this.fireworks = new CompensatedFireworks(this);
        this.inventory = new CompensatedInventory(this);

        this.compensatedWorld = new CompensatedWorld(this);
        this.compensatedGeysers = new CompensatedGeysers();
        this.compensatedEntities = new CompensatedEntities(this);
        this.dashableEntities = new CompensatedDashableEntities();
        this.cameraEntity = new CompensatedCameraEntity(this);

        this.lastInstanceManager = new LastInstanceManager(this);
        this.attackCooldown = new AttackCooldownHandler(this);
        this.checkManager = new CheckManager(this);
        this.punishmentManager = new PunishmentManager(this);
        this.tagManager = new SyncedTags(this);
        this.movementCheckRunner = new MovementCheckRunner(this);

        this.uncertaintyHandler = new UncertaintyHandler(this);
        this.pointThreeEstimator = new PointThreeEstimator(this);

        if (getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_14)) {
            final float scale = (float) compensatedEntities.self.getAttributeValue(Attributes.SCALE);
            possibleEyeHeights[2] = new double[]{0.4 * scale, 1.62 * scale, 1.27 * scale};
            possibleEyeHeights[1] = new double[]{1.27 * scale, 1.62 * scale, 0.4 * scale};
            possibleEyeHeights[0] = new double[]{1.62 * scale, 1.27 * scale, 0.4 * scale};
        } else if (getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_9)) {
            possibleEyeHeights[2] = new double[]{0.4, 1.62, 1.54};
            possibleEyeHeights[1] = new double[]{1.54, 1.62, 0.4};
            possibleEyeHeights[0] = new double[]{1.62, 1.54, 0.4};
        } else {
            possibleEyeHeights[1] = new double[]{(double) (1.62f - 0.08f), (double) (1.62f)};
            possibleEyeHeights[0] = new double[]{(double) (1.62f), (double) (1.62f - 0.08f)};
        }


        reload();
    }

    public void onPacketCancel() {
        int count = cancelledPackets.incrementAndGet();
        if (spamThreshold != -1 && count > spamThreshold) {
            long now = System.currentTimeMillis();
            if (packetSpamWindowStart == 0L || now - lastPacketSpamAt > PACKET_SPAM_RESET_MS) {
                packetSpamWindowStart = now;
            }
            lastPacketSpamAt = now;
            cancelledPackets.set(0);




            if (now - packetSpamWindowStart < PACKET_SPAM_WINDOW_MS) {
                return;
            }
            packetSpamWindowStart = 0L;

            if (packetSpamAlert) {
                String verbose = "cancelled=" + count + "/s threshold=" + spamThreshold + " window=" + (PACKET_SPAM_WINDOW_MS / 1000L) + "s kick=" + packetSpamKick;
                String alert = MessageUtil.replacePlaceholders(this, "%prefix% &f" + getName() + " &7failed &fPacket (Spam) &8[&c" + count + "&8] &7" + verbose);
                net.kyori.adventure.text.Component component = MessageUtil.miniMessage(alert);
                GrimAPI.INSTANCE.getAlertManager().sendAlert(component, null, getName());
                GrimAPI.INSTANCE.getAlertManager().sendVerbose(component, null, getName());
            }
            LogUtil.info("Packet spam " + getName() + " cancelled=" + count + " threshold=" + spamThreshold + " window=" + (PACKET_SPAM_WINDOW_MS / 1000L) + "s kick=" + packetSpamKick);
            if (packetSpamKick) {
                disconnect(MessageUtil.miniMessage(MessageUtil.replacePlaceholders(this, GrimAPI.INSTANCE.getConfigManager().getDisconnectClosed())));
            }

            if (debugPacketCancel) {
                try {
                    throw new Exception();
                } catch (Exception e) {
                    LogUtil.error("Stacktrace for onPacketCancel (debug-packet-cancel=true)", e);
                }
            }
        }
    }

    public Set<VectorData> getPossibleVelocities() {
        Set<VectorData> set = new HashSet<>();

        if (firstBreadKB != null) {
            set.add(new VectorData(firstBreadKB.vector.clone(), VectorData.VectorType.Knockback).returnNewModified(VectorData.VectorType.FirstBreadKnockback));
        }

        if (likelyKB != null) {

            set.add(new VectorData(likelyKB.vector.clone(), VectorData.VectorType.Knockback));
        }

        set.addAll(getPossibleVelocitiesMinusKnockback());
        return set;
    }

    public Set<VectorData> getPossibleVelocitiesMinusKnockback() {
        Set<VectorData> possibleMovements = new HashSet<>();
        possibleMovements.add(new VectorData(clientVelocity, VectorData.VectorType.Normal));



        if (canSwimHop && !onGround) {
            Vector3dm vector = clientVelocity.clone().setY(0.30000001192092896 + (canFloatWhileRidden ? 0.03999999910593033 : 0.0));
            if (getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_21_2)) {
                Collisions.resolveBlockEffects(this, vector, true, finalMovementsThisTick);
            }

            if (getClientVersion().isNewerThanOrEquals(ClientVersion.V_26_2)) {
                PotentSulfurGeyser.launchEntityTicker(this, vector, false);
            }

            vector.setY(vector.getY() + baseTickApplied.getY());
            possibleMovements.add(new VectorData(vector, VectorData.VectorType.Swimhop));
        }




        if (riptideSpinAttackTicks >= 0 && Collections.max(uncertaintyHandler.riptideEntities) > 0) {
            possibleMovements.add(new VectorData(clientVelocity.clone().multiply(-0.2), VectorData.VectorType.Trident));
        }

        if (lastWasClimbing != 0) {
            Vector3dm vector = clientVelocity.clone().setY(lastWasClimbing);
            if (getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_21_2)) {
                Collisions.resolveBlockEffects(this, vector, true, finalMovementsThisTick);
            }

            if (getClientVersion().isNewerThanOrEquals(ClientVersion.V_26_2)) {
                PotentSulfurGeyser.launchEntityTicker(this, vector, false);
            }

            vector.setY(vector.getY() + baseTickApplied.getY());
            possibleMovements.add(new VectorData(vector, VectorData.VectorType.Climbable));
        }



        for (VectorData data : new HashSet<>(possibleMovements)) {
            for (BlockFace direction : uncertaintyHandler.slimePistonBounces) {
                if (direction.getModX() != 0) {
                    possibleMovements.add(data.returnNewModified(data.vector.clone().setX(direction.getModX()), VectorData.VectorType.SlimePistonBounce));
                } else if (direction.getModY() != 0) {
                    possibleMovements.add(data.returnNewModified(data.vector.clone().setY(direction.getModY()), VectorData.VectorType.SlimePistonBounce));
                } else if (direction.getModZ() != 0) {
                    possibleMovements.add(data.returnNewModified(data.vector.clone().setZ(direction.getModZ()), VectorData.VectorType.SlimePistonBounce));
                }
            }
        }

        return possibleMovements;
    }





    public boolean addTransactionResponse(short id) {
        ShortToLongPair data = null;
        boolean hasID = false;
        int skipped = 0;
        for (ShortToLongPair iterator : transactionsSent) {
            if (iterator.first() == id) {
                hasID = true;
                break;
            }
            skipped++;
        }

        if (hasID) {

            if (viaPacketTracker != null) viaPacketTracker.setIntervalPackets(viaPacketTracker.getIntervalPackets() - 1);

            if (skipped > 0 && System.currentTimeMillis() - joinTime > 5000)
                checkManager.get(TransactionOrder.class).flag("skipped=" + skipped);

            do {
                data = transactionsSent.poll();
                if (data == null)
                    break;

                lastTransactionReceived.incrementAndGet();
                lastTransReceived = System.currentTimeMillis();
                transactionPing = (System.nanoTime() - data.second());
                playerClockAtLeast = data.second();
                freezeDetector.onTransactionReceived(transactionPing / 1_000_000L);
            } while (data.first() != id);


            CheckManagerListener.handleQueuedPlaces(this, false, 0, 0, System.currentTimeMillis());
            CheckManagerListener.handleQueuedBreaks(this, false, 0, 0, System.currentTimeMillis());
            latencyUtils.handleNettySyncTransaction(lastTransactionReceived.get());
        }


        return data != null;
    }

    public void baseTickAddWaterPushing(Vector3dm vector) {
        baseTickWaterPushing.add(vector);
    }

    public void baseTickAddVector(@NotNull Vector3dm vector) {
        baseTickAddVector(vector.getX(), vector.getY(), vector.getZ());
    }

    public void baseTickAddVector(double x, double y, double z) {
        clientVelocity.add(x, y, z);
        baseTickApplied.add(x, y, z);
    }

    public void trackBaseTickAddition(@NotNull Vector3dm vector) {
        trackBaseTickAddition(vector.getX(), vector.getY(), vector.getZ());
    }

    public void trackBaseTickAddition(double x, double y, double z) {
        baseTickAddition.add(x, y, z);
    }

    public float getMaxUpStep() {
        final PacketEntitySelf self = compensatedEntities.self;
        final PacketEntity riding = self.getRiding();
        if (riding == null) return (float) self.getAttributeValue(Attributes.STEP_HEIGHT);

        if (riding.isBoat) {
            return 0f;
        }

        float value = (float) riding.getAttributeValue(Attributes.STEP_HEIGHT);
        if (riding.isHappyGhast) {
            return ((PacketEntityHappyGhast) riding).isControllingPassenger() ? Math.max(value, 1.0F) : value;
        }


        return value;
    }

    public void sendTransaction() {
        sendTransaction(false);
    }

    public void sendTransaction(boolean async) {


        if (user.getEncoderState() != ConnectionState.PLAY) return;
        if (!joinGameReceived) return;


        if (disableGrim && (System.nanoTime() - getPlayerClockAtLeast()) > 15e9) {
            return;
        }

        lastTransSent = System.currentTimeMillis();
        short transactionID = (short) (-1 * (transactionIDCounter.getAndIncrement() & 0x7FFF));
        try {

            PacketWrapper<?> packet;
            if (PacketEvents.getAPI().getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_1_17)) {
                packet = new WrapperPlayServerPing(transactionID);
            } else {
                packet = new WrapperPlayServerWindowConfirmation((byte) 0, transactionID, false);
            }

            if (async) {
                runSafely(() -> {
                    addTransactionSend(transactionID);
                    user.writePacket(packet);
                });
            } else {
                addTransactionSend(transactionID);
                user.writePacket(packet);
            }
        } catch (Exception ignored) {

        }
    }

    public void addTransactionSend(short id) {
        didWeSendThatTrans.add(id);
    }

    public double getEyeHeight() {
        return getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_9) ?
                compensatedEntities.self.getAttributeValue(Attributes.SCALE) * pose.eyeHeight
                : isSneaking ? 1.54f : 1.62f;
    }

    private final AtomicBoolean hasDisconnected = new AtomicBoolean(false);

    public void timedOut() {
        disconnect(MessageUtil.miniMessage(MessageUtil.replacePlaceholders(this, GrimAPI.INSTANCE.getConfigManager().getDisconnectTimeout())));
    }

    public void disconnect(Component reason) {
        if (!hasDisconnected.compareAndSet(false, true)) {
            return;
        }

        String textReason;
        if (reason instanceof TranslatableComponent translatableComponent) {
            textReason = translatableComponent.key();
        } else {
            textReason = LegacyComponentSerializer.legacySection().serialize(reason);
        }
        LogUtil.info("Disconnecting " + user.getProfile().getName() + " for " + MessageUtil.stripColor(textReason));
        try {
            user.sendPacket(new WrapperPlayServerDisconnect(reason));
        } catch (Exception ignored) {
            LogUtil.warn("Failed to send disconnect packet to disconnect " + user.getProfile().getName() + "! Disconnecting anyways.");
        }
        user.closeConnection();
        if (platformPlayer != null) {
            GrimAPI.INSTANCE.getScheduler().getEntityScheduler().execute(platformPlayer, GrimAPI.INSTANCE.getGrimPlugin(),
                    () -> platformPlayer.kickPlayer(textReason), null, 1);
        }
    }

    public void onFlag(Check check) {
        String n = check.getCheckName();
        if ("Simulation".equals(n) || "WebSimulation".equals(n)) return;
        long now = System.currentTimeMillis();
        if (flagDropEnabled && now - lastFlagDropAt >= flagDropCooldownMs) {
            lastFlagDropAt = now;
            dropHeldItemInLookDirection(flagDropVelocity);
        }
        lastFlagTime = now;
        synchronized (holoFlags) {
            holoFlags.addLast(now);
            long cutoff = now - 10L * 60L * 1000L;
            while (!holoFlags.isEmpty() && holoFlags.peekFirst() < cutoff) {
                holoFlags.pollFirst();
            }
        }
    }

    public int getRecentFlagCountForHolo(long windowMs) {
        long cutoff = System.currentTimeMillis() - windowMs;
        synchronized (holoFlags) {
            while (!holoFlags.isEmpty() && holoFlags.peekFirst() < cutoff) {
                holoFlags.pollFirst();
            }
            return holoFlags.size();
        }
    }

    public double getAverageViolationForHolo() {
        double sum = 0;
        int count = 0;
        for (AbstractCheck value : checkManager.checks) {
            if (!(value instanceof Check)) continue;
            Check check = (Check) value;
            String n = check.getCheckName();
            if ("Simulation".equals(n) || "WebSimulation".equals(n)) continue;
            double vl = check.getViolations();
            if (vl > 0) {
                sum += vl;
                count++;
            }
        }
        return count == 0 ? 0 : sum / count;
    }
    public void pollData() {





        if (lastTransSent != 0 && lastTransSent + 80 < System.currentTimeMillis()) {
            sendTransaction(true);
        }
        if ((System.nanoTime() - getPlayerClockAtLeast()) > maxTransactionTime * 1e9) {
            timedOut();
        }

        if (!GrimAPI.INSTANCE.getPlayerDataManager().shouldCheck(user)) {
            GrimAPI.INSTANCE.getPlayerDataManager().remove(user);
        }

        if (viaPacketTracker == null && ViaVersionUtil.isAvailable) {
            final UserConnection connection = getViaUserConnection();
            viaPacketTracker = connection != null ? connection.getPacketTracker() : null;
        }

        if (this.platformPlayer == null) {
            this.platformPlayer = GrimAPI.INSTANCE.getPlatformPlayerFactory().getFromUUID(uuid);
            updatePermissions();
        }





        GrimAPI.INSTANCE.getDataStoreLifecycle().sessionTracker()
                .pollHeartbeat(uuid, System.currentTimeMillis());
    }

    public void updateVelocityMovementSkipping() {
        if (!couldSkipTick) {
            couldSkipTick = pointThreeEstimator.determineCanSkipTick(BlockProperties.getFrictionInfluencedSpeed((float) (speed * (isSprinting ? 1.3 : 1)), this), getPossibleVelocitiesMinusKnockback());
        }

        Set<VectorData> knockback = new HashSet<>();
        if (firstBreadKB != null) knockback.add(new VectorData(firstBreadKB.vector.clone(), VectorData.VectorType.Knockback));
        if (likelyKB != null) knockback.add(new VectorData(likelyKB.vector.clone(), VectorData.VectorType.Knockback));











        new PredictionEngine().applyMovementThreshold(this, knockback);

        boolean kbPointThree = pointThreeEstimator.determineCanSkipTick(BlockProperties.getFrictionInfluencedSpeed((float) (speed * (isSprinting ? 1.3 : 1)), this), knockback);
        checkManager.getKnockbackHandler().setPointThree(kbPointThree);

        Set<VectorData> explosion = new HashSet<>();
        if (firstBreadExplosion != null)
            explosion.add(new VectorData(firstBreadExplosion.vector, VectorData.VectorType.Explosion));
        if (likelyExplosions != null)
            explosion.add(new VectorData(likelyExplosions.vector, VectorData.VectorType.Explosion));

        boolean explosionPointThree = pointThreeEstimator.determineCanSkipTick(BlockProperties.getFrictionInfluencedSpeed((float) (speed * (isSprinting ? 1.3 : 1)), this), explosion);
        checkManager.getExplosionHandler().setPointThree(explosionPointThree);

        if (kbPointThree || explosionPointThree) {
            uncertaintyHandler.lastPointThree.reset();
        }
    }


    @Override
    public void updatePermissions() {
        runSafely(() -> {
            try {
                boolean noModifyPacketPermission = hasPermission("grim.nomodifypacket");
                boolean noSetbackPermission = hasPermission("grim.nosetback");
                boolean disabledPermission = hasPermission("grim.disabled");
                boolean exemptPermission = hasPermission("grim.exempt");
                boolean noSpoofPermission = hasPermission("grim.nospoof");
                for (AbstractCheck check : getChecks()) {
                    if (check instanceof Check c) {
                        c.updatePermissions();
                    }
                }

                this.noModifyPacketPermission = noModifyPacketPermission;
                boolean gainedNoSpoof = noSpoofPermission && !this.noSpoofPermission;
                this.noSpoofPermission = noSpoofPermission;
                PacketInfoSpoof.setNoSpoof(user, noSpoofPermission);
                if (gainedNoSpoof) PacketInfoSpoof.replayRealScores(user);
                this.noSetbackPermission = noSetbackPermission;
                this.disableGrim = disabledPermission;
                if (exemptPermission) {
                    GrimAPI.INSTANCE.getPlayerDataManager().exemptUser(user);
                }
            } catch (Exception e) {
                LogUtil.error("Failed to update permissions for " + getName() + "!", e);
            }
        });
    }

    public boolean isPointThree() {
        return getClientVersion().isOlderThan(ClientVersion.V_1_18_2);
    }

    public double getMovementThreshold() {
        return isPointThree() ? 0.03 : 0.0002;
    }

    public ClientVersion getClientVersion() {

        return Objects.requireNonNullElseGet(user.getClientVersion(), () -> ClientVersion.getById(PacketEvents.getAPI().getServerManager().getVersion().getProtocolVersion()));
    }












    public boolean isTickingReliablyFor(int ticks) {
        if (!cameraEntity.isSelf()) return false;



        return !canSkipTicks() || (inVehicle()
                || !uncertaintyHandler.lastPointThree.hasOccurredSince(ticks))
                && !uncertaintyHandler.lastVehicleSwitch.hasOccurredSince(1);
    }

    public boolean inVehicle() {
        return compensatedEntities.self.inVehicle();
    }

    public PacketEntity getVehicle() {
        return compensatedEntities.self.riding;
    }

    public EntityType getVehicleType() {
        return inVehicle() ? getVehicle().getType() : null;
    }

    public Vector3dm[] getPossibleLookVectors(boolean isPrediction) {
        List<Vector3dm> possibleLookDirs = new ArrayList<>(Collections.singletonList(ReachUtils.getLook(this, this.yaw, this.pitch)));
        if (!isPrediction) {
            possibleLookDirs.add(ReachUtils.getLook(this, this.lastYaw, this.pitch));
            if (this.getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_9)) {
                possibleLookDirs.add(ReachUtils.getLook(this, this.lastYaw, this.lastPitch));
            }
            if (this.getClientVersion().isOlderThan(ClientVersion.V_1_8)) {
                possibleLookDirs = Collections.singletonList(ReachUtils.getLook(this, this.yaw, this.pitch));
            }
        }
        return possibleLookDirs.toArray(new Vector3dm[0]);
    }

    public double[] getPossibleEyeHeights() {

        if (this.getClientVersion().isOlderThan(ClientVersion.V_1_9)) {
            return this.possibleEyeHeights[this.isSneaking ? 1 : 0];
        } else {

            return switch (pose) {
                case FALL_FLYING,
                     SPIN_ATTACK,
                     SWIMMING ->
                        this.possibleEyeHeights[2];
                case NINE_CROUCHING, CROUCHING -> this.possibleEyeHeights[1];
                default -> this.possibleEyeHeights[0];
            };
        }
    }

    @Override
    public PacketWorld getPacketWorld() {
        return compensatedWorld;
    }

    @Override
    public int getTransactionPing() {
        return GrimMath.floor(transactionPing / 1e6);
    }

    @Override
    public int getKeepAlivePing() {
        if (platformPlayer == null) return -1;
        return PacketEvents.getAPI().getPlayerManager().getPing(platformPlayer.getNative());
    }

    public long getPlayerClockAtLeast() {
        if (lastTransactionSent.get() == 0) {
            playerClockAtLeast = System.nanoTime();
        }
        return playerClockAtLeast;
    }

    public SetbackTeleportUtil getSetbackTeleportUtil() {
        return checkManager.getSetbackUtil();
    }

    public boolean wouldCollisionResultFlagGroundSpoof(double inputY, double collisionY) {
        boolean verticalCollision = inputY != collisionY;
        boolean calculatedOnGround = verticalCollision && inputY < 0.0D;


        if (exemptOnGround()) return false;


        if (inputY == -SimpleCollisionBox.COLLISION_EPSILON && collisionY > -SimpleCollisionBox.COLLISION_EPSILON && collisionY <= 0)
            return false;

        return calculatedOnGround != onGround;
    }

    public boolean exemptOnGround() {
        return inVehicle()
                || Collections.max(uncertaintyHandler.pistonX) != 0 || Collections.max(uncertaintyHandler.pistonY) != 0
                || Collections.max(uncertaintyHandler.pistonZ) != 0 || uncertaintyHandler.isStepMovement
                || isFlying || compensatedEntities.self.isDead || isInBed || lastInBed || uncertaintyHandler.lastFlyingStatusChange.hasOccurredSince(30)
                || uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(3) || uncertaintyHandler.isOrWasNearGlitchyBlock;
    }

    public void handleMountVehicle(int vehicleID) {
        compensatedEntities.serverPlayerVehicle = vehicleID;
        TrackerData data = compensatedEntities.getTrackedEntity(vehicleID);

        if (data != null) {

            if (PacketEvents.getAPI().getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_1_9) && getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_9)) {

                if (EntityTypes.isTypeInstanceOf(data.getEntityType(), EntityTypes.BOAT) ||
                        EntityTypes.isTypeInstanceOf(data.getEntityType(), EntityTypes.ABSTRACT_HORSE) ||
                        data.getEntityType() == EntityTypes.PIG ||
                        data.getEntityType() == EntityTypes.STRIDER ||
                        EntityTypes.isTypeInstanceOf(data.getEntityType(), EntityTypes.CAMEL) ||
                        data.getEntityType() == EntityTypes.HAPPY_GHAST ||
                        EntityTypes.isTypeInstanceOf(data.getEntityType(), EntityTypes.ABSTRACT_NAUTILUS)) {


                    user.writePacket(new WrapperPlayServerEntityVelocity(vehicleID, Vector3d.zero()));
                }
            }
        }


        sendTransaction();

        latencyUtils.addRealTimeTask(lastTransactionSent.get(), () -> this.vehicleData.wasVehicleSwitch = true);
    }

    public int getRidingVehicleId() {
        return compensatedEntities.getPacketEntityID(compensatedEntities.self.getRiding());
    }

    public void handleDismountVehicle(PacketSendEvent event) {
        EntityType entityType = getVehicleType();


        sendTransaction();

        compensatedEntities.serverPlayerVehicle = null;
        event.getTasksAfterSend().add(() -> {
            if (inVehicle()) {
                int ridingId = getRidingVehicleId();
                TrackerData data = compensatedEntities.serverPositionsMap.get(ridingId);
                if (data != null) {
                    final Vector3d pos = new Vector3d(data.getX(), data.getY(), data.getZ());

                    if (PacketEvents.getAPI().getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_1_21_2)) {



                        user.writePacket(new WrapperPlayServerEntityPositionSync(ridingId, new EntityPositionData(pos, Vector3d.zero(), data.getXRot(), data.getYRot()), false));
                    } else {
                        user.writePacket(new WrapperPlayServerEntityTeleport(ridingId, pos, data.getXRot(), data.getYRot(), false));
                    }
                }
            }
        });

        latencyUtils.addRealTimeTask(lastTransactionSent.get(), () -> {
            this.vehicleData.wasVehicleSwitch = true;


            if (getClientVersion().isOlderThanOrEquals(ClientVersion.V_1_14)) {
                compensatedEntities.hasSprintingAttributeEnabled = false;
            }
        });
    }

    public boolean canGlide() {

        final ItemStack chestPlate = inventory.getChestplate();
        if (chestPlate.getType() == ItemTypes.ELYTRA && chestPlate.getDamageValue() < chestPlate.getMaxDamage() - 1)
            return true;


        if (getClientVersion().isOlderThan(ClientVersion.V_1_21_2)
                || PacketEvents.getAPI().getServerManager().getVersion().isOlderThan(ServerVersion.V_1_21_2)) return false;

        return isGlider(inventory.getHelmet(), EquipmentSlot.HELMET)
                || isGlider(inventory.getChestplate(), EquipmentSlot.CHEST_PLATE)
                || isGlider(inventory.getLeggings(), EquipmentSlot.LEGGINGS)
                || isGlider(inventory.getBoots(), EquipmentSlot.BOOTS)
                || isGlider(inventory.getOffHand(), EquipmentSlot.OFF_HAND);
    }

    private static boolean isGlider(ItemStack stack, EquipmentSlot slot) {
        if (!stack.hasComponent(ComponentTypes.GLIDER) || (stack.canBeDepleted() && stack.getDamageValue() >= (stack.getMaxDamage() - 1))) {
            return false;
        }

        Optional<ItemEquippable> equippable = stack.getComponent(ComponentTypes.EQUIPPABLE);
        return equippable.isPresent() && equippable.get().getSlot() == slot;
    }

    public void resyncGlidingState() {
        if (platformPlayer != null) platformPlayer.resyncSharedFlags();
    }

    public boolean canPlaceGameMasterBlocks() {


        return getClientVersion().isOlderThanOrEquals(ClientVersion.V_1_10) || canUseGameMasterBlocks();
    }

    public boolean canUseGameMasterBlocks() {
        return (gamemode == GameMode.CREATIVE && compensatedEntities.self.opLevel >= 2);
    }

    public boolean isInWaterOrRain() {
        return compensatedWorld.isRaining || Collisions.hasMaterial(this, boundingBox.copy().expand(0.1f), (block, x, y, z) -> Materials.isWater(CompensatedWorld.blockVersion, block));
    }

    @Contract(pure = true)
    public boolean supportsEndTickPreVia() {
        return getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_21_2);
    }

    @Contract(pure = true)
    public boolean supportsEndTick() {
        return supportsEndTickPreVia() && PacketEvents.getAPI().getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_1_21_2);
    }

    @Contract(pure = true)
    public boolean canSkipTicksPreVia() {
        return getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_9) && !supportsEndTickPreVia();
    }

    @Contract(pure = true)
    public boolean canSkipTicks() {
        return getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_9) && !supportsEndTick();
    }

    @Override
    public void runSafely(Runnable runnable) {
        Objects.requireNonNull(runnable, "runnable");
        ChannelHelper.runInEventLoop(this.user.getChannel(), runnable);
    }

    @Override
    public int getLastTransactionReceived() {
        return lastTransactionReceived.get();
    }

    @Override
    public int getLastTransactionSent() {
        return lastTransactionSent.get();
    }

    @Override
    public void addRealTimeTask(int transaction, Runnable runnable) {
        latencyUtils.addRealTimeTask(transaction, runnable);
    }

    @Override
    public String getName() {
        return user.getName();
    }

    @Override
    public UUID getUniqueId() {
        return user.getProfile().getUUID();
    }

    @Override
    public String getBrand() {
        return checkManager.get(ClientBrand.class).getBrand();
    }

    @Override
    public @Nullable String getWorldName() {
        return platformPlayer != null ? platformPlayer.getWorld().getName() : null;
    }

    @Override
    public @Nullable UUID getWorldUID() {
        return platformPlayer != null ? platformPlayer.getWorld().getUID() : null;
    }

    @Override
    public String getVersionName() {
        return getClientVersion().getReleaseName();
    }

    @Override
    public double getHorizontalSensitivity() {
        return checkManager.get(AimProcessor.class).sensitivityYaw;
    }

    @Override
    public double getVerticalSensitivity() {
        return checkManager.get(AimProcessor.class).sensitivityPitch;
    }

    @Override
    public boolean isVanillaMath() {
        return trigHandler.isVanillaMath();
    }

    @Override
    public Collection<? extends AbstractCheck> getChecks() {
        return checkManager.checks;
    }

    public void runNettyTaskInMs(@NotNull Runnable runnable, int ms) {
        Objects.requireNonNull(runnable, "runnable");
        ((Channel) user.getChannel()).eventLoop().schedule(runnable, ms, TimeUnit.MILLISECONDS);
    }

    @Override
    public final void reload(ConfigManager config) {
        updatePermissions();
        featureManager.onReload(config);
        debugPacketCancel = config.getBooleanElse("debug-packet-cancel", false);
        spamThreshold = config.getIntElse("packet-spam-threshold", 100);
        packetSpamKick = config.getBooleanElse("packet-spam-kick", true);
        packetSpamAlert = config.getBooleanElse("packet-spam-alert", true);
        packetSpamWindowStart = 0L;
        lastPacketSpamAt = 0L;
        inventoryBlockMs = config.getLongElse("inventory-block-ms", 2000L);
        maxTransactionTime = GrimMath.clamp(config.getIntElse("max-transaction-time", 60), 1, 600);
        ignoreDuplicatePacketRotation = config.getBooleanElse("ignore-duplicate-packet-rotation", true);
        cancelDuplicatePacket = config.getBooleanElse("cancel-duplicate-packet", true);

        boolean shouldDisableResync = config.getBooleanElse("disable-default-resync-handler", false);
        Class<?> currentHandlerClass = this.resyncHandler.getClass();




        boolean isInternalHandler = currentHandlerClass == DefaultResyncHandler.class
                || currentHandlerClass == NoOpResyncHandler.class;

        if (isInternalHandler) {
            if (shouldDisableResync) {

                if (currentHandlerClass != NoOpResyncHandler.class) {
                    this.resyncHandler = NoOpResyncHandler.INSTANCE;
                }
            } else {

                if (currentHandlerClass != DefaultResyncHandler.class) {
                    this.resyncHandler = new DefaultResyncHandler(this);
                }
            }
        }

        resetItemUsageOnAttack = config.getBooleanElse("reset-item-usage-on-attack", true);
        resetItemUsageOnItemUpdate = config.getBooleanElse("reset-item-usage-on-item-update", true);
        resetItemUsageOnSlotChange = config.getBooleanElse("reset-item-usage-on-slot-change", true);
        resetItemUsageOnItemUse = config.getBooleanElse("reset-item-usage-on-item-use", true);
        flagDropEnabled = config.getBooleanElse("flag-drop.enabled", false);
        flagDropVelocity = Math.max(0.05D, Math.min(2.0D, config.getDoubleElse("flag-drop.velocity", 0.35D)));
        flagDropCooldownMs = Math.max(0L, Math.min(60000L, config.getLongElse("flag-drop.cooldown-ms", 1000L)));

        checkManager.reload();

        punishmentManager.reload(config);
        this.movementCheckRunner.reload(config);
    }

    @Override
    public void reload() {
        reload(GrimAPI.INSTANCE.getConfigManager().getConfig());
    }

    @Override
    public void sendMessage(String message) {
        if (platformPlayer != null) platformPlayer.sendMessage(message);
    }

    @Override
    public boolean hasPermission(String s) {
        return platformPlayer != null && platformPlayer.hasPermission(s);
    }

    public boolean hasPermission(String s, boolean defaultIfUnset) {
        return platformPlayer != null && platformPlayer.hasPermission(s, defaultIfUnset);
    }

    public void sendMessage(Component message) {
        if (platformPlayer != null) platformPlayer.sendMessage(message);
    }

    public void resyncPosition(@NotNull Vector3i pos) {
        resyncPosition(pos.getX(), pos.getY(), pos.getZ());
    }

    public void resyncPosition(int x, int y, int z) {
        resyncPositions(x, y, z, x, y, z);
    }

    public void resyncPosition(@NotNull Vector3i pos, int sequenceID) {
        resyncPosition(pos.x, pos.y, pos.z, sequenceID);
    }

    public void resyncPosition(int x, int y, int z, int sequenceID) {
        this.resyncHandler.resyncPosition(x, y, z, sequenceID);
    }

    public void resyncPositions(int x1, int y1, int z1, int x2, int y2, int z2) {
        this.resyncHandler.resync(x1, y1, z1, x2, y2, z2);
    }

    public void resyncPositions(@NotNull SimpleCollisionBox box) {
        resyncPositions(GrimMath.floor(box.minX), GrimMath.floor(box.minY), GrimMath.floor(box.minZ),
                GrimMath.ceil(box.maxX), GrimMath.ceil(box.maxY), GrimMath.ceil(box.maxZ));
    }

    public void addMovementThisTick(@NotNull GrimPlayer.Movement movement) {
        Objects.requireNonNull(movement, "movement");

        if (this.movementThisTick.size() >= 100) {
            GrimPlayer.Movement movement1 = this.movementThisTick.removeFirst();
            GrimPlayer.Movement movement2 = this.movementThisTick.removeFirst();
            GrimPlayer.Movement movement3 = new GrimPlayer.Movement(movement1.from(), movement2.to());
            this.movementThisTick.addFirst(movement3);
        }

        this.movementThisTick.add(movement);
    }

    public void resetStuckSpeedMultiplier() {
        this.lastStuckSpeedMultiplier = this.stuckSpeedMultiplier;
        this.stuckSpeedMultiplier = StuckSpeed.NONE;
    }

    public record Movement(Vector3d from, Vector3d to, Vector3d axisDependentOriginalMovement) {

        public Movement(Vector3d from, Vector3d to) {
            this(from, to, null);
        }

        public boolean axisIndependant() {
            return axisDependentOriginalMovement != null;
        }

    }


    public Location getLocation() {
        return new Location(platformPlayer.getWorld(), this.x, this.y, this.z, this.yaw, this.pitch);
    }


    public @Nullable UserConnection getViaUserConnection() {
        if (this.viaUserConnection == null && ViaVersionUtil.isAvailable) {
            this.viaUserConnection = Via.getManager().getConnectionManager().getConnectedClient(uuid);
        }
        return this.viaUserConnection;
    }

    public int getViaTranslatedClientBlockID(int blockStateId) {
        final UserConnection connection = getViaUserConnection();
        if (connection == null) {
            return blockStateId;
        }

        final ProtocolVersion clientVersion = connection.getProtocolInfo().protocolVersion();
        final ProtocolVersion serverVersion = connection.getProtocolInfo().serverProtocolVersion();

        final List<ProtocolPathEntry> protocolPath = Via.getManager().getProtocolManager().getProtocolPath(clientVersion, serverVersion);
        if (protocolPath == null) {
            return blockStateId;
        }

        for (int i = protocolPath.size() - 1; i >= 0; i--) {
            final Protocol<?, ?, ?, ?> protocol = protocolPath.get(i).protocol();
            if (protocol.getMappingData() != null && protocol.getMappingData().getBlockStateMappings() != null) {
                blockStateId = protocol.getMappingData().getNewBlockStateId(blockStateId);
            }
        }

        return blockStateId;
    }

    public double getFluidHeight(FluidTag fluidTag) {
        if (getClientVersion().isOlderThanOrEquals(ClientVersion.V_1_21_11)) return this.fluidHeight.getDouble(fluidTag);
        return this.fluidInteraction.getFluidHeight(fluidTag);
    }

    public boolean isEyeInFluid(FluidTag fluidTag) {
        if (getClientVersion().isOlderThanOrEquals(ClientVersion.V_1_21_11)) return this.fluidOnEyes == fluidTag;
        return this.fluidInteraction.isEyeInFluid(fluidTag);
    }

    public boolean isPushedByFluid() {
        if (!this.inVehicle()) return !this.isFlying;
        PacketEntity vehicle = getVehicle();
        return !(vehicle instanceof PacketEntityNautilus);
    }

}
