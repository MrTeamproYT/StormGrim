package ac.grim.grimac.checks.impl.inventory;

import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.InventoryCheck;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCloseWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

import java.util.Locale;

@CheckData(name = "InventoryAB", stableKey = "grim.inventory.quick_close_move", setback = 1, decay = 0.25, experimental = true, description = "Quick close after inventory click while moving")
public class InventoryAB extends InventoryCheck {



    private static final long FAST_CLOSE_DELAY_MS = 50L;
    private static final long MAX_CLOSE_DELAY_MS = 150L;



    private static final double BUFFER_THRESHOLD = 5.5;
    private static final long MIN_STREAK_SPAN_MS = 200L;
    private static final long MAX_STREAK_GAP_MS = 2000L;





    private static final double OPEN_MOVE_MIN_SPEED = 0.05;
    private static final int OPEN_MOVE_TICKS = 2;







    private static final long SESSION_MAX_DURATION_MS = 750L;
    private static final long SESSION_MAX_CLOSE_DELAY_MS = 350L;
    private static final long SESSION_MAX_RESUME_MS = 750L;
    private static final long SESSION_MAX_IDLE_MS = 4500L;
    private static final int SESSION_MIN_CYCLES = 8;
    private static final long SESSION_MIN_SPAN_MS = 2000L;
    private static final long SESSION_MAX_WINDOW_MS = 12000L;

    private double buffer;
    private double cycleBuffer;
    private long lastMovingClickAt;
    private long lastMoveAt;
    private long firstQuickCloseAt;
    private long lastPlayerInvCloseAt;
    private long firstCycleAt;
    private boolean movedSinceClose;
    private double lastMoveSpeed;
    private int openMovementTicks;

    private boolean sessionActive;
    private long sessionStartAt;
    private long sessionLastClickAt;
    private int sessionClicks;
    private int sessionStationaryClicks;
    private int sessionMovingClicks;
    private boolean sessionMovedBefore;
    private long sessionLastMoveBefore;

    public InventoryAB(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        boolean ignoreClose = event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW
                && (isSyntheticClose() || activeCloseTransaction() != NONE || closePacketsToSkip() > 0);
        super.onPacketReceive(event);
        if (ignoreClose) {
            return;
        }

        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            double dx = player.x - player.lastX;
            double dz = player.z - player.lastZ;
            double horizontal = Math.hypot(dx, dz);
            if (horizontal > 0.05) {
                movedSinceClose = true;
                lastMoveAt = System.currentTimeMillis();
                lastMoveSpeed = horizontal;
            }







            boolean openContext = inventoryContextActive();
            if (openContext && player.onGround && !player.inVehicle()
                    && horizontal > OPEN_MOVE_MIN_SPEED) {
                openMovementTicks++;
            } else if (!openContext) {
                openMovementTicks = 0;
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.CLICK_WINDOW) {
            if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR) return;
            if (player.inVehicle() || player.isInBed || player.compensatedEntities.self.isDead) return;
            if (player.packetStateData.lastPacketWasTeleport || player.getSetbackTeleportUtil().blockOffsets) return;
            if (player.predictedVelocity.isKnockback() || player.predictedVelocity.isExplosion()
                    || player.predictedVelocity.isTrident() || player.firstBreadKB != null
                    || player.firstBreadExplosion != null || player.likelyKB != null || player.likelyExplosions != null) return;
            if (player.uncertaintyHandler.influencedByBouncyBlock()
                    || player.uncertaintyHandler.isSteppingOnSlime
                    || player.uncertaintyHandler.wasSteppingOnSlime
                    || player.uncertaintyHandler.isSteppingOnHoney
                    || player.uncertaintyHandler.isSteppingOnIce) return;
            if (isPushUncertain()) {
                buffer = Math.max(0, buffer - 0.25);
                cycleBuffer = Math.max(0, cycleBuffer - 0.25);
                sessionActive = false;
                openMovementTicks = 0;
                return;
            }
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
            if (!isKnownWindow(click.getWindowId())) return;
            if (click.getSlot() < 0) return;
            double dx = player.x - player.lastX;
            double dz = player.z - player.lastZ;
            double horizontal = Math.hypot(dx, dz);


            boolean moving = horizontal > 0.05;
            boolean playerInvWindow = player.inventory.isPlayerInventoryWindow(click.getWindowId());
            long now = System.currentTimeMillis();

            if (playerInvWindow) {
                if (!sessionActive) {
                    sessionActive = true;
                    sessionStartAt = now;
                    sessionClicks = 0;
                    sessionStationaryClicks = 0;
                    sessionMovingClicks = 0;
                    sessionMovedBefore = movedSinceClose
                            || (lastMoveAt > 0L && now - lastMoveAt <= SESSION_MAX_RESUME_MS);
                    sessionLastMoveBefore = lastMoveAt;
                    openMovementTicks = 0;
                }
                sessionClicks++;
                sessionLastClickAt = now;
                if (moving) {
                    sessionMovingClicks++;
                } else {
                    sessionStationaryClicks++;
                }
            }

            if (moving) {
                lastMovingClickAt = now;
                lastMoveAt = now;
                lastMoveSpeed = horizontal;
                movedSinceClose = true;
            }
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.CLOSE_WINDOW) {
            WrapperPlayClientCloseWindow close = new WrapperPlayClientCloseWindow(event);
            if (!isRealClose(close.getWindowId())) return;
            long now = System.currentTimeMillis();
            boolean playerInvWindow = player.inventory.isPlayerInventoryWindow(close.getWindowId());
            if (isPushUncertain()) {
                buffer = Math.max(0, buffer - 0.25);
                cycleBuffer = Math.max(0, cycleBuffer - 0.25);
                if (playerInvWindow) {
                    lastPlayerInvCloseAt = now;
                    movedSinceClose = false;
                    sessionActive = false;
                    openMovementTicks = 0;
                }
                return;
            }
            long sinceClick = now - lastMovingClickAt;
            long sinceMove = now - lastMoveAt;
            boolean recentMovingClick = lastMovingClickAt > 0 && sinceClick >= 0L
                    && sinceClick <= MAX_CLOSE_DELAY_MS;
            boolean movedAround = sinceMove <= 200L;
            boolean openMoveConfirmed = openMovementTicks >= OPEN_MOVE_TICKS;
            boolean recentInteraction = player.inventoryInteractionUntil > 0L
                    && now <= player.inventoryInteractionUntil;
            if (recentMovingClick && movedAround && openMoveConfirmed && playerInvWindow) {
                if (firstQuickCloseAt == 0L || now - firstQuickCloseAt > MAX_STREAK_GAP_MS) {
                    firstQuickCloseAt = now;
                    buffer = 0.0;
                }
                buffer += sinceClick <= FAST_CLOSE_DELAY_MS ? 1.0 : 0.5;


                if (buffer > BUFFER_THRESHOLD && now - firstQuickCloseAt >= MIN_STREAK_SPAN_MS) {
                    if (flagAndAlert(String.format(Locale.ROOT, "dt=%dms speed=%.3f openTicks=%d buf=%.2f span=%dms",
                            sinceClick, lastMoveSpeed, openMovementTicks, buffer, now - firstQuickCloseAt))) {
                        if (shouldModifyPackets()) {
                            player.inventory.needResend = true;
                        }
                        closeInventory();
                        buffer = 0.0;
                        firstQuickCloseAt = 0L;
                    }
                }


                lastMovingClickAt = 0;
                lastMoveAt = 0;
            } else if (recentInteraction && !openMoveConfirmed) {
                buffer = Math.max(0, buffer - 0.5);
                firstQuickCloseAt = 0L;
            } else {


                buffer = 0.0;
                firstQuickCloseAt = 0L;
            }




            if (playerInvWindow) {
                if (sessionActive) {
                    long sessionDuration = now - sessionStartAt;
                    long closeDelay = now - sessionLastClickAt;
                    boolean resumedAfterPreviousClose = lastPlayerInvCloseAt == 0L
                            || (sessionLastMoveBefore > lastPlayerInvCloseAt
                            && sessionLastMoveBefore - lastPlayerInvCloseAt <= SESSION_MAX_RESUME_MS);
                    boolean closeSoonAfterPreviousClose = lastPlayerInvCloseAt == 0L
                            || now - lastPlayerInvCloseAt <= SESSION_MAX_IDLE_MS;
                    boolean guiCycle = sessionClicks >= 2
                            && (sessionStationaryClicks > 0 || sessionMovingClicks > 0)
                            && sessionDuration <= SESSION_MAX_DURATION_MS
                            && closeDelay >= 0L
                            && closeDelay <= SESSION_MAX_CLOSE_DELAY_MS
                            && sessionMovedBefore
                            && resumedAfterPreviousClose
                            && closeSoonAfterPreviousClose;
                    if (guiCycle) {
                        if (firstCycleAt == 0L || now - firstCycleAt > SESSION_MAX_WINDOW_MS) {
                            firstCycleAt = now;
                            cycleBuffer = 0.0;
                        }
                        cycleBuffer += 1.0;
                        long span = now - firstCycleAt;
                        if (cycleBuffer >= SESSION_MIN_CYCLES && span >= SESSION_MIN_SPAN_MS) {
                            if (flagAndAlert(String.format(Locale.ROOT,
                                    "cycle sessions=%.0f span=%dms close=%dms duration=%dms clicks=%d",
                                    cycleBuffer, span, closeDelay, sessionDuration, sessionClicks))) {
                                if (shouldModifyPackets()) {
                                    player.inventory.needResend = true;
                                }
                                closeInventory();
                            }


                            cycleBuffer = 3.0;
                            firstCycleAt = now - 1000L;
                        }
                    }
                }

                if (lastPlayerInvCloseAt > 0L && now - lastPlayerInvCloseAt > SESSION_MAX_WINDOW_MS) {
                    cycleBuffer = 0.0;
                    firstCycleAt = 0L;
                }
                lastPlayerInvCloseAt = now;
                movedSinceClose = false;
                sessionActive = false;
                openMovementTicks = 0;
            }

            if (sinceClick > 1000L) {
                lastMovingClickAt = 0;
            }
        }
    }
}
