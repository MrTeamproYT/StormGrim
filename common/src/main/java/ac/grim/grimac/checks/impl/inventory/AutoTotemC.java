package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.checks.type.PacketSendListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityStatus;



@CheckData(name = "AutoTotemC", configName = "AutoTotem", description = "Checks for suspicious swap sequence after totem pop", decay = 0.025)
public class AutoTotemC extends Check implements PacketReceiveListener, PacketSendListener {

    private static final long CONTAINER_PATH_WINDOW_MS = 600L;

    private int totemPopTransaction = -1;
    private boolean popConfirmed = false;
    private int swapCount = 0;
    private int flyingsSincePop = 0;
    private int flyingsSinceSwap = 0;
    private long lastSwapAt = 0L;
    private double buffer;
    private boolean debug = false;
    private boolean digging;
    private long diggingStartMs;

    public AutoTotemC(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(ConfigManager config) {
        debug = config.getBooleanElse("AutoTotem.c.debug", false);
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getPacketType() == PacketType.Play.Server.ENTITY_STATUS) {
            WrapperPlayServerEntityStatus status = new WrapperPlayServerEntityStatus(event);
            if (status.getStatus() == 35 && status.getEntityId() == player.entityID) {
                player.sendTransaction();
                totemPopTransaction = player.lastTransactionSent.get();
                popConfirmed = false;
                swapCount = 0;
                flyingsSincePop = 0;
                flyingsSinceSwap = 0;
                lastSwapAt = 0L;
            }
        }
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (totemPopTransaction != -1 && totemPopTransaction <= player.lastTransactionReceived.get()) {
            popConfirmed = true;
            totemPopTransaction = -1;
        }

        if (!popConfirmed) return;

        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())
                || event.getPacketType() == PacketType.Play.Client.CLIENT_TICK_END) {
            flyingsSincePop++;
            if (swapCount > 0) flyingsSinceSwap++;
            if (flyingsSincePop > 8 && swapCount == 0) {
                popConfirmed = false;
            }
            return;
        }

        boolean isSwap = false;

        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
            WrapperPlayClientClickWindow.WindowClickType type = click.getWindowClickType();
            if (player.inventory.isKnownWindow(click.getWindowId())
                    && (type == WrapperPlayClientClickWindow.WindowClickType.SWAP
                    || click.getSlot() == 45)) {
                isSwap = true;
            }
        }

        if (event.getPacketType() == PacketType.Play.Client.PLAYER_DIGGING) {
            WrapperPlayClientPlayerDigging dig = new WrapperPlayClientPlayerDigging(event);
            if (dig.getAction() == DiggingAction.START_DIGGING) {
                digging = true;
                diggingStartMs = System.currentTimeMillis();
            } else if (dig.getAction() == DiggingAction.CANCELLED_DIGGING || dig.getAction() == DiggingAction.FINISHED_DIGGING) {
                digging = false;
            }
            if (dig.getAction() == DiggingAction.SWAP_ITEM_WITH_OFFHAND) {
                isSwap = true;
            }
        }

        if (isSwap) {
            swapCount++;
            flyingsSinceSwap = 0;
            lastSwapAt = System.currentTimeMillis();
        }

        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            long sinceSwap = lastSwapAt > 0L ? System.currentTimeMillis() - lastSwapAt : Long.MAX_VALUE;
            if (swapCount > 0 && sinceSwap >= 0L && sinceSwap <= CONTAINER_PATH_WINDOW_MS) {
                double gain = sinceSwap <= 50L ? 1.0 : sinceSwap <= 150L ? 0.85 : sinceSwap <= 350L ? 0.6 : 0.5;
                buffer += gain;
                boolean diggingWhileSwap = digging && (System.currentTimeMillis() - diggingStartMs) <= 5000L;
                if (diggingWhileSwap) buffer += 0.75;

                if (debug) {
                    ac.grim.grimac.utils.anticheat.LogUtil.info("[AutoTotemC] " + player.user.getName()
                            + " pop+swap+close, swaps=" + swapCount + " sinceSwap=" + sinceSwap + "ms"
                            + " flyingsSinceSwap=" + flyingsSinceSwap
                            + " flyingsSincePop=" + flyingsSincePop + " digging=" + diggingWhileSwap + " buffer=" + buffer);
                }

                if (buffer > 4) {
                    if (flagAndAlert("swaps=" + swapCount + " sinceSwap=" + sinceSwap + "ms flyings=" + flyingsSinceSwap + " digging=" + diggingWhileSwap)) {
                        player.blockInventoryInteractions();
                    }
                    buffer = 1;
                }
            } else {
                buffer = Math.max(0, buffer - 0.5);
                reward();
            }

            popConfirmed = false;
            swapCount = 0;
            flyingsSinceSwap = 0;
            lastSwapAt = 0L;
        }
    }
}
