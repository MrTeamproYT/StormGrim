package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;

@CheckData(name = "InventoryV", description = "Queued inventory click bursts", experimental = true)
public class InventoryV extends InventoryCheck {
    private static final long MAX_INTERVAL_MS = 500L;
    private final Deque<Long> deltas = new ArrayDeque<>();
    private long lastClickAt;
    private long movedWithOpenAt;
    private double buffer;

    public InventoryV(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            WrapperPlayClientCloseWindow close = new WrapperPlayClientCloseWindow(event);
            if (!isRealClose(close.getWindowId())) return;


            buffer = Math.max(0, buffer - 0.5);
            return;
        }

        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;
        WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
        if (!isKnownWindow(click.getWindowId())) return;
        if (click.getSlot() < 0) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.compensatedEntities.self.isDead) return;
        if (isPushUncertain()) return;

        boolean open = player.inventoryContextActive();
        long now = System.currentTimeMillis();
        double dx = player.x - player.lastX;
        double dz = player.z - player.lastZ;
        boolean moving = (dx * dx + dz * dz) > 0.0025 || player.isSprinting
                || (player.supportsEndTickPreVia() && player.packetStateData.knownInput.moving());
        if (open && moving) {
            movedWithOpenAt = now;
        }

        if (!open || player.packetStateData.lastPacketWasTeleport) {
            deltas.clear();
            lastClickAt = 0;
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        if (lastClickAt == 0) {
            lastClickAt = now;
            return;
        }

        long delta = now - lastClickAt;
        lastClickAt = now;
        if (delta < 0 || delta > MAX_INTERVAL_MS) {
            deltas.clear();
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        deltas.addLast(delta);
        while (deltas.size() > 10) deltas.pollFirst();
        if (deltas.size() < 5) return;

        long recentMove = now - movedWithOpenAt;
        if (recentMove > 1500L) {
            buffer = Math.max(0, buffer - 0.1);
            return;
        }

        int tiny = 0;
        int longGaps = 0;
        int everyOtherTiny = 0;
        long max = 0;
        long sum = 0;
        long prev = -1L;
        int idx = 0;
        for (long d : deltas) {
            if (d <= 25L) {
                tiny++;
                if (idx % 2 == 0) everyOtherTiny++;
            }
            if (d > 100L) longGaps++;
            if (d > max) max = d;
            if (prev > 0L && d <= 25L && prev > 100L && prev <= MAX_INTERVAL_MS) everyOtherTiny++;
            prev = d;
            sum += d;
        }
        double mean = sum / (double) deltas.size();




        boolean batchedPairs = tiny >= 2 && longGaps >= 2 && deltas.size() >= 5
                && (tiny + longGaps) >= deltas.size() - 1
                && player.onGround && player.lastOnGround;
        boolean pairedTempo = deltas.size() >= 6 && longGaps >= 2 && everyOtherTiny >= 2
                && player.onGround && player.lastOnGround;



        boolean regularTempo = player.onGround && player.lastOnGround
                && deltas.size() >= 7
                && mean >= 120.0 && mean <= 450.0
                && stdDev(deltas, mean) <= 22.0
                && (max - min(deltas)) <= 60L;

        if ((tiny >= 5 && mean <= 20.0 && max <= 45L) || batchedPairs || pairedTempo || regularTempo) {
            buffer += 1.0;
            if (buffer > 2.0 && flagAndAlert(String.format(Locale.ROOT, "tiny=%d pairs=%d mean=%.1f max=%d n=%d moveMs=%d", tiny, everyOtherTiny, mean, max, deltas.size(), recentMove))) {
                if (shouldModifyPackets()) {
                    event.setCancelled(true);
                    player.onPacketCancel();
                    player.inventory.needResend = true;
                }
                closeInventory();
                buffer = 1.0;
            }
        } else {
            buffer = Math.max(0, buffer - 0.25);
            reward();
        }
    }

    private static double stdDev(Deque<Long> values, double mean) {
        double var = 0;
        for (long d : values) {
            double diff = d - mean;
            var += diff * diff;
        }
        return Math.sqrt(var / Math.max(1, values.size()));
    }

    private static long min(Deque<Long> values) {
        long min = Long.MAX_VALUE;
        for (long d : values) min = Math.min(min, d);
        return min == Long.MAX_VALUE ? 0L : min;
    }
}
