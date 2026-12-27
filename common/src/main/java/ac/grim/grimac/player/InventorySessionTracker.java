package ac.grim.grimac.player;

/**
 * Per-player canonical inventory episode state.
 *
 * <p>Checks must read this instead of keeping their own open/close clocks.
 * A single episode survives quick fake-close/reopen cycles, so grace windows
 * cannot be reset by closing and reopening the GUI every tick.</p>
 */
public final class InventorySessionTracker {
    private volatile long episodeId;
    private volatile long startAt;
    private volatile long lastOpenAt;
    private volatile long lastCloseAt;
    private volatile long lastClickAt;
    private volatile long lastMoveAt;
    private volatile long accumulatedActiveMs;
    private volatile long accumulatedSince;
    private volatile boolean open;
    private volatile long totalTicks;
    private volatile long exemptTicks;
    private volatile double suspicionCarry;

    public void startEpisode(long now) {
        episodeId++;
        startAt = now;
        accumulatedActiveMs = 0L;
        accumulatedSince = now;
        totalTicks = 0L;
        exemptTicks = 0L;
        suspicionCarry = 0.0D;
        open = true;
    }

    public void onOpen(long now) {
        if (!open && startAt == 0L) {
            startEpisode(now);
            return;
        }
        if (open) {
            if (lastCloseAt > 0L && now - lastCloseAt > 1500L) {
                startEpisode(now);
                return;
            }
            lastOpenAt = now;
            return;
        }
        open = true;
        accumulatedSince = now;
        lastOpenAt = now;
    }

    public void onClose(long now) {
        lastCloseAt = now;
        if (open && accumulatedSince > 0L) {
            accumulatedActiveMs += Math.max(0L, now - accumulatedSince);
        }
        open = false;
    }

    public void onClick(long now, boolean wasOpenBeforeClick, boolean confirmedCycle) {
        lastClickAt = now;
        if (!open) {


            if (startAt == 0L) {
                startEpisode(now);
            } else if (confirmedCycle) {
                open = true;
                accumulatedSince = now;
            }
        }
    }

    public void onMove(long now, double horizontalDistance) {
        if (horizontalDistance > 0.05D) {
            lastMoveAt = now;
        }
    }

    public long episodeId() {
        return episodeId;
    }

    public long startAt() {
        return startAt;
    }

    public long lastOpenAt() {
        return lastOpenAt;
    }

    public long lastCloseAt() {
        return lastCloseAt;
    }

    public long lastClickAt() {
        return lastClickAt;
    }

    public long lastMoveAt() {
        return lastMoveAt;
    }

    public long accumulatedActiveMs(long now) {
        if (!open || accumulatedSince == 0L) return accumulatedActiveMs;
        return accumulatedActiveMs + Math.max(0L, now - accumulatedSince);
    }

    public boolean isOpen() {
        return open;
    }

    /** Counts a packet tick for the long-window exempt-share guard. */
    public void recordTick(boolean suspiciousContext) {
        if (suspiciousContext) {
            totalTicks++;
        } else {

            if (totalTicks > 0L) totalTicks--;
            if (exemptTicks > 0L) exemptTicks--;
        }
    }

    /**
     * Records that a check skipped this tick because of a legitimate exemption
     * (knockback, vehicle, water, etc.). Suspicion is carried into the episode
     * instead of being wiped by the exemption.
     */
    public void recordExemption() {
        exemptTicks++;
        suspicionCarry = Math.min(1.0D, suspicionCarry + 0.1D);
    }

    public double exemptRatio() {
        if (totalTicks <= 0L) return 0.0D;
        return Math.min(1.0D, (double) exemptTicks / (double) totalTicks);
    }

    public double suspicionCarry() {
        return suspicionCarry;
    }
}
