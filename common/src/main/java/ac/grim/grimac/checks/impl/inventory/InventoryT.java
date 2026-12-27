package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow;

@CheckData(name = "InventoryT", stableKey = "grim.inventory.moving_clicks", setback = 1, decay = 0.25, experimental = true, description = "Repeated inventory clicks correlated with live movement")
public class InventoryT extends InventoryCheck {
    private static final int BURST_SIZE = 8;
    private final long[] clickTimes = new long[BURST_SIZE];
    private int clickTimeIndex;
    private int clickTimeCount;
    private final long[] closeClickTimes = new long[BURST_SIZE];
    private int closeClickCount;
    private double score;
    private long lastClickMs;
    private long lastMoveMs;
    private boolean enabled = true;
    private int containerRepeat = 2;
    private int selfRepeat = 5;

    public InventoryT(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(ConfigManager config) {
        enabled = config.getBooleanElse("InventoryT.enabled", true);
        containerRepeat = config.getIntElse("InventoryT.container-repeat", 2);
        selfRepeat = config.getIntElse("InventoryT.self-repeat", 5);
    }

    private void addClickTime(long now) {
        clickTimes[clickTimeIndex] = now;
        clickTimeIndex = (clickTimeIndex + 1) % BURST_SIZE;
        if (clickTimeCount < BURST_SIZE) clickTimeCount++;
        if (closeClickCount > 0 && now - closeClickTimes[closeClickCount - 1] > 500L) {
            closeClickCount = 0;
        }
        if (closeClickCount < BURST_SIZE) {
            closeClickTimes[closeClickCount++] = now;
        } else {
            System.arraycopy(closeClickTimes, 1, closeClickTimes, 0, BURST_SIZE - 1);
            closeClickTimes[BURST_SIZE - 1] = now;
        }
    }

    private int recentClickCount(long now, long windowMs) {
        int count = 0;
        for (int i = 0; i < clickTimeCount; i++) {
            if (now - clickTimes[i] <= windowMs) count++;
        }
        return count;
    }

    private void checkConstantSpeedClose(long now) {
        if (closeClickCount < 3) return;
        long last = closeClickTimes[closeClickCount - 1];
        long closeDelay = now - last;
        if (closeDelay < 0L || closeDelay > 500L) return;

        int n = Math.min(closeClickCount, 5);
        int start = closeClickCount - n;
        long min = Long.MAX_VALUE;
        long max = Long.MIN_VALUE;
        for (int i = start + 1; i < closeClickCount; i++) {
            long interval = closeClickTimes[i] - closeClickTimes[i - 1];
            if (interval < 20L || interval > 200L) return;
            if (interval < min) min = interval;
            if (interval > max) max = interval;
        }

        boolean constantSpeed = closeClickCount >= 5 && (max - min) <= 8L && min >= 25L;
        boolean flushBeforeClose = closeClickCount >= 4 && closeDelay <= 35L && (max - min) <= 15L && max <= 90L;


        boolean slowConstantSpeed = closeClickCount >= 6 && (max - min) <= 12L
                && min >= 120L && max <= 500L && closeDelay <= 600L;
        if (constantSpeed || flushBeforeClose || slowConstantSpeed) {
            if (flagAndAlert((flushBeforeClose ? "flush-close " : slowConstantSpeed ? "slow-const-speed " : "const-speed ") + "clicks=" + n + " spread=" + (max - min) + "ms min=" + min + "ms close=" + closeDelay + "ms")) {
                if (shouldModifyPackets()) {
                    player.inventory.needResend = true;
                }
                closeInventory();
            }
        }
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (!enabled) return;
        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            WrapperPlayClientCloseWindow close = new WrapperPlayClientCloseWindow(event);
            if (!isRealClose(close.getWindowId())) return;
            if (closeClickCount > 0 && System.currentTimeMillis() - player.joinTime >= 5000) {
                checkConstantSpeedClose(System.currentTimeMillis());
            }
            closeClickCount = 0;
            return;
        }
        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;
        if (player.serverOpenedInventoryThisTick) return;
        if (activeCloseTransaction() != NONE) return;
        if (player.packetStateData.lastPacketWasTeleport) return;
        if (player.getSetbackTeleportUtil().blockOffsets) return;
        if (System.currentTimeMillis() - player.joinTime < 5000) return;
        if (player.inVehicle() || player.isFlying || player.wasFlying || player.isGliding || player.wasGliding || player.isSwimming || player.isClimbing) return;
        if (player.wasTouchingWater || player.wasTouchingLava) return;
        if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident() || player.firstBreadKB != null || player.firstBreadExplosion != null) return;
        if (isPushUncertain()) return;

        WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
        if (!isKnownWindow(click.getWindowId())) return;
        boolean container = isContainerWindow(click.getWindowId());
        boolean selfInv = isPlayerInventoryWindow(click.getWindowId())
                && (player.hasInventoryOpen || player.isInventoryInteractionRecent());
        if (!container && !selfInv) {
            return;
        }

        boolean moving = Math.hypot(player.x - player.lastX, player.z - player.lastZ) > (player.onGround ? 0.05 : 0.15)
                || (player.supportsEndTickPreVia() && player.packetStateData.knownInput.moving());
        long now = System.currentTimeMillis();
        if (moving) {
            lastMoveMs = now;
        }

        long sinceMove = now - lastMoveMs;
        boolean nearMove = !moving && sinceMove <= 300L;
        if (!moving && !nearMove) {
            score = Math.max(0, score - 0.5);
            return;
        }

        addClickTime(now);
        int burst = recentClickCount(now, 350L);

        if (now - lastClickMs > 500L) {
            if (container && now - lastClickMs <= 2000L) {
                score = Math.max(0, score - 0.25);
            } else {
                score = 0;
            }
        }
        lastClickMs = now;
        score += moving ? (container ? 1.0 : 0.5) : (container ? 0.5 : 0.2);



        score += nearMove && !moving ? (container ? 0.2 : 0.2) : 0.0;

        int need = container ? Math.max(2, containerRepeat) : Math.max(1, selfRepeat);
        boolean fastBurst = burst >= (container ? 6 : 9);
        boolean enoughScore = score >= need;




        boolean sustainedSelf = !container && score >= (need + 2.0) && recentClickCount(now, 450L) >= 2;
        boolean selfInvNearMove = !container && !moving && nearMove && sustainedSelf;
        boolean selfInvMoving = !container && moving && (fastBurst || sustainedSelf);
        boolean containerFlag = container && (enoughScore || fastBurst);
        if ((containerFlag || selfInvMoving || selfInvNearMove) && flagAndAlert((fastBurst ? "burst clicks=" + burst + " " : "") + (moving ? "moving" : "near-move") + " score=" + String.format(java.util.Locale.ROOT, "%.1f", score) + " container=" + container + " ms=" + sinceMove)) {
            score = 0;
            if (shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
                player.inventory.needResend = true;
            }
        }
    }
}

