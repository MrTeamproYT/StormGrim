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

@CheckData(name = "InventoryU", description = "Heuristic/logit inventory automation", experimental = true)
public class InventoryU extends InventoryCheck {
    private final Deque<Long> clickTimes = new ArrayDeque<>();
    private long lastClickAt;
    private double buffer;

    public InventoryU(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            WrapperPlayClientCloseWindow close = new WrapperPlayClientCloseWindow(event);
            if (!isRealClose(close.getWindowId())) return;


            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;
        WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
        if (!isKnownWindow(click.getWindowId())) return;
        if (click.getSlot() < 0) return;
        if (!player.inventoryContextActive() || player.compensatedEntities.self.isDead) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }
        if (player.packetStateData.lastPacketWasTeleport) return;
        if (isPushUncertain()) return;

        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) {
            clickTimes.clear();
            lastClickAt = 0;
            return;
        }
        if (player.inVehicle() || player.isInBed
                || player.isFlying || player.wasFlying || player.isGliding || player.wasGliding
                || player.isSwimming || player.wasSwimming || player.wasTouchingWater || player.wasTouchingLava) {
            clickTimes.clear();
            lastClickAt = 0;
            return;
        }

        long now = System.currentTimeMillis();

        long delta = lastClickAt == 0 ? -1L : now - lastClickAt;
        lastClickAt = now;
        if (delta < 0 || delta > 1200L) {
            clickTimes.clear();
            clickTimes.addLast(now);
            return;
        }

        clickTimes.addLast(now);
        while (clickTimes.size() > 10) clickTimes.pollFirst();
        if (clickTimes.size() < 8) return;

        Long[] t = clickTimes.toArray(new Long[0]);
        int n = t.length;
        double sum = 0;
        double min = Double.MAX_VALUE;
        double max = 0;
        int fast = 0;
        for (int i = 1; i < n; i++) {
            double dt = t[i] - t[i - 1];
            sum += dt;
            if (dt < min) min = dt;
            if (dt > max) max = dt;
            if (dt <= 90) fast++;
        }
        int intervals = n - 1;
        double mean = sum / intervals;
        double var = 0;
        for (int i = 1; i < n; i++) {
            double dt = t[i] - t[i - 1];
            double d = dt - mean;
            var += d * d;
        }
        double std = Math.sqrt(var / intervals);
        double spread = max - min;
        double burstRatio = fast / (double) intervals;



        double z = -1.5;
        z += clamp01((140.0 - mean) / 90.0) * 2.2;
        z += clamp01((35.0 - std) / 35.0) * 2.6;
        z += clamp01((45.0 - spread) / 45.0) * 1.8;
        z += clamp01((burstRatio - 0.55) / 0.45) * 1.6;
        z += clamp01((intervals - 6) / 4.0) * 0.8;
        double prob = sigmoid(z);

        double dx = player.x - player.lastX;
        double dz = player.z - player.lastZ;
        boolean moving = (dx * dx + dz * dz) > 0.0025 || player.isSprinting
                || (player.supportsEndTickPreVia() && player.packetStateData.knownInput.moving());
        if (!moving) prob *= 0.35;




        double cv = mean > 0 ? std / mean : 1.0;
        boolean regularTempo = intervals >= 7
                && moving
                && mean >= 160.0 && mean <= 500.0
                && std <= 24.0
                && spread <= 65.0
                && cv <= 0.10;

        if ((prob >= 0.965 && mean <= 120.0 && std <= 28.0 && spread <= 70.0 && burstRatio >= 0.6)
                || (moving && regularTempo)) {
            buffer += 1.0;
            if (buffer > 2.5) {
                if (flagAndAlert(String.format(Locale.ROOT, "p=%.3f mean=%.1f std=%.1f spread=%.1f burst=%.2f n=%d", prob, mean, std, spread, burstRatio, n))) {
                    if (shouldModifyPackets()) {
                        event.setCancelled(true);
                        player.onPacketCancel();
                        player.inventory.needResend = true;
                    }
                    closeInventory();
                }
                buffer = 1.5;
            }
        } else {
            buffer = Math.max(0, buffer - (prob > 0.85 ? 0.05 : 0.25));
            reward();
        }
    }

    private static double sigmoid(double x) {
        return 1.0 / (1.0 + Math.exp(-x));
    }

    private static double clamp01(double v) {
        if (v < 0) return 0;
        if (v > 1) return 1;
        return v;
    }
}
