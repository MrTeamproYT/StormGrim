package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.player.GrimPlayer;

@CheckData(name = "EntityPierce", configName = "EntityPierce", setback = 30, stableKey = "grim.combat.entity_pierce", description = "Invalid attack through entity collision")
public class EntityPierce extends Check {
    private static final long WINDOW_MS = 5000L;

    private int pierces;
    private long windowStart;

    public EntityPierce(GrimPlayer player) {
        super(player);
    }

    // A single ambiguous hit among several entities is not enough evidence: latency compensation
    // cannot prove which entity the client picked. Two pierces in a short window are not ambiguous.
    public void handle(String verbose) {
        long now = System.currentTimeMillis();
        if (now - windowStart > WINDOW_MS) {
            windowStart = now;
            pierces = 0;
        }

        pierces++;
        if (pierces >= 2 && flagAndAlert(verbose)) {
            pierces = 0;
            windowStart = now;
        }
    }
}
