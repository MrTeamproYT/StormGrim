package ac.grim.grimac.checks.impl.multiactions;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

@CheckData(name = "MultiActionsC", stableKey = "grim.multiactions.inventory_click_while_moving", description = "Clicked in inventory while moving")
public class MultiActionsC extends InventoryCheck {
    private static final Verbose V = Verbose.of("sprinting={bool}, sneaking={bool}, input={bool}");
    private double buffer;
    private long lastClickAt;

    public MultiActionsC(GrimPlayer player) {
        super(player);
    }

    @Contract(pure = true)
    public static boolean isVerboseSprinting(@NotNull GrimPlayer player) {
        return player.isSprinting && (!player.isSwimming || !player.clientClaimsLastOnGround);
    }

    @Contract(pure = true)
    public static boolean isVerboseSneaking(@NotNull GrimPlayer player) {



        return player.isSneaking;
    }

    @Contract(pure = true)
    public static boolean isVerboseInput(@NotNull GrimPlayer player) {
        return player.supportsEndTickPreVia() && player.packetStateData.knownInput.moving();
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (event.getPacketType() != PacketType.Play.Client.CLICK_WINDOW) return;
        if (player.serverOpenedInventoryThisTick) return;
        if (activeCloseTransaction() != NONE) return;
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
        if (System.currentTimeMillis() - player.joinTime < 5000) return;

        WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
        if (!isKnownWindow(click.getWindowId())) return;

        boolean sprinting = isVerboseSprinting(player);
        boolean sneaking = isVerboseSneaking(player);
        boolean input = isVerboseInput(player);
        double horizontal = Math.hypot(player.x - player.lastX, player.z - player.lastZ);




        boolean moving = horizontal > 0.05;
        if (!moving) {
            buffer = Math.max(0, buffer - 0.25);
            return;
        }

        boolean serverContainerOpen = player.inventory.openWindowID != 0
                || player.inventory.serverOpenWindowID != 0;
        boolean strongInputState = sprinting || sneaking || input;




        double strongGain = (sneaking && !sprinting && !input) ? 0.5 : 1.0;
        long now = System.currentTimeMillis();
        if (now - lastClickAt > 1200L) {
            buffer = 0;
        }
        lastClickAt = now;

        if (serverContainerOpen) {
            buffer += strongInputState ? 1.0 : 0.5;
            if (buffer <= 1.5) return;
        } else if (strongInputState) {
            buffer += strongGain;
            if (buffer <= 1.5) return;
        } else {





            if (!player.onGround || !player.lastOnGround) {
                buffer = Math.max(0, buffer - 0.25);
                return;
            }
            buffer += 0.25;
            if (buffer <= 1.5) return;
        }

        if (flag(V.write(verbose()).bool(sprinting).bool(sneaking).bool(input))) {
            if (shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
                player.inventory.needResend = true;
            }
            buffer = Math.min(buffer, 2.0);
        }
    }
}
