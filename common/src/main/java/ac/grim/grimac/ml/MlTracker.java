package ac.grim.grimac.ml;

import ac.grim.grimac.player.GrimPlayer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class MlTracker {
    private static final long TEN_MINUTES = 10L * 60L * 1000L;
    private static final int ATTACK_WINDOW_MS = 10000;
    private static final int ROTATION_WINDOW = 120;

    private final String uuid;
    private final String name;
    private final long sessionStart = System.currentTimeMillis();
    private final ArrayDeque<FlagRecord> flags = new ArrayDeque<>();
    private final ArrayDeque<Long> attackTimes = new ArrayDeque<>();
    private final ArrayDeque<Long> attackIntervals = new ArrayDeque<>();
    private final ArrayDeque<Long> gcdWindow = new ArrayDeque<>();
    private final Map<String, Integer> checkCounts = new HashMap<>();
    private final Map<String, Long> checkLast = new HashMap<>();
    private final Map<String, Integer> categoryCounts = new HashMap<>();
    private final long[] yawBins = new long[36];
    private final long[] pitchBins = new long[36];

    private long lastFlagMs;
    private long totalFlags;
    private long totalAttacks;
    private long combatHits;
    private long ticks;
    private long decayTicks;

    private double previousX;
    private double previousY;
    private double previousZ;
    private float previousYaw;
    private float previousPitch;
    private boolean movementPrimed;
    private boolean rotationPrimed;

    private long moveSamples;
    private double horizontalSum;
    private double horizontalSquareSum;
    private double verticalSum;
    private long sprintTicks;
    private long jumpTicks;

    private long rotationSamples;
    private double yawAbsSum;
    private double yawSquareSum;
    private double pitchAbsSum;
    private double pitchSquareSum;
    private double lastYawDelta;
    private double lastPitchDelta;
    private double accelerationSum;
    private long snapTicks;

    private long openCount;
    private long clickCount;
    private long dropCount;
    private long pickupCount;

    private long pingSamples;
    private double pingSum;
    private double lastPing;
    private double pingJitterSum;
    private long offsetSamples;
    private double offsetSum;
    private double offsetMax;

    MlTracker(String uuid, String name) {
        this.uuid = uuid == null ? "" : uuid;
        this.name = name == null ? "" : name;
    }

    String uuid() {
        return uuid;
    }

    String name() {
        return name;
    }

    synchronized void onFlag(String checkName, double violations) {
        long now = System.currentTimeMillis();
        String check = checkName == null ? "Unknown" : checkName;
        flags.addLast(new FlagRecord(now, check, categoryOf(check)));
        while (!flags.isEmpty() && flags.peekFirst().time < now - TEN_MINUTES) {
            flags.pollFirst();
        }
        totalFlags++;
        lastFlagMs = now;
        checkCounts.merge(check, 1, Integer::sum);
        checkLast.put(check, now);
        categoryCounts.merge(categoryOf(check), 1, Integer::sum);
    }

    synchronized void onAttack(boolean hit) {
        long now = System.currentTimeMillis();
        attackTimes.addLast(now);
        trimAttacks(now);
        totalAttacks++;
        if (hit) combatHits++;
        if (!attackTimes.isEmpty() && attackTimes.size() > 1) {
            long previous = 0;
            int index = 0;
            for (long time : attackTimes) {
                if (index++ == attackTimes.size() - 2) {
                    previous = time;
                    break;
                }
            }
            if (previous > 0 && now > previous) {
                attackIntervals.addLast(now - previous);
                while (attackIntervals.size() > 30) attackIntervals.pollFirst();
            }
        }
    }

    synchronized void onWindowOpen() {
        openCount++;
    }

    synchronized void onWindowClick() {
        clickCount++;
    }

    synchronized void onDrop() {
        dropCount++;
    }

    synchronized void onPickup() {
        pickupCount++;
    }

    synchronized void tick(GrimPlayer player) {
        if (player == null) return;
        ticks++;
        decayTicks++;
        long now = System.currentTimeMillis();
        trimAttacks(now);

        if (movementPrimed) {
            double dx = player.x - previousX;
            double dy = player.y - previousY;
            double dz = player.z - previousZ;
            double horizontal = Math.sqrt(dx * dx + dz * dz);
            if (Double.isFinite(horizontal) && Double.isFinite(dy)) {
                moveSamples++;
                horizontalSum += horizontal;
                horizontalSquareSum += horizontal * horizontal;
                verticalSum += dy;
                if (player.isSprinting) sprintTicks++;
                if (dy > 0.08 && !player.onGround) jumpTicks++;
            }
            if (player.uncertaintyHandler != null) {
                double offset = player.uncertaintyHandler.rawOffset;
                if (Double.isFinite(offset)) {
                    offsetSamples++;
                    offsetSum += Math.abs(offset);
                    offsetMax = Math.max(offsetMax, Math.abs(offset));
                }
            }
        } else {
            movementPrimed = true;
        }
        previousX = player.x;
        previousY = player.y;
        previousZ = player.z;

        if (rotationPrimed) {
            double yawDelta = wrapDegrees(player.yaw - previousYaw);
            double pitchDelta = player.pitch - previousPitch;
            double yawAbs = Math.abs(yawDelta);
            double pitchAbs = Math.abs(pitchDelta);
            rotationSamples++;
            yawAbsSum += yawAbs;
            yawSquareSum += yawDelta * yawDelta;
            pitchAbsSum += pitchAbs;
            pitchSquareSum += pitchDelta * pitchDelta;
            accelerationSum += Math.abs(yawDelta - lastYawDelta) + Math.abs(pitchDelta - lastPitchDelta);
            lastYawDelta = yawDelta;
            lastPitchDelta = pitchDelta;
            if (yawAbs + pitchAbs > 25.0) snapTicks++;
            yawBins[Math.min(35, (int) (yawAbs / 10.0))]++;
            pitchBins[Math.min(35, (int) (pitchAbs / 5.0))]++;
            gcdWindow.addLast(Math.round(yawAbs * 1000.0));
            while (gcdWindow.size() > ROTATION_WINDOW) gcdWindow.pollFirst();
        } else {
            rotationPrimed = true;
        }
        previousYaw = player.yaw;
        previousPitch = player.pitch;

        long ping = player.getTransactionPing();
        if (ping >= 0) {
            double value = ping;
            pingSamples++;
            pingSum += value;
            if (pingSamples > 1) pingJitterSum += Math.abs(value - lastPing);
            lastPing = value;
        }

        if (decayTicks >= 1200) {
            decayTicks = 0;
            decay();
        }
    }

    synchronized double[] snapshot(GrimPlayer player, double averageViolation, double maxViolation,
                                   double teammateConfidence, double sameTeamRatio) {
        long now = System.currentTimeMillis();
        trimAttacks(now);
        long sessionMillis = Math.max(1L, now - sessionStart);
        double sessionSeconds = sessionMillis / 1000.0;
        double sessionMinutes = sessionSeconds / 60.0;

        int recent10 = countFlags(now - 10000L, now);
        int recent60 = countFlags(now - 60000L, now);
        int previous60 = countFlags(now - 120000L, now - 60000L);
        Set<String> unique60 = new HashSet<>();
        for (FlagRecord record : flags) {
            if (record.time >= now - 60000L) unique60.add(record.check);
        }

        double[] f = new double[MlFeatures.SIZE];
        f[MlFeatures.FLAGS_TOTAL_PER_MIN] = totalFlags * 60.0 / Math.max(1.0, sessionSeconds);
        f[MlFeatures.FLAGS_RECENT_10S] = recent10;
        f[MlFeatures.FLAGS_RECENT_60S] = recent60;
        f[MlFeatures.FLAGS_UNIQUE_60S] = unique60.size();
        double totalCategory = 0.0;
        for (int value : categoryCounts.values()) totalCategory += value;
        if (totalCategory <= 0.0) totalCategory = 1.0;
        f[MlFeatures.FLAGS_COMBAT_RATIO] = categoryCounts.getOrDefault("combat", 0) / totalCategory;
        f[MlFeatures.FLAGS_MOVEMENT_RATIO] = categoryCounts.getOrDefault("movement", 0) / totalCategory;
        f[MlFeatures.FLAGS_PACKET_RATIO] = categoryCounts.getOrDefault("packet", 0) / totalCategory;
        f[MlFeatures.FLAGS_INVENTORY_RATIO] = categoryCounts.getOrDefault("inventory", 0) / totalCategory;
        f[MlFeatures.FLAGS_WORLD_RATIO] = categoryCounts.getOrDefault("world", 0) / totalCategory;
        f[MlFeatures.AVG_VIOLATION] = finite(averageViolation);
        f[MlFeatures.MAX_VIOLATION] = finite(maxViolation);
        f[MlFeatures.VIOLATION_TREND] = recent60 - previous60;

        int cps = countAttacks(now - 1000L);
        int attacks10s = countAttacks(now - ATTACK_WINDOW_MS);
        int peak = cps;
        for (long time : attackTimes) {
            int value = 0;
            for (long other : attackTimes) {
                if (other >= time && other < time + 1000L) value++;
            }
            peak = Math.max(peak, value);
        }
        f[MlFeatures.CPS_AVG] = attacks10s / 10.0;
        f[MlFeatures.CPS_PEAK] = peak;

        double intervalMean = 0.0;
        double intervalStd = 0.0;
        double intervalMin = Double.MAX_VALUE;
        double intervalMax = 0.0;
        if (!attackIntervals.isEmpty()) {
            double sum = 0.0;
            double squareSum = 0.0;
            for (long interval : attackIntervals) {
                sum += interval;
                squareSum += interval * (double) interval;
                intervalMin = Math.min(intervalMin, interval);
                intervalMax = Math.max(intervalMax, interval);
            }
            intervalMean = sum / attackIntervals.size();
            double variance = squareSum / attackIntervals.size() - intervalMean * intervalMean;
            intervalStd = Math.sqrt(Math.max(0.0, variance));
        }
        f[MlFeatures.ATTACK_INTERVAL_MEAN] = intervalMean;
        f[MlFeatures.ATTACK_INTERVAL_STD] = intervalStd;
        f[MlFeatures.ATTACK_INTERVAL_CV] = intervalMean <= 0.0 ? 0.0 : intervalStd / intervalMean;
        f[MlFeatures.ATTACK_BURSTINESS] = intervalMean <= 0.0 ? 0.0 : (intervalMax - intervalMin) / intervalMean;

        double yawAbsMean = rotationSamples == 0 ? 0.0 : yawAbsSum / rotationSamples;
        double yawVariance = rotationSamples == 0 ? 0.0 : yawSquareSum / rotationSamples - yawAbsMean * yawAbsMean;
        double pitchAbsMean = rotationSamples == 0 ? 0.0 : pitchAbsSum / rotationSamples;
        double pitchVariance = rotationSamples == 0 ? 0.0 : pitchSquareSum / rotationSamples - pitchAbsMean * pitchAbsMean;
        f[MlFeatures.AIM_YAW_ABS_MEAN] = yawAbsMean;
        f[MlFeatures.AIM_PITCH_ABS_MEAN] = pitchAbsMean;
        f[MlFeatures.AIM_YAW_STD] = Math.sqrt(Math.max(0.0, yawVariance));
        f[MlFeatures.AIM_PITCH_STD] = Math.sqrt(Math.max(0.0, pitchVariance));
        f[MlFeatures.AIM_YAW_ENTROPY] = entropy(yawBins);
        f[MlFeatures.AIM_PITCH_ENTROPY] = entropy(pitchBins);
        f[MlFeatures.AIM_SNAP_RATE] = rotationSamples == 0 ? 0.0 : snapTicks / (double) rotationSamples;
        f[MlFeatures.AIM_ACCELERATION_MEAN] = rotationSamples == 0 ? 0.0 : accelerationSum / rotationSamples;
        long gcd = 0L;
        for (long value : gcdWindow) gcd = gcd(gcd, value);
        f[MlFeatures.ROTATION_GCD_MEAN] = gcd / 1000.0;
        f[MlFeatures.ROTATION_GCD_STD] = Math.sqrt(Math.max(0.0, yawVariance)) / 1000.0;
        f[MlFeatures.ROTATION_CONSISTENCY] = yawAbsMean <= 1.0E-6 ? 0.0 : 1.0 / (1.0 + Math.sqrt(Math.max(0.0, yawVariance)) / yawAbsMean);

        double horizontalMean = moveSamples == 0 ? 0.0 : horizontalSum / moveSamples;
        double horizontalVariance = moveSamples == 0 ? 0.0 : horizontalSquareSum / moveSamples - horizontalMean * horizontalMean;
        f[MlFeatures.SPEED_HORIZONTAL_MEAN] = horizontalMean;
        f[MlFeatures.SPEED_HORIZONTAL_STD] = Math.sqrt(Math.max(0.0, horizontalVariance));
        f[MlFeatures.SPEED_VERTICAL_MEAN] = moveSamples == 0 ? 0.0 : verticalSum / moveSamples;
        f[MlFeatures.SPRINT_RATIO] = moveSamples == 0 ? 0.0 : sprintTicks / (double) moveSamples;
        f[MlFeatures.JUMP_RATE] = jumpTicks * 60.0 / Math.max(1.0, sessionSeconds);
        f[MlFeatures.PING] = pingSamples == 0 ? 0.0 : pingSum / pingSamples;
        f[MlFeatures.PING_JITTER] = pingSamples <= 1 ? 0.0 : pingJitterSum / (pingSamples - 1);
        f[MlFeatures.INVENTORY_OPEN_RATE] = openCount * 60.0 / Math.max(1.0, sessionSeconds);
        f[MlFeatures.INVENTORY_CLICK_RATE] = clickCount * 60.0 / Math.max(1.0, sessionSeconds);
        f[MlFeatures.ITEM_DROP_RATE] = dropCount * 60.0 / Math.max(1.0, sessionSeconds);
        f[MlFeatures.ITEM_PICKUP_RATE] = pickupCount * 60.0 / Math.max(1.0, sessionSeconds);
        f[MlFeatures.SESSION_MINUTES] = sessionMinutes;
        f[MlFeatures.TEAMMATE_CONFIDENCE_MAX] = finite(teammateConfidence);
        f[MlFeatures.SAME_TEAM_RATIO] = finite(sameTeamRatio);
        f[MlFeatures.ATTACKS_PER_MIN] = totalAttacks * 60.0 / Math.max(1.0, sessionSeconds);
        f[MlFeatures.TIME_SINCE_LAST_FLAG] = lastFlagMs == 0L ? 600.0 : Math.min(600.0, (now - lastFlagMs) / 1000.0);
        f[MlFeatures.MOVEMENT_OFFSET_MEAN] = offsetSamples == 0 ? 0.0 : offsetSum / offsetSamples;
        f[MlFeatures.MOVEMENT_OFFSET_MAX] = offsetMax;
        f[MlFeatures.COMBAT_HIT_ACCURACY] = totalAttacks == 0 ? 0.0 : combatHits / (double) totalAttacks;

        for (int i = 0; i < f.length; i++) f[i] = finite(f[i]);
        return f;
    }

    synchronized int totalFlags() {
        return (int) Math.min(Integer.MAX_VALUE, totalFlags);
    }

    synchronized int flagsLast60s() {
        long now = System.currentTimeMillis();
        return countFlags(now - 60000L, now);
    }

    synchronized long lastFlagMs() {
        return lastFlagMs;
    }

    synchronized long totalAttacks() {
        return totalAttacks;
    }

    synchronized Map<String, Integer> checkCounts() {
        return new HashMap<>(checkCounts);
    }

    synchronized Map<String, Long> checkLast() {
        return new HashMap<>(checkLast);
    }

    synchronized List<Map.Entry<String, Integer>> topChecks(int limit) {
        List<Map.Entry<String, Integer>> entries = new ArrayList<>(checkCounts.entrySet());
        entries.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        if (entries.size() > limit) return new ArrayList<>(entries.subList(0, limit));
        return entries;
    }

    synchronized long sessionMillis() {
        return Math.max(1L, System.currentTimeMillis() - sessionStart);
    }

    synchronized double dataQuality() {
        long session = sessionMillis();
        double quality = 100.0;
        if (session < 30_000L) quality -= (30_000L - session) / 300.0;
        if (moveSamples < 80) quality -= (80 - moveSamples) * 0.35;
        if (rotationSamples < 40) quality -= (40 - rotationSamples) * 0.45;
        if (totalAttacks < 5) quality -= (5 - totalAttacks) * 2.0;
        double jitter = pingSamples <= 1 ? 0.0 : pingJitterSum / Math.max(1, pingSamples - 1);
        if (jitter > 25.0) quality -= Math.min(20.0, (jitter - 25.0) * 0.15);
        if (offsetMax > 0.2) quality -= Math.min(20.0, (offsetMax - 0.2) * 25.0);
        if (quality < 0.0) quality = 0.0;
        if (quality > 100.0) quality = 100.0;
        return quality;
    }

    private int countFlags(long from, long to) {
        int count = 0;
        for (FlagRecord record : flags) {
            if (record.time >= from && record.time < to) count++;
        }
        return count;
    }

    private int countAttacks(long from) {
        int count = 0;
        for (long time : attackTimes) {
            if (time >= from) count++;
        }
        return count;
    }

    private void trimAttacks(long now) {
        while (!attackTimes.isEmpty() && attackTimes.peekFirst() < now - ATTACK_WINDOW_MS) {
            attackTimes.pollFirst();
        }
    }

    private void decay() {
        horizontalSum *= 0.5;
        horizontalSquareSum *= 0.5;
        verticalSum *= 0.5;
        moveSamples = Math.max(1L, Math.round(moveSamples * 0.5));
        sprintTicks = Math.round(sprintTicks * 0.5);
        jumpTicks = Math.round(jumpTicks * 0.5);
        yawAbsSum *= 0.5;
        yawSquareSum *= 0.5;
        pitchAbsSum *= 0.5;
        pitchSquareSum *= 0.5;
        accelerationSum *= 0.5;
        rotationSamples = Math.max(1L, Math.round(rotationSamples * 0.5));
        snapTicks = Math.round(snapTicks * 0.5);
        pingSum *= 0.5;
        pingJitterSum *= 0.5;
        pingSamples = Math.max(1L, Math.round(pingSamples * 0.5));
        offsetSum *= 0.5;
        offsetMax *= 0.5;
        offsetSamples = Math.max(1L, Math.round(offsetSamples * 0.5));
        openCount = Math.round(openCount * 0.5);
        clickCount = Math.round(clickCount * 0.5);
        dropCount = Math.round(dropCount * 0.5);
        pickupCount = Math.round(pickupCount * 0.5);
        for (int i = 0; i < yawBins.length; i++) yawBins[i] /= 2;
        for (int i = 0; i < pitchBins.length; i++) pitchBins[i] /= 2;
    }

    private static double entropy(long[] bins) {
        long total = 0;
        for (long value : bins) total += value;
        if (total <= 0) return 0.0;
        double entropy = 0.0;
        for (long value : bins) {
            if (value <= 0) continue;
            double probability = value / (double) total;
            entropy -= probability * Math.log(probability);
        }
        return entropy / Math.log(bins.length);
    }

    private static String categoryOf(String checkName) {
        String name = checkName.toLowerCase(Locale.ROOT);
        if (containsAny(name, "aim", "autoclicker", "reach", "hitbox", "trigger", "killaura", "freezeattack",
                "multiinteract", "backtrack", "combat", "criticals", "swordblock", "autoblock", "autoclicker")) {
            return "combat";
        }
        if (containsAny(name, "inventory", "autototem", "autoswap", "chest", "window", "item")) {
            return "inventory";
        }
        if (containsAny(name, "packet", "transaction", "ping", "timer", "post", "badpackets", "crash", "exploit",
                "packetorder", "multiactions")) {
            return "packet";
        }
        if (containsAny(name, "prediction", "simulation", "fly", "speed", "motion", "noslow", "phase", "ground",
                "jump", "elytra", "boat", "vehicle", "sprint", "step", "noslowdown")) {
            return "movement";
        }
        if (containsAny(name, "scaffold", "block", "break", "place", "nuker", "ghostblock", "airliquid", "chest",
                "world", "interact")) {
            return "world";
        }
        return "other";
    }

    private static boolean containsAny(String value, String... needles) {
        for (String needle : needles) {
            if (value.contains(needle)) return true;
        }
        return false;
    }

    private static double wrapDegrees(double value) {
        double wrapped = value % 360.0;
        if (wrapped >= 180.0) wrapped -= 360.0;
        if (wrapped < -180.0) wrapped += 360.0;
        return wrapped;
    }

    private static long gcd(long a, long b) {
        a = Math.abs(a);
        b = Math.abs(b);
        while (b != 0) {
            long value = a % b;
            a = b;
            b = value;
        }
        return a;
    }

    private static double finite(double value) {
        return Double.isFinite(value) ? Math.max(-1_000_000.0, Math.min(1_000_000.0, value)) : 0.0;
    }

    private record FlagRecord(long time, String check, String category) {
    }
}
