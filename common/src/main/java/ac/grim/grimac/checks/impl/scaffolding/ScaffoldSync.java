package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.BlockPlaceCheck;
import ac.grim.grimac.checks.type.BlockPlaceListener;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockPlace;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

@CheckData(name = "ScaffoldSync", setback = 0, description = "Suspicious scaffold placement timing", experimental = true)
public class ScaffoldSync extends BlockPlaceCheck implements BlockPlaceListener, PacketReceiveListener {

    private long lastFlyingTime;
    private double buffer;

    public ScaffoldSync(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            if (!player.packetStateData.lastPacketWasTeleport) {
                lastFlyingTime = System.currentTimeMillis();
            }
        }
    }

    @Override
    public void onBlockPlace(final BlockPlace place) {
        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR
                || place.material == StateTypes.SCAFFOLDING
                || player.inVehicle() || player.isFlying || player.packetStateData.lastPacketWasTeleport) {
            return;
        }
        if (lastFlyingTime == 0L) return;

        long delta = System.currentTimeMillis() - lastFlyingTime;
        if (delta < 0L) {
            lastFlyingTime = System.currentTimeMillis();
            return;
        }

        if (delta <= 25L) {
            buffer += 1.0;
            if (buffer > 10.0 && flagAndAlert("delta=" + delta + "ms")) {
                buffer = 6.0;
            }
        } else {
            buffer = Math.max(0, buffer - 0.25);
        }
    }
}
