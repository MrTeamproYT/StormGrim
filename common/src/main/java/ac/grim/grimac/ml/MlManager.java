package ac.grim.grimac.ml;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.AbstractCheck;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.team.EntityTeam;
import ac.grim.grimac.utils.team.TeamHandler;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import net.kyori.adventure.text.Component;
import org.yaml.snakeyaml.Yaml;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public final class MlManager {
    public static final MlManager INSTANCE = new MlManager();

    private static final long RELATION_GRID = 32L;

    private final Map<UUID, PlayerState> states = new ConcurrentHashMap<>();
    private final Map<String, Relation> relations = new ConcurrentHashMap<>();
    private final Map<UUID, String> knownNames = new ConcurrentHashMap<>();
    private final Map<UUID, Recording> recordings = new ConcurrentHashMap<>();
    private final ArrayDeque<DropRecord> drops = new ArrayDeque<>();
    private final AtomicBoolean loaded = new AtomicBoolean();
    private final AtomicBoolean training = new AtomicBoolean();
    private final Object loadLock = new Object();
    private final Object ioLock = new Object();

    private volatile Path dataFolder;
    private volatile Path modelFile;
    private volatile Path samplesFile;
    private volatile Path datasetsFolder;
    private volatile Path configFile;
    private volatile MlModel model = new MlModel();
    private volatile MlMenuConfig menuConfig = new MlMenuConfig();
    private volatile TrainingResult lastTraining = new TrainingResult(false, "No training has run yet.");
    private volatile boolean enabled = true;
    private volatile int sampleIntervalTicks = 4;
    private volatile long averageWindowMs = 300_000L;
    private volatile int maxSamples = 200_000;
    private volatile int minTrainSamples = 80;
    private volatile double relationDistance = 28.0;
    private volatile long relationDecayMs = 45L * 60L * 1000L;
    private volatile boolean alertEnabled = true;
    private volatile long alertIntervalMs = 2000L;
    private volatile double alertMinScore = 75.0;
    private volatile int sampleCount;
    private volatile long tickCounter;
    private volatile long lastRelationCleanup;
    private volatile int menuConfigReloadCounter;

    private MlManager() {
    }

    public void init() {
        if (loaded.get()) return;
        synchronized (loadLock) {
            if (loaded.get()) return;
            try {
                Path pluginFolder = GrimAPI.INSTANCE.getGrimPlugin().getDataFolder().toPath();
                dataFolder = pluginFolder.resolve("ml");
                Files.createDirectories(dataFolder);
                modelFile = dataFolder.resolve("model.yml");
                samplesFile = dataFolder.resolve("samples.tsv");
                datasetsFolder = dataFolder.resolve("datasets");
                Files.createDirectories(datasetsFolder);
                configFile = dataFolder.resolve("ml.yml");
                menuConfig = MlMenuConfig.load(configFile);
                loadSettings();
                MlModel loadedModel = MlModelIO.load(modelFile);
                model = loadedModel == null ? new MlModel() : loadedModel;
                sampleCount = countLines(samplesFile);
            } catch (Exception ignored) {
                dataFolder = GrimAPI.INSTANCE.getGrimPlugin().getDataFolder().toPath().resolve("ml");
                modelFile = dataFolder.resolve("model.yml");
                samplesFile = dataFolder.resolve("samples.tsv");
                datasetsFolder = dataFolder.resolve("datasets");
                configFile = dataFolder.resolve("ml.yml");
                model = new MlModel();
            }
            loaded.set(true);
        }
    }

    public void reload() {
        loaded.set(false);
        init();
    }

    public void onTick() {
        init();
        if (!enabled) return;
        long now = System.currentTimeMillis();
        tickCounter++;
        menuConfigReloadCounter++;
        if (menuConfigReloadCounter >= 100) {
            menuConfigReloadCounter = 0;
            menuConfig = MlMenuConfig.load(configFile);
            loadSettings();
        }

        List<GrimPlayer> players = new ArrayList<>();
        for (GrimPlayer player : GrimAPI.INSTANCE.getPlayerDataManager().getEntries()) {
            if (player == null || player.platformPlayer == null) continue;
            players.add(player);
            PlayerState state = state(player);
            state.tracker.tick(player);
            state.sameTeamRatio *= 0.995;
        }

        updateRelations(players, now);

        for (GrimPlayer player : players) {
            PlayerState state = states.get(player.getUniqueId());
            if (state == null) continue;
            Violations violations = violations(player);
            List<Teammate> allMates = computeTeammates(player.getUniqueId(), 0);
            List<Teammate> mates = allMates.size() > 3
                    ? new ArrayList<>(allMates.subList(0, 3)) : allMates;
            double maxConfidence = mates.isEmpty() ? 0.0 : mates.get(0).confidence();
            double[] features = state.tracker.snapshot(player, violations.average, violations.max,
                    maxConfidence, state.sameTeamRatio);
            state.features = features;
            double score = model.valid() ? model.predictScore(features) : 0.0;
            if (!Double.isFinite(score)) score = 0.0;
            state.score = clamp(score, 0.0, 100.0);
            state.smoothedScore = clamp(state.scoreEwma.update(state.score), 0.0, 100.0);
            state.window.add(now, state.score);
            state.averageScore = state.window.average();
            state.peakScore = Math.max(state.peakScore, state.score);
            state.averageViolation = violations.average;
            state.maxViolation = violations.max;
            state.topTeammates = mates;
            state.allTeammates = allMates;
            maybeAlert(player, state);
            state.updatedAt = now;
            state.attacks = (int) Math.min(Integer.MAX_VALUE, state.tracker.totalAttacks());
            state.flags = state.tracker.totalFlags();
            state.recentFlags = state.tracker.flagsLast60s();
            state.dataQuality = state.tracker.dataQuality();

            Recording recording = recordings.get(player.getUniqueId());
            if (recording != null && sampleIntervalTicks > 0 && tickCounter % sampleIntervalTicks == 0) {
                appendSample(player, state, recording);
            }
        }

        MlMenuManager.INSTANCE.tick(now);

        if (now - lastRelationCleanup > 60_000L) {
            lastRelationCleanup = now;
            cleanupRelations(now);
        }
    }

    public void onFlag(GrimPlayer player, Check check) {
        if (player == null || check == null) return;
        init();
        PlayerState state = state(player);
        state.tracker.onFlag(check.getCheckName(), check.getViolations());
        state.flags = state.tracker.totalFlags();
        state.recentFlags = state.tracker.flagsLast60s();
    }

    public void onAttack(GrimPlayer player, int entityId) {
        if (player == null) return;
        init();
        boolean hit = player.compensatedEntities != null && player.compensatedEntities.getEntity(entityId) != null;
        state(player).tracker.onAttack(hit);
    }

    public void onWindowOpen(GrimPlayer player, boolean container) {
        if (player == null) return;
        init();
        long now = System.currentTimeMillis();
        PlayerState state = state(player);
        state.tracker.onWindowOpen();
        state.lastWindowOpen = now;
        if (!container) return;
        for (GrimPlayer other : GrimAPI.INSTANCE.getPlayerDataManager().getEntries()) {
            if (other == null || other == player || other.platformPlayer == null) continue;
            if (!sameWorld(player, other)) continue;
            if (distanceSquared(player, other) > 36.0) continue;
            PlayerState otherState = states.get(other.getUniqueId());
            if (otherState == null || now - otherState.lastWindowOpen > 8_000L) continue;
            Relation relation = relation(player, other);
            relation.chestSignals++;
            relation.lastSeen = now;
        }
    }

    public void onWindowClick(GrimPlayer player) {
        if (player == null) return;
        init();
        state(player).tracker.onWindowClick();
    }

    public void onDrop(GrimPlayer player) {
        if (player == null) return;
        init();
        state(player).tracker.onDrop();
        if (player.platformPlayer == null) return;
        DropRecord drop = new DropRecord(player.getUniqueId(), player.platformPlayer.getWorld().getName(),
                player.x, player.y, player.z, System.currentTimeMillis());
        synchronized (drops) {
            drops.addLast(drop);
            while (drops.size() > 256) drops.pollFirst();
        }
    }

    public void onPickup(GrimPlayer player) {
        if (player == null) return;
        init();
        state(player).tracker.onPickup();
        if (player.platformPlayer == null) return;
        long now = System.currentTimeMillis();
        DropRecord match = null;
        synchronized (drops) {
            for (DropRecord drop : drops) {
                if (drop.playerId.equals(player.getUniqueId())) continue;
                if (now - drop.time > 10_000L) continue;
                if (!drop.world.equals(player.platformPlayer.getWorld().getName())) continue;
                double dx = drop.x - player.x;
                double dy = drop.y - player.y;
                double dz = drop.z - player.z;
                if (dx * dx + dy * dy + dz * dz > 144.0) continue;
                match = drop;
                break;
            }
            if (match != null) drops.remove(match);
        }
        if (match != null) {
            Relation relation = relation(match.playerId, player.getUniqueId());
            relation.itemSignals++;
            relation.lastSeen = now;
        }
    }

    public void reset(UUID uuid) {
        if (uuid == null) return;
        states.remove(uuid);
        recordings.remove(uuid);
    }

    public int resetAll() {
        int count = states.size();
        states.clear();
        recordings.clear();
        return count;
    }

    public void onQuit(UUID uuid) {
        if (uuid == null) return;
        Recording recording = recordings.remove(uuid);
        if (recording != null) {
            recording.active = false;
        }
        MlMenuManager.INSTANCE.onQuit(uuid);
    }

    public String startRecording(GrimPlayer player, int label) {
        if (player == null) return "Player is not online.";
        init();
        Recording existing = recordings.get(player.getUniqueId());
        if (existing != null) {
            return "Already recording " + player.getName() + " (" + (existing.label == 1 ? "cheat" : "legit") + ").";
        }
        long now = System.currentTimeMillis();
        String safeName = clean(player.getName()).replaceAll("[^a-zA-Z0-9_.-]", "_");
        String tag = label == 1 ? "cheat" : "legit";
        Path file = datasetsFolder != null ? datasetsFolder.resolve(tag + "-" + safeName + "-" + now + ".tsv") : samplesFile;
        recordings.put(player.getUniqueId(), new Recording(label == 1 ? 1 : 0, now, file));
        return "Recording " + (label == 1 ? "CHEAT" : "LEGIT") + " samples for " + player.getName() + " -> " + (file == null ? "samples.tsv" : file.getFileName());
    }

    public int stopRecording(UUID uuid) {
        Recording recording = recordings.remove(uuid);
        if (recording == null) return 0;
        recording.active = false;
        return recording.count;
    }

    public int stopAllRecordings() {
        int count = 0;
        for (Map.Entry<UUID, Recording> entry : new ArrayList<>(recordings.entrySet())) {
            Recording recording = recordings.remove(entry.getKey());
            if (recording != null) {
                recording.active = false;
                count += recording.count;
            }
        }
        return count;
    }

    public boolean isRecording(UUID uuid) {
        return uuid != null && recordings.containsKey(uuid);
    }

    public boolean trainAsync(int epochs, Consumer<TrainingResult> callback) {
        init();
        if (!training.compareAndSet(false, true)) {
            return false;
        }
        GrimAPI.INSTANCE.getScheduler().getAsyncScheduler().runNow(GrimAPI.INSTANCE.getGrimPlugin(), () -> {
            TrainingResult result;
            try {
                List<MlSample> samples = loadSamples();
                if (samples.size() < minTrainSamples) {
                    throw new IllegalStateException("Not enough samples: " + samples.size() + "/" + minTrainSamples);
                }
                int positives = 0;
                int negatives = 0;
                Set<String> uuids = new HashSet<>();
                for (MlSample sample : samples) {
                    if (sample.cheat()) positives++;
                    else negatives++;
                    uuids.add(sample.uuid());
                }
                if (positives == 0 || negatives == 0) {
                    throw new IllegalStateException("Need both cheat and legit samples (cheat=" + positives + ", legit=" + negatives + ")");
                }
                if (uuids.size() < 2) {
                    throw new IllegalStateException("Need samples from at least two players.");
                }
                int realEpochs = Math.max(10, Math.min(10_000, epochs));
                MlModel trained = MlTrainer.train(samples, MlFeatures.NAMES, realEpochs, System.nanoTime());
                if (trained == null || !trained.valid()) {
                    throw new IllegalStateException("Trainer returned an invalid model.");
                }
                synchronized (ioLock) {
                    MlModelIO.save(trained, modelFile);
                    model = trained;
                    for (PlayerState state : states.values()) {
                        state.window.clear();
                        state.score = 0.0;
                        state.averageScore = 0.0;
                        state.peakScore = 0.0;
                    }
                }
                result = new TrainingResult(true, "Trained " + trained.architecture() + " on " + samples.size()
                        + " samples: accuracy " + percent(trained.accuracy) + ", AUC " + percent(trained.auc)
                        + ", F1 " + percent(trained.f1) + ".");
            } catch (Throwable throwable) {
                String message = throwable.getMessage();
                if (message == null || message.isBlank()) message = throwable.getClass().getSimpleName();
                result = new TrainingResult(false, "Training failed: " + message);
            } finally {
                training.set(false);
            }
            lastTraining = result;
            TrainingResult finalResult = result;
            GrimAPI.INSTANCE.getScheduler().getGlobalRegionScheduler()
                    .execute(GrimAPI.INSTANCE.getGrimPlugin(), () -> {
                        if (callback != null) callback.accept(finalResult);
                    });
        });
        return true;
    }

    public boolean training() {
        return training.get();
    }

    public TrainingResult lastTraining() {
        return lastTraining;
    }

    public MlModel model() {
        init();
        return model;
    }

    public MlMenuConfig menuConfig() {
        init();
        return menuConfig;
    }

    public int sampleCount() {
        init();
        return sampleCount;
    }

    public int minTrainSamples() {
        init();
        return minTrainSamples;
    }

    public String dataPath() {
        init();
        return dataFolder == null ? "ml" : dataFolder.toString();
    }

    public boolean modelValid() {
        return model().valid();
    }

    public double score(UUID uuid) {
        PlayerState state = uuid == null ? null : states.get(uuid);
        return state == null ? 0.0 : state.score;
    }

    public double averageScore(UUID uuid) {
        PlayerState state = uuid == null ? null : states.get(uuid);
        return state == null ? 0.0 : state.averageScore;
    }

    public double peakScore(UUID uuid) {
        PlayerState state = uuid == null ? null : states.get(uuid);
        return state == null ? 0.0 : state.peakScore;
    }

    public int flags(UUID uuid) {
        PlayerState state = uuid == null ? null : states.get(uuid);
        return state == null ? 0 : state.flags;
    }

    public int recentFlags(UUID uuid) {
        PlayerState state = uuid == null ? null : states.get(uuid);
        return state == null ? 0 : state.recentFlags;
    }

    public long sessionMillis(UUID uuid) {
        PlayerState state = uuid == null ? null : states.get(uuid);
        return state == null ? 0 : state.tracker.sessionMillis();
    }

    public int attacks(UUID uuid) {
        PlayerState state = uuid == null ? null : states.get(uuid);
        return state == null ? 0 : state.attacks;
    }

    public Map<String, Integer> topChecks(UUID uuid) {
        PlayerState state = uuid == null ? null : states.get(uuid);
        if (state == null) return Map.of();
        Map<String, Integer> out = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : state.tracker.topChecks(12)) {
            out.put(entry.getKey(), entry.getValue());
        }
        return out;
    }

    public List<Teammate> teammates(UUID uuid, int limit) {
        if (uuid == null) return List.of();
        PlayerState state = states.get(uuid);
        List<Teammate> cached = state == null ? null : state.allTeammates;
        if (cached == null) return computeTeammates(uuid, limit);
        if (limit <= 0 || cached.size() <= limit) return cached;
        return new ArrayList<>(cached.subList(0, limit));
    }

    private List<Teammate> computeTeammates(UUID uuid, int limit) {
        if (uuid == null) return List.of();
        long now = System.currentTimeMillis();
        List<Teammate> out = new ArrayList<>();
        for (Relation relation : relations.values()) {
            UUID other;
            String name;
            if (relation.a.equals(uuid)) {
                other = relation.b;
                name = relation.nameB;
            } else if (relation.b.equals(uuid)) {
                other = relation.a;
                name = relation.nameA;
            } else {
                continue;
            }
            double confidence = relation.confidence(now);
            if (confidence < 3.0) continue;
            out.add(new Teammate(other, name == null || name.isBlank() ? other.toString().substring(0, 8) : name, confidence));
        }
        out.sort(Comparator.comparingDouble(Teammate::confidence).reversed());
        if (limit > 0 && out.size() > limit) return new ArrayList<>(out.subList(0, limit));
        return out;
    }

    public List<PlayerInfo> playerInfos() {
        List<PlayerInfo> out = new ArrayList<>();
        for (GrimPlayer player : GrimAPI.INSTANCE.getPlayerDataManager().getEntries()) {
            if (player == null || player.platformPlayer == null) continue;
            PlayerState state = state(player);
            out.add(info(player, state));
        }
        out.sort(Comparator.comparingInt(PlayerInfo::flags).reversed()
                .thenComparing(Comparator.comparingDouble(PlayerInfo::averageScore).reversed())
                .thenComparing(PlayerInfo::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    public PlayerInfo playerInfo(UUID uuid) {
        if (uuid == null) return null;
        GrimPlayer player = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(uuid);
        if (player == null) return null;
        return info(player, state(player));
    }

    public static String percent(double value) {
        return String.format(Locale.ROOT, "%.2f%%", value);
    }

    private PlayerInfo info(GrimPlayer player, PlayerState state) {
        Map<String, Integer> checks = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : state.tracker.topChecks(12)) checks.put(entry.getKey(), entry.getValue());
        return new PlayerInfo(player.getUniqueId(), player.getName(), state.flags, state.recentFlags,
                state.score, state.smoothedScore, state.averageScore, state.peakScore, state.averageViolation, state.maxViolation,
                state.tracker.sessionMillis(), state.attacks, state.dataQuality, checks, state.allTeammates);
    }

    private void updateRelations(List<GrimPlayer> players, long now) {
        Map<String, List<GrimPlayer>> grid = new HashMap<>();
        for (GrimPlayer player : players) {
            String key = cell(player);
            if (key == null) continue;
            grid.computeIfAbsent(key, ignored -> new ArrayList<>()).add(player);
        }
        double maxDistanceSquared = relationDistance * relationDistance;
        for (GrimPlayer player : players) {
            String cell = cell(player);
            if (cell == null) continue;
            int cellX = (int) Math.floor(player.x / RELATION_GRID);
            int cellZ = (int) Math.floor(player.z / RELATION_GRID);
            String world = world(player);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    List<GrimPlayer> nearby = grid.get(world + "|" + (cellX + dx) + "|" + (cellZ + dz));
                    if (nearby == null) continue;
                    for (GrimPlayer other : nearby) {
                        if (other == player) continue;
                        if (other.getUniqueId().compareTo(player.getUniqueId()) <= 0) continue;
                        if (distanceSquared(player, other) > maxDistanceSquared) continue;
                        boolean sameTeam = sameTeam(player, other);
                        Relation relation = relation(player, other);
                        relation.touch(now, player.getUniqueId(), player.getName(), other.getUniqueId(), other.getName(), sameTeam);
                        if (sameTeam) {
                            PlayerState mine = states.get(player.getUniqueId());
                            PlayerState theirs = states.get(other.getUniqueId());
                            if (mine != null) mine.sameTeamRatio = Math.min(1.0, mine.sameTeamRatio + 0.02);
                            if (theirs != null) theirs.sameTeamRatio = Math.min(1.0, theirs.sameTeamRatio + 0.02);
                        }
                    }
                }
            }
        }
    }

    private void cleanupRelations(long now) {
        for (Map.Entry<String, Relation> entry : new ArrayList<>(relations.entrySet())) {
            Relation relation = entry.getValue();
            if (now - relation.lastSeen > relationDecayMs * 2L && relation.togetherTicks < 200L) {
                relations.remove(entry.getKey(), relation);
            }
        }
    }

    private Relation relation(GrimPlayer first, GrimPlayer second) {
        UUID a = first.getUniqueId();
        UUID b = second.getUniqueId();
        String key = a.compareTo(b) <= 0 ? a + ":" + b : b + ":" + a;
        Relation relation = relations.computeIfAbsent(key, ignored -> a.compareTo(b) <= 0
                ? new Relation(a, b) : new Relation(b, a));
        relation.touchNames(a, first.getName(), b, second.getName());
        return relation;
    }

    private Relation relation(UUID first, UUID second) {
        String key = first.compareTo(second) <= 0 ? first + ":" + second : second + ":" + first;
        Relation relation = relations.computeIfAbsent(key, ignored -> first.compareTo(second) <= 0
                ? new Relation(first, second) : new Relation(second, first));
        String firstName = knownNames.get(first);
        String secondName = knownNames.get(second);
        relation.touchNames(first, firstName, second, secondName);
        return relation;
    }

    private PlayerState state(GrimPlayer player) {
        knownNames.put(player.getUniqueId(), player.getName());
        return states.computeIfAbsent(player.getUniqueId(), ignored -> new PlayerState(
                new MlTracker(player.getUniqueId().toString(), player.getName()), (int) Math.max(10L, averageWindowMs / 1000L)));
    }


    private void maybeAlert(GrimPlayer player, PlayerState state) {
        if (!alertEnabled || !model.valid()) return;
        double score = Math.max(state.smoothedScore, state.averageScore);
        if (score < alertMinScore) return;
        long now = System.currentTimeMillis();
        if (now - state.lastMlAlertAt < alertIntervalMs) return;
        state.lastMlAlertAt = now;
        String text = "%prefix% &7ML &f" + player.getName() + " &7score=&f" + String.format(Locale.ROOT, "%.1f", state.smoothedScore)
                + "% &7avg=&f" + String.format(Locale.ROOT, "%.1f", state.averageScore) + "% &7peak=&f" + String.format(Locale.ROOT, "%.1f", state.peakScore) + "%";
        try {
            Component msg = MessageUtil.miniMessage(MessageUtil.replacePlaceholders(player, text));
            GrimAPI.INSTANCE.getAlertManager().sendAlert(msg, null, player.user.getName());
        } catch (Exception ignored) {
        }
    }
    private void loadSettings() {
        try {
            if (configFile == null || !Files.isRegularFile(configFile)) return;
            Object parsed;
            try (BufferedReader reader = Files.newBufferedReader(configFile, StandardCharsets.UTF_8)) {
                parsed = new Yaml().load(reader);
            }
            if (!(parsed instanceof Map<?, ?> root)) return;
            if (!(root.get("settings") instanceof Map<?, ?> settings)) return;
            enabled = bool(settings.get("enabled"), enabled);
            sampleIntervalTicks = clamp(integer(settings.get("sample-interval-ticks"), sampleIntervalTicks), 0, 20);
            averageWindowMs = clamp(longValue(settings.get("average-window-ms"), averageWindowMs), 5_000L, 3_600_000L);
            maxSamples = clamp(integer(settings.get("max-samples"), maxSamples), 1_000, 2_000_000);
            minTrainSamples = clamp(integer(settings.get("min-train-samples"), minTrainSamples), 20, 100_000);
            relationDistance = clamp(decimal(settings.get("relation-distance"), relationDistance), 4.0, 96.0);
            relationDecayMs = clamp(longValue(settings.get("relation-decay-minutes"), relationDecayMs / 60_000L), 5L, 1440L) * 60_000L;
            alertEnabled = bool(settings.get("alert-enabled"), alertEnabled);
            alertIntervalMs = clamp(longValue(settings.get("alert-interval-ms"), alertIntervalMs), 250L, 60_000L);
            alertMinScore = clamp(decimal(settings.get("alert-min-score"), alertMinScore), 1.0, 100.0);
        } catch (Exception ignored) {
        }
    }

    private void appendSample(GrimPlayer player, PlayerState state, Recording recording) {
        double[] features = state.features;
        if (features == null || features.length != MlFeatures.SIZE) return;
        if (sampleCount >= maxSamples) return;
        long now = System.currentTimeMillis();
        MlSample sample = new MlSample(now, player.getUniqueId().toString(), player.getName(), recording.label, features);
        StringBuilder builder = new StringBuilder(256);
        builder.append(sample.time()).append('\t')
                .append(sample.uuid()).append('\t')
                .append(clean(sample.name())).append('\t')
                .append(sample.label()).append('\t');
        for (int i = 0; i < sample.features().length; i++) {
            if (i > 0) builder.append(',');
            builder.append(sample.features()[i]);
        }
        builder.append('\n');
        synchronized (ioLock) {
            try {
                Path target = recording.file != null ? recording.file : samplesFile;
                Path parent = target.getParent();
                if (parent != null) Files.createDirectories(parent);
                Files.writeString(target, builder.toString(), StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                sampleCount++;
                recording.count++;
            } catch (IOException ignored) {
            }
        }
    }

    private List<MlSample> loadSamples() throws IOException {
        List<MlSample> samples = new ArrayList<>();
        readSamplesFile(samplesFile, samples);
        if (datasetsFolder != null && Files.isDirectory(datasetsFolder)) {
            try (java.util.stream.Stream<Path> files = Files.list(datasetsFolder)) {
                files.filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().endsWith(".tsv"))
                        .sorted()
                        .forEach(p -> readSamplesFile(p, samples));
            }
        }
        return samples;
    }

    private void readSamplesFile(Path file, List<MlSample> samples) {
        if (file == null || !Files.isRegularFile(file)) return;
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) continue;
                String[] parts = line.split("\t", -1);
                if (parts.length != 5) continue;
                try {
                    long time = Long.parseLong(parts[0]);
                    String uuid = parts[1];
                    String name = parts[2];
                    int label = Integer.parseInt(parts[3]);
                    String[] rawFeatures = parts[4].split(",", -1);
                    if (rawFeatures.length != MlFeatures.SIZE) continue;
                    double[] features = new double[rawFeatures.length];
                    for (int i = 0; i < features.length; i++) features[i] = Double.parseDouble(rawFeatures[i]);
                    samples.add(new MlSample(time, uuid, name, label, features));
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (IOException ignored) {
        }
    }

    private int countLines(Path file) {
        int total = countLinesSingle(file);
        if (datasetsFolder != null && Files.isDirectory(datasetsFolder)) {
            try (java.util.stream.Stream<Path> files = Files.list(datasetsFolder)) {
                total += files.filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().endsWith(".tsv"))
                        .mapToInt(this::countLinesSingle)
                        .sum();
            } catch (IOException ignored) {
            }
        }
        return total;
    }

    private int countLinesSingle(Path file) {
        if (file == null || !Files.isRegularFile(file)) return 0;
        try (java.util.stream.Stream<String> lines = Files.lines(file, StandardCharsets.UTF_8)) {
            return (int) Math.min(Integer.MAX_VALUE, lines.count());
        } catch (IOException ignored) {
            return 0;
        }
    }

    private static Violations violations(GrimPlayer player) {
        double sum = 0.0;
        double max = 0.0;
        int count = 0;
        for (AbstractCheck value : player.checkManager.checks) {
            if (!(value instanceof Check check)) continue;
            String name = check.getCheckName();
            if ("Simulation".equals(name) || "WebSimulation".equals(name)) continue;
            double vl = check.getViolations();
            if (vl > 0) {
                sum += vl;
                count++;
                max = Math.max(max, vl);
            }
        }
        return new Violations(count == 0 ? 0.0 : sum / count, max);
    }

    private static boolean sameTeam(GrimPlayer first, GrimPlayer second) {
        TeamHandler firstTeams = first.checkManager.get(TeamHandler.class);
        TeamHandler secondTeams = second.checkManager.get(TeamHandler.class);
        if (firstTeams == null || secondTeams == null) return false;
        EntityTeam firstTeam = firstTeams.getPlayerTeam();
        EntityTeam secondTeam = secondTeams.getPlayerTeam();
        return firstTeam != null && secondTeam != null && firstTeam.name.equals(secondTeam.name);
    }

    private static boolean sameWorld(GrimPlayer first, GrimPlayer second) {
        if (first.platformPlayer == null || second.platformPlayer == null) return false;
        if (first.platformPlayer.getWorld() == null || second.platformPlayer.getWorld() == null) return false;
        return first.platformPlayer.getWorld().getName().equals(second.platformPlayer.getWorld().getName());
    }

    private static double distanceSquared(GrimPlayer first, GrimPlayer second) {
        double dx = first.x - second.x;
        double dy = first.y - second.y;
        double dz = first.z - second.z;
        return dx * dx + dy * dy + dz * dz;
    }

    private static String world(GrimPlayer player) {
        return player.platformPlayer == null || player.platformPlayer.getWorld() == null
                ? "" : player.platformPlayer.getWorld().getName();
    }

    private static String cell(GrimPlayer player) {
        String world = world(player);
        if (world.isEmpty()) return null;
        return world + "|" + (int) Math.floor(player.x / RELATION_GRID) + "|" + (int) Math.floor(player.z / RELATION_GRID);
    }

    private static String clean(String value) {
        if (value == null) return "";
        return value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static long clamp(long value, long min, long max) {
        return Math.max(min, Math.min(max, value));
    }

    private static boolean bool(Object value, boolean fallback) {
        if (value instanceof Boolean bool) return bool;
        if (value instanceof String text) return Boolean.parseBoolean(text);
        return fallback;
    }

    private static int integer(Object value, int fallback) {
        if (value instanceof Number number) return number.intValue();
        if (value instanceof String text) {
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static long longValue(Object value, long fallback) {
        if (value instanceof Number number) return number.longValue();
        if (value instanceof String text) {
            try {
                return Long.parseLong(text.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static double decimal(Object value, double fallback) {
        if (value instanceof Number number) return number.doubleValue();
        if (value instanceof String text) {
            try {
                return Double.parseDouble(text.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    public record Teammate(UUID uuid, String name, double confidence) {
    }

    public record PlayerInfo(UUID uuid, String name, int flags, int recentFlags, double score, double smoothedScore, double averageScore,
                             double peakScore, double averageViolation, double maxViolation, long sessionMillis,
                             int attacks, double dataQuality, Map<String, Integer> checks, List<Teammate> teammates) {
        public String topCheck() {
            String best = "None";
            int count = 0;
            for (Map.Entry<String, Integer> entry : checks.entrySet()) {
                if (entry.getValue() > count) {
                    best = entry.getKey();
                    count = entry.getValue();
                }
            }
            return best;
        }
    }

    public record TrainingResult(boolean success, String message) {
    }

    private record Violations(double average, double max) {
    }

    private record DropRecord(UUID playerId, String world, double x, double y, double z, long time) {
    }

    private record AttackRecord(int entityId, long time, String world, double x, double y, double z) {
    }

    private static final class Recording {
        private final int label;
        private final long startedAt;
        private final Path file;
        private int count;
        private volatile boolean active = true;

        private Recording(int label, long startedAt, Path file) {
            this.label = label;
            this.startedAt = startedAt;
            this.file = file;
        }
    }

    private static final class Relation {
        private final UUID a;
        private final UUID b;
        private volatile String nameA;
        private volatile String nameB;
        private long togetherTicks;
        private volatile long lastSeen;
        private volatile long chestSignals;
        private volatile long itemSignals;
        private volatile long combatSignals;
        private volatile boolean sameTeam;

        private Relation(UUID a, UUID b) {
            this.a = a;
            this.b = b;
        }

        private synchronized void touch(long now, UUID firstId, String firstName, UUID secondId, String secondName,
                                        boolean sameTeam) {
            this.lastSeen = now;
            this.sameTeam = sameTeam;
            this.togetherTicks++;
            if (a.equals(firstId)) {
                this.nameA = firstName;
                this.nameB = secondName;
            } else {
                this.nameA = secondName;
                this.nameB = firstName;
            }
            if (firstId.equals(b)) {
                this.nameB = firstName;
                this.nameA = secondName;
            }
        }

        private synchronized void touchNames(UUID firstId, String firstName, UUID secondId, String secondName) {
            if (a.equals(firstId)) {
                if (firstName != null) this.nameA = firstName;
                if (secondName != null) this.nameB = secondName;
            } else {
                if (firstName != null) this.nameB = firstName;
                if (secondName != null) this.nameA = secondName;
            }
        }

        private double confidence(long now) {
            double timeScore = 1.0 - Math.exp(-togetherTicks / 900.0);
            double interaction = Math.min(1.0, (chestSignals * 2.0 + itemSignals * 3.0 + combatSignals * 2.5) / 24.0);
            double teamScore = sameTeam ? 1.0 : 0.0;
            double recency = lastSeen <= 0 ? 0.0 : Math.max(0.0, 1.0 - (now - lastSeen) / 1_800_000.0);
            double confidence = 100.0 * (0.52 * timeScore + 0.28 * interaction + 0.20 * teamScore) * (0.35 + 0.65 * recency);
            return Math.max(0.0, Math.min(99.99, confidence));
        }
    }

    private static final class PlayerState {
        private final MlTracker tracker;
        private final AverageWindow window;
        private volatile double[] features;
        private volatile double score;
        private volatile double averageScore;
        private volatile double peakScore;
        private volatile double averageViolation;
        private volatile double maxViolation;
        private volatile double sameTeamRatio;
        private volatile List<Teammate> topTeammates = List.of();
        private volatile List<Teammate> allTeammates = List.of();
        private volatile long lastWindowOpen;
        private volatile long updatedAt;
        private volatile int flags;
        private volatile int recentFlags;
        private volatile int attacks;
        private volatile double dataQuality = 100.0;
        private volatile double smoothedScore;
        private final MlEwma scoreEwma = new MlEwma(0.25);
        private volatile long lastMlAlertAt;

        private PlayerState(MlTracker tracker, int seconds) {
            this.tracker = tracker;
            this.window = new AverageWindow(seconds);
        }
    }

    private static final class AverageWindow {
        private final long[] bucketSeconds;
        private final double[] sums;
        private final int[] counts;
        private int index = -1;
        private long currentSecond = -1;
        private double total;
        private long totalCount;

        private AverageWindow(int seconds) {
            int size = Math.max(1, seconds);
            bucketSeconds = new long[size];
            sums = new double[size];
            counts = new int[size];
        }

        private synchronized void add(long nowMillis, double value) {
            long second = nowMillis / 1000L;
            if (currentSecond < 0) {
                currentSecond = second;
                index = 0;
                bucketSeconds[0] = second;
            }
            if (second < currentSecond) {
                for (int i = 0; i < sums.length; i++) {
                    sums[i] = 0.0;
                    counts[i] = 0;
                    bucketSeconds[i] = 0L;
                }
                total = 0.0;
                totalCount = 0;
                currentSecond = second;
                index = 0;
                bucketSeconds[0] = second;
            }
            while (currentSecond < second) {
                index = (index + 1) % sums.length;
                currentSecond++;
                total -= sums[index];
                totalCount -= counts[index];
                sums[index] = 0.0;
                counts[index] = 0;
                bucketSeconds[index] = currentSecond;
            }
            sums[index] += value;
            counts[index]++;
            total += value;
            totalCount++;
        }

        private synchronized double average() {
            return totalCount <= 0 ? 0.0 : total / totalCount;
        }

        private synchronized void clear() {
            for (int i = 0; i < sums.length; i++) {
                sums[i] = 0.0;
                counts[i] = 0;
                bucketSeconds[i] = 0L;
            }
            index = -1;
            currentSecond = -1;
            total = 0.0;
            totalCount = 0;
        }
    }
}
