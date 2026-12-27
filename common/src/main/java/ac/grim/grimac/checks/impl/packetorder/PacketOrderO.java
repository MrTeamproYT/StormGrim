package ac.grim.grimac.checks.impl.packetorder;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.impl.verbose.VerboseCodecs;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;

import static com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying.isFlying;

@CheckData(name = "PacketOrderO", stableKey = "grim.packetorder.tick_end_order", description = "Sent packets after movement before the expected client tick end", experimental = true)
public class PacketOrderO extends Check implements PacketReceiveListener {
    private static final Verbose V = Verbose.of("type={packet}");

    public PacketOrderO(final GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {
        return player.supportsEndTick();
    }

    private boolean flying;
    private double buffer;
    private int suspiciousStreak;
    private long lastOrderFlagAt;

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        long now = System.currentTimeMillis();
        if (event.getPacketType() == PacketType.Play.Client.CLIENT_TICK_END) {
            flying = false;
            suspiciousStreak = 0;
            buffer = Math.max(0, buffer - 0.15);
        }

        if (player.packetStateData.lastPacketWasTeleport
                || player.getSetbackTeleportUtil().blockOffsets
                || player.inventoryCloseTransaction != Long.MAX_VALUE
                || player.getTransactionPing() > 250L) {
            flying = false;
            return;
        }

        if (isFlying(event.getPacketType())) {
            flying = true;
            return;
        }

        if (!flying || isAsync(event.getPacketType())
                || event.getPacketType() == PacketType.Play.Client.VEHICLE_MOVE
                || event.getPacketType() == PacketType.Play.Client.CLIENT_STATUS) {
            return;
        }

        if (player.inVehicle() && event.getPacketType() == PacketType.Play.Client.ENTITY_ACTION) {
            WrapperPlayClientEntityAction.Action action = new WrapperPlayClientEntityAction(event).getAction();
            if (action == WrapperPlayClientEntityAction.Action.START_SPRINTING || action == WrapperPlayClientEntityAction.Action.STOP_SPRINTING) {
                return;
            }
        }

        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW
                || event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW
                || event.getPacketType() == PacketType.Play.Client.HELD_ITEM_CHANGE
                || event.getPacketType() == PacketType.Play.Client.ENTITY_ACTION) {
            return;
        }

        if (event.isCancelled() || now - lastOrderFlagAt < 1000L) return;
        buffer += 1.0;
        suspiciousStreak++;
        if (buffer < 3.0 || suspiciousStreak < 3) return;
        int packetId = VerboseCodecs.packet(event.getPacketType(), player.getClientVersion());
        if (flag(V.write(verbose()).sint(packetId))) {
            lastOrderFlagAt = now;
            buffer = 0;
            suspiciousStreak = 0;
        }
    }
}
