package ac.grim.grimac.checks.impl.badpackets;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.impl.verbose.VerboseCodecs;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;

@CheckData(name = "BadPacketsAF", stableKey = "grim.badpackets.impossible_dig_sequence", description = "Sent an impossible dig sequence", experimental = true)
public class BadPacketsAF extends Check implements PacketReceiveListener {
    private static final Verbose V = Verbose.of("action={digging_lower}, pos={mcpos}");

    private long activeDig;
    private boolean hasActiveDig;
    private double buffer;

    public BadPacketsAF(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (player.getClientVersion().isOlderThanOrEquals(ClientVersion.V_1_7_10)) {
            return;
        }

        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) {
            reset();
            return;
        }

        if (player.compensatedEntities.self.isDead) {
            reset();
            return;
        }

        if (event.getPacketType() != PacketType.Play.Client.PLAYER_DIGGING) {
            return;
        }

        final WrapperPlayClientPlayerDigging packet;
        try {
            packet = new WrapperPlayClientPlayerDigging(event);
        } catch (Throwable ignored) {
            return;
        }

        final DiggingAction action = packet.getAction();
        if (action != DiggingAction.START_DIGGING
                && action != DiggingAction.FINISHED_DIGGING
                && action != DiggingAction.CANCELLED_DIGGING) {
            return;
        }

        final Vector3i pos = packet.getBlockPosition();
        if (pos == null) {
            return;
        }

        final long key = packPos(pos);
        boolean invalid = false;

        if (action == DiggingAction.START_DIGGING) {
            invalid = hasActiveDig && activeDig == key;
            hasActiveDig = true;
            activeDig = key;
        } else if (action == DiggingAction.FINISHED_DIGGING) {
            invalid = !hasActiveDig;
            hasActiveDig = false;
        } else {
            hasActiveDig = false;
        }

        if (!invalid) {
            buffer = Math.max(0.0, buffer - 0.25);
            return;
        }

        buffer = Math.min(buffer + 1.0, 5.0);
        if (buffer > 3.0
                && flag(V.write(verbose()).uint(VerboseCodecs.enumId(action)).mcPos(pos.getX(), pos.getY(), pos.getZ()))) {
            buffer = 1.5;
        }
    }

    public void onWorldChange() {
        reset();
    }

    private void reset() {
        hasActiveDig = false;
        buffer = 0.0;
    }

    private static long packPos(Vector3i pos) {
        return ((long) (pos.getX() & 0x3FFFFFF) << 38)
                | ((long) (pos.getZ() & 0x3FFFFFF) << 12)
                | (pos.getY() & 0xFFF);
    }
}
