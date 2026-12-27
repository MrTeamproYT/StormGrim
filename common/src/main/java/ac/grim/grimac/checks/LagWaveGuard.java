package ac.grim.grimac.checks;

import ac.grim.grimac.api.config.ConfigManager;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Anti-FP lag-wave detector. NEVER suppresses flags, violations, alerts or enforcement —
 * only provides a diagnostic boolean for checks that want to report it. This avoids the
 * server-wide "invulnerability window" that a coordinated group of alts could trigger.
 */
public final class LagWaveGuard {
    public static final LagWaveGuard INSTANCE = new LagWaveGuard();

    private static final long WINDOW_MS = 500L;
    private static final long ACTIVE_MS = 1000L;

    private final Deque<long[]> events = new ArrayDeque<>(); // {timestamp, playerHash}
    private volatile boolean enabled = true;
    private volatile int threshold = 6;
    private volatile long lastWaveAt = 0L;

    private LagWaveGuard() {}

    public void reload(ConfigManager config) {
        enabled = config.getBooleanElse("lag-wave-guard.enabled", true);
        threshold = Math.max(2, config.getIntElse("lag-wave-guard.players-per-500ms", 6));
    }

    /** Diagnostic only: true during a detected server-wide lag wave. */
    public boolean isWaveActive() {
        return enabled && System.currentTimeMillis() - lastWaveAt <= ACTIVE_MS;
    }

    /** Observe a flag without ever suppressing it. */
    public void onFlag(UUID uuid) {
        if (!enabled) return;
        long now = System.currentTimeMillis();
        synchronized (events) {
            while (!events.isEmpty() && now - events.peekFirst()[0] > WINDOW_MS) events.pollFirst();
            int hash = uuid == null ? 0 : uuid.hashCode();
            for (long[] e : events) if (e[1] == hash) return;
            events.addLast(new long[]{now, hash});
            Set<Long> distinct = new HashSet<>();
            for (long[] e : events) distinct.add(e[1]);
            if (distinct.size() >= threshold) {
                lastWaveAt = now;
                events.clear();
            }
        }
    }

    public void reset() {
        synchronized (events) { events.clear(); }
        lastWaveAt = 0L;
    }
}
