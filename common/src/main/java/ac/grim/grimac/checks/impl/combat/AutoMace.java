package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.item.type.ItemType;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.InteractionHand;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUseItem;

@CheckData(name = "AutoMace", description = "Automated mace smash pattern", experimental = true, stableKey = "grim.combat.automace")
public class AutoMace extends Check implements PacketReceiveListener {
    private static final int SAMPLE_LIMIT = 8;
    private static final long SAMPLE_WINDOW_MS = 20000L;
    private static final long SAMPLE_GAP_MS = 8000L;
    private static final long PRECISION_COOLDOWN_MS = 5000L;
    private static final double NARROW_FALL_RANGE = 1.0D;
    private static final double MAX_TRACKED_FALL = 8.0D;
    private static final double EARLY_EXTRA_FALL = 2.0D;

    private long lastWindChargeUse;
    private long lastMaceSelect;
    private long lastMaceClick;
    private long lastNonMaceSelect;
    private long lastHit;
    private long lastWindowStart;
    private int hitsInWindow;
    private double buffer;
    private double lastFallDistance;
    private int consistentFallSamples;
    private int tightSwapSamples;
    private int quickSwapBackSamples;
    private boolean lastHeldWasMace;



    private final AttackSample[] attackSamples = new AttackSample[SAMPLE_LIMIT];
    private int attackSampleCount;
    private long lastPrecisionFlag;
    private int descentId;
    private boolean wasOnGround;
    private double maxFallSinceGround;

    public AutoMace(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport) {
            resetPrecisionState();
            return;
        }
        if (!player.getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_21)) return;

        trackDescent();

        if (event.getPacketType() == PacketType.Play.Client.HELD_ITEM_CHANGE) {
            long now = System.currentTimeMillis();
            ItemType held = player.inventory.getHeldItem().getType();
            if (held == ItemTypes.MACE) {
                lastMaceSelect = now;
                if (lastHit > 0 && now - lastHit <= 250L) quickSwapBackSamples = Math.min(6, quickSwapBackSamples + 1);
                else quickSwapBackSamples = Math.max(0, quickSwapBackSamples - 1);
                lastHeldWasMace = true;
            } else {
                lastNonMaceSelect = now;
                if (lastHeldWasMace && lastHit > 0 && now - lastHit <= 200L) quickSwapBackSamples = Math.min(6, quickSwapBackSamples + 2);
                else if (lastHit > 0 && now - lastHit <= 250L) quickSwapBackSamples = Math.min(6, quickSwapBackSamples + 1);
                else quickSwapBackSamples = Math.max(0, quickSwapBackSamples - 1);
                lastHeldWasMace = false;
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
            int slot = click.getSlot();
            if (slot >= 0 && slot < player.inventory.menu.getSlots().size()) {
                ItemType clicked = player.inventory.menu.getSlot(slot).getItem().getType();
                ItemType carried = click.getCarriedItemStack() == null ? ItemTypes.AIR : click.getCarriedItemStack().getType();
                if (clicked == ItemTypes.MACE || carried == ItemTypes.MACE) {
                    lastMaceClick = System.currentTimeMillis();
                }
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.USE_ITEM) {


            WrapperPlayClientUseItem use = new WrapperPlayClientUseItem(event);
            ItemType type = use.getHand() == InteractionHand.OFF_HAND
                    ? player.inventory.getOffHand().getType()
                    : player.inventory.getHeldItem().getType();
            if (type == ItemTypes.WIND_CHARGE) {
                lastWindChargeUse = System.currentTimeMillis();
            }
            return;
        }

        if (event.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY) return;
        WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
        if (interact.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) return;

        ItemType held = player.inventory.getHeldItem().getType();
        if (held != ItemTypes.MACE) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        double fallDistance = Math.max(0.0D, player.fallDistance);
        double motionY = player.actualMovement == null ? 0.0D : player.actualMovement.getY();
        boolean falling = !player.onGround && !player.wasTouchingWater && !player.wasTouchingLava
                && !player.isGliding && motionY < -0.05D;
        boolean airSmash = falling && fallDistance >= 1.5D;
        if (!falling || fallDistance < 1.0D) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        long now = System.currentTimeMillis();
        long sinceSwap = now - lastMaceSelect;
        long sinceClick = now - lastMaceClick;
        long sinceWind = now - lastWindChargeUse;
        long sinceHit = now - lastHit;
        long sinceNonMace = now - lastNonMaceSelect;
        boolean quickClick = sinceClick >= 0 && sinceClick <= 350L;

        if (lastWindowStart == 0 || now - lastWindowStart > 6000L) {
            lastWindowStart = now;
            hitsInWindow = 0;
        }
        hitsInWindow++;

        boolean quickSwap = sinceSwap >= 0 && sinceSwap <= 150L;
        boolean veryQuickSwap = sinceSwap >= 0 && sinceSwap <= 80L;
        boolean windChargeCombo = lastWindChargeUse > 0 && sinceWind >= 0 && sinceWind <= 4000L;
        boolean tightTiming = sinceHit > 0 && sinceHit < 2500L;
        boolean veryTightTiming = sinceHit > 0 && sinceHit < 1200L;
        boolean swapBackSoon = quickSwapBackSamples >= 2 && sinceNonMace >= 0 && sinceNonMace <= 500L;
        boolean noRecentSwap = sinceSwap > 150L && sinceClick > 350L;

        addAttackSample(now, fallDistance, crossedDefaultSmashThreshold(fallDistance),
                isNearDefaultSmashWindow(fallDistance), noRecentSwap,
                windChargeCombo, attackRotationDelta() >= 20.0D);
        boolean precisionFlagged = evaluatePrecisionPattern(now);

        if (!airSmash) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        if (quickSwap || quickClick) tightSwapSamples++; else tightSwapSamples = Math.max(0, tightSwapSamples - 1);
        if (lastHit > 0 && Math.abs(fallDistance - lastFallDistance) <= 1.25D) consistentFallSamples++; else consistentFallSamples = Math.max(0, consistentFallSamples - 1);
        if (!(sinceSwap <= 300L || sinceClick <= 500L || windChargeCombo || swapBackSoon)) quickSwapBackSamples = Math.max(0, quickSwapBackSamples - 1);

        double gain = 0.0;
        if (quickSwap) gain += 0.75;
        if (veryQuickSwap) gain += 0.35;
        if (quickClick) gain += 0.75;
        if (quickClick && quickSwap) gain += 0.25;
        if (windChargeCombo) gain += 0.5;
        if ((quickSwap || quickClick) && windChargeCombo) gain += 0.75;
        if (tightTiming && (quickSwap || quickClick)) gain += 0.5;
        if (veryTightTiming && (quickSwap || quickClick)) gain += 0.35;
        if (consistentFallSamples >= 2) gain += 0.5;
        if (tightSwapSamples >= 2) gain += 0.5;
        if (swapBackSoon) gain += 0.5;
        if (hitsInWindow >= 3 && (quickSwap || quickClick)) gain += 0.35;
        if (fallDistance >= 3.0D && (quickSwap || quickClick)) gain += 0.25;

        if (gain <= 0.0) {
            buffer = Math.max(0, buffer - 0.35);
        } else {
            buffer += gain;
        }

        boolean strongPattern = tightSwapSamples >= 3 && (quickSwap || quickClick) && (windChargeCombo || consistentFallSamples >= 2 || swapBackSoon);
        boolean burstPattern = hitsInWindow >= 3 && consistentFallSamples >= 3 && (quickSwap || quickClick) && tightSwapSamples >= 2;
        boolean clickPattern = quickClick && swapBackSoon && tightSwapSamples >= 2 && hitsInWindow >= 2;
        if (!precisionFlagged && ((buffer >= 5.0 && (strongPattern || burstPattern)) || (buffer >= 4.0 && clickPattern))) {
            if (flagAndAlert("fall=" + format(fallDistance) + " swap=" + sinceSwap + "ms click=" + sinceClick + "ms wind=" + sinceWind + "ms hit=" + sinceHit + "ms hits=" + hitsInWindow + " cons=" + consistentFallSamples + " swaps=" + tightSwapSamples + " back=" + quickSwapBackSamples)) {
                buffer = 2.5;
            }
        } else if (!precisionFlagged && gain <= 0.0) {
            reward();
        }

        lastFallDistance = fallDistance;
        lastHit = now;
    }

    private void trackDescent() {
        boolean onGround = player.onGround;
        if (!onGround) {
            if (wasOnGround) {
                descentId++;
                maxFallSinceGround = 0.0D;
            }
            double fall = Math.max(0.0D, player.fallDistance);
            if (fall > maxFallSinceGround) {
                maxFallSinceGround = fall;
            }
        } else if (!wasOnGround) {
            finalizeDescent();
        }
        wasOnGround = onGround;
    }

    private void finalizeDescent() {
        for (int i = 0; i < attackSampleCount; i++) {
            AttackSample sample = attackSamples[i];
            if (!sample.finalized && sample.descentId == descentId) {



                sample.early = sample.fall <= MAX_TRACKED_FALL
                        && maxFallSinceGround - sample.fall >= EARLY_EXTRA_FALL;
                sample.finalized = true;
            }
        }
        evaluatePrecisionPattern(System.currentTimeMillis());
    }

    private void addAttackSample(long now, double fall, boolean crossedThreshold, boolean nearWindow,
                                 boolean noSwap, boolean windCharge, boolean snap) {
        if (attackSampleCount > 0 && now - attackSamples[attackSampleCount - 1].time > SAMPLE_GAP_MS) {
            attackSampleCount = 0;
        }

        AttackSample sample = new AttackSample(now, fall, crossedThreshold, nearWindow, noSwap, windCharge, snap, descentId);
        if (attackSampleCount < SAMPLE_LIMIT) {
            attackSamples[attackSampleCount++] = sample;
        } else {
            System.arraycopy(attackSamples, 1, attackSamples, 0, SAMPLE_LIMIT - 1);
            attackSamples[SAMPLE_LIMIT - 1] = sample;
        }
    }

    private boolean evaluatePrecisionPattern(long now) {
        if (now - lastPrecisionFlag < PRECISION_COOLDOWN_MS) return false;

        int write = 0;
        for (int i = 0; i < attackSampleCount; i++) {
            AttackSample sample = attackSamples[i];
            if (now - sample.time <= SAMPLE_WINDOW_MS) {
                attackSamples[write++] = sample;
            }
        }
        attackSampleCount = write;
        if (attackSampleCount < 4) return false;

        int tracked = 0;
        int thresholdHits = 0;
        int earlyHits = 0;
        int windHits = 0;
        int noSwapHits = 0;
        int snapHits = 0;
        double minFall = Double.MAX_VALUE;
        double maxFall = -Double.MAX_VALUE;

        for (int i = 0; i < attackSampleCount; i++) {
            AttackSample sample = attackSamples[i];
            if (sample.fall > MAX_TRACKED_FALL) continue;

            tracked++;
            if (sample.crossedThreshold
                    || (sample.nearWindow && (sample.windCharge || sample.early))) thresholdHits++;
            if (sample.early) earlyHits++;
            if (sample.windCharge) windHits++;
            if (sample.noSwap) noSwapHits++;
            if (sample.snap) snapHits++;
            if (sample.fall < minFall) minFall = sample.fall;
            if (sample.fall > maxFall) maxFall = sample.fall;
        }

        boolean narrowFall = tracked >= 4 && maxFall - minFall <= NARROW_FALL_RANGE;
        int timingEvidence = thresholdHits + earlyHits + windHits;
        boolean automationTiming = (thresholdHits >= 3 && (earlyHits >= 1 || windHits >= 1))
                || earlyHits >= 3
                || (windHits >= 3 && (thresholdHits >= 2 || earlyHits >= 2));

        if (!narrowFall || noSwapHits < 4 || !automationTiming || timingEvidence < 5) {
            return false;
        }

        String pattern = thresholdHits >= 3 ? "threshold" : earlyHits >= 3 ? "early" : "wind";
        if (flagAndAlert("pattern=" + pattern + " fall=" + format(maxFall) + "-" + format(minFall)
                + " thr=" + thresholdHits + " early=" + earlyHits + " wind=" + windHits
                + " noSwap=" + noSwapHits + " snap=" + snapHits + " tracked=" + tracked)) {
            lastPrecisionFlag = now;
            attackSampleCount = 0;
            return true;
        }
        return false;
    }

    private void resetPrecisionState() {
        attackSampleCount = 0;
        descentId = 0;
        wasOnGround = player.onGround;
        maxFallSinceGround = 0.0D;
    }

    private boolean crossedDefaultSmashThreshold(double fall) {
        double motionY = player.actualMovement == null ? 0.0D : player.actualMovement.getY();
        double previousFall = fall + Math.min(0.0D, motionY);
        return (previousFall < 1.5D && fall >= 1.45D)
                || (previousFall < 3.0D && fall >= 2.9D);
    }

    private static boolean isNearDefaultSmashWindow(double fall) {



        return (fall >= 1.0D && fall <= 2.3D) || (fall >= 2.4D && fall <= 3.8D);
    }

    private double attackRotationDelta() {
        double yawDelta = Math.abs(wrapDegrees(player.yaw - player.lastYaw));
        double pitchDelta = Math.abs(player.pitch - player.lastPitch);
        return Math.max(yawDelta, pitchDelta);
    }

    private static float wrapDegrees(float value) {
        value = value % 360.0F;
        if (value >= 180.0F) value -= 360.0F;
        if (value < -180.0F) value += 360.0F;
        return value;
    }

    private static String format(double value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }

    private static final class AttackSample {
        private final long time;
        private final double fall;
        private final boolean crossedThreshold;
        private final boolean nearWindow;
        private final boolean noSwap;
        private final boolean windCharge;
        private final boolean snap;
        private final int descentId;
        private boolean early;
        private boolean finalized;

        private AttackSample(long time, double fall, boolean crossedThreshold, boolean nearWindow,
                             boolean noSwap, boolean windCharge, boolean snap, int descentId) {
            this.time = time;
            this.fall = fall;
            this.crossedThreshold = crossedThreshold;
            this.nearWindow = nearWindow;
            this.noSwap = noSwap;
            this.windCharge = windCharge;
            this.snap = snap;
            this.descentId = descentId;
        }
    }
}
