package ac.grim.grimac.checks.impl.crash;

import ac.grim.grimac.api.storage.verbose.Verbose;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.impl.verbose.VerboseCodecs;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.checks.type.PacketSendListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.inventory.inventory.MenuType;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerOpenWindow;

import java.util.Locale;

@CheckData(name = "CrashD", stableKey = "grim.crash.lectern", description = "Clicking slots in lectern window")
public class CrashD extends Check implements PacketReceiveListener, PacketSendListener {
    private static final Verbose V = Verbose.of("clickType={clicktype}, button={sint}");

    private volatile MenuType type = MenuType.UNKNOWN;
    private volatile int lecternId = -1;

    public CrashD(GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {
        return PacketEvents.getAPI().getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_1_14);
    }

    @Override
    public void onPacketSend(final PacketSendEvent event) {
        if (event.getPacketType() == PacketType.Play.Server.OPEN_WINDOW) {
            WrapperPlayServerOpenWindow window = new WrapperPlayServerOpenWindow(event);
            // Via/legacy translations can leave the modern type as UNKNOWN even
            // though the legacy menu name still identifies a lectern. Accept both.
            String legacyType = window.getLegacyType();
            boolean legacyLectern = legacyType != null
                    && legacyType.toLowerCase(Locale.ROOT).contains("lectern");
            this.type = legacyLectern ? MenuType.LECTERN : MenuType.getMenuType(window.getType());
            // Always overwrite the previous lectern id; otherwise a stale lectern window keeps matching.
            this.lecternId = type == MenuType.LECTERN ? window.getContainerId() : -1;
        } else if (event.getPacketType() == PacketType.Play.Server.CLOSE_WINDOW) {
            this.type = MenuType.UNKNOWN;
            this.lecternId = -1;
        }
    }

    @Override
    public void onPacketReceive(final PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
            int clickType = VerboseCodecs.enumId(click.getWindowClickType());
            int button = click.getButton();
            int windowId = click.getWindowId();

            if (type == MenuType.LECTERN && windowId > 0
                    && (windowId == lecternId || windowId == player.inventory.serverOpenWindowID)) {
                // Lectern clicks are never valid. Cancel even for exempt players so the packet cannot
                // reach the server-side crash path.
                flagAndAlert(V.write(verbose()).uint(clickType).sint(button));
                event.setCancelled(true);
                player.onPacketCancel();
            }
        } else if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            int windowId = new com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow(event).getWindowId();
            if (type == MenuType.LECTERN
                    && (windowId == lecternId || windowId == player.inventory.serverOpenWindowID)) {
                this.type = MenuType.UNKNOWN;
                this.lecternId = -1;
            }
        }
    }
}
