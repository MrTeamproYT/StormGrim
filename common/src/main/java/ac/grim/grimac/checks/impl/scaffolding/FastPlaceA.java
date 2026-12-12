package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.BlockPlaceCheck;
import ac.grim.grimac.checks.type.BlockPlaceListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockPlace;
import com.github.retrooper.packetevents.protocol.player.GameMode;

@CheckData(name = "FastPlaceA", stableKey = "grim.scaffolding.fast_place_a", setback = 0, decay = 0.25, experimental = true, description = "Very fast block placements")
public class FastPlaceA extends BlockPlaceCheck implements BlockPlaceListener {
    private final long[] times = new long[20];
    private int size;
    private int index;
    private double buffer;

    public FastPlaceA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onBlockPlace(final BlockPlace place) {
        if (!place.isBlock || place.isCancelled()) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.compensatedEntities.self.isDead || player.isInBed || player.inVehicle()) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;

        long now = System.currentTimeMillis();
        times[index] = now;
        index = (index + 1) % times.length;
        if (size < times.length) size++;

        if (size < 12) {
            buffer = Math.max(0, buffer - 0.05);
            return;
        }

        int count = 0;
        long oldest = now;
        for (int i = 0; i < size; i++) {
            long t = times[i];
            if (t <= 0) continue;
            long dt = now - t;
            if (dt <= 650L) {
                count++;
                if (t < oldest) oldest = t;
            }
        }

        if (count < 12) {
            buffer = Math.max(0, buffer - 0.1);
            return;
        }

        long window = Math.max(1L, now - oldest);
        double avgMs = window / (double) Math.max(1, count - 1);
        if (count >= 14 && avgMs <= 35.0) {
            buffer += 1.0;
            if (buffer > 2.0) {
                if (flagAndAlert("count=" + count + " window=" + window + "ms avg=" + format(avgMs) + "ms buf=" + format(buffer))) {
                    place.resync();
                    buffer = Math.max(0, buffer - 1.0);
                }
            }
        } else {
            buffer = Math.max(0, buffer - 0.25);
            reward();
        }
    }

    private static String format(double value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }
}
