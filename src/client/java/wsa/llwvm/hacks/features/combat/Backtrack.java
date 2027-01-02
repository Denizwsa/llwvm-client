package wsa.llwvm.hacks.features.combat;

import wsa.llwvm.events.features.AttackEvent;
import wsa.llwvm.events.features.ReceivedPacketEvent;
import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.TickEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.entity.CombatTargets;
import wsa.llwvm.utils.entity.FakePlayerEntity;
import wsa.llwvm.utils.packet.IncomingPacketQueue;
import wsa.llwvm.utils.packet.ServerPositionTracker;
import wsa.llwvm.utils.packet.TrackedEntityPosition;
import wsa.llwvm.utils.render.BacktrackEsp;
import wsa.llwvm.utils.render.PathLines;
import wsa.llwvm.utils.render.RenderColors;
import wsa.llwvm.utils.render.RenderUtil;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.IntValue;
import wsa.llwvm.utils.value.ListValue;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import wsa.llwvm.utils.input.Keys;

import java.util.ArrayList;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Holds back incoming packets for a short while so the client keeps seeing the
 * target where it was a moment ago. The held packets are released once they are
 * older than the current delay, or immediately when the target's real position
 * becomes closer than the position shown on screen.
 */
public class Backtrack extends Module {
    private static final double MIN_RANGE = 1.0D;
    private static final double MIN_LINE_DISTANCE_SQUARED = 0.05D * 0.05D;
    private static final Object SELF_LINE = new Object();

    @Setting
    private final IntValue trackDelay = new IntValue("Track Delay", 150, 0, 2000, "ms");

    @Setting
    private final FloatValue range = new FloatValue("Range", 3.0f, 0.5f, 6.0f, "m");

    @Setting
    private final IntValue nextBacktrackDelay = new IntValue("Next Backtrack Delay", 10, 0, 2000, "ms");

    @Setting
    private final IntValue trackingBuffer = new IntValue("Tracking Buffer", 500, 0, 2000, "ms");

    @Setting
    private final FloatValue chance = new FloatValue("Chance", 50f, 0f, 100f, "%");

    @Setting
    private final ListValue targetMode = new ListValue("Target Mode", new String[]{"Attack", "Range"}, "Attack");

    @Setting
    private final IntValue lastAttackTime = new IntValue("Last Attack Time", 1000, 0, 5000, "ms");

    @Setting
    private final BooleanValue pauseOnHurtTime = new BooleanValue("Pause On Hurt Time", false);

    @Setting
    private final IntValue hurtTime = new IntValue("Hurt Time", 3, 0, 10);

    @Setting
    private final BooleanValue esp = new BooleanValue("Backtrack ESP", true);

    @Setting
    private final BooleanValue lines = new BooleanValue("Lines", false);

    private final IncomingPacketQueue incomingPackets = new IncomingPacketQueue();
    private final TrackedEntityPosition position = new TrackedEntityPosition();
    private final ArrayList<Vec3> lineScratch = new ArrayList<>(1);

    private Entity target;
    private long currentDelay;
    private boolean chancePassed = true;
    private boolean shouldPause;
    private long nextBacktrackAt;
    private long lastAttackMillis;
    private long lastInRangeMillis;

    public Backtrack() {
        super("Backtrack", ModuleCategory.Combat, Keys.KEY_UNKNOWN, false, true);
        rollDelay();
    }

    public boolean isBacktracking() {
        return tempEnabled && !incomingPackets.isEmpty();
    }

    @Override
    public String tag() {
        return trackDelay.get() + "ms";
    }

    @Override
    public void onEnable() {
        clear(false);
        rollDelay();
    }

    @Override
    public void onDisable() {
        clear(true);
        BacktrackEsp.hide(this);
        PathLines.hide(this, SELF_LINE);
    }

    @Override
    public void onWorld(WorldEvent event) {
        ServerPositionTracker.reset();
        // Packets held for the previous world must not be replayed into the new one.
        clearOnly();
        BacktrackEsp.hide(this);
    }

    @Override
    public void onAttack(AttackEvent event) {
        if (event == null)
            return;

        lastAttackMillis = System.currentTimeMillis();
        chancePassed = ThreadLocalRandom.current().nextFloat() * 100.0F < chance.get();

        if (!targetMode.get().equalsIgnoreCase("Attack"))
            return;

        Entity enemy = event.entity;
        if (enemy != null && enemy != mc.player && !(enemy instanceof FakePlayerEntity))
            processTarget(enemy);
    }

    @Override
    public void onTick(TickEvent event) {
        if (mc.player == null || mc.level == null) {
            clearOnly();
            return;
        }

        try {
            boolean hadQueuedIncoming = !incomingPackets.isEmpty();

            if (shouldCancelPackets()) {
                long now = System.currentTimeMillis();
                long delay = currentDelay;
                incomingPackets.flushIf(snapshot -> snapshot.timestampMillis() <= now - delay);
            } else if (hadQueuedIncoming) {
                incomingPackets.flushAll();
                clear(true);
            }

            if (incomingPackets.isEmpty())
                currentDelay = rollDelay();

            if (targetMode.get().equalsIgnoreCase("Range")) {
                Entity enemy = findRangeTarget();
                if (enemy == null) {
                    clear(true);
                } else {
                    processTarget(enemy);
                }
            }
        } catch (Exception ignored) {
            clear(true);
        }
    }

    @Override
    public void onReceivedPacket(ReceivedPacketEvent event) {
        if (event == null || event.packet == null || mc.player == null || mc.level == null)
            return;
        if (event.isCancelled())
            return;

        try {
            Packet<?> packet = event.packet;
            boolean shouldCancel = shouldCancelPackets();
            boolean hasQueuedIncoming = !incomingPackets.isEmpty();

            if (!hasQueuedIncoming && !shouldCancel)
                return;

            // Ignore message-related packets
            if (packet instanceof ClientboundSystemChatPacket
                    || packet instanceof ClientboundDisguisedChatPacket
                    || packet instanceof ClientboundPlayerChatPacket)
                return;

            // Flush on teleport, respawn, login or disconnect
            if (packet instanceof ClientboundPlayerPositionPacket
                    || packet instanceof ClientboundDisconnectPacket
                    || packet instanceof ClientboundRespawnPacket
                    || packet instanceof ClientboundLoginPacket) {
                clear(true);
                return;
            }

            // Ignore own hurt sounds
            if (packet instanceof ClientboundSoundPacket soundPacket
                    && soundPacket.getSound().value() == SoundEvents.PLAYER_HURT)
                return;

            // Flush on own death
            if (packet instanceof ClientboundSetHealthPacket healthPacket && healthPacket.getHealth() <= 0.0F) {
                clear(true);
                return;
            }

            Entity trackedTarget = target;
            if (trackedTarget == null)
                return;

            Vec3 trackedPosition = position.handlePacket(packet, mc.level, trackedTarget);
            if (trackedPosition != null) {
                // Is the target's actual position closer than the position shown on screen?
                if (squareBoxedDistanceTo(trackedTarget, trackedPosition, mc.player)
                        < squaredBoxedDistanceTo(trackedTarget, mc.player)) {
                    // Release everything right now and let this packet apply normally:
                    // we want to be able to hit the enemy, not the opposite.
                    incomingPackets.flushAll();
                    return;
                }
            }

            event.cancel();
            incomingPackets.add(packet);
        } catch (Exception ignored) {
            clear(true);
        }
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (mc.player == null || mc.level == null) {
            BacktrackEsp.hide(this);
            PathLines.hide(this, SELF_LINE);
            return;
        }

        Entity trackedTarget = target;
        if (esp.get() && trackedTarget != null && trackedTarget.isAlive()) {
            // The box marks where the target really is; the client itself still draws
            // the target at the delayed position.
            Vec3 realPosition = position.base();
            BacktrackEsp.show(this, makeBoundingBox(trackedTarget, realPosition), realPosition, null);
        } else {
            BacktrackEsp.hide(this);
        }

        if (!lines.get()) {
            PathLines.hide(this, SELF_LINE);
            return;
        }

        Vec3 serverSelf = ServerPositionTracker.lastSentPosition();
        if (serverSelf != null && serverSelf.distanceToSqr(mc.player.position()) > MIN_LINE_DISTANCE_SQUARED) {
            lineScratch.clear();
            lineScratch.add(serverSelf);
            PathLines.show(this, SELF_LINE, RenderUtil.INSTANCE.getLerpedPos(mc.player, event.partialTicks),
                    lineScratch, RenderColors.BACKTRACK_SELF);
        } else {
            PathLines.hide(this, SELF_LINE);
        }
    }

    private void processTarget(Entity enemy) {
        if (enemy == null)
            return;

        shouldPause = enemy instanceof LivingEntity living && living.hurtTime >= hurtTime.get();

        if (!shouldBacktrack(enemy))
            return;

        if (enemy != target) {
            clear(true, false, false);
            // Instantly set the new position, so the box does not start with a delay.
            position.setBaseFrom(enemy);
        }

        target = enemy;
    }

    private boolean shouldBacktrack(Entity enemy) {
        double boxedDistance = Math.sqrt(squaredBoxedDistanceTo(enemy, mc.player));
        boolean inRange = boxedDistance >= MIN_RANGE && boxedDistance <= range.get();

        long now = System.currentTimeMillis();
        if (inRange)
            lastInRangeMillis = now;

        return (inRange || now - lastInRangeMillis <= trackingBuffer.get())
                && mc.player.tickCount > 10
                && chancePassed
                && now - lastAttackMillis <= lastAttackTime.get()
                && !shouldPause()
                && now >= nextBacktrackAt
                && enemy.isAlive();
    }

    private boolean shouldPause() {
        return pauseOnHurtTime.get() && shouldPause;
    }

    private boolean shouldCancelPackets() {
        return target != null && target.isAlive() && shouldBacktrack(target);
    }

    private void clear(boolean handlePackets) {
        clear(handlePackets, false, true);
    }

    private void clearOnly() {
        clear(false, true, true);
    }

    /**
     * @param handlePackets    release held packets back to the client instead of dropping them
     * @param clearOnly        drop held packets without handling them
     * @param resetChronometer delay the next backtrack window by the next backtrack delay
     */
    private void clear(boolean handlePackets, boolean clearOnly, boolean resetChronometer) {
        if (handlePackets && !clearOnly) {
            incomingPackets.flushAll();
        } else if (clearOnly) {
            incomingPackets.clear();
        }

        if (target != null && resetChronometer)
            nextBacktrackAt = System.currentTimeMillis() + rollNextBacktrackDelay();

        target = null;
        position.setBase(Vec3.ZERO);
    }

    private Entity findRangeTarget() {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null)
            return null;

        double maxRange = range.get();
        Entity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!CombatTargets.isEnemy(entity, true))
                continue;

            double boxedDistance = Math.sqrt(squaredBoxedDistanceTo(entity, player));
            if (boxedDistance < MIN_RANGE || boxedDistance > maxRange)
                continue;
            if (boxedDistance < bestDistance) {
                bestDistance = boxedDistance;
                best = entity;
            }
        }
        return best;
    }

    private long rollDelay() {
        int delay = Math.clamp(trackDelay.get(), 0, 2000);
        if (delay <= 0)
            return 0L;
        // Randomised per lag window (3/4 of Track Delay .. Track Delay) so the
        // held-back stream does not become a fixed, machine-like pattern.
        int spread = Math.max(1, delay / 4);
        return delay - ThreadLocalRandom.current().nextInt(spread + 1);
    }

    private int rollNextBacktrackDelay() {
        int delay = Math.clamp(nextBacktrackDelay.get(), 0, 2000);
        if (delay <= 0)
            return 0;
        return ThreadLocalRandom.current().nextInt(delay + 1);
    }

    private static double squaredBoxedDistanceTo(Entity entity, LocalPlayer player) {
        return entity.getBoundingBox().distanceToSqr(player.getEyePosition());
    }

    private static double squareBoxedDistanceTo(Entity entity, Vec3 position, LocalPlayer player) {
        return entity.getBoundingBox().move(position.subtract(entity.position())).distanceToSqr(player.getEyePosition());
    }

    private AABB makeBoundingBox(Entity entity, Vec3 position) {
        double halfWidth = entity.getBbWidth() / 2.0D;
        double minY = position.y - 0.1D;
        double maxY = position.y + entity.getBbHeight() + 0.1D;
        return new AABB(
                position.x - halfWidth,
                minY,
                position.z - halfWidth,
                position.x + halfWidth,
                maxY,
                position.z + halfWidth
        );
    }
}
