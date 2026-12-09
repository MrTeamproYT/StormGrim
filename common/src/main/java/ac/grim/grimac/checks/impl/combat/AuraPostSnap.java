package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;

@CheckData(name = "AuraPostSnap", setback = 0, description = "Large rotation snap after static hit", experimental = true)
public class AuraPostSnap extends Check implements RotationListener, PacketReceiveListener {
    private long lastStaticHitTime;
    private double buffer;
    private boolean lastPacketWasAttack;

    public AuraPostSnap(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY) {
            WrapperPlayClientInteractEntity w = new WrapperPlayClientInteractEntity(event);
            if (w.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK) {
                lastPacketWasAttack = true;
            }
        }
    }

    @Override
    public void process(final RotationUpdate rotationUpdate) {
        long now = System.currentTimeMillis();
        if (lastPacketWasAttack) {
            if (rotationUpdate.deltaYawABS() < 0.1 && rotationUpdate.deltaPitchABS() < 0.1) {
                lastStaticHitTime = now;
            }
            lastPacketWasAttack = false;
            return;
        }
        long timeSinceHit = now - lastStaticHitTime;
        if (timeSinceHit < 200 && lastStaticHitTime != 0) {
            if (rotationUpdate.deltaYawABS() > 35.0 && rotationUpdate.deltaPitchABS() < 20.0) {
                if (++buffer > 5) {
                    flagAndAlert("snap=" + String.format(java.util.Locale.ROOT, "%.2f", rotationUpdate.deltaYawABS()));
                    buffer = 3;
                }
                lastStaticHitTime = 0;
            }
        } else {
            buffer = Math.max(0, buffer - 0.01);
        }
    }
}
