package ac.grim.grimac.checks.impl.badpackets;

import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.testutil.GrimPlayerFixture;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

class BadPacketsVTest {
    private GrimPlayer player;
    private BadPacketsV check;

    @BeforeAll
    static void initialize() {
        GrimPlayerFixture.initializePacketEvents();
    }

    @BeforeEach
    void setup() throws ReflectiveOperationException {
        player = GrimPlayerFixture.player();
        check = mock(BadPacketsV.class, CALLS_REAL_METHODS);
        GrimPlayerFixture.set(check, "player", player);
        GrimPlayerFixture.set(check, "noReminderTicks", 7);
        GrimPlayerFixture.set(check, "edgeStreak", 3);
    }

    @Test
    void handleRespawnResetsCounters() throws Exception {
        check.handleRespawn();
        assertEquals(0, getInt("noReminderTicks"));
        assertEquals(0, getInt("edgeStreak"));
    }

    private int getInt(String name) throws Exception {
        Field field = BadPacketsV.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.getInt(check);
    }
}