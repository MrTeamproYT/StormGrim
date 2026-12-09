package ac.grim.grimac.checks.impl.crash;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.impl.verbose.VerboseCodecs;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow.WindowClickType;

@CheckData(name = "CrashF", stableKey = "grim.crash.button_crash", description = "Sent an inventory click with an invalid button or slot value")
public class CrashF extends Check implements PacketReceiveListener {
    private static final Verbose V =
            Verbose.of("clickType={clicktype}, button={sint}[, slot={sint}]");

    public CrashF(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(final PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
            WindowClickType clickType = click.getWindowClickType();
            int button = click.getButton();
            int windowId = click.getWindowId();
            int slot = click.getSlot();
            int clickTypeId = VerboseCodecs.enumId(clickType);

            // Negative window IDs are invalid for normal container interactions.
            if (windowId < 0) {
                flagAndAlert(V.write(verbose()).uint(clickTypeId).sint(button).bool(true).sint(slot));
                event.setCancelled(true);
                player.onPacketCancel();
                return;
            }

            // No vanilla click type uses a button outside 0..40 (40 is the offhand SWAP button).
            // A huge positive button can be used as an array/array-list index by some server code.
            // -1 and -999 are the two "outside the window" slot sentinels used by the protocol.
            if (button < 0 || button > 40 || (slot < -1 && slot != -999)) {
                flagAndAlert(V.write(verbose()).uint(clickTypeId).sint(button).bool(true).sint(slot));
                event.setCancelled(true);
                player.onPacketCancel();
                return;
            }

            // SWAP uses hotbar buttons 0..8 or offhand button 40, plus a real slot; negative/outside
            // values can crash downstream inventory handlers on some server implementations.
            if (clickType == WindowClickType.SWAP) {
                if (button < 0 || (button > 8 && button != 40) || slot < 0) {
                    flagAndAlert(V.write(verbose()).uint(clickTypeId).sint(button).bool(true).sint(slot));
                    event.setCancelled(true);
                    player.onPacketCancel();
                    return;
                }
            } else if (clickType == WindowClickType.QUICK_MOVE && button < 0) {
                // Preserve the original pre-1.21 shift-click guard.
                flagAndAlert(V.write(verbose()).uint(clickTypeId).sint(button).bool(false).sint(0));
                event.setCancelled(true);
                player.onPacketCancel();
                return;
            }

            // Upper slot bound for known menus. -1/-999 are "outside" sentinels and are intentionally
            // left alone; only a positive out-of-range slot is rejected here.
            int maxSlot = -1;
            if (windowId == 0) {
                maxSlot = 46; // player inventory slots 0..45
            } else if (windowId == player.inventory.openWindowID
                    && !(player.inventory.menu instanceof ac.grim.grimac.utils.inventory.inventory.NotImplementedMenu)) {
                maxSlot = player.inventory.menu.getSlots().size();
            }
            if (slot >= 0 && ((maxSlot > 0 && slot >= maxSlot) || slot > 1024)) {
                flagAndAlert(V.write(verbose()).uint(clickTypeId).sint(button).bool(true).sint(slot));
                event.setCancelled(true);
                player.onPacketCancel();
            }
        }
    }
}
