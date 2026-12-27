package ac.grim.grimac.checks.impl.crash;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.checks.type.PacketSendListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientSelectTrade;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerMerchantOffers;

@CheckData(name = "CrashK", stableKey = "grim.crash.invalid_trade_select", description = "Selected a trade outside the offered list")
public class CrashK extends Check implements PacketReceiveListener, PacketSendListener {
    private static final int FALLBACK_MAX_OFFERS = 128;
    private volatile int offerCount = -1;

    public CrashK(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getPacketType() == PacketType.Play.Server.CLOSE_WINDOW
                || event.getPacketType() == PacketType.Play.Server.OPEN_WINDOW) {
            offerCount = -1;
            return;
        }
        if (event.getPacketType() != PacketType.Play.Server.MERCHANT_OFFERS) return;
        WrapperPlayServerMerchantOffers offers = new WrapperPlayServerMerchantOffers(event);
        if (offers.getMerchantOffers() == null) {
            offerCount = 0;
        } else {
            offerCount = offers.getMerchantOffers().size();
        }
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.SELECT_TRADE) return;
        WrapperPlayClientSelectTrade trade = new WrapperPlayClientSelectTrade(event);
        int slot = trade.getSlot();
        int known = offerCount;
        boolean invalid = slot < 0 || (known >= 0 ? slot >= known : slot > FALLBACK_MAX_OFFERS);
        if (!invalid) return;
        flagAndAlert("slot=" + slot + " offers=" + known);
        if (shouldModifyPackets()) {
            event.setCancelled(true);
            player.onPacketCancel();
        }
    }
}
