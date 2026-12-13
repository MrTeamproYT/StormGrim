package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;

import java.util.Locale;

@CheckData(name = "InventoryAB", stableKey = "grim.inventory.quick_close_move", setback = 1, decay = 0.25, experimental = true, description = "Quick close after inventory click while moving")
public class InventoryAB extends InventoryCheck {
    private double buffer;
    private long lastMovingClickAt;
    private long lastMoveAt;
    private double lastMoveSpeed;

    public InventoryAB(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
            if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return;
            if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
            if (isPushUncertain()) {
                buffer = Math.max(0, buffer - 0.25);
                return;
            }
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
            if (click.getSlot() < 0) return;
            double dx = player.x - player.lastX;
            double dz = player.z - player.lastZ;
            double horizontal = Math.hypot(dx, dz);
            boolean moving = horizontal > 0.08 || player.isSprinting
                    || (player.supportsEndTickPreVia() && player.packetStateData.knownInput.moving());
            if (moving) {
                lastMovingClickAt = System.currentTimeMillis();
                lastMoveAt = lastMovingClickAt;
                lastMoveSpeed = horizontal;
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            if (isPushUncertain()) {
                buffer = Math.max(0, buffer - 0.25);
                return;
            }
            long now = System.currentTimeMillis();
            long sinceClick = now - lastMovingClickAt;
            long sinceMove = now - lastMoveAt;
            boolean recentMovingClick = lastMovingClickAt > 0 && sinceClick >= 0L && sinceClick <= 15L;
            boolean movedAround = sinceMove <= 200L;
            if (recentMovingClick && movedAround) {
                buffer += 1.0;
                if (buffer > 2.0) {
                    if (flagAndAlert(String.format(Locale.ROOT, "dt=%dms speed=%.3f buf=%.2f", sinceClick, lastMoveSpeed, buffer))) {
                        if (shouldModifyPackets()) {
                            player.inventory.needResend = true;
                        }
                        closeInventory();
                        buffer = Math.max(1.0, buffer - 1.0);
                    }
                }
            } else {
                buffer = Math.max(0, buffer - 0.25);
            }
            if (sinceClick > 1000L) {
                lastMovingClickAt = 0;
            }
        }
    }
}
