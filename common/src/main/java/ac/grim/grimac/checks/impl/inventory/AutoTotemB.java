package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.checks.type.PacketSendListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.lists.EvictingQueue;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityStatus;

@CheckData(name = "AutoTotemB", configName = "AutoTotem", description = "Checks for inhuman totem re-equip consistency", decay = 0.025)
public class AutoTotemB extends Check implements PacketReceiveListener, PacketSendListener {

    private static final int OFFHAND_SLOT = 45;

    private long totemPopTime = 0;
    private int totemPopTransaction = -1;
    private final EvictingQueue<Long> intervals = new EvictingQueue<>(10);
    private double buffer;
    private int minSamples = 3;
    private double maxSD = 50;
    private long maxMean = 500;
    private boolean debug = false;

    public AutoTotemB(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onReload(ConfigManager config) {
        minSamples = config.getIntElse("AutoTotem.b.min-samples", 3);
        maxSD = config.getDoubleElse("AutoTotem.b.max-sd", 50.0);
        maxMean = config.getIntElse("AutoTotem.b.max-mean", 500);
        debug = config.getBooleanElse("AutoTotem.b.debug", false);
        if (minSamples < 3) minSamples = 3;
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getPacketType() == PacketType.Play.Server.ENTITY_STATUS) {
            WrapperPlayServerEntityStatus status = new WrapperPlayServerEntityStatus(event);
            if (status.getStatus() == 35 && status.getEntityId() == player.entityID) {
                player.sendTransaction();
                totemPopTransaction = player.lastTransactionSent.get();
                totemPopTime = System.currentTimeMillis();
            }
        }
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (totemPopTransaction == -1) return;

        boolean isOffhandSwap = false;

        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
            WrapperPlayClientClickWindow.WindowClickType type = click.getWindowClickType();
            boolean offhandSlot = click.getSlot() == OFFHAND_SLOT;
            boolean swapOffhand = type == WrapperPlayClientClickWindow.WindowClickType.SWAP
                    && (click.getButton() == 40 || offhandSlot);
            boolean pickupOffhand = offhandSlot && (type == WrapperPlayClientClickWindow.WindowClickType.PICKUP
                    || type == WrapperPlayClientClickWindow.WindowClickType.PICKUP_ALL
                    || type == WrapperPlayClientClickWindow.WindowClickType.QUICK_MOVE);
            if (swapOffhand || pickupOffhand) {
                isOffhandSwap = true;
            }
        }

        if (event.getPacketType() == PacketType.Play.Client.PLAYER_DIGGING) {
            WrapperPlayClientPlayerDigging dig = new WrapperPlayClientPlayerDigging(event);
            if (dig.getAction() == DiggingAction.SWAP_ITEM_WITH_OFFHAND) {
                isOffhandSwap = true;
            }
        }

        if (!isOffhandSwap) return;
        if (totemPopTransaction > player.lastTransactionReceived.get()) return;

        long delta = System.currentTimeMillis() - totemPopTime;
        totemPopTransaction = -1;
        totemPopTime = 0;
        // Grim #3026: the client cannot react before receiving the pop, which takes ~RTT/2.
        // Without this, a steady 250+ms ping produces a low-SD 300ms mean and drops legit totems.
        long ping = Math.max(0L, player.getTransactionPing());
        delta = Math.max(0L, delta - ping / 2L);

        if (delta > 5000) {
            intervals.clear();
            return;
        }

        intervals.add(delta);

        double mean = 0;
        for (long v : intervals) mean += v;
        mean /= intervals.size();

        double variance = 0;
        for (long v : intervals) variance += (v - mean) * (v - mean);
        double sd = Math.sqrt(variance / intervals.size());

        if (debug) {
            ac.grim.grimac.utils.anticheat.LogUtil.info("[AutoTotemB] " + player.user.getName()
                    + " sd=" + String.format("%.1f", sd) + "ms mean=" + String.format("%.0f", mean)
                    + "ms samples=" + intervals.size());
        }

        if (intervals.size() < Math.max(minSamples, 1)) return;

        if (sd < maxSD && mean < maxMean) {
            if (++buffer > 0) {
                if (flagAndAlert("sd=" + String.format("%.1f", sd) + "ms mean=" + String.format("%.0f", mean) + "ms")) {
                    if (shouldModifyPackets()) {
                        event.setCancelled(true);
                        player.onPacketCancel();
                        player.inventory.needResend = true;
                        player.blockInventoryInteractions();
                        player.dropTotemsFromHands();
                    }
                }
            }
        } else {
            buffer = Math.max(0, buffer - 0.75);
            reward();
        }
    }
}
