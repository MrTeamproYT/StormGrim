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



    private static final int FREE_NORMAL_CLICKS = 6;
    private static final int FREE_DRAG_STARTS = 2;
    private static final int FREE_DRAG_STEPS = 9;
    private int clicksThisTick;
    private int dragStartsThisTick;
    private int dragStepsThisTick;
    private double buffer;

    public InventoryS(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            clicksThisTick = 0;
            dragStartsThisTick = 0;
            dragStepsThisTick = 0;
            buffer = Math.max(0, buffer - 0.2);
            return;
        }
        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;
        if (player.inVehicle() || player.gamemode == com.github.retrooper.packetevents.protocol.player.GameMode.CREATIVE
                || player.gamemode == com.github.retrooper.packetevents.protocol.player.GameMode.SPECTATOR) return;
        if (player.gamemode == com.github.retrooper.packetevents.protocol.player.GameMode.CREATIVE
                || player.gamemode == com.github.retrooper.packetevents.protocol.player.GameMode.SPECTATOR) return;
        if (player.compensatedEntities.self == null || player.compensatedEntities.self.isDead) return;
        if (isSyntheticClose() || inventoryClosePending() || player.getTransactionPing() > 250L) return;
        if (player.uncertaintyHandler.isSteppingOnIce
                || player.uncertaintyHandler.isSteppingOnHoney || player.uncertaintyHandler.isSteppingOnSlime
                || isPushUncertain()) return;

        WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
        if (!isKnownWindow(click.getWindowId())) return;
        if (!isMovingNow()) {
            clicksThisTick = 0;
            dragStartsThisTick = 0;
            dragStepsThisTick = 0;
            buffer = Math.max(0, buffer - 0.5);
            return;
        }
        WrapperPlayClientClickWindow.WindowClickType type = click.getWindowClickType();
        if (type == WrapperPlayClientClickWindow.WindowClickType.QUICK_CRAFT) {
            int button = click.getButton();
            boolean dragStart = button == 0 || button == 4 || button == 8;
            if (dragStart) {
                dragStartsThisTick++;
            }
            dragStepsThisTick++;
            int extraStarts = Math.max(0, dragStartsThisTick - FREE_DRAG_STARTS);
            int extraSteps = Math.max(0, dragStepsThisTick - FREE_DRAG_STEPS);
            clicksThisTick += extraStarts + extraSteps;
        } else {
            clicksThisTick++;
        }

        if (clicksThisTick <= FREE_NORMAL_CLICKS) return;

        buffer += (clicksThisTick - FREE_NORMAL_CLICKS) * 0.25;
        if (buffer > 12) {
            if (flagAndAlert("clicks=" + clicksThisTick + " drags=" + dragStartsThisTick + " buf=" + (int) buffer)) {
                buffer = 6;
            } else {
                buffer = Math.min(buffer, 16);
            }
        }
    }

    private boolean isMovingNow() {
        double dx = player.x - player.lastX;
        double dy = player.y - player.lastY;
        double dz = player.z - player.lastZ;
        double horizontal = Math.hypot(dx, dz);
        double threshold = player.onGround ? 0.05D : 0.12D;
        return horizontal > threshold || Math.abs(dy) > 0.12D;
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;
        if (!player.inventoryContextActive()) {
            clicksThisTick = 0;
            dragStartsThisTick = 0;
            dragStepsThisTick = 0;
            buffer = Math.max(0, buffer - 0.5);
        }
    }
}
