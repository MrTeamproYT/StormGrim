package ac.grim.grimac.manager.tick.impl;

import ac.grim.grimac.manager.tick.Tickable;
import ac.grim.grimac.ml.MlManager;

public class TickMl implements Tickable {
    @Override
    public void tick() {
        MlManager.INSTANCE.onTick();
    }
}
