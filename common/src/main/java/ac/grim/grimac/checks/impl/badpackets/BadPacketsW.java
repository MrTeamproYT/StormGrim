package ac.grim.grimac.checks.impl.badpackets;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

@CheckData(name = "BadPacketsW", description = "Sent gameplay packets while suppressing movement packets", experimental = true)
public class BadPacketsW extends Check implements PacketReceiveListener {
    private long lastFlyingMs = -1L;
    private double buffer;

    public BadPacketsW(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (player.packetStateData.lastPacketWasTeleport || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate) {
            lastFlyingMs = System.currentTimeMillis();
            buffer = 0;
            return;
        }
        if (System.currentTimeMillis() - player.joinTime < 5000 || !player.getSetbackTeleportUtil().hasAcceptedSpawnTeleport) {
            lastFlyingMs = System.currentTimeMillis();
            buffer = 0;
            return;
        }
        if (player.compensatedEntities.self.isDead || player.inVehicle()) {
            lastFlyingMs = System.currentTimeMillis();
            buffer = 0;
            return;
        }

        PacketTypeCommon type = event.getPacketType();
        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            lastFlyingMs = System.currentTimeMillis();
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        if (lastFlyingMs < 0) {
            lastFlyingMs = System.currentTimeMillis();
            return;
        }

        if (!isEvidence(type)) return;

        long now = System.currentTimeMillis();
        long delta = now - lastFlyingMs;
        if (delta < 2000L) {
            buffer = Math.max(0, buffer - 0.1);
            return;
        }
        if (player.getSetbackTeleportUtil().shouldBlockMovement()) return;

        buffer++;
        if (buffer > 3) {
            flagAndAlert("ms=" + delta);
            buffer = 2;
            lastFlyingMs = now;
        }
    }

    private boolean isEvidence(PacketTypeCommon type) {
        return type == PacketType.Play.Client.ANIMATION
                || type == PacketType.Play.Client.ENTITY_ACTION
                || type == PacketType.Play.Client.INTERACT_ENTITY
                || type == PacketType.Play.Client.PLAYER_DIGGING
                || type == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT
                || type == PacketType.Play.Client.USE_ITEM
                || type == PacketType.Play.Client.HELD_ITEM_CHANGE
                || type == PacketType.Play.Client.CLICK_WINDOW
                || type == PacketType.Play.Client.CLIENT_STATUS;
    }
}
