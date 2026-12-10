package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.RotationListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;

import java.util.Locale;

@CheckData(name = "AimC", description = "Aim lock corrections", experimental = true)
public class AimC extends Check implements RotationListener {
    private double buffer;
    private int sameDirTicks;

    public AimC(GrimPlayer player) {
        super(player);
    }

    @Override
    public void process(RotationUpdate rotationUpdate) {
        if (player.packetStateData.lastPacketWasTeleport || player.inVehicle()) return;
        float dy = rotationUpdate.deltaYaw(); if (dy > 180f) dy -= 360f; if (dy < -180f) dy += 360f;
        float dp = rotationUpdate.deltaPitch();
        float ady = Math.abs(dy);
        float adp = Math.abs(dp);
        if (ady < 0.01f && adp < 0.01f) {
            sameDirTicks = Math.max(0, sameDirTicks - 1);
            buffer = Math.max(0, buffer - 0.1);
            return;
        }

        boolean tinyCorrection = ady > 0.01f && ady < 1.5f && adp < 1.5f;
        if (tinyCorrection) sameDirTicks++; else sameDirTicks = Math.max(0, sameDirTicks - 1);

        long sinceAttack = System.currentTimeMillis() - player.lastAttackTime;
        if (tinyCorrection && sameDirTicks >= 10 && sinceAttack <= 800L) {
            buffer += 0.5;
            if (buffer > 6.0) {
                if (flagAndAlert(String.format(Locale.ROOT, "dy=%.3f dp=%.3f same=%d atkMs=%d buf=%.2f", dy, dp, sameDirTicks, sinceAttack, buffer))) {
                    buffer = 3.0;
                }
            }
        } else {
            buffer = Math.max(0, buffer - 0.15);
        }
    }
}
