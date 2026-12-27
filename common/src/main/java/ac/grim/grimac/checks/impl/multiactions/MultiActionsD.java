package ac.grim.grimac.checks.impl.multiactions;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow;

@CheckData(name = "MultiActionsD", stableKey = "grim.multiactions.inventory_close_while_moving", description = "Closed inventory while moving")
public class MultiActionsD extends InventoryCheck {
    private static final Verbose V = Verbose.of("sprinting={bool}, sneaking={bool}, input={bool}");

    public MultiActionsD(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (event.getPacketType() != PacketType.Play.Client.CLOSE_WINDOW) return;
        WrapperPlayClientCloseWindow close = new WrapperPlayClientCloseWindow(event);
        if (!isRealClose(close.getWindowId())) return;
        if (isSyntheticClose()) return;
        if (player.serverOpenedInventoryThisTick) return;
        if (activeCloseTransaction() != NONE) return;
        // PacketPlayerWindow resets hasInventoryOpen/window IDs before checks see
        // CLOSE_WINDOW, so check the recent inventory interaction as well. Otherwise
        // closing your own inventory while moving can never be detected.
        long now = System.currentTimeMillis();
        boolean hadInventoryContext = player.hasInventoryOpen
                || player.inventory.openWindowID != 0
                || player.inventory.serverOpenWindowID != 0
                || player.isInventoryInteractionRecent()
                || (player.lastInventoryOpen > 0L && now - player.lastInventoryOpen <= 1500L);
        if (!hadInventoryContext) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (player.inVehicle() || player.isFlying || player.wasFlying || player.isGliding || player.wasGliding || player.isSwimming || player.isClimbing) return;
        if (player.wasTouchingWater || player.wasTouchingLava) return;
        if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident() || player.firstBreadKB != null || player.firstBreadExplosion != null) return;
        if (player.uncertaintyHandler.influencedByBouncyBlock()
                || player.uncertaintyHandler.isSteppingOnSlime
                || player.uncertaintyHandler.wasSteppingOnSlime
                || player.uncertaintyHandler.isSteppingOnHoney
                || player.uncertaintyHandler.isSteppingOnIce) return;
        if (isPushUncertain()) return;
        if (now - player.lastBlockPlaceUseItem < 150L) return;
        if (player.getTransactionPing() > 250L) return;
        if (System.currentTimeMillis() - player.joinTime < 5000) return;

        boolean sprinting = MultiActionsC.isVerboseSprinting(player);
        boolean sneaking = MultiActionsC.isVerboseSneaking(player);
        boolean input = MultiActionsC.isVerboseInput(player);
        double horizontal = Math.hypot(player.x - player.lastX, player.z - player.lastZ);
        boolean moving = horizontal > 0.1;
        if (!moving) return;
        if (!sprinting && !sneaking && !input) return;

        if (player.getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_12_2) && player.intersectedWithNetherPortal) return;

        flag(V.write(verbose()).bool(sprinting).bool(sneaking).bool(input));
    }
}
