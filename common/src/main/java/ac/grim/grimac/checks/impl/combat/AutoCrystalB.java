package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.checks.type.PacketSendListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;

import java.util.HashMap;
import java.util.Map;

@CheckData(name = "AutoCrystalB", description = "Attacked end crystal too early after spawn", experimental = true)
public class AutoCrystalB extends Check implements PacketReceiveListener, PacketSendListener {
    private final Map<Integer, Long> spawnTimes = new HashMap<>();
    private double buffer;

    public AutoCrystalB(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getPacketType() != PacketType.Play.Server.SPAWN_ENTITY) return;
        WrapperPlayServerSpawnEntity wrapper = new WrapperPlayServerSpawnEntity(event);
        if (wrapper.getEntityType() != EntityTypes.END_CRYSTAL) return;
        long now = System.currentTimeMillis();
        spawnTimes.put(wrapper.getEntityId(), now);
        if (spawnTimes.size() > 64) {
            spawnTimes.entrySet().removeIf(e -> now - e.getValue() > 5000L);
        }
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY) return;
        WrapperPlayClientInteractEntity wrapper = new WrapperPlayClientInteractEntity(event);
        if (wrapper.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) return;

        Long spawnedAt = spawnTimes.get(wrapper.getEntityId());
        if (spawnedAt == null) {
            buffer = Math.max(0, buffer - 0.05);
            return;
        }

        long now = System.currentTimeMillis();
        long ageMs = now - spawnedAt;
        if (ageMs < 0L) return;

        if (ageMs <= 50L) {
            buffer += 1.0;
            if (buffer > 2.0 && flagAndAlert("age=" + ageMs + "ms")) {
                player.dropHeldEndCrystals();
                buffer = 1.0;
            }
        } else if (ageMs <= 100L) {
            buffer += 0.25;
            if (buffer > 4.0 && flagAndAlert("age=" + ageMs + "ms")) {
                player.dropHeldEndCrystals();
                buffer = 2.0;
            }
        } else {
            buffer = Math.max(0, buffer - 0.25);
            if (ageMs > 5000L) spawnTimes.remove(wrapper.getEntityId());
        }
    }
}
