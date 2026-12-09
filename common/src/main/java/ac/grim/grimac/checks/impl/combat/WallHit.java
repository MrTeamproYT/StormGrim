package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.player.GrimPlayer;

@CheckData(name = "WallHit", configName = "WallHit", setback = 20, stableKey = "grim.combat.wall_hit", description = "Hit target through wall")
public class WallHit extends Check {
    public WallHit(GrimPlayer player) {
        super(player);
    }
}
