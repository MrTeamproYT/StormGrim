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

@CheckData(name = "AutoMace", description = "Automated mace smash pattern", experimental = true)
public class AutoMace extends Check implements PacketReceiveListener {
    private long lastWindChargeUse;
    private long lastMaceSelect;
    private long lastHit;
    private double buffer;
    private double lastFallDistance;
    private int consistentFallSamples;
    private int tightSwapSamples;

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
            lastMaceSelect = System.currentTimeMillis();
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.USE_ITEM) {
            WrapperPlayClientUseItem use = new WrapperPlayClientUseItem(event);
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

        boolean quickSwap = sinceSwap >= 0 && sinceSwap <= 150L;
        boolean windChargeCombo = sinceWind >= 0 && sinceWind <= 4000L;
        boolean tightTiming = sinceHit > 0 && sinceHit < 2500L;

        if (quickSwap) tightSwapSamples++; else tightSwapSamples = Math.max(0, tightSwapSamples - 1);
        if (lastHit > 0 && Math.abs(fallDistance - lastFallDistance) <= 1.25D) consistentFallSamples++; else consistentFallSamples = Math.max(0, consistentFallSamples - 1);

        double gain = 0.0;
        if (quickSwap) gain += 0.75;
        if (windChargeCombo) gain += 0.5;
        if (quickSwap && windChargeCombo) gain += 0.75;
        if (tightTiming && quickSwap) gain += 0.5;
        if (consistentFallSamples >= 2) gain += 0.5;
        if (tightSwapSamples >= 2) gain += 0.5;

        if (gain <= 0.0) {
            buffer = Math.max(0, buffer - 0.25);
        } else {
            buffer += gain;
        }

        if (buffer >= 4.0 && tightSwapSamples >= 2 && quickSwap && (windChargeCombo || consistentFallSamples >= 2)) {
            if (flagAndAlert("fall=" + format(fallDistance) + " swap=" + sinceSwap + "ms wind=" + sinceWind + "ms hits=" + tightSwapSamples + "/" + consistentFallSamples)) {
                buffer = 2.5;
            }
        }

        lastFallDistance = fallDistance;
        lastHit = now;
        reward();
    }


    private static String format(double value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }
}
