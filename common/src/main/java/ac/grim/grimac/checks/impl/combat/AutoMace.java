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
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUseItem;

@CheckData(name = "AutoMace", description = "Automated mace smash pattern", experimental = true, stableKey = "grim.combat.automace")
public class AutoMace extends Check implements PacketReceiveListener {
    private long lastWindChargeUse;
    private long lastMaceSelect;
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

    public AutoMace(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport) return;
        if (!player.getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_21)) return;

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

        if (event.getPacketType() == PacketType.Play.Client.USE_ITEM) {
            ItemType type = player.inventory.getHeldItem().getType();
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
        boolean airSmash = !player.onGround && !player.wasTouchingWater && !player.wasTouchingLava && !player.isGliding && fallDistance >= 1.5D;
        if (!airSmash) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        long now = System.currentTimeMillis();
        long sinceSwap = now - lastMaceSelect;
        long sinceWind = now - lastWindChargeUse;
        long sinceHit = now - lastHit;
        long sinceNonMace = now - lastNonMaceSelect;

        if (lastWindowStart == 0 || now - lastWindowStart > 6000L) {
            lastWindowStart = now;
            hitsInWindow = 0;
        }
        hitsInWindow++;

        boolean quickSwap = sinceSwap >= 0 && sinceSwap <= 150L;
        boolean veryQuickSwap = sinceSwap >= 0 && sinceSwap <= 80L;
        boolean windChargeCombo = sinceWind >= 0 && sinceWind <= 4000L;
        boolean tightTiming = sinceHit > 0 && sinceHit < 2500L;
        boolean veryTightTiming = sinceHit > 0 && sinceHit < 1200L;
        boolean swapBackSoon = quickSwapBackSamples >= 2 && sinceNonMace >= 0 && sinceNonMace <= 500L;

        if (quickSwap) tightSwapSamples++; else tightSwapSamples = Math.max(0, tightSwapSamples - 1);
        if (lastHit > 0 && Math.abs(fallDistance - lastFallDistance) <= 1.25D) consistentFallSamples++; else consistentFallSamples = Math.max(0, consistentFallSamples - 1);
        if (!(sinceSwap <= 300L || windChargeCombo || swapBackSoon)) quickSwapBackSamples = Math.max(0, quickSwapBackSamples - 1);

        double gain = 0.0;
        if (quickSwap) gain += 0.75;
        if (veryQuickSwap) gain += 0.35;
        if (windChargeCombo) gain += 0.5;
        if (quickSwap && windChargeCombo) gain += 0.75;
        if (tightTiming && quickSwap) gain += 0.5;
        if (veryTightTiming && quickSwap) gain += 0.35;
        if (consistentFallSamples >= 2) gain += 0.5;
        if (tightSwapSamples >= 2) gain += 0.5;
        if (swapBackSoon) gain += 0.5;
        if (hitsInWindow >= 3 && quickSwap) gain += 0.35;
        if (fallDistance >= 3.0D && quickSwap) gain += 0.25;

        if (gain <= 0.0) {
            buffer = Math.max(0, buffer - 0.35);
        } else {
            buffer += gain;
        }

        boolean strongPattern = tightSwapSamples >= 3 && quickSwap && (windChargeCombo || consistentFallSamples >= 2 || swapBackSoon);
        boolean burstPattern = hitsInWindow >= 3 && consistentFallSamples >= 3 && quickSwap && tightSwapSamples >= 2;
        if (buffer >= 5.0 && (strongPattern || burstPattern)) {
            if (flagAndAlert("fall=" + format(fallDistance) + " swap=" + sinceSwap + "ms wind=" + sinceWind + "ms hit=" + sinceHit + "ms hits=" + hitsInWindow + " cons=" + consistentFallSamples + " swaps=" + tightSwapSamples + " back=" + quickSwapBackSamples)) {
                buffer = 2.5;
            }
        } else if (gain <= 0.0) {
            reward();
        }

        lastFallDistance = fallDistance;
        lastHit = now;
    }


    private static String format(double value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }
}
