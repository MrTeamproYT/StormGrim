package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;

import java.util.Locale;

@CheckData(name = "AuraA", description = "Switched attack targets too quickly", experimental = true)
public class AuraA extends Check implements PacketReceiveListener {
    private int lastTarget = -1;
    private long lastHitAt;
    private long lastSwitchAt;
    private int switches;
    private double buffer;

    public AuraA(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY) return;
        WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
        if (interact.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) return;
        if (player.inVehicle() || player.packetStateData.lastPacketWasTeleport) return;

        int target = interact.getEntityId();
        long now = System.currentTimeMillis();
        long delta = lastHitAt > 0 ? now - lastHitAt : 1000L;
        lastHitAt = now;

        if (lastTarget != -1 && target != lastTarget) {
            if (delta <= 350L) {
                switches++;
                buffer += delta <= 50L ? 1.5 : delta <= 150L ? 1.0 : 0.5;
                if (switches >= 2 && buffer > 2.5) {
                    if (flagAndAlert(String.format(Locale.ROOT, "dt=%dms switches=%d target=%d last=%d buf=%.2f", delta, switches, target, lastTarget, buffer))) {
                        buffer = 1.25;
                    }
                }
            } else {
                switches = Math.max(0, switches - 1);
                buffer = Math.max(0, buffer - 0.25);
            }
            lastSwitchAt = now;
        } else {
            if (now - lastSwitchAt > 1000L) {
                switches = Math.max(0, switches - 1);
                buffer = Math.max(0, buffer - 0.10);
            }
        }

        if (buffer > 5.0) buffer = 5.0;
        lastTarget = target;
    }
}
