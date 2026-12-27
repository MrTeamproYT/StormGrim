package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.player.GrimPlayer;

final class AutoClickerLagGuard {
    private AutoClickerLagGuard() {
    }

    static boolean isLagging(GrimPlayer player, long now) {
        if (player.compensatedEntities == null || player.compensatedEntities.self == null) return false;
        long lastTrans = player.lastTransReceived;
        return lastTrans > 0L && now - lastTrans > 500L;
    }
}
