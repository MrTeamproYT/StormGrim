package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.player.InteractionHand;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAnimation;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.jetbrains.annotations.NotNull;

@CheckData(name = "AutoClickerL", setback = 0, description = "High sustained CPS", experimental = true)
public class AutoClickerL extends Check implements PacketReceiveListener {

    private int flyingTicks = 0;
    private int cps = 0;
    private boolean isDigging = false;
    private double buffer;

    public AutoClickerL(@NotNull GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (AutoClickerLagGuard.isLagging(player, System.currentTimeMillis())) {
            cps = 0;
            flyingTicks = 0;
            return;
        }
        if (event.getPacketType() == PacketType.Play.Client.PLAYER_DIGGING) {
            WrapperPlayClientPlayerDigging dig = new WrapperPlayClientPlayerDigging(event);
            if (dig.getAction() == DiggingAction.START_DIGGING) isDigging = true;
            else if (dig.getAction() == DiggingAction.CANCELLED_DIGGING ||
                    dig.getAction() == DiggingAction.FINISHED_DIGGING) isDigging = false;
        }

        if (event.getPacketType() == PacketType.Play.Client.ANIMATION) {
            WrapperPlayClientAnimation wrapper = new WrapperPlayClientAnimation(event);
            if (wrapper.getHand() == InteractionHand.MAIN_HAND && !isDigging) {
                cps++;
            }
        }

        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            flyingTicks++;
            if (flyingTicks >= 20) {
                if (cps > 25) {
                    buffer++;
                    if (buffer > 2) {
                        flagAndAlert("cps=" + cps);
                    }
                } else {
                    buffer = Math.max(0, buffer - 0.5);
                    reward();
                }
                cps = 0;
                flyingTicks = 0;
            }
        }
    }
}
