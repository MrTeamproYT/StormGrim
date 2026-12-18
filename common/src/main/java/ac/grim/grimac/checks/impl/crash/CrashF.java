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
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPickItem;

@CheckData(name = "CrashF", stableKey = "grim.crash.button_crash", description = "Sent an inventory click with an invalid button or slot value")
public class CrashF extends Check implements PacketReceiveListener {
    private static final Verbose V =
            Verbose.of("clickType={clicktype}, button={sint}[, slot={sint}]");

    public CrashF(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(final PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.PICK_ITEM) {
            WrapperPlayClientPickItem pick = new WrapperPlayClientPickItem(event);
            int pickSlot = pick.getSlot();
            if (pickSlot < 0 || pickSlot > 8) {
                flagAndAlert(V.write(verbose()).uint(0).sint(pickSlot).bool(true).sint(pickSlot));
                event.setCancelled(true);
                player.onPacketCancel();
            }
            return;
        }
        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
            WindowClickType clickType = click.getWindowClickType();
            int button = click.getButton();
            int windowId = click.getWindowId();
            int slot = click.getSlot();
            int clickTypeId = VerboseCodecs.enumId(clickType);

            if (windowId < 0) {
                flagAndAlert(V.write(verbose()).uint(clickTypeId).sint(button).bool(true).sint(slot));
                event.setCancelled(true);
                player.onPacketCancel();
                return;
            }

            if (button < 0 || button > 40 || (slot < -1 && slot != -999) || (button == 40 && slot == -1)) {
                flagAndAlert(V.write(verbose()).uint(clickTypeId).sint(button).bool(true).sint(slot));
                event.setCancelled(true);
                player.onPacketCancel();
                return;
            }

            if (clickType == WindowClickType.SWAP) {
                if (button < 0 || (button > 8 && button != 40) || slot < 0) {
                    flagAndAlert(V.write(verbose()).uint(clickTypeId).sint(button).bool(true).sint(slot));
                    event.setCancelled(true);
                    player.onPacketCancel();
                    return;
                }
            } else if (clickType == WindowClickType.QUICK_MOVE && button < 0) {
                flagAndAlert(V.write(verbose()).uint(clickTypeId).sint(button).bool(false).sint(0));
                event.setCancelled(true);
                player.onPacketCancel();
                return;
            }

            if (clickType == WindowClickType.UNKNOWN) {
                if (slot < 0 || slot > 35) {
                    flagAndAlert(V.write(verbose()).uint(clickTypeId).sint(button).bool(true).sint(slot));
                    event.setCancelled(true);
                    player.onPacketCancel();
                    return;
                }
            }

            int maxSlot = -1;
            if (windowId == 0) {
                maxSlot = 46;
            } else if (windowId == player.inventory.openWindowID
                    && !(player.inventory.menu instanceof ac.grim.grimac.utils.inventory.inventory.NotImplementedMenu)) {
                maxSlot = player.inventory.menu.getSlots().size();
            } else if (windowId == player.inventory.serverOpenWindowID) {
                maxSlot = 1025;
            }
            if (slot >= 0 && ((maxSlot > 0 && slot >= maxSlot) || slot > 1024)) {
                flagAndAlert(V.write(verbose()).uint(clickTypeId).sint(button).bool(true).sint(slot));
                event.setCancelled(true);
                player.onPacketCancel();
            }
        }
    }
}
