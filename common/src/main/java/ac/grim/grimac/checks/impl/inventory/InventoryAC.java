package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow;

import java.util.Locale;

import static com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying.isFlying;

/**
 * FlowSRC's SilentInventory keeps the client inventory screen open while it
 * closes the server-side player inventory. Player-inventory clicks are queued
 * and written directly after the 1.21.2+ client tick-end packet, whereas a
 * vanilla client sends an inventory click from its input/screen handler and
 * normally not in the same flush as the tick-end packet.
 *
 * <p>The check deliberately requires a run of such clicks while the player is
 * slowing down for each click, plus a quick player-inventory close. A single
 * coincidental click after tick-end must not flag.</p>
 */
@CheckData(name = "InventoryAC", stableKey = "grim.inventory.tick_end_click", setback = 1, decay = 0.25, experimental = true, description = "Inventory clicks released immediately after client tick end")
public class InventoryAC extends InventoryCheck {


    private static final long TICK_END_MAX_DELAY_NANOS = 5_000_000L;
    private static final long LEGACY_ALIGNED_DELAY_NANOS = 1_000_000L;
    private static final long STREAK_MAX_GAP_MS = 5000L;
    private static final long STREAK_MIN_SPAN_MS = 500L;
    private static final int STREAK_MIN_CLICKS = 6;
    private static final long CLOSE_MAX_DELAY_MS = 350L;
    private static final long MOVED_RECENTLY_MS = 1500L;
    private static final double CLICK_MAX_SPEED = 0.08;
    private static final long JOIN_GRACE_MS = 5000L;

    private boolean tickEndPending;
    private long tickEndNanos;
    private boolean preTickClickPending;
    private long preTickClickNanos;
    private long lastMoveAt;
    private int streak;
    private long firstStreakClickAt;
    private long lastStreakClickAt;

    public InventoryAC(GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {


        return true;
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        long now = System.currentTimeMillis();

        if (event.getPacketType() == PacketType.Play.Client.CLIENT_TICK_END) {
            long tickNanos = System.nanoTime();
            boolean syntheticTickEnd = player.packetStateData.knownInput.moving()
                    && !player.isSprinting && !player.isSneaking
                    && player.inventoryInteractionUntil > now
                    && !player.inventoryContextActive();
            if (syntheticTickEnd) return;

            if (preTickClickPending && tickNanos - preTickClickNanos <= TICK_END_MAX_DELAY_NANOS) {
                if (streak == 0) firstStreakClickAt = lastStreakClickAt;
                streak++;
            }
            preTickClickPending = false;
            tickEndPending = true;
            tickEndNanos = tickNanos;
            return;
        }

        boolean afterTickEnd = tickEndPending
                && System.nanoTime() - tickEndNanos <= TICK_END_MAX_DELAY_NANOS;
        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW
                || isFlying(event.getPacketType())) {
            tickEndPending = false;
        }

        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            WrapperPlayClientCloseWindow close = new WrapperPlayClientCloseWindow(event);
            boolean synthesized = isSyntheticClose() || activeCloseTransaction() != NONE || closePacketsToSkip() > 0;
            super.onPacketReceive(event);
            if (synthesized || event.isCancelled()) return;
            handleClose(close, now);
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            boolean synthesized = activeCloseTransaction() != NONE || closePacketsToSkip() > 0;
            super.onPacketReceive(event);
            if (synthesized || event.isCancelled()) {
                resetStreak();
                return;
            }
            handleClick(event, now, afterTickEnd);
            return;
        }

        super.onPacketReceive(event);

        if (isFlying(event.getPacketType())) {
            double dx = player.x - player.lastX;
            double dz = player.z - player.lastZ;
            if (Math.hypot(dx, dz) > 0.05) {
                lastMoveAt = now;
            }


            if (preTickClickPending) {
                long tickNanos = System.nanoTime();
                boolean closeEnough = tickNanos - preTickClickNanos <= LEGACY_ALIGNED_DELAY_NANOS;
                preTickClickPending = false;



                boolean tickEndPath = (player.supportsEndTick() || player.canSkipTicks())
                        && event.getPacketType() == PacketType.Play.Client.PLAYER_FLYING;
                if (tickEndPath && closeEnough && player.inventory.isPlayerInventoryWindow(0)) {
                    if (streak == 0) firstStreakClickAt = lastStreakClickAt;
                    streak++;
                }
            }
        }
    }

    private void handleClick(PacketReceiveEvent event, long now, boolean afterTickEnd) {
        WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);

        if (!isPlayerInventoryWindow(click.getWindowId())) return;
        if (click.getSlot() < 0) return;
        if (now - player.joinTime < JOIN_GRACE_MS) return;
        if (player.compensatedEntities.self == null) return;

        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR
                || player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead
                || player.packetStateData.lastPacketWasTeleport
                || player.getSetbackTeleportUtil().blockOffsets
                || isPushUncertain()) {
            resetStreak();
            return;
        }

        double dx = player.x - player.lastX;
        double dz = player.z - player.lastZ;
        boolean stationary = Math.hypot(dx, dz) <= CLICK_MAX_SPEED;
        boolean movedRecently = lastMoveAt > 0L && now - lastMoveAt <= MOVED_RECENTLY_MS;

        if (!afterTickEnd || !stationary || !movedRecently) {
            if (!afterTickEnd && stationary && movedRecently) {


                preTickClickPending = true;
                preTickClickNanos = System.nanoTime();
                if (lastStreakClickAt == 0L || now - lastStreakClickAt > STREAK_MAX_GAP_MS) {
                    firstStreakClickAt = now;
                }
                lastStreakClickAt = now;
                return;
            }
            preTickClickPending = false;
            resetStreak();
            return;
        }

        if (streak == 0) {
            firstStreakClickAt = now;
        } else if (now - lastStreakClickAt > STREAK_MAX_GAP_MS) {
            streak = 0;
            firstStreakClickAt = now;
        }

        streak++;
        lastStreakClickAt = now;
    }

    private void handleClose(WrapperPlayClientCloseWindow close, long now) {
        if (!isPlayerInventoryWindow(close.getWindowId())) return;
        if (!isRealClose(close.getWindowId())) return;

        long closeDelay = now - lastStreakClickAt;
        long span = now - firstStreakClickAt;
        if (streak < STREAK_MIN_CLICKS || lastStreakClickAt == 0L
                || closeDelay < 0L || closeDelay > CLOSE_MAX_DELAY_MS
                || span < STREAK_MIN_SPAN_MS) {
            return;
        }

        if (flagAndAlert(String.format(Locale.ROOT,
                "tick-end clicks=%d span=%dms close=%dms", streak, span, closeDelay))) {
            if (shouldModifyPackets()) {
                player.inventory.needResend = true;
                closeInventory();
            }
            resetStreak();
        } else {
            reward();
        }
    }

    private void resetStreak() {
        streak = 0;
        firstStreakClickAt = 0L;
        lastStreakClickAt = 0L;
        preTickClickPending = false;
    }
}
