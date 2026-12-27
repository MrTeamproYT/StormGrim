package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.checks.type.PostPredictionListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow;

@CheckData(name = "InventoryY", stableKey = "grim.inventory.move_interact", description = "Moved while interacting with inventory", experimental = true, setback = 1, decay = 0.25)
public class InventoryY extends InventoryCheck implements PostPredictionListener {
    private int interactTicks;
    private int openTicks;
    private double buffer;

    public InventoryY(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        super.onPacketReceive(event);
        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
            if (isKnownWindow(click.getWindowId())) {
                interactTicks = 6;
            }
            return;
        }
        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            WrapperPlayClientCloseWindow close = new WrapperPlayClientCloseWindow(event);
            if (!isRealClose(close.getWindowId())) return;
            interactTicks = 0;
            openTicks = 0;
        }
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;

        long now = System.currentTimeMillis();
        if (interactTicks > 0) interactTicks--;
        boolean open = inventoryContextActive();
        if (open) openTicks++;
        else openTicks = 0;

        if (!open && interactTicks <= 0) {
            buffer = Math.max(0, buffer - 0.1D);
            reward();
            return;
        }

        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
        if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return;
        if (player.isFlying || player.wasFlying || player.isGliding || player.wasGliding || player.isSwimming) return;
        if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
        if (player.wasTouchingWater || player.wasTouchingLava) return;
        if (player.isClimbing || player.riptideSpinAttackTicks >= 0) return;
        if (player.uncertaintyHandler.lastHardCollidingLerpingEntity.hasOccurredSince(5)) return;
        if (player.uncertaintyHandler.influencedByBouncyBlock()) return;
        if (isPushUncertain()) return;
        if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion() || player.predictedVelocity.isTrident()) return;
        if (player.firstBreadKB != null || player.firstBreadExplosion != null) return;
        if (player.packetStateData.isSlowedByUsingItem()) return;
        if (player.getTransactionPing() > 250L) return;
        if (now - player.lastBlockPlaceUseItem < 80L && !player.recentInventoryClick(150L)) return;
                if (now - player.joinTime < 5000L) return;
        if (!player.onGround || !player.lastOnGround) return;
        if (player.predictedVelocity.isJump()) return;

        double dx = player.x - player.lastX;
        double dz = player.z - player.lastZ;
        double horizontal = Math.hypot(dx, dz);
        if (horizontal < 0.12D) {
            buffer = Math.max(0, buffer - 0.1D);
            return;
        }

        boolean serverOpenMove = open && openTicks > 3;
        boolean silentInteractMove = interactTicks > 0
                && now - player.lastInventoryCloseAt > 300L
                && horizontal > 0.15D;
        if (!serverOpenMove && !silentInteractMove) {
            buffer = Math.max(0, buffer - 0.1D);
            return;
        }

        double amount = serverOpenMove ? 1.0D : 0.75D;
        if (horizontal > 0.25D) amount += 0.25D;
        buffer += amount;
        if (buffer > 3.0D) {
            if (flagAndAlert((silentInteractMove ? "silent" : "open") + " h=" + String.format(java.util.Locale.ROOT, "%.3f", horizontal))) {
                if (!isNoSetbackPermission()) closeInventory();
                setbackIfAboveSetbackVL();
                buffer = 1.5D;
            } else {
                buffer = Math.min(buffer, 4.0D);
            }
        }
    }
}

