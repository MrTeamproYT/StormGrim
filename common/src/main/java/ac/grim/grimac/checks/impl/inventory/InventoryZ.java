package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;

import java.util.Locale;

@CheckData(name = "InventoryZ", setback = 0, description = "Inventory click too soon after attack", experimental = true)
public class InventoryZ extends InventoryCheck {
    private long lastAttackAt;
    private double buffer;

    public InventoryZ(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY
                || event.getPacketType() == PacketType.Play.Client.ATTACK) {
            if (event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY) {
                WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
                if (interact.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) {
                    return;
                }
            }
            lastAttackAt = System.currentTimeMillis();
            return;
        }

        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;
        if (!player.hasInventoryOpen && player.inventory.openWindowID == 0 && player.inventory.serverOpenWindowID == 0) return;
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (System.currentTimeMillis() - player.joinTime < 5000L) return;

        WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
        if (!isContainerWindow(click.getWindowId())) return;
        if (click.getWindowClickType() == WrapperPlayClientClickWindow.WindowClickType.UNKNOWN) return;
        if (lastAttackAt <= 0) return;

        long now = System.currentTimeMillis();
        long delta = now - lastAttackAt;
        if (delta < 0L || delta > 250L) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        if (delta <= 35L) {
            buffer += 1.0;
            if (buffer > 2.0 && flagAndAlert(String.format(Locale.ROOT, "delta=%dms", delta))) {
                buffer = 1.0;
            }
        } else if (delta <= 60L) {
            buffer += 0.5;
            if (buffer > 3.0 && flagAndAlert(String.format(Locale.ROOT, "delta=%dms", delta))) {
                buffer = 1.5;
            }
        } else {
            buffer = Math.max(0, buffer - 0.5);
        }
    }
}
