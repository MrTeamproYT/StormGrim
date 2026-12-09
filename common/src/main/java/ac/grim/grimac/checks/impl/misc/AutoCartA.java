package ac.grim.grimac.checks.impl.misc;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.BlockPlaceCheck;
import ac.grim.grimac.checks.type.BlockPlaceListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockPlace;
import com.github.retrooper.packetevents.protocol.item.type.ItemType;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;

@CheckData(name = "AutoCart", description = "Automatic rail/chest-minecart placement", experimental = false)
public class AutoCartA extends BlockPlaceCheck implements BlockPlaceListener {
    private final Deque<Long> railTimes = new ArrayDeque<>();
    private final Deque<int[]> railPos = new ArrayDeque<>();
    private final Deque<Long> cartTimes = new ArrayDeque<>();
    private double buffer;

    public AutoCartA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onBlockPlace(final BlockPlace place) {
        if (place == null || place.itemStack == null) return;
        ItemType type = place.itemStack.getType();
        long now = System.currentTimeMillis();

        if (isRail(type)) {
            railTimes.addLast(now);
            if (place.position != null) {
                railPos.addLast(new int[]{place.position.getX(), place.position.getY(), place.position.getZ()});
            }
            while (railTimes.size() > 12) railTimes.pollFirst();
            while (railPos.size() > 12) railPos.pollFirst();
            checkRailPattern(now);
            return;
        }

        if (isChestCart(type)) {
            cartTimes.addLast(now);
            while (cartTimes.size() > 8) cartTimes.pollFirst();
            checkCartPattern(now);
        }
    }

    private void checkRailPattern(long now) {
        if (railTimes.size() < 6 || railPos.size() < 6) {
            buffer = Math.max(0, buffer - 0.1);
            return;
        }
        Long[] t = railTimes.toArray(new Long[0]);
        int n = t.length;
        double sum = 0.0;
        double min = Double.MAX_VALUE;
        double max = 0.0;
        for (int i = 1; i < n; i++) {
            double dt = t[i] - t[i - 1];
            sum += dt;
            if (dt < min) min = dt;
            if (dt > max) max = dt;
        }
        int intervals = n - 1;
        double mean = sum / intervals;
        double var = 0.0;
        for (int i = 1; i < n; i++) {
            double dt = t[i] - t[i - 1];
            double d = dt - mean;
            var += d * d;
        }
        double std = Math.sqrt(var / intervals);

        int[][] p = railPos.toArray(new int[0][]);
        int line = countLineSteps(p);
        boolean straight = line >= 5;
        boolean fast = mean <= 180.0 && max <= 260.0;
        boolean robotic = std <= 22.0 && (max - min) <= 55.0;
        boolean fresh = now - t[n - 1] < 500L;

        if (fresh && straight && fast && robotic) {
            buffer += 1.0;
            if (buffer > 2.0 && flagAndAlert(String.format(Locale.ROOT, "rails mean=%.1f std=%.1f range=%.1f line=%d", mean, std, (max - min), line))) {
                setbackIfAboveSetbackVL();
                buffer = 1.0;
            }
        } else {
            buffer = Math.max(0, buffer - 0.2);
            reward();
        }
    }

    private void checkCartPattern(long now) {
        if (cartTimes.size() < 3 || railTimes.isEmpty()) {
            reward();
            return;
        }
        Long[] carts = cartTimes.toArray(new Long[0]);
        Long[] rails = railTimes.toArray(new Long[0]);
        int pairs = 0;
        for (Long cart : carts) {
            long best = Long.MAX_VALUE;
            for (Long rail : rails) {
                long dt = Math.abs(cart - rail);
                if (dt < best) best = dt;
            }
            if (best <= 180L) pairs++;
        }
        if (pairs < 2) {
            reward();
            return;
        }
        double sum = 0.0;
        for (int i = 1; i < carts.length; i++) sum += (carts[i] - carts[i - 1]);
        double mean = sum / (carts.length - 1);
        double var = 0.0;
        for (int i = 1; i < carts.length; i++) {
            double d = (carts[i] - carts[i - 1]) - mean;
            var += d * d;
        }
        double std = Math.sqrt(var / (carts.length - 1));
        if (mean <= 350.0 && std <= 35.0 && pairs >= 2 && flagAndAlert(String.format(Locale.ROOT, "carts pairs=%d mean=%.1f std=%.1f", pairs, mean, std))) {
            setbackIfAboveSetbackVL();
        }
    }

    private static int countLineSteps(int[][] p) {
        if (p.length < 2) return 0;
        int best = 0;
        int[] dxs = new int[p.length - 1];
        int[] dzs = new int[p.length - 1];
        for (int i = 1; i < p.length; i++) {
            dxs[i - 1] = p[i][0] - p[i - 1][0];
            dzs[i - 1] = p[i][2] - p[i - 1][2];
        }
        int run = 0;
        int pdx = 0, pdz = 0;
        for (int i = 0; i < dxs.length; i++) {
            int dx = dxs[i];
            int dz = dzs[i];
            boolean step = (Math.abs(dx) + Math.abs(dz)) == 1;
            if (step && (i == 0 || (dx == pdx && dz == pdz))) {
                run++;
                pdx = dx;
                pdz = dz;
            } else if (step) {
                run = 1;
                pdx = dx;
                pdz = dz;
            } else {
                run = 0;
            }
            if (run > best) best = run;
        }
        return best;
    }

    private static boolean isRail(ItemType type) {
        return type == ItemTypes.RAIL || type == ItemTypes.POWERED_RAIL
                || type == ItemTypes.DETECTOR_RAIL || type == ItemTypes.ACTIVATOR_RAIL;
    }

    private static boolean isChestCart(ItemType type) {
        return type == ItemTypes.CHEST_MINECART || type == ItemTypes.HOPPER_MINECART
                || type == ItemTypes.TNT_MINECART || type == ItemTypes.FURNACE_MINECART
                || type == ItemTypes.MINECART;
    }
}
