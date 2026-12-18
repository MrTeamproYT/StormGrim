package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClientStatus;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;

import java.util.Locale;

@CheckData(name = "SprintWrap", stableKey = "grim.inventory.sprint_wrap", setback = 1, decay = 0.25, experimental = true, description = "Wrapped inventory packets inside a sprint stop/start burst within one tick")
public class SprintWrap extends Check {

    private static final int WINDOW_TICKS = 2;
    private static final double FLAG_THRESHOLD = 2.0D;
    private static final int REPEAT_THRESHOLD = 3;
    private static final long BURST_MAX_NANOS = 100_000_000L;
    private static final long JOIN_GRACE_MS = 5000L;
    private static final int BATCH_SLOTS = 8;
    private static final int HASH_INIT_FORWARD = 17;
    private static final int HASH_INIT_REVERSE = 19;
    private static final int HASH_MULT = 31;
    private static final int MAX_REPEAT_GAP_TICKS = 40;
    private static final int MAX_REPEAT_SPAN_TICKS = 200;
    private static final long BUFFER_EXPIRE_NANOS = 4_000_000_000L;
    private static final long FLAG_COOLDOWN_NANOS = 250_000_000L;

    private final int[] recentHash = new int[BATCH_SLOTS];
    private final int[] recentStartTick = new int[BATCH_SLOTS];
    private final int[] recentEndTick = new int[BATCH_SLOTS];
    private int recentIndex;
    private int recentSize;

    private boolean armed;
    private boolean stopAfterBatch;
    private int startTick = Integer.MIN_VALUE;
    private int tickCounter;
    private long stopNanos;
    private int pendingActions;
    private boolean pendingClose;
    private boolean pendingOpen;
    private int pendingHash = HASH_INIT_FORWARD;
    private double buffer;
    private long lastBufferNanos;
    private long lastFlagNanos;

    public SprintWrap(GrimPlayer player) {
        super(player);
    }

    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.isCancelled()) return;

        Kind kind = classify(event);
        if (kind == Kind.NONE) return;

        long now = System.nanoTime();

        if (kind == Kind.TICK) {
            tickCounter++;
            if (armed && tickCounter - startTick > WINDOW_TICKS) {
                disarm();
            }
            return;
        }

        if (exempt()) {
            disarm();
            return;
        }

        if (kind == Kind.STOP) {
            if (!player.inVehicle()) {
                onStopSprint(now);
            }
            return;
        }

        if (kind == Kind.START) {
            onStartSprint(now);
            return;
        }

        if (kind == Kind.OTHER) {
            if (armed) {
                disarm();
            }
            return;
        }

        if (!armed) return;
        if (tickCounter - startTick > WINDOW_TICKS || now - stopNanos > BURST_MAX_NANOS) {
            disarm();
            return;
        }

        pendingActions++;
        pendingHash = pendingHash * HASH_MULT + kind.role;
        if (kind == Kind.OPEN) {
            pendingOpen = true;
        } else if (kind == Kind.CLOSE) {
            pendingClose = true;
        }
    }

    private void onStopSprint(long now) {
        if (armed && stopAfterBatch) {
            finishBurst(now);
            return;
        }
        beginBurst(now, false);
    }

    private void onStartSprint(long now) {
        if (armed && !stopAfterBatch) {
            finishBurst(now);
            return;
        }
        beginBurst(now, true);
    }

    private void beginBurst(long now, boolean stopAfterBatch) {
        resetPending();
        if (!canArm()) {
            armed = false;
            return;
        }
        armed = true;
        this.stopAfterBatch = stopAfterBatch;
        startTick = tickCounter;
        stopNanos = now;
        pendingHash = stopAfterBatch ? HASH_INIT_REVERSE : HASH_INIT_FORWARD;
    }

    private void finishBurst(long now) {
        if (!armed) return;

        boolean validWindow = tickCounter - startTick <= WINDOW_TICKS
                && now - stopNanos <= BURST_MAX_NANOS;
        boolean complete = validWindow
                && pendingClose
                && pendingOpen
                && pendingActions >= 2
                && inventoryClosed();
        String mode = stopAfterBatch ? "reverse" : "forward";

        if (complete) {
            if (lastBufferNanos == 0L || now - lastBufferNanos > BUFFER_EXPIRE_NANOS) {
                buffer = 0.0D;
            }
            int repeats = recordBatch(pendingHash, startTick);
            buffer += repeats >= 2 ? 1.0D : 0.5D;
            lastBufferNanos = now;

            if (buffer >= FLAG_THRESHOLD && repeats >= REPEAT_THRESHOLD
                    && now - lastFlagNanos > FLAG_COOLDOWN_NANOS) {
                String verbose = String.format(Locale.ROOT,
                        "sprint-wrap mode=%s actions=%d hash=%d repeats=%d buffer=%.1f",
                        mode, pendingActions, pendingHash, repeats, buffer);
                if (flagAndAlert(verbose) && shouldModifyPackets()) {
                    player.inventory.needResend = true;
                }
                lastFlagNanos = now;
                buffer = 0.0D;
            }
        } else {
            buffer = Math.max(0.0D, buffer - 0.5D);
        }

        disarm();
    }

    private int recordBatch(int hash, int batchStartTick) {
        int endTick = tickCounter;
        int repeats = 1;
        for (int i = 0; i < recentSize; i++) {
            int slot = (recentIndex - 1 - i + BATCH_SLOTS * 2) % BATCH_SLOTS;
            if (recentHash[slot] != hash) continue;
            if (recentStartTick[slot] < batchStartTick
                    && batchStartTick - recentEndTick[slot] <= MAX_REPEAT_GAP_TICKS
                    && endTick - recentStartTick[slot] <= MAX_REPEAT_SPAN_TICKS) {
                repeats++;
            }
        }
        recentHash[recentIndex] = hash;
        recentStartTick[recentIndex] = batchStartTick;
        recentEndTick[recentIndex] = endTick;
        recentIndex = (recentIndex + 1) % BATCH_SLOTS;
        if (recentSize < BATCH_SLOTS) recentSize++;
        return repeats;
    }

    private boolean canArm() {
        if (player.compensatedEntities == null || player.compensatedEntities.self == null) return false;
        if (player.inventory == null) return false;
        return inventoryClosed()
                && !player.inventoryContextActive()
                && !isPushUncertain()
                && System.currentTimeMillis() >= player.inventoryInteractionBlockedUntil;
    }

    private boolean inventoryClosed() {
        if (player.inventory == null) return false;
        return !player.hasInventoryOpen
                && player.inventory.openWindowID == 0
                && player.inventory.serverOpenWindowID == 0
                && !player.inventory.isContainerClosePending();
    }

    private boolean exempt() {
        if (player.compensatedEntities == null || player.compensatedEntities.self == null) return true;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return true;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return true;
        if (player.isGliding || player.wasGliding) return true;
        if (player.packetStateData.lastPacketWasTeleport) return true;
        if (player.getSetbackTeleportUtil().blockOffsets) return true;
        if (isPushUncertain()) return true;
        return System.currentTimeMillis() - player.joinTime < JOIN_GRACE_MS;
    }

    private boolean isPushUncertain() {
        if (player.uncertaintyHandler == null || player.compensatedEntities.self == null) return false;
        if (!player.uncertaintyHandler.pushRange.isEmpty()) return true;
        if (player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(5)) return true;
        if (player.uncertaintyHandler.lastStationaryBoatCollision.hasOccurredSince(5)) return true;
        if (!player.uncertaintyHandler.blockPushes.isEmpty()) return true;
        for (double push : player.uncertaintyHandler.pistonX) {
            if (push != 0.0D) return true;
        }
        for (double push : player.uncertaintyHandler.pistonY) {
            if (push != 0.0D) return true;
        }
        for (double push : player.uncertaintyHandler.pistonZ) {
            if (push != 0.0D) return true;
        }
        return false;
    }

    private void disarm() {
        armed = false;
        resetPending();
    }

    private void resetPending() {
        pendingActions = 0;
        pendingClose = false;
        pendingOpen = false;
        pendingHash = HASH_INIT_FORWARD;
    }

    private Kind classify(PacketReceiveEvent event) {
        PacketTypeCommon type = event.getPacketType();

        if (type == PacketType.Play.Client.ENTITY_ACTION) {
            WrapperPlayClientEntityAction action = new WrapperPlayClientEntityAction(event);
            if (action.getAction() == WrapperPlayClientEntityAction.Action.STOP_SPRINTING) return Kind.STOP;
            if (action.getAction() == WrapperPlayClientEntityAction.Action.START_SPRINTING) return Kind.START;
            return Kind.OTHER;
        }

        if (type == PacketType.Play.Client.CLIENT_STATUS) {
            WrapperPlayClientClientStatus status = new WrapperPlayClientClientStatus(event);
            if (status.getAction() == WrapperPlayClientClientStatus.Action.OPEN_INVENTORY_ACHIEVEMENT) {
                return Kind.OPEN;
            }
            return Kind.OTHER;
        }

        if (type == PacketType.Play.Client.CLICK_WINDOW) return Kind.CLICK;
        if (type == PacketType.Play.Client.CLOSE_WINDOW) return Kind.CLOSE;
        if (isTickPacket(type)) return Kind.TICK;
        if (isWorldAction(type)) return Kind.OTHER;
        return Kind.NONE;
    }

    private static boolean isWorldAction(PacketTypeCommon type) {
        return type == PacketType.Play.Client.USE_ITEM
                || type == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT
                || type == PacketType.Play.Client.INTERACT_ENTITY
                || type == PacketType.Play.Client.ATTACK
                || type == PacketType.Play.Client.PLAYER_DIGGING
                || type == PacketType.Play.Client.HELD_ITEM_CHANGE;
    }

    private enum Kind {
        NONE(0),
        TICK(0),
        OTHER(0),
        STOP(0),
        START(0),
        OPEN(1),
        CLICK(2),
        CLOSE(3);

        private final int role;

        Kind(int role) {
            this.role = role;
        }
    }
}
