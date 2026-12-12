package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.checks.type.PostPredictionListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

@CheckData(name = "InventoryS", setback = 1, decay = 0.25, experimental = true, description = "Released queued inventory clicks in a burst")
public class InventoryS extends InventoryCheck implements PostPredictionListener {
    private int clicksThisTick;
    private double buffer;

    public InventoryS(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            clicksThisTick = 0;
            buffer = Math.max(0, buffer - 0.2);
            return;
        }
        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;
        if ((!player.hasInventoryOpen && !player.isInventoryInteractionRecent(150)) || player.inVehicle()) return;
        if (player.gamemode == com.github.retrooper.packetevents.protocol.player.GameMode.CREATIVE
                || player.gamemode == com.github.retrooper.packetevents.protocol.player.GameMode.SPECTATOR) return;
        if (player.compensatedEntities.self.isDead) return;

        WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
        WrapperPlayClientClickWindow.WindowClickType type = click.getWindowClickType();
        if (type == WrapperPlayClientClickWindow.WindowClickType.QUICK_CRAFT
                || type == WrapperPlayClientClickWindow.WindowClickType.SWAP
                || type == WrapperPlayClientClickWindow.WindowClickType.PICKUP_ALL) return;

        clicksThisTick++;
        if (clicksThisTick <= 12) return;

        buffer += (clicksThisTick - 12) * 0.25;
        if (buffer > 20) {
            if (flagAndAlert("clicks=" + clicksThisTick + " buf=" + (int) buffer)) {
                buffer = 8;
            } else {
                buffer = Math.min(buffer, 20);
            }
        }
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;
        if (!player.hasInventoryOpen) {
            clicksThisTick = 0;
            buffer = Math.max(0, buffer - 0.5);
        }
    }
}
