package ac.grim.grimac.manager;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.particle.Particle;
import com.github.retrooper.packetevents.protocol.particle.data.ParticleDustData;
import com.github.retrooper.packetevents.protocol.particle.type.ParticleType;
import com.github.retrooper.packetevents.protocol.particle.type.ParticleTypes;
import com.github.retrooper.packetevents.protocol.sound.Sound;
import com.github.retrooper.packetevents.protocol.sound.SoundCategory;
import com.github.retrooper.packetevents.protocol.sound.Sounds;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3f;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerParticle;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerListHeaderAndFooter;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerPositionAndLook;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSoundEffect;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import io.github.retrooper.packetevents.adventure.serializer.legacy.LegacyComponentSerializer;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Particle + tablist animation punishment: 30 distinct particle shows that lift the victim
 * upward, then drag them down, then kill and apply ban/kick. Never modifies the real world.
 */
public final class EffectPunishManager {
    public static final EffectPunishManager INSTANCE = new EffectPunishManager();

    public static final int COSMETIC_TELEPORT_ID_BASE = 1_800_000_000;
    private static final int ANIMATION_TICKS = 50;
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private static final String[] MODES = {
            "sculk", "sand", "freeze", "void", "lava", "drain", "crumble", "roots", "amethyst", "warden",
            "soul", "star", "blood", "spark", "cherry", "end", "nether", "honey", "snow", "bubble",
            "crystal", "flame", "smoke", "spore", "portal", "gust", "dragon", "hearts", "notes", "prism",
            "chains",
            // 50 extra custom animations
            "aurora", "nebula", "supernova", "blackhole", "meteor", "comet", "eclipse", "solar", "lunar", "zodiac",
            "rainbow", "violet", "emerald", "ruby", "sapphire", "gold", "copper", "obsidian", "quartz", "pearl",
            "toxic", "acid", "venom", "plasma", "quantum", "cyber", "neon", "laser", "matrix", "glitch",
            "voidwalk", "phantom", "shadow", "spectre", "wraith", "reaper", "judgement", "apocalypse", "purge", "sanctify",
            "blossom", "wildflower", "autumn", "frostbite", "blizzard", "monsoon", "wildfire", "inferno", "starfall", "galaxy"
    };

    private final Map<UUID, Integer> lastDamagerId = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveEffect> active = new ConcurrentHashMap<>();

    private boolean enabled = true;
    private String banCommand = "ban %player% %time% %reason%";
    private String tempbanCommand = "tempban %player% %time% %reason%";
    private String kickCommand = "kick %player% %reason%";
    private String defaultAnimation = "sculk";
    private String killCommand = "kill %player%";
    private String tabHeader = "&c&lSTORMGRIM &8| &b%animation%";
    private String tabFooter = "&7Victim: &f%player%&8 | &7Progress: &b%bar% &f%percent%%\n&8Reason: &7%reason%";

    private EffectPunishManager() {}

    public void reload(Map<String, Object> cfg) {
        if (cfg == null) return;
        enabled = bool(cfg, "enabled", enabled);
        banCommand = str(cfg, "ban-command", banCommand);
        tempbanCommand = str(cfg, "tempban-command", tempbanCommand);
        kickCommand = str(cfg, "kick-command", kickCommand);
        defaultAnimation = str(cfg, "default-animation", defaultAnimation);
        killCommand = str(cfg, "kill-command", killCommand);
        tabHeader = str(cfg, "tab-header", tabHeader);
        tabFooter = str(cfg, "tab-footer", tabFooter);
    }

    private static String str(Map<String, Object> c, String k, String d) {
        Object v = c.get(k);
        return v == null ? d : String.valueOf(v);
    }
    private static boolean bool(Map<String, Object> c, String k, boolean d) {
        Object v = c.get(k);
        if (v instanceof Boolean b) return b;
        return v == null ? d : Boolean.parseBoolean(String.valueOf(v));
    }

    public boolean isEnabled() { return enabled; }
    public String[] modes() { return MODES.clone(); }
    public String defaultAnimation() { return defaultAnimation; }

    public void onDamagePacketSend(GrimPlayer target, PacketSendEvent event) {
        if (target == null || event.getPacketType() != PacketType.Play.Server.DAMAGE_EVENT) return;
        try {
            com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDamageEvent dmg =
                    new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDamageEvent(event);
            int source = dmg.getSourceDirectId() > 0 ? dmg.getSourceDirectId() : dmg.getSourceCauseId();
            if (source > 0) lastDamagerId.put(target.getUniqueId(), source);
        } catch (Exception ignored) {}
    }

    public void onQuit(UUID uuid) {
        ActiveEffect fx = active.get(uuid);
        if (fx != null) cleanup(fx);
        lastDamagerId.remove(uuid);
    }

    public boolean isBusy(UUID uuid) { return active.containsKey(uuid); }

    public void start(GrimPlayer target, String action, String time, String reason, String animation) {
        if (target == null || target.user == null || target.platformPlayer == null) return;
        try {
            Map<String, Object> cfg = GrimAPI.INSTANCE.getConfigManager().getConfig()
                    .getMapElse("effect-punish", new java.util.HashMap<>());
            reload(cfg);
        } catch (Exception ignored) {}
        if (!enabled) { applyImmediate(target, action, time, reason); return; }
        if (active.containsKey(target.getUniqueId())) return;

        String anim = animation == null || animation.isBlank() ? defaultAnimation : animation.toLowerCase(Locale.ROOT);
        boolean known = false;
        for (String m : MODES) if (m.equals(anim)) known = true;
        if (!known) anim = defaultAnimation;

        ActiveEffect fx = new ActiveEffect(target, action, time == null ? "" : time,
                reason == null ? "" : reason, target.platformPlayer.getPosition(), anim);
        active.put(target.getUniqueId(), fx);

        target.blockInventoryInteractions();
        fx.ownsBlockOffsets = !target.getSetbackTeleportUtil().blockOffsets;
        if (fx.ownsBlockOffsets) target.getSetbackTeleportUtil().blockOffsets = true;

        GrimAPI.INSTANCE.getScheduler().getEntityScheduler().run(
                target.platformPlayer, GrimAPI.INSTANCE.getGrimPlugin(),
                () -> tick(fx), () -> cleanup(fx));
    }

    private void tick(ActiveEffect fx) {
        try {
            if (active.get(fx.target.getUniqueId()) != fx) return;
            if (fx.step >= ANIMATION_TICKS) { finish(fx); return; }
            fx.step++;
            GrimPlayer target = fx.target;
            Vector3d origin = fx.origin;
            float t = (float) fx.step / ANIMATION_TICKS;

            // Phase 1 (0..0.45): lift the victim upward; Phase 2: hover; Phase 3: drag back down.
            Vector3d pos = liftAndSink(fx, origin, t);
            int teleportId = fx.teleportId++;
            target.getSetbackTeleportUtil().sendCosmeticTeleport(pos, target.yaw, target.pitch, teleportId);

            emitParticles(fx, origin, pos, t);
            sendTablist(fx, t);
            playModeSound(fx, origin, pos, t);

            GrimAPI.INSTANCE.getScheduler().getEntityScheduler().runDelayed(
                    target.platformPlayer, GrimAPI.INSTANCE.getGrimPlugin(),
                    () -> tick(fx), () -> cleanup(fx), 1);
        } catch (Exception e) {
            cleanup(fx);
        }
    }

    private Vector3d liftAndSink(ActiveEffect fx, Vector3d o, float t) {
        if (fx.animation.equals("chains")) {
            // 0..0.30: cloud lifts victim up; 0.30..0.75: held by chains, trembling;
            // 0.75..1.0: pulled tight / dragged down slightly as chains wrap.
            if (t < 0.30f) return new Vector3d(o.getX(), o.getY() + 5.0 * ease(t / 0.30f), o.getZ());
            if (t < 0.75f) {
                double quiver = Math.sin(fx.step * 1.3f) * 0.04;
                return new Vector3d(o.getX() + quiver, o.getY() + 5.0 + quiver, o.getZ());
            }
            float d = (t - 0.75f) / 0.25f;
            return new Vector3d(o.getX(), o.getY() + 5.0 - 3.0 * ease(d), o.getZ());
        }
        double rise;
        if (t < 0.45f) {
            rise = 4.5 * ease(t / 0.45f);              // lift up ~4.5 blocks
        } else if (t < 0.65f) {
            rise = 4.5 + Math.sin((t - 0.45f) * 10f) * 0.35f; // hover / tremble
        } else {
            float d = (t - 0.65f) / 0.35f;
            rise = 4.5 * (1 - ease(d)) - 8.0 * ease(d); // pulled down into the ground
        }
        return new Vector3d(o.getX(), o.getY() + rise, o.getZ());
    }

    /** The chains scene: cloud lift → restraining chains → wrapping spiral → cloud departure. */
    private void emitChainsScene(ActiveEffect fx, Vector3d origin, Vector3d pos, float t) {
        GrimPlayer target = fx.target;
        ClientVersion version = target.getClientVersion();
        boolean modern = version != null && version.isNewerThanOrEquals(ClientVersion.V_1_13);
        Particle<?> cloud = new Particle<>(ParticleTypes.CLOUD);
        Particle<?> link = modern ? new Particle<>(ParticleTypes.DUST, new ParticleDustData(1.4f, 150, 155, 165))
                : new Particle<>(ParticleTypes.CRIT);
        Particle<?> spark = new Particle<>(ParticleTypes.END_ROD);

        if (t < 0.30f) {
            // Phase 1: soft cloud beneath the player, lifting them upward.
            for (int i = 0; i < 22; i++) {
                double a = (i / 22.0) * Math.PI * 2 + fx.step * 0.12;
                double r = 0.5 + (i % 4) * 0.35;
                target.user.sendPacket(new WrapperPlayServerParticle(cloud, true,
                        new Vector3d(pos.getX() + Math.cos(a) * r,
                                pos.getY() - 0.8 + (i % 3) * 0.15,
                                pos.getZ() + Math.sin(a) * r),
                        new Vector3f(0f, 0.18f, 0f), 0.0f, 8));
            }
            play(target, Sounds.ENTITY_WIND_CHARGE_WIND_BURST, pos, 0.4f, 0.9f);
        } else if (t < 0.55f) {
            // Phase 2: chains appear from all sides and restrain the victim (wide ring).
            for (int i = 0; i < 28; i++) {
                double a = (i / 28.0) * Math.PI * 2;
                double y = pos.getY() - 1.2 + (i / 28.0) * 2.8;
                double r = 2.2 - (t - 0.30f) * 1.2;
                target.user.sendPacket(new WrapperPlayServerParticle(i % 3 == 0 ? spark : link, true,
                        new Vector3d(pos.getX() + Math.cos(a) * r, y, pos.getZ() + Math.sin(a) * r),
                        new Vector3f(0f, 0f, 0f), 0.0f, 6));
            }
            play(target, Sounds.BLOCK_CHAIN_STEP, pos, 0.6f, 0.7f);
        } else {
            // Phase 3: chains spiral inward and wrap tightly around the victim.
            float wrap = (t - 0.55f) / 0.45f;
            for (int strand = 0; strand < 6; strand++) {
                double base = (strand / 6.0) * Math.PI * 2 + fx.step * 0.28;
                for (int j = 0; j < 8; j++) {
                    double y = pos.getY() - 1.0 + j * 0.28;
                    double r = 1.8 * (1 - wrap) + 0.35;
                    double a = base + j * 0.35 * wrap;
                    target.user.sendPacket(new WrapperPlayServerParticle(j % 3 == 0 ? spark : link, true,
                            new Vector3d(pos.getX() + Math.cos(a) * r, y, pos.getZ() + Math.sin(a) * r),
                            new Vector3f(0f, 0.02f, 0f), 0.0f, 4));
                }
            }
            play(target, Sounds.ENTITY_WARDEN_HEARTBEAT, pos, 0.8f, 0.6f + wrap * 0.5f);
        }
    }

    /** After the kill: the cloud calmly floats upward and fades away. */
    private void cloudDeparture(GrimPlayer target, Vector3d origin) {
        Particle<?> cloud = new Particle<>(ParticleTypes.CLOUD);
        for (int step = 0; step < 12; step++) {
            float p = step / 11f;
            Vector3d pos = new Vector3d(origin.getX(), origin.getY() + 5.0 + p * 6.0, origin.getZ());
            int amount = Math.max(1, (int) (9 - p * 7));
            for (int i = 0; i < 14; i++) {
                double a = (i / 14.0) * Math.PI * 2 + p * 2.0;
                double r = 1.6 + p * 1.2;
                try {
                    target.user.sendPacket(new WrapperPlayServerParticle(cloud, true,
                            new Vector3d(pos.getX() + Math.cos(a) * r, pos.getY(), pos.getZ() + Math.sin(a) * r),
                            new Vector3f(0f, 0.03f, 0f), 0.0f, amount));
                } catch (Exception ignored) {}
            }
        }
    }

    private void sendTablist(ActiveEffect fx, float t) {
        int filled = (int) Math.round(t * 20);
        StringBuilder bar = new StringBuilder("[");
        for (int i = 0; i < 20; i++) bar.append(i < filled ? '█' : '░');
        bar.append(']');
        String name = fx.target.user.getName() == null ? "Unknown" : fx.target.user.getName();
        String header = tabHeader.replace("%animation%", fx.animation.toUpperCase(Locale.ROOT))
                .replace("%player%", name);
        String footer = tabFooter.replace("%player%", name)
                .replace("%bar%", bar.toString())
                .replace("%percent%", String.valueOf((int) (t * 100)))
                .replace("%reason%", fx.reason.isBlank() ? "—" : fx.reason);
        try {
            fx.target.user.sendPacket(new WrapperPlayServerPlayerListHeaderAndFooter(
                    LEGACY.deserialize(header), LEGACY.deserialize(footer)));
        } catch (Exception ignored) {}
    }

    private void emitParticles(ActiveEffect fx, Vector3d origin, Vector3d pos, float t) {
        if (fx.animation.equals("chains")) {
            emitChainsScene(fx, origin, pos, t);
            return;
        }
        Mode m = modeFor(fx.animation);
        ClientVersion version = fx.target.getClientVersion();
        boolean legacy = version != null && version.isOlderThan(ClientVersion.V_1_13);
        boolean modern = version != null && version.isNewerThanOrEquals(ClientVersion.V_1_19);
        int count = 16;
        for (int i = 0; i < count; i++) {
            double phase = (i / (double) count) * Math.PI * 2 + fx.step * m.spin;
            double radius = m.radius * (0.6 + 0.4 * Math.sin(t * Math.PI));
            double x = pos.getX() + Math.cos(phase) * radius;
            double z = pos.getZ() + Math.sin(phase) * radius;
            double y = pos.getY() + m.yOffset + Math.sin(phase * m.waves + fx.step * 0.3) * m.waveHeight;
            try {
                Particle<?> particle = safeParticle(m, legacy, modern);
                Vector3f delta = new Vector3f(
                        (float) (Math.cos(phase) * m.speed),
                        (float) m.upward,
                        (float) (Math.sin(phase) * m.speed));
                fx.target.user.sendPacket(new WrapperPlayServerParticle(particle, true,
                        new Vector3d(x, y, z), delta, 0.0f, m.amount));
            } catch (Exception ignored) {}
        }
    }

    private static Particle<?> safeParticle(Mode m, boolean legacy, boolean modern) {
        if (legacy) return new Particle<>(ParticleTypes.CRIT);
        if (m.dust && !modern) return new Particle<>(ParticleTypes.CRIT);
        if (m.type != null && !modern) {
            String id = m.type.getName() == null ? "" : m.type.getName().toString();
            if (id.contains("sculk") || id.contains("gust") || id.contains("trial")
                    || id.contains("cherry") || id.contains("dragon_breath") || id.contains("noxious")) {
                return new Particle<>(ParticleTypes.CRIT);
            }
        }
        if (m.dust) return new Particle<>(ParticleTypes.DUST, new ParticleDustData(1.2f, m.r, m.g, m.b));
        ParticleType<?> type = m.type == null ? ParticleTypes.CRIT : m.type;
        return new Particle<>(type);
    }

    private void playModeSound(ActiveEffect fx, Vector3d origin, Vector3d pos, float t) {
        Mode m = modeFor(fx.animation);
        if (fx.step % 8 == 1) play(fx.target, m.sound, pos, 0.7f, 0.7f + t * 0.5f);
    }

    private void play(GrimPlayer target, Sound sound, Vector3d pos, float volume, float pitch) {
        try {
            ClientVersion version = target.getClientVersion();
            // 1.19+ sounds (Warden/Sculk/etc.) do not exist on legacy/ViaVersion clients and
            // can cause a network protocol error. Fall back to a universally mapped sound.
            Sound safe = sound;
            if (version != null && version.isOlderThan(ClientVersion.V_1_19) && sound != null) {
                String id = sound.getSoundId() == null ? "" : sound.getSoundId().toString().toLowerCase(Locale.ROOT);
                if (id.matches(".*(sculk|warden|amethyst|cherry|wind_charge|trial|copper|moss|azalea|deepslate|frog|allay|tuff|noxious|gust).*")) {
                    safe = Sounds.ENTITY_PLAYER_LEVELUP;
                }
            }
            target.user.sendPacket(new WrapperPlayServerSoundEffect(safe, SoundCategory.HOSTILE, pos, volume, pitch));
        } catch (Exception ignored) {}
    }

    private static float ease(float t) { return t * t * (3f - 2f * t); }

    private static String sanitizeToken(String value) {
        if (value == null) return "";
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\n' || c == '\r' || c == '\t' || c == ';' || c == '|' || c == '&'
                    || c == '$' || c == '`' || c == '%' || c == '"' || c == '\'' || c == '\\'
                    || c == '<' || c == '>' || c == '{' || c == '}' || c < 0x20 || c == 0x7F) {
                sb.append(' ');
            } else {
                sb.append(c);
            }
        }
        return sb.toString().trim().replaceAll("\\s+", " ");
    }

    private static String safePlayerName(GrimPlayer target) {
        String raw = target.user == null ? null : target.user.getName();
        String safe = sanitizeToken(raw);
        if (safe.isEmpty() || !safe.matches("[A-Za-z0-9_\\u00C0-\\u024F\\u0400-\\u04FF\\u4E00-\\u9FFF\\uAC00-\\uD7AF]{1,32}")) {
            return "";
        }
        return safe;
    }

    private static void dispatchSafe(GrimPlayer target, String template) {
        String player = safePlayerName(target);
        if (player.isEmpty()) return;
        String cmd = template.replace("%player%", player);
        if (cmd.indexOf('%') >= 0) return;
        try {
            GrimAPI.INSTANCE.getPlatformServer().dispatchCommand(
                    GrimAPI.INSTANCE.getPlatformServer().getConsoleSender(), cmd);
        } catch (Exception ignored) {}
    }

    private void finish(ActiveEffect fx) {
        GrimPlayer target = fx.target;
        if (fx.animation.equals("chains")) cloudDeparture(target, fx.origin);
        dispatchSafe(target, killCommand);

        cleanup(fx);
        applyImmediate(target, fx.action, fx.time, fx.reason);
    }

    private void cleanup(ActiveEffect fx) {
        if (fx == null) return;
        UUID uuid = fx.target.getUniqueId();
        if (active.get(uuid) != fx) return;
        active.remove(uuid);
        lastDamagerId.remove(uuid);
        try {
            fx.target.user.sendPacket(new WrapperPlayServerPlayerListHeaderAndFooter(
                    Component.empty(), Component.empty()));
        } catch (Exception ignored) {}
        SetbackTeleportUtil setback = fx.target.getSetbackTeleportUtil();
        if (setback != null && fx.ownsBlockOffsets
                && (setback.getRequiredSetBack() == null || setback.getRequiredSetBack().isComplete())) {
            setback.blockOffsets = false;
        }
    }

    public void onDisable() {
        for (ActiveEffect fx : new ArrayList<>(active.values())) cleanup(fx);
        active.clear();
        lastDamagerId.clear();
    }

    private void applyImmediate(GrimPlayer target, String action, String time, String reason) {
        String key = action == null ? "ban" : action.toLowerCase(Locale.ROOT);
        String safeReason = sanitizeToken(reason);
        String safeTime = sanitizeToken(time);
        String cmd;
        if (key.equals("kick")) {
            cmd = kickCommand.replace("%reason%", safeReason);
        } else if (key.equals("tempban") || (!safeTime.isEmpty() && !key.equals("ban"))) {
            cmd = tempbanCommand.replace("%time%", safeTime.isEmpty() ? "1d" : safeTime)
                    .replace("%reason%", safeReason);
        } else {
            cmd = banCommand.replace("%time%", key.equals("ban") ? "permanent" : safeTime)
                    .replace("%reason%", safeReason);
        }
        dispatchSafe(target, cmd);
    }

    private static Mode modeFor(String name) {
        Mode m = MODES_MAP.get(name);
        return m == null ? MODES_MAP.get("sculk") : m;
    }

    private record Mode(ParticleType<?> type, boolean dust, int r, int g, int b,
                        double radius, double yOffset, double waveHeight, double waves,
                        double speed, double upward, double spin, int amount, Sound sound) {}

    private static final Map<String, Mode> MODES_MAP = new ConcurrentHashMap<>();
    static {
        // 30 distinct particle animations — each has its own look, motion and sound.
        register("sculk", null, true, 0, 210, 190, 1.4, 0.0, 0.4, 2, 0.12, 0.10, 0.25, 4, Sounds.BLOCK_SCULK_CHARGE);
        register("sand", ParticleTypes.FALLING_DUST, false, 0, 0, 0, 1.6, 1.2, 0.2, 1, 0.06, -0.12, 0.10, 6, Sounds.BLOCK_SAND_FALL);
        register("freeze", ParticleTypes.FREEZING, false, 0, 0, 0, 1.2, 0.2, 0.5, 3, 0.05, 0.05, -0.20, 5, Sounds.BLOCK_GLASS_BREAK);
        register("void", null, true, 40, 0, 80, 2.0, -0.4, 0.3, 2, 0.22, -0.18, 0.45, 5, Sounds.ENTITY_ENDERMAN_TELEPORT);
        register("lava", ParticleTypes.FLAME, false, 0, 0, 0, 1.3, -0.2, 0.6, 2, 0.08, 0.22, 0.20, 5, Sounds.BLOCK_LAVA_AMBIENT);
        register("drain", ParticleTypes.BUBBLE_COLUMN_UP, false, 0, 0, 0, 1.5, -0.5, 0.8, 3, 0.18, 0.28, 0.50, 5, Sounds.ENTITY_BOBBER_SPLASH);
        register("crumble", ParticleTypes.BLOCK_CRUMBLE, false, 0, 0, 0, 1.7, -0.3, 0.3, 2, 0.14, -0.06, 0.15, 4, Sounds.BLOCK_STONE_BREAK);
        register("roots", null, true, 110, 80, 40, 1.5, -0.3, 0.5, 4, 0.10, 0.06, 0.30, 4, Sounds.BLOCK_ROOTED_DIRT_BREAK);
        register("amethyst", null, true, 190, 90, 255, 1.3, 0.4, 0.7, 3, 0.09, 0.14, -0.30, 5, Sounds.BLOCK_AMETHYST_BLOCK_CHIME);
        register("warden", ParticleTypes.SCULK_SOUL, false, 0, 0, 0, 1.8, 0.1, 0.6, 3, 0.14, 0.16, 0.35, 6, Sounds.ENTITY_WARDEN_HEARTBEAT);
        register("soul", ParticleTypes.SOUL_FIRE_FLAME, false, 0, 0, 0, 1.2, 0.2, 0.4, 2, 0.08, 0.18, 0.20, 5, Sounds.BLOCK_SOUL_SAND_STEP);
        register("star", ParticleTypes.END_ROD, false, 0, 0, 0, 1.9, 0.5, 0.9, 3, 0.10, 0.12, -0.40, 4, Sounds.ENTITY_ENDER_EYE_LAUNCH);
        register("blood", null, true, 180, 10, 20, 1.2, 0.0, 0.5, 3, 0.12, 0.14, 0.25, 5, Sounds.ENTITY_PLAYER_HURT);
        register("spark", ParticleTypes.ELECTRIC_SPARK, false, 0, 0, 0, 1.4, 0.3, 0.6, 4, 0.16, 0.08, 0.55, 4, Sounds.ENTITY_WARDEN_ANGRY);
        register("cherry", ParticleTypes.CHERRY_LEAVES, false, 0, 0, 0, 1.8, 1.0, 0.4, 2, 0.07, -0.05, -0.25, 6, Sounds.BLOCK_CHERRY_LEAVES_STEP);
        register("end", ParticleTypes.PORTAL, false, 0, 0, 0, 1.6, 0.0, 0.7, 2, 0.15, 0.20, 0.45, 5, Sounds.ENTITY_ENDERMAN_TELEPORT);
        register("nether", ParticleTypes.CRIMSON_SPORE, false, 0, 0, 0, 1.5, 0.2, 0.6, 3, 0.10, 0.10, 0.20, 5, Sounds.BLOCK_NETHERRACK_STEP);
        register("honey", ParticleTypes.DRIPPING_HONEY, false, 0, 0, 0, 1.1, 0.6, 0.2, 2, 0.04, -0.04, 0.10, 6, Sounds.BLOCK_HONEY_BLOCK_STEP);
        register("snow", ParticleTypes.SNOWFLAKE, false, 0, 0, 0, 1.7, 1.1, 0.3, 2, 0.06, -0.08, -0.15, 7, Sounds.BLOCK_SNOW_STEP);
        register("bubble", ParticleTypes.BUBBLE, false, 0, 0, 0, 1.0, -0.6, 0.9, 3, 0.05, 0.30, 0.30, 6, Sounds.BLOCK_BUBBLE_COLUMN_UPWARDS_AMBIENT);
        register("crystal", ParticleTypes.CRIT, false, 0, 0, 0, 1.5, 0.2, 0.8, 4, 0.18, 0.22, 0.60, 4, Sounds.BLOCK_AMETHYST_BLOCK_RESONATE);
        register("flame", ParticleTypes.FLAME, false, 0, 0, 0, 1.0, 0.0, 0.9, 3, 0.08, 0.30, 0.25, 6, Sounds.ENTITY_BLAZE_AMBIENT);
        register("smoke", ParticleTypes.LARGE_SMOKE, false, 0, 0, 0, 1.8, -0.2, 0.4, 2, 0.10, 0.12, 0.15, 4, Sounds.ENTITY_WARDEN_ROAR);
        register("spore", ParticleTypes.FALLING_SPORE_BLOSSOM, false, 0, 0, 0, 1.9, 1.2, 0.3, 2, 0.05, -0.06, -0.20, 6, Sounds.BLOCK_MOSS_STEP);
        register("portal", ParticleTypes.REVERSE_PORTAL, false, 0, 0, 0, 1.2, 0.0, 0.5, 2, 0.10, -0.15, 0.35, 5, Sounds.BLOCK_PORTAL_AMBIENT);
        register("gust", ParticleTypes.GUST, false, 0, 0, 0, 2.1, 0.4, 0.4, 3, 0.25, 0.05, 0.65, 4, Sounds.ENTITY_WIND_CHARGE_WIND_BURST);
        register("dragon", ParticleTypes.DRAGON_BREATH, false, 0, 0, 0, 1.6, 0.1, 0.7, 3, 0.14, 0.15, 0.30, 5, Sounds.ENTITY_ENDER_DRAGON_AMBIENT);
        register("hearts", ParticleTypes.HEART, false, 0, 0, 0, 1.0, 0.5, 0.5, 2, 0.05, 0.12, -0.10, 4, Sounds.ENTITY_PLAYER_LEVELUP);
        register("notes", ParticleTypes.NOTE, false, 0, 0, 0, 1.7, 0.3, 0.6, 3, 0.08, 0.10, -0.35, 5, Sounds.BLOCK_NOTE_BLOCK_CHIME);
        register("prism", null, true, 80, 220, 255, 2.0, 0.2, 0.8, 4, 0.16, 0.18, 0.50, 5, Sounds.BLOCK_AMETHYST_BLOCK_RESONATE);
        // 50 extra custom animations
        register("aurora", null, true, 80, 255, 180, 2.2, 0.6, 1.0, 3, 0.08, 0.16, 0.35, 6, Sounds.BLOCK_AMETHYST_BLOCK_CHIME);
        register("nebula", null, true, 150, 60, 220, 2.4, 0.4, 0.9, 4, 0.12, 0.10, -0.40, 6, Sounds.ENTITY_WARDEN_AMBIENT);
        register("supernova", ParticleTypes.FLAME, false, 0, 0, 0, 2.6, 0.2, 1.2, 3, 0.25, 0.28, 0.60, 7, Sounds.ENTITY_WARDEN_ANGRY);
        register("blackhole", null, true, 15, 0, 30, 2.8, -0.3, 0.4, 2, 0.28, -0.22, 0.80, 6, Sounds.ENTITY_WARDEN_ROAR);
        register("meteor", ParticleTypes.FLAME, false, 0, 0, 0, 1.8, 1.8, 0.5, 2, 0.20, -0.30, 0.25, 6, Sounds.ENTITY_FIREWORK_ROCKET_LAUNCH);
        register("comet", ParticleTypes.END_ROD, false, 0, 0, 0, 2.0, 0.9, 0.6, 3, 0.18, 0.24, -0.45, 5, Sounds.ENTITY_ENDER_EYE_LAUNCH);
        register("eclipse", null, true, 60, 30, 90, 2.1, 0.5, 0.5, 2, 0.10, -0.05, 0.30, 5, Sounds.ENTITY_WARDEN_HEARTBEAT);
        register("solar", ParticleTypes.FLAME, false, 0, 0, 0, 1.9, 0.7, 0.8, 3, 0.14, 0.25, 0.40, 6, Sounds.BLOCK_BEACON_ACTIVATE);
        register("lunar", null, true, 200, 210, 255, 2.0, 0.8, 0.6, 3, 0.09, 0.12, -0.35, 6, Sounds.BLOCK_AMETHYST_BLOCK_CHIME);
        register("zodiac", ParticleTypes.END_ROD, false, 0, 0, 0, 2.5, 0.5, 0.7, 5, 0.12, 0.10, -0.55, 5, Sounds.BLOCK_AMETHYST_BLOCK_RESONATE);
        register("rainbow", null, true, 255, 100, 100, 2.0, 0.4, 0.9, 4, 0.14, 0.18, 0.45, 6, Sounds.BLOCK_NOTE_BLOCK_CHIME);
        register("violet", null, true, 140, 50, 220, 1.6, 0.3, 0.7, 3, 0.10, 0.16, -0.30, 5, Sounds.BLOCK_AMETHYST_BLOCK_CHIME);
        register("emerald", null, true, 40, 220, 100, 1.7, 0.2, 0.6, 3, 0.11, 0.14, 0.30, 5, Sounds.BLOCK_AMETHYST_BLOCK_RESONATE);
        register("ruby", null, true, 230, 40, 70, 1.5, 0.1, 0.7, 4, 0.13, 0.18, 0.35, 5, Sounds.ENTITY_WARDEN_ANGRY);
        register("sapphire", null, true, 40, 100, 240, 1.8, 0.3, 0.8, 3, 0.10, 0.15, -0.30, 5, Sounds.BLOCK_AMETHYST_BLOCK_CHIME);
        register("gold", null, true, 255, 200, 40, 1.6, 0.4, 0.6, 3, 0.12, 0.20, 0.40, 5, Sounds.BLOCK_BEACON_ACTIVATE);
        register("copper", null, true, 210, 120, 70, 1.5, 0.1, 0.4, 2, 0.09, 0.10, 0.20, 5, Sounds.BLOCK_COPPER_STEP);
        register("obsidian", null, true, 25, 15, 45, 1.4, -0.2, 0.5, 2, 0.08, -0.08, 0.15, 5, Sounds.BLOCK_STONE_BREAK);
        register("quartz", null, true, 245, 245, 240, 1.5, 0.5, 0.5, 3, 0.10, 0.12, -0.25, 5, Sounds.BLOCK_AMETHYST_BLOCK_CHIME);
        register("pearl", null, true, 230, 210, 250, 1.3, 0.6, 0.4, 2, 0.07, 0.14, -0.20, 6, Sounds.ENTITY_ENDERPEARL_THROW);
        register("toxic", ParticleTypes.NOXIOUS_GAS, false, 0, 0, 0, 1.7, -0.1, 0.6, 3, 0.12, 0.14, 0.25, 6, Sounds.BLOCK_FUNGUS_BREAK);
        register("acid", null, true, 150, 255, 40, 1.5, -0.2, 0.5, 3, 0.10, 0.08, 0.35, 5, Sounds.BLOCK_SLIME_BLOCK_STEP);
        register("venom", ParticleTypes.ITEM_SLIME, false, 0, 0, 0, 1.4, 0.0, 0.7, 4, 0.11, 0.12, 0.40, 5, Sounds.BLOCK_SLIME_BLOCK_STEP);
        register("plasma", ParticleTypes.ELECTRIC_SPARK, false, 0, 0, 0, 2.0, 0.3, 0.9, 5, 0.20, 0.22, 0.65, 5, Sounds.ENTITY_WARDEN_ANGRY);
        register("quantum", ParticleTypes.TRIAL_OMEN, false, 0, 0, 0, 2.2, 0.4, 0.8, 4, 0.16, 0.14, -0.60, 5, Sounds.BLOCK_SCULK_CHARGE);
        register("cyber", ParticleTypes.ELECTRIC_SPARK, false, 0, 0, 0, 1.6, 0.2, 0.5, 4, 0.18, 0.12, 0.55, 5, Sounds.BLOCK_NOTE_BLOCK_CHIME);
        register("neon", null, true, 255, 40, 200, 1.8, 0.3, 0.8, 4, 0.14, 0.18, -0.45, 6, Sounds.BLOCK_AMETHYST_BLOCK_RESONATE);
        register("laser", ParticleTypes.END_ROD, false, 0, 0, 0, 0.9, 0.2, 1.5, 2, 0.04, 0.32, 0.20, 6, Sounds.ENTITY_ENDER_EYE_LAUNCH);
        register("matrix", null, true, 40, 255, 80, 1.5, 0.2, 0.4, 3, 0.06, -0.08, 0.20, 6, Sounds.BLOCK_NOTE_BLOCK_CHIME);
        register("glitch", ParticleTypes.GUST, false, 0, 0, 0, 2.0, 0.0, 1.0, 6, 0.24, 0.04, 0.90, 5, Sounds.BLOCK_SCULK_SENSOR_CLICKING);
        register("voidwalk", ParticleTypes.PORTAL, false, 0, 0, 0, 1.9, -0.4, 0.6, 2, 0.16, -0.20, 0.50, 5, Sounds.ENTITY_ENDERMAN_TELEPORT);
        register("phantom", ParticleTypes.SCULK_SOUL, false, 0, 0, 0, 2.1, 0.6, 0.7, 3, 0.10, 0.16, -0.40, 5, Sounds.ENTITY_PHANTOM_AMBIENT);
        register("shadow", null, true, 20, 20, 25, 1.8, -0.3, 0.4, 2, 0.12, -0.10, 0.25, 5, Sounds.ENTITY_WARDEN_HEARTBEAT);
        register("spectre", ParticleTypes.SOUL, false, 0, 0, 0, 2.0, 0.5, 0.8, 3, 0.11, 0.14, -0.35, 5, Sounds.BLOCK_SOUL_SAND_STEP);
        register("wraith", ParticleTypes.SCULK_SOUL, false, 0, 0, 0, 1.7, 0.7, 0.9, 4, 0.13, 0.20, 0.45, 5, Sounds.ENTITY_WARDEN_ANGRY);
        register("reaper", null, true, 120, 10, 20, 2.2, 0.3, 0.7, 3, 0.15, 0.10, 0.40, 6, Sounds.ENTITY_WARDEN_DEATH);
        register("judgement", ParticleTypes.TRIAL_OMEN, false, 0, 0, 0, 2.3, 0.8, 0.5, 2, 0.10, 0.20, 0.30, 6, Sounds.ENTITY_WARDEN_ROAR);
        register("apocalypse", ParticleTypes.EXPLOSION, false, 0, 0, 0, 2.5, 0.2, 1.0, 4, 0.22, 0.18, 0.55, 6, Sounds.ENTITY_WARDEN_ROAR);
        register("purge", ParticleTypes.SCULK_CHARGE, false, 0, 0, 0, 2.0, 0.0, 0.8, 3, 0.18, 0.22, 0.50, 6, Sounds.BLOCK_SCULK_SHRIEKER_SHRIEK);
        register("sanctify", ParticleTypes.TOTEM_OF_UNDYING, false, 0, 0, 0, 1.5, 0.8, 0.5, 3, 0.08, 0.20, -0.25, 6, Sounds.BLOCK_BEACON_ACTIVATE);
        register("blossom", ParticleTypes.CHERRY_LEAVES, false, 0, 0, 0, 2.0, 0.9, 0.5, 2, 0.06, 0.05, -0.25, 7, Sounds.BLOCK_CHERRY_LEAVES_STEP);
        register("wildflower", ParticleTypes.FALLING_SPORE_BLOSSOM, false, 0, 0, 0, 1.9, 1.0, 0.4, 2, 0.05, 0.02, -0.20, 7, Sounds.BLOCK_MOSS_STEP);
        register("autumn", ParticleTypes.ORANGE_POPLAR_LEAVES, false, 0, 0, 0, 2.0, 1.1, 0.5, 2, 0.07, -0.06, -0.25, 7, Sounds.BLOCK_AZALEA_LEAVES_STEP);
        register("frostbite", ParticleTypes.FREEZING, false, 0, 0, 0, 1.4, 0.1, 0.7, 4, 0.08, 0.08, -0.35, 6, Sounds.ENTITY_PLAYER_HURT_FREEZE);
        register("blizzard", ParticleTypes.SNOWFLAKE, false, 0, 0, 0, 2.4, 0.6, 0.6, 3, 0.20, -0.10, 0.55, 9, Sounds.ENTITY_WIND_CHARGE_WIND_BURST);
        register("monsoon", ParticleTypes.RAIN, false, 0, 0, 0, 2.2, 1.2, 0.4, 2, 0.12, -0.25, 0.20, 9, Sounds.ENTITY_BOBBER_SPLASH);
        register("wildfire", ParticleTypes.FLAME, false, 0, 0, 0, 1.8, 0.0, 1.0, 3, 0.12, 0.32, 0.40, 7, Sounds.ENTITY_BLAZE_AMBIENT);
        register("inferno", ParticleTypes.FIREWORK, false, 0, 0, 0, 2.1, 0.2, 1.1, 4, 0.18, 0.28, 0.55, 7, Sounds.ENTITY_GHAST_SHOOT);
        register("starfall", ParticleTypes.FLASH, false, 0, 0, 0, 2.3, 1.6, 0.5, 2, 0.10, -0.30, -0.30, 6, Sounds.BLOCK_AMETHYST_BLOCK_CHIME);
        register("galaxy", null, true, 90, 40, 200, 2.6, 0.5, 1.0, 5, 0.14, 0.12, -0.50, 8, Sounds.ENTITY_WARDEN_AMBIENT);
    }

    private static void register(String name, ParticleType<?> type, boolean dust, int r, int g, int b,
                                 double radius, double yOffset, double waveHeight, double waves,
                                 double speed, double upward, double spin, int amount, Sound sound) {
        MODES_MAP.put(name, new Mode(type, dust, r, g, b, radius, yOffset, waveHeight,
                waves, speed, upward, spin, amount, sound));
    }

    private static final class ActiveEffect {
        final GrimPlayer target;
        final String action, time, reason, animation;
        final Vector3d origin;
        int step;
        int teleportId = COSMETIC_TELEPORT_ID_BASE;
        boolean ownsBlockOffsets;
        ActiveEffect(GrimPlayer target, String action, String time, String reason, Vector3d origin, String animation) {
            this.target = target; this.action = action; this.time = time; this.reason = reason;
            this.origin = origin; this.animation = animation;
        }
    }
}
