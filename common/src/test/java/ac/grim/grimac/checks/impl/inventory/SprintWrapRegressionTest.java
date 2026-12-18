package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.testutil.GrimPlayerFixture;
import ac.grim.grimac.utils.latency.CompensatedInventory;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClientStatus;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

class SprintWrapRegressionTest {
    private static final ClientVersion VERSION = ClientVersion.V_1_21_4;
    private static final ServerVersion SERVER = ServerVersion.V_1_15_2;

    private final List<ByteBuf> buffers = new ArrayList<>();
    private GrimPlayer player;

    @BeforeAll
    static void initialize() {
        GrimPlayerFixture.initializePacketEvents();
    }

    @BeforeEach
    void setup() throws ReflectiveOperationException {
        player = GrimPlayerFixture.player();
        GrimPlayerFixture.set(player, "inventory", mock(CompensatedInventory.class));
    }

    @AfterEach
    void release() {
        for (ByteBuf buffer : buffers) buffer.release();
        buffers.clear();
    }

    @Test
    void flagsRepeatedOneTickSprintWrappedInventoryBurst() throws ReflectiveOperationException {
        SprintWrap check = check();
        for (int cycle = 0; cycle < 4; cycle++) {
            tick(check);
            burst(check);
        }
        verify(check).flagAndAlert(anyString());
    }

    @Test
    void ignoresSingleBurst() throws ReflectiveOperationException {
        SprintWrap check = check();
        tick(check);
        burst(check);
        verify(check, never()).flagAndAlert(anyString());
    }

    @Test
    void ignoresCloseWithoutOpen() throws ReflectiveOperationException {
        SprintWrap check = check();
        for (int cycle = 0; cycle < 5; cycle++) {
            tick(check);
            action(check, WrapperPlayClientEntityAction.Action.STOP_SPRINTING);
            click(check);
            close(check);
            action(check, WrapperPlayClientEntityAction.Action.START_SPRINTING);
        }
        verify(check, never()).flagAndAlert(anyString());
    }

    private void burst(SprintWrap check) {
        action(check, WrapperPlayClientEntityAction.Action.STOP_SPRINTING);
        open(check);
        click(check);
        close(check);
        action(check, WrapperPlayClientEntityAction.Action.START_SPRINTING);
    }

    private void tick(SprintWrap check) {
        check.onPacketReceive(event(PacketType.Play.Client.PLAYER_FLYING));
    }

    private void open(SprintWrap check) {
        check.onPacketReceive(event(PacketType.Play.Client.CLIENT_STATUS,
                new WrapperPlayClientClientStatus(WrapperPlayClientClientStatus.Action.OPEN_INVENTORY_ACHIEVEMENT)));
    }

    private void click(SprintWrap check) {
        check.onPacketReceive(event(PacketType.Play.Client.CLICK_WINDOW));
    }

    private void close(SprintWrap check) {
        check.onPacketReceive(event(PacketType.Play.Client.CLOSE_WINDOW, new WrapperPlayClientCloseWindow(0)));
    }

    private void action(SprintWrap check, WrapperPlayClientEntityAction.Action action) {
        check.onPacketReceive(event(PacketType.Play.Client.ENTITY_ACTION, new WrapperPlayClientEntityAction(0, action, 0)));
    }

    private SprintWrap check() throws ReflectiveOperationException {
        SprintWrap check = mock(SprintWrap.class, CALLS_REAL_METHODS);
        GrimPlayerFixture.set(check, "player", player);
        GrimPlayerFixture.set(check, "recentHash", new int[8]);
        GrimPlayerFixture.set(check, "recentStartTick", new int[8]);
        GrimPlayerFixture.set(check, "recentEndTick", new int[8]);
        doReturn(true).when(check).isEnabled();
        doReturn(VERSION).when(player).getClientVersion();
        doReturn(false).when(check).shouldModifyPackets();
        doReturn(true).when(check).flagAndAlert(anyString());
        return check;
    }

    private User user() {
        User user = mock(User.class);
        doReturn(VERSION).when(user).getClientVersion();
        return user;
    }

    private PacketReceiveEvent event(PacketType.Play.Client type, PacketWrapper<?> wrapper) {
        ByteBuf buffer = Unpooled.buffer();
        buffers.add(buffer);
        wrapper.setClientVersion(VERSION);
        wrapper.setServerVersion(SERVER);
        wrapper.setBuffer(buffer);
        wrapper.write();
        return new PacketReceiveEvent(type.getId(VERSION), type, SERVER, null, user(), null, buffer) {
        };
    }

    private PacketReceiveEvent event(PacketType.Play.Client type) {
        ByteBuf buffer = Unpooled.buffer();
        buffers.add(buffer);
        return new PacketReceiveEvent(type.getId(VERSION), type, SERVER, null, user(), null, buffer) {
        };
    }
}
