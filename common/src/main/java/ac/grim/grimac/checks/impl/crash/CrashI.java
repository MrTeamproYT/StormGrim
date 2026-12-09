package ac.grim.grimac.checks.impl.crash;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientSelectBundleItem;
import org.jetbrains.annotations.NotNull;

@CheckData(name = "CrashI", stableKey = "grim.crash.invalid_bundle_slot", description = "Sent a bundle item selection with an invalid negative slot index")
public class CrashI extends Check implements PreViaPacketReceiveListener {
    private static final Verbose V = Verbose.of("selectedItemIndex={sint}");

    public CrashI(GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {
        return player.getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_21_2);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.SELECT_BUNDLE_ITEM) {
            int selectedItemIndex;
            try {
                selectedItemIndex = new WrapperPlayClientSelectBundleItem(event).getSelectedItemIndex();
            } catch (IllegalArgumentException e) {
                // thanks packetevents! Wrapper rejects negative indices; malformed values should be
                // rejected here rather than propagated into the packet pipeline.
                String message = e.getMessage();
                if (message != null && message.startsWith("Invalid selectedItemIndex: ")) {
                    try {
                        selectedItemIndex = Integer.parseInt(message.substring(27).trim());
                    } catch (NumberFormatException ignored) {
                        selectedItemIndex = Integer.MIN_VALUE;
                    }
                } else {
                    selectedItemIndex = Integer.MIN_VALUE;
                }
            }

            // Vanilla bundle selection is -1 (none) or a valid slot index. The upper bound prevents
            // oversized indices from stressing server-side bundle handling.
            if (selectedItemIndex < -1 || selectedItemIndex > 63) {
                flagAndAlert(V.write(verbose()).sint(selectedItemIndex));
                event.setCancelled(true);
                player.onPacketCancel();
            }
        }
    }
}
