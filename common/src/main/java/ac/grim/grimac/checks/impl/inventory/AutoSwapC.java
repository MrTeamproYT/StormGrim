package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.checks.type.PacketSendListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

@CheckData(name = "AutoSwapC", configName = "AutoSwap", description = "Checks for isolated inventory swap without tick", decay = 0.05)
public class AutoSwapC extends Check implements PacketReceiveListener, PacketSendListener {

    private static final long SESSION_GAP_MS = 200L;
    private static final long NO_CLOSE_TIMEOUT_MS = 250L;
    private static final long MIN_NO_CLOSE_TIMEOUT_MS = 450L;
    private static final long REFLECTIVE_RESTORE_MAX_MS = 120L;
    private static final long REFLECTIVE_RESTORE_MIN_MS = 20L;

    private int lastSelectedSlot = -1;
    private int swappedAwaySlot = -1;
    private long swappedAwayAt;
    private int reflectiveRestoreBuffer;
    private long lastReflectiveRestoreAt;

    private int clickCountThisSession = 0;
    private int pendingSwapSlot = -1;
    private int flyingTicksInSession = 0;
    private long lastTickTimestamp = 0;
    private long lastClickTimestamp = 0;
    private long pendingSwapAt = 0;
    private double buffer;
    private boolean debug = false;

    public AutoSwapC(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(ConfigManager config) {
        debug = config.getBooleanElse("AutoSwap.c.debug", false);
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {}

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        // Silent swap (BreachSwap / setSelectedSlotReflective): A -> B -> A within ~2 ticks with
        // no inventory click in between. A legit player does not double-toggle the hotbar that fast.
        if (event.getPacketType() == PacketType.Play.Client.HELD_ITEM_CHANGE) {
            int slot = new com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange(event).getSlot();
            long now = System.currentTimeMillis();
            if (lastSelectedSlot >= 0 && slot != lastSelectedSlot) {
                // First change A→B records A as the "swapped away" slot; returning B→A is the
                // reflective restore. The old check compared swappedAwaySlot == lastSelectedSlot
                // which could never be true (A != B), making this detector dead code.
                if (swappedAwaySlot >= 0 && slot == swappedAwaySlot) {
                    long delta = now - swappedAwayAt;
                    if (delta >= REFLECTIVE_RESTORE_MIN_MS && delta <= REFLECTIVE_RESTORE_MAX_MS) {
                        reflectiveRestoreBuffer++;
                        lastReflectiveRestoreAt = now;
                        if (reflectiveRestoreBuffer >= 3 && flagAndAlert("reflective-restore delta=" + delta
                                + "ms slot=" + slot)) {
                            reflectiveRestoreBuffer = 1;
                        }
                    } else {
                        reflectiveRestoreBuffer = Math.max(0, reflectiveRestoreBuffer - 1);
                    }
                    swappedAwaySlot = -1;
                } else {
                    swappedAwaySlot = lastSelectedSlot;
                    swappedAwayAt = now;
                }
            }
            lastSelectedSlot = slot;
            return;
        }

        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())
                || event.getPacketType() == PacketType.Play.Client.CLIENT_TICK_END) {
            long now = System.currentTimeMillis();
            lastTickTimestamp = now;
            // Decay the A→B→A streak over time so 3 legit double-taps across a whole session
            // do not accumulate into a flag.
            if (reflectiveRestoreBuffer > 0 && now - lastReflectiveRestoreAt > 5000L) {
                reflectiveRestoreBuffer = 0;
            }
            if (clickCountThisSession > 0) {
                flyingTicksInSession++;
            } else if (buffer > 0) {
                buffer = Math.max(0, buffer - 0.05);
            }
            if (pendingSwapSlot != -1 && flyingTicksInSession <= 8
                    && now - pendingSwapAt >= noCloseTimeoutMs()) {
                evaluatePendingSwap(now, false);
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
            long now = System.currentTimeMillis();
            if (clickCountThisSession > 0 && now - lastClickTimestamp > SESSION_GAP_MS) {
                if (pendingSwapSlot != -1 && flyingTicksInSession <= 8) {
                    evaluatePendingSwap(now, false);
                }
                resetSession();
            }
            clickCountThisSession++;
            lastClickTimestamp = now;

            boolean swapAction = click.getWindowClickType() == WrapperPlayClientClickWindow.WindowClickType.SWAP;
            if (swapAction && player.inventory.isKnownWindow(click.getWindowId())) {
                pendingSwapSlot = click.getSlot();
                pendingSwapAt = now;
                if (clickCountThisSession <= 2 && violations > 0 && shouldModifyPackets()) {
                    event.setCancelled(true);
                    player.onPacketCancel();
                    player.inventory.needResend = true;
                }
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            if (pendingSwapSlot != -1 && flyingTicksInSession <= 8) {
                evaluatePendingSwap(System.currentTimeMillis(), true);
            } else {
                buffer = Math.max(0, buffer - 0.5);
                reward();
            }
            resetSession();
        }
    }

    private long noCloseTimeoutMs() {
        long ping = Math.max(0L, player.getTransactionPing());
        return Math.min(1500L, Math.max(NO_CLOSE_TIMEOUT_MS, Math.min(MIN_NO_CLOSE_TIMEOUT_MS, ping + 200L)));
    }

    private void evaluatePendingSwap(long now, boolean hadClose) {
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (player.gamemode == com.github.retrooper.packetevents.protocol.player.GameMode.CREATIVE
                || player.gamemode == com.github.retrooper.packetevents.protocol.player.GameMode.SPECTATOR) return;
        if (!hadClose && clickCountThisSession >= 3 && flyingTicksInSession >= 4) {
            buffer = Math.max(0, buffer - 0.25);
            reward();
            return;
        }
        boolean clientWasSkippingTicks = player.canSkipTicks()
                && (now - lastTickTimestamp) > 80;
        double gain = clientWasSkippingTicks ? 0.75 : 1.0;
        if (!hadClose && clickCountThisSession == 1 && flyingTicksInSession >= 6) {
            buffer = Math.max(0, buffer - 0.5);
            reward();
            return;
        }
        if (clickCountThisSession == 1 && flyingTicksInSession == 0) gain += 0.5;
        int extraClicks = Math.max(0, clickCountThisSession - 1);
        if (extraClicks > 0) gain += Math.min(0.75, extraClicks * 0.25);
        if (!hadClose) gain *= 0.75;
        buffer += gain;

        if (buffer >= 4.0) {
            if (debug) {
                ac.grim.grimac.utils.anticheat.LogUtil.info("[AutoSwapC] " + player.user.getName()
                        + " isolated SWAP" + (hadClose ? "+CLOSE" : " no-close")
                        + ", slot=" + pendingSwapSlot
                        + " clicks=" + clickCountThisSession
                        + " flyings=" + flyingTicksInSession
                        + " buffer=" + buffer + " skipping=" + clientWasSkippingTicks);
            }

            if (flagAndAlert("slot=" + pendingSwapSlot + " clicks=" + clickCountThisSession
                    + " flyings=" + flyingTicksInSession + " close=" + hadClose)) {
                if (shouldModifyPackets()) {
                    player.inventory.needResend = true;
                }
            }
            buffer = 0.0;
            reflectiveRestoreBuffer = 0;
        }
    }

    private void resetSession() {
        clickCountThisSession = 0;
        pendingSwapSlot = -1;
        flyingTicksInSession = 0;
        pendingSwapAt = 0;
    }
}
