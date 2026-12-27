package ac.grim.grimac.checks.impl.groundspoof;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.predictionengine.GhostBlockDetector;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
import ac.grim.grimac.utils.nmsutil.Collisions;
import ac.grim.grimac.utils.nmsutil.GetBoundingBox;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUseItem;

import java.util.ArrayList;
import java.util.List;

// Catches NoFalls for LOOK and GROUND packets
// This check runs AFTER the predictions
@CheckData(name = "NoFall", stableKey = "grim.groundspoof.no_fall", description = "Sent an on-ground packet while not colliding with the ground", setback = 10)
public class NoFall extends Check implements PacketReceiveListener, ac.grim.grimac.checks.type.PacketSendListener {

    private static final long PEARL_LINK_MS = 1000L;
    private static final long PEARL_TP_GRACE_MS = 150L;
    private static final double PEARL_MIN_FLIGHT_SQ = 4.0D;

    public boolean flipPlayerGroundStatus = false;
    private long lastPearlThrowAt = 0L;
    private long lastPearlTeleportAt = 0L;
    private double pearlThrowX;
    private double pearlThrowY;
    private double pearlThrowZ;

    public NoFall(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getPacketType() == PacketType.Play.Server.PLAYER_POSITION_AND_LOOK) {
            long throwAge = lastPearlThrowAt > 0L ? System.currentTimeMillis() - lastPearlThrowAt : Long.MAX_VALUE;
            if (throwAge <= PEARL_LINK_MS) {
                com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerPositionAndLook tp =
                        new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerPositionAndLook(event);
                double dx = tp.getX() - pearlThrowX;
                double dy = tp.getY() - pearlThrowY;
                double dz = tp.getZ() - pearlThrowZ;
                double flightSq = dx * dx + dy * dy + dz * dz;
                boolean pearlFlight = flightSq >= PEARL_MIN_FLIGHT_SQ && flightSq <= 1600.0D
                        && throwAge >= 80L;
                if (pearlFlight
                        && player.getSetbackTeleportUtil().matchesPendingTeleport(tp.getX(), tp.getY(), tp.getZ())) {
                    lastPearlTeleportAt = System.currentTimeMillis();
                }
                lastPearlThrowAt = 0L;
            }
        }
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.USE_ITEM) {
            try {
                WrapperPlayClientUseItem use = new WrapperPlayClientUseItem(event);
                if (use.getHand() == com.github.retrooper.packetevents.protocol.player.InteractionHand.MAIN_HAND
                        && player.inventory.getHeldItem() != null
                        && player.inventory.getHeldItem().getType() == ItemTypes.ENDER_PEARL) {
                    lastPearlThrowAt = System.currentTimeMillis();
                    pearlThrowX = player.x;
                    pearlThrowY = player.y;
                    pearlThrowZ = player.z;
                } else if (use.getHand() == com.github.retrooper.packetevents.protocol.player.InteractionHand.OFF_HAND
                        && player.inventory.getOffHand() != null
                        && player.inventory.getOffHand().getType() == ItemTypes.ENDER_PEARL) {
                    lastPearlThrowAt = System.currentTimeMillis();
                    pearlThrowX = player.x;
                    pearlThrowY = player.y;
                    pearlThrowZ = player.z;
                }
            } catch (Exception ignored) {}
            return;
        }
        if (event.getPacketType() == PacketType.Play.Client.PLAYER_FLYING || event.getPacketType() == PacketType.Play.Client.PLAYER_ROTATION) {
            // The player hasn't spawned yet
            if (player.getSetbackTeleportUtil().insideUnloadedChunk()) return;
            // The player has already been flagged, and
            if (player.getSetbackTeleportUtil().blockOffsets) return;

            WrapperPlayClientPlayerFlying wrapper = new WrapperPlayClientPlayerFlying(event);

            // If the player claims to be on the ground
            // Run this code IFF the player doesn't send the position, as that won't get processed by predictions
            if (wrapper.isOnGround() && !wrapper.hasPositionChanged()) {
                if (!isNearGround(wrapper.isOnGround())) { // If player isn't near ground
                    // Grace ONLY after a server teleport caused by an ender pearl, for 150ms,
                    // so the client's ground packet can converge with the teleported position.
                    long now = System.currentTimeMillis();
                    boolean pearlTp = lastPearlTeleportAt > 0L && now - lastPearlTeleportAt <= PEARL_TP_GRACE_MS
                            || (player.packetStateData.lastPacketWasTeleport
                            && !player.isGliding && !player.wasGliding && !player.isFlying);
                    // 1.8 boats have a mind on their own... only flag if they're not near a boat or are on 1.9+
                    if (!pearlTp && !GhostBlockDetector.isGhostBlock(player)) flagWithSetback();
                    if (shouldModifyPackets()) {
                        wrapper.setOnGround(false);
                        event.markForReEncode(true);
                    }
                }
            }
        }

        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            WrapperPlayClientPlayerFlying wrapper = new WrapperPlayClientPlayerFlying(event);
            // The prediction based NoFall check (that runs before us without the packet)
            // has asked us to flip the player's onGround status
            // This happens to make both checks use the same logic... and
            // since we don't have access to modify the packet with prediction based checks
            // I could add that feature but ehh... this works and is better anyway.
            if (flipPlayerGroundStatus) {
                flipPlayerGroundStatus = false;
                if (shouldModifyPackets()) {
                    wrapper.setOnGround(!wrapper.isOnGround());
                    event.markForReEncode(true);
                }
            }
        }
    }

    private boolean isNearGround(boolean onGround) {
        if (onGround) {
            SimpleCollisionBox feetBB = GetBoundingBox.getBoundingBoxFromPosAndSize(player, player.x, player.y, player.z, 0.6f, 0.001f);
            feetBB.expand(player.getMovementThreshold()); // Movement threshold can be in any direction

            return checkForBoxes(feetBB);
        }
        return true;
    }

    private boolean checkForBoxes(SimpleCollisionBox playerBB) {
        List<SimpleCollisionBox> boxes = new ArrayList<>();
        Collisions.getCollisionBoxes(player, playerBB, boxes, false);

        for (SimpleCollisionBox box : boxes) {
            if (playerBB.collidesVertically(box)) { // If we collide vertically but aren't in the block
                return true;
            }
        }

        return player.compensatedWorld.isNearHardEntity(playerBB.copy().expand(4));
    }
}
