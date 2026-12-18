package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;

@CheckData(name = "SprintResetE", description = "Consistent pre-attack sprint stop pattern", experimental = true)
public class SprintResetE extends Check implements PacketReceiveListener {
    private long lastStopSprintMs = Long.MIN_VALUE / 4;
    private long lastMatchDt = -1L;
    private boolean sprintActive;
    private int sampleCount;
    private int matches;
    private int sameDtCount;
    private double buffer;

    public SprintResetE(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.ENTITY_ACTION) {
            WrapperPlayClientEntityAction action = new WrapperPlayClientEntityAction(event);
            switch (action.getAction()) {
                case START_SPRINTING -> sprintActive = true;
                case STOP_SPRINTING -> {
                    if (sprintActive || player.isSprinting || player.lastSprinting) {
                        lastStopSprintMs = System.currentTimeMillis();
                    }
                    sprintActive = false;
                }
                default -> {
                }
            }
            return;
        }

        if (event.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY) return;
        WrapperPlayClientInteractEntity interact = new WrapperPlayClientInteractEntity(event);
        if (interact.getAction() != WrapperPlayClientInteractEntity.InteractAction.ATTACK) return;
        if (player.inVehicle() || player.isSwimming || player.isGliding || player.isFlying) return;
        if (player.isInBed || player.wasTouchingWater || player.wasTouchingLava) return;
        if (player.compensatedEntities.self.inVehicle()) return;
        if (player.getClientVersion().isOlderThan(ClientVersion.V_1_9)) return;
        if (player.packetStateData.lastSlotSelected != player.packetStateData.getSlowedByUsingItemSlot()) return;

        boolean moving = (player.x - player.lastX) * (player.x - player.lastX) + (player.z - player.lastZ) * (player.z - player.lastZ) > 0.0009;
        if (!moving) return;

        sampleCount++;
        long dt = System.currentTimeMillis() - lastStopSprintMs;
        boolean match = dt >= 0 && dt <= 120;
        if (match) {
            matches++;
            buffer = Math.min(8.0, buffer + 1.0);
            if (lastMatchDt >= 0 && Math.abs(dt - lastMatchDt) <= 20L) {
                sameDtCount++;
            } else if (lastMatchDt >= 0) {
                sameDtCount = Math.max(0, sameDtCount - 1);
            }
            lastMatchDt = dt;
        } else {
            buffer = Math.max(0.0, buffer - 0.5);
            sameDtCount = Math.max(0, sameDtCount - 1);
        }

        if (sampleCount >= 10) {
            boolean constantTiming = sameDtCount >= 6 && matches >= 8;
            if ((matches >= 9 && buffer >= 6.0) || constantTiming) {
                if (flagAndAlert("matches=" + matches + "/" + sampleCount + " sameDt=" + sameDtCount + " dt=" + dt + "ms")) {
                    buffer = 3.0;
                    sampleCount = 0;
                    matches = 0;
                    sameDtCount = 0;
                }
            }
            if (sampleCount >= 20 || (sampleCount >= 12 && matches < 4)) {
                sampleCount = 0;
                matches = 0;
                sameDtCount = Math.max(0, sameDtCount - 2);
                buffer = Math.min(buffer, 2.0);
            }
        }
    }
}
