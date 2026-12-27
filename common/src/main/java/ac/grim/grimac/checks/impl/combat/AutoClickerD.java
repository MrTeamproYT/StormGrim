package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.player.InteractionHand;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAnimation;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

@CheckData(name = "AutoClickerD", stableKey = "grim.combat.autoclicker.d", setback = 0, experimental = true, description = "Low click entropy")
public class AutoClickerD extends Check implements PacketReceiveListener {
    private final List<Integer> intervals = new ArrayList<>();
    private int ticksSinceLastClick;
    private int buffer;
    private boolean isDigging;
    private long lastRightClickTime;

    public AutoClickerD(@NotNull GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (AutoClickerLagGuard.isLagging(player, System.currentTimeMillis())) {
            intervals.clear();
            buffer = Math.max(0, buffer - 1);
            return;
        }
        if (event.getPacketType() == PacketType.Play.Client.PLAYER_DIGGING) {
            WrapperPlayClientPlayerDigging d = new WrapperPlayClientPlayerDigging(event);
            if (d.getAction() == DiggingAction.START_DIGGING) isDigging = true;
            else if (d.getAction() == DiggingAction.CANCELLED_DIGGING || d.getAction() == DiggingAction.FINISHED_DIGGING) isDigging = false;
        }

        if (event.getPacketType() == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT
                || event.getPacketType() == PacketType.Play.Client.USE_ITEM) {
            this.lastRightClickTime = System.currentTimeMillis();
        }

        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) ticksSinceLastClick++;

        if (event.getPacketType() == PacketType.Play.Client.ANIMATION) {
            WrapperPlayClientAnimation w = new WrapperPlayClientAnimation(event);

            if (w.getHand() != InteractionHand.MAIN_HAND || isDigging || (System.currentTimeMillis() - lastRightClickTime < 50)) {
                return;
            }

            if (ticksSinceLastClick < 10) {
                intervals.add(ticksSinceLastClick);
                if (intervals.size() >= 60) {
                    int unique = new HashSet<>(intervals).size();
                    if (unique <= 3) {
                        if (++buffer > 3) flagAndAlert("unique=" + unique);
                    } else {
                        buffer = Math.max(0, buffer / 2);
                    }
                    intervals.clear();
                }
            }
            ticksSinceLastClick = 0;
        }
    }
}
