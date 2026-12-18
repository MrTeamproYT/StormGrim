package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.testutil.GrimPlayerFixture;
import ac.grim.grimac.utils.data.VectorData;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.player.InteractionHand;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.world.BlockFace;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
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
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Red-team regression suite for the inventory check family.
 *
 * <p>Each test models a single class of bypass an attacker would use and asserts that the
 * anti-cheat reacts. Tests are written against the check classes directly (no server), so a
 * failing test means "this bypass class currently gets through" — exactly the signal a
 * defender wants from a red-team suite.</p>
 *
 * <p>This file intentionally covers the packet-level checks that can be driven without the
 * full prediction pipeline. The movement-while-open checks (InventoryD/I/K/N/P/Q/Y and
 * InventoryPatternA) need {@code PredictionComplete} plumbing and are described in
 * {@code INVENTORY_REDTEAM_PLAN.md} as the next tranche.</p>
 */
class InventoryBypassRegressionTest {
    private static final ClientVersion VERSION = ClientVersion.V_1_21_4;
    private static final ServerVersion SERVER = ServerVersion.V_1_21_4;

    private final List<ByteBuf> buffers = new ArrayList<>();
    private GrimPlayer player;

    @BeforeAll
    static void initialize() {
        GrimPlayerFixture.initializePacketEvents();
    }

    @BeforeEach
    void setup() throws ReflectiveOperationException {
        player = GrimPlayerFixture.player();
        // Attacker's premise: the server believes the inventory is open.
        player.hasInventoryOpen = true;
        // A mock VectorData returns false for every isKnockback()/isJump()/... probe.
        GrimPlayerFixture.set(player, "predictedVelocity", mock(VectorData.class));
    }

    @AfterEach
    void release() {
        for (ByteBuf buffer : buffers) buffer.release();
        buffers.clear();
    }

    // ---------------------------------------------------------------------------------------
    // Bypass class: interact with the world while the inventory GUI is open.
    // See InventoryA.
    // ---------------------------------------------------------------------------------------

    @Test
    void flagsEntityInteractionWhileInventoryOpen() throws ReflectiveOperationException {
        InventoryA check = check(InventoryA.class);

        check.onPacketReceive(event(PacketType.Play.Client.INTERACT_ENTITY,
                new WrapperPlayClientInteractEntity(5,
                        WrapperPlayClientInteractEntity.InteractAction.INTERACT,
                        Vector3d.zero(), InteractionHand.MAIN_HAND, false)));

        verify(check).flagAndAlert(anyString());
    }

    // ---------------------------------------------------------------------------------------
    // Bypass class: change the hotbar slot via the keybind packet instead of a container click,
    // which is the classic "silent hotbar swap while the GUI is open" trick.
    // See InventoryE.
    // ---------------------------------------------------------------------------------------

    @Test
    void flagsHotbarKeyChangeWhileInventoryOpen() throws ReflectiveOperationException {
        InventoryE check = check(InventoryE.class);
        // Pretend the last server HELD_ITEM_CHANGE was acknowledged (transaction 5 < received 10).
        GrimPlayerFixture.set(check, "lastTransaction", 5L);

        // HELD_ITEM_CHANGE does not parse a payload, so an empty buffer is enough.
        check.onPacketReceive(event(PacketType.Play.Client.HELD_ITEM_CHANGE));

        verify(check).flagAndAlert();
    }

    // ---------------------------------------------------------------------------------------
    // Bypass class: keep clicking the container after death (ghost inventory / post-death looting).
    // See InventoryJ.
    // ---------------------------------------------------------------------------------------

    @Test
    void flagsInventoryClickWhileDead() throws ReflectiveOperationException {
        InventoryJ check = check(InventoryJ.class);
        GrimPlayerFixture.set(player.compensatedEntities.self, "isDead", true);

        check.onPacketReceive(event(PacketType.Play.Client.CLICK_WINDOW));

        verify(check).flagAndAlert();
    }

    // ---------------------------------------------------------------------------------------
    // Bypass class: perform a drop/offhand-swap digging action while the GUI is open.
    // See InventoryM.
    // ---------------------------------------------------------------------------------------

    @Test
    void flagsDiggingActionWhileInventoryOpen() throws ReflectiveOperationException {
        InventoryM check = check(InventoryM.class);
        // Move past the 300ms open grace so the check is actually armed.
        GrimPlayerFixture.set(check, "wasOpen", true);
        GrimPlayerFixture.set(check, "openTime", System.currentTimeMillis() - 1_000L);

        check.onPacketReceive(event(PacketType.Play.Client.PLAYER_DIGGING,
                new WrapperPlayClientPlayerDigging(DiggingAction.DROP_ITEM,
                        new Vector3i(0, 0, 0), BlockFace.DOWN, 0)));

        verify(check).flagAndAlert(anyString());
    }

    // ---------------------------------------------------------------------------------------
    // Harness
    // ---------------------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private <T extends InventoryCheck> T check(Class<T> type) throws ReflectiveOperationException {
        T check = mock(type, CALLS_REAL_METHODS);
        GrimPlayerFixture.set(check, "player", player);
        // InventoryCheck fields are not initialised on a mock (no constructor runs).
        GrimPlayerFixture.set(check, "closeTransaction", Long.MAX_VALUE);

        doNothing().when(check).closeInventory();
        doReturn(false).when(check).shouldModifyPackets();
        doReturn(true).when(check).isNoSetbackPermission();
        doReturn(true).when(check).flagAndAlert();
        doReturn(true).when(check).flagAndAlert(anyString());
        return check;
    }

    private User user() {
        User user = mock(User.class);
        when(user.getClientVersion()).thenReturn(VERSION);
        return user;
    }

    /** Builds a receive event whose payload the check will re-parse from the buffer. */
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

    /** Builds a receive event for packets the check only inspects by type (never parses). */
    private PacketReceiveEvent event(PacketType.Play.Client type) {
        ByteBuf buffer = Unpooled.buffer();
        buffers.add(buffer);
        return new PacketReceiveEvent(type.getId(VERSION), type, SERVER, null, user(), null, buffer) {
        };
    }
}
