package wsa.llwvm.hacks.features.combat;

import wsa.llwvm.utils.render.RenderColors;
import wsa.llwvm.events.features.AttackEvent;
import wsa.llwvm.events.features.ReceivedPacketEvent;
import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.TickEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.entity.FakePlayerEntity;
import wsa.llwvm.utils.packet.PacketUtil;
import wsa.llwvm.utils.packet.ServerPositionTracker;
import wsa.llwvm.utils.render.BacktrackEsp;
import wsa.llwvm.utils.render.PathLines;
import wsa.llwvm.utils.render.RenderUtil;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.IntValue;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.VecDeltaCodec;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import wsa.llwvm.utils.input.Keys;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.concurrent.ThreadLocalRandom;

public class Backtrack extends Module {
    private static final int MAX_STORED_PACKETS = 512;
    private static final double MIN_LINE_DISTANCE_SQUARED = 0.05D * 0.05D;
    private static final Object TARGET_LINE = new Object();
    private static final Object SELF_LINE = new Object();
    private static final long COMBAT_WINDOW_MILLIS = 1_000L;
    private static final long TRACKING_BUFFER_MILLIS = 500L;
    private static final double MIN_RANGE = 1.0D;
    private static final double ESP_ECHO_MIN_DISTANCE_SQUARED = 0.08D * 0.08D;
    private static final int MAX_ESP_ECHOES = 8;

    @Setting
    private final IntValue trackDelay = new IntValue("Track Delay", 150, 0, 2000, "ms");

    @Setting
    private final FloatValue range = new FloatValue("Range", 3.0f, 0.5f, 6.0f, "m");

    @Setting
    private final BooleanValue esp = new BooleanValue("Backtrack ESP", true);

    @Setting
    private final BooleanValue lines = new BooleanValue("Lines", false);

    private final ArrayDeque<EntityPacketLoc> storageEntityMove = new ArrayDeque<>();
    private final Object storageLock = new Object();
    private final VecDeltaCodec simulatedPositionCodec = new VecDeltaCodec();
    private final ArrayList<Vec3> lineScratch = new ArrayList<>(1);
    private final ArrayList<Vec3> espTrailScratch = new ArrayList<>(MAX_ESP_ECHOES);

    private Entity lastAttackedEntity = null;
    private int lastAttackedEntityId = -1;
    private Vec3 simulatedPosition = null;
    private Vec3 simulatedDeltaMovement = Vec3.ZERO;
    private float simulatedYaw = 0.0F;
    private float simulatedPitch = 0.0F;
    private long lastAttackMillis;
    private long lastInRangeMillis;
    private long currentDelayMillis;
    private boolean targetAttacked;

    public Backtrack() {
        super("Backtrack", ModuleCategory.Combat, Keys.KEY_UNKNOWN, false, true);
    }

    public boolean isBacktracking() {
        return tempEnabled && isLagging();
    }

    @Override
    public String tag() {
        return trackDelay.get() + "ms";
    }

    @Override
    public void onEnable() {
        clearTracking();
        rollDelay();
    }

    @Override
    public void onDisable() {
        stopBacktrack();
        clearTracking();
        BacktrackEsp.hide(this);
        PathLines.hide(this, TARGET_LINE);
        PathLines.hide(this, SELF_LINE);
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        Entity target = lastAttackedEntity;
        boolean tracking = target != null && targetAttacked
                && target.isAlive() && !target.isRemoved();
        if (mc.player == null || mc.level == null) {
            BacktrackEsp.hide(this);
            PathLines.hide(this, TARGET_LINE);
            PathLines.hide(this, SELF_LINE);
            return;
        }

        if (esp.get() && tracking) {
            Vec3 serverPosition = getTrackedPosition(target);
            if (serverPosition == null)
                serverPosition = target.position();
            collectEspTrail(target, serverPosition);
            BacktrackEsp.show(this, makeBoundingBox(target, serverPosition), serverPosition, espTrailScratch);
        } else {
            BacktrackEsp.hide(this);
        }

        PathLines.hide(this, TARGET_LINE);
        if (!lines.get()) {
            PathLines.hide(this, SELF_LINE);
            return;
        }

        Vec3 serverSelf = ServerPositionTracker.lastSentPosition();
        if (serverSelf != null && serverSelf.distanceToSqr(mc.player.position()) > MIN_LINE_DISTANCE_SQUARED)
            showLine(SELF_LINE, RenderUtil.INSTANCE.getLerpedPos(mc.player, event.partialTicks), serverSelf);
        else
            PathLines.hide(this, SELF_LINE);
    }

    private void collectEspTrail(Entity target, Vec3 latestPosition) {
        espTrailScratch.clear();
        synchronized (storageLock) {
            Iterator<EntityPacketLoc> iterator = storageEntityMove.descendingIterator();
            boolean skippedLatest = false;
            while (iterator.hasNext() && espTrailScratch.size() < MAX_ESP_ECHOES) {
                EntityPacketLoc loc = iterator.next();
                if (loc.entity != target)
                    continue;
                if (!skippedLatest) {
                    skippedLatest = true;
                    continue;
                }
                Vec3 position = loc.position;
                if (position == null || isTrailDuplicate(position, latestPosition))
                    continue;
                espTrailScratch.add(position);
            }
        }
        for (int i = 0, j = espTrailScratch.size() - 1; i < j; i++, j--) {
            Vec3 swap = espTrailScratch.get(i);
            espTrailScratch.set(i, espTrailScratch.get(j));
            espTrailScratch.set(j, swap);
        }
    }

    private boolean isTrailDuplicate(Vec3 position, Vec3 latestPosition) {
        if (latestPosition != null && latestPosition.distanceToSqr(position) <= ESP_ECHO_MIN_DISTANCE_SQUARED)
            return true;
        for (int i = 0; i < espTrailScratch.size(); i++) {
            if (espTrailScratch.get(i).distanceToSqr(position) <= ESP_ECHO_MIN_DISTANCE_SQUARED)
                return true;
        }
        return false;
    }

    private void showLine(Object key, Vec3 from, Vec3 to) {
        lineScratch.clear();
        lineScratch.add(to);
        PathLines.show(this, key, from, lineScratch, key == SELF_LINE ? RenderColors.BACKTRACK_SELF : RenderColors.BACKTRACK_TARGET);
    }

    @Override
    public void onWorld(WorldEvent event) {
        ServerPositionTracker.reset();
        clearTracking();
        BacktrackEsp.hide(this);
    }

    @Override
    public void onAttack(AttackEvent event) {
        Entity target = event.entity;
        if (target != null && target != mc.player && !(target instanceof FakePlayerEntity)) {
            setTarget(target);
            long now = System.currentTimeMillis();
            lastAttackMillis = now;
            lastInRangeMillis = now;
            targetAttacked = true;
        }
    }

    @Override
    public void onTick(TickEvent event) {
        if (mc.player == null || mc.level == null)
            return;

        try {
            long now = System.currentTimeMillis();

            // Release everything that has been held back for longer than the current delay.
            flushDuePackets(now);

            if (!isLagging()) {
                // The queue drained: roll a fresh randomised delay for the next lag window.
                rollDelay();
                if (targetAttacked && now - lastAttackMillis > COMBAT_WINDOW_MILLIS)
                    targetAttacked = false;
                return;
            }

            if (!validateTarget())
                return;

            if (!canBacktrack(now))
                stopBacktrack();
        } catch (Exception ignored) {
            stopBacktrack();
        }
    }

    @Override
    public void onReceivedPacket(ReceivedPacketEvent event) {
        if (event == null || event.packet == null || mc.player == null || mc.level == null)
            return;

        try {
            if (!validateTarget())
                return;

            Packet<?> packet = event.packet;
            if (packet instanceof ClientboundMoveEntityPacket movePacket) {
                handleEntityMovePacket(event, movePacket);
            } else if (packet instanceof ClientboundTeleportEntityPacket teleportPacket) {
                handleTeleportPacket(event, teleportPacket);
            } else if (packet instanceof ClientboundEntityPositionSyncPacket positionSyncPacket) {
                handlePositionSyncPacket(event, positionSyncPacket);
            }
        } catch (Exception ignored) {
            stopBacktrack();
        }
    }

    private void handleEntityMovePacket(ReceivedPacketEvent event, ClientboundMoveEntityPacket packet) {
        Entity entity = packet.getEntity(mc.level);
        if (!(entity instanceof Player) || !isTarget(entity))
            return;

        ensureSimulationInitialized(entity);
        Vec3 realPosition = simulateMovePacket(entity, packet);
        processMovement(event, packet, entity, realPosition);
    }

    private void handleTeleportPacket(ReceivedPacketEvent event, ClientboundTeleportEntityPacket packet) {
        Entity entity = mc.level.getEntity(packet.id());
        if (!(entity instanceof Player) || !isTarget(entity))
            return;

        ensureSimulationInitialized(entity);
        PositionMoveRotation current = new PositionMoveRotation(simulatedPosition, simulatedDeltaMovement, simulatedYaw, simulatedPitch);
        PositionMoveRotation next = PositionMoveRotation.calculateAbsolute(current, packet.change(), packet.relatives());
        updateSimulation(next.position(), next.deltaMovement(), next.yRot(), next.xRot());
        processMovement(event, packet, entity, next.position());
    }

    private void handlePositionSyncPacket(ReceivedPacketEvent event, ClientboundEntityPositionSyncPacket packet) {
        Entity entity = mc.level.getEntity(packet.id());
        if (!(entity instanceof Player) || !isTarget(entity))
            return;

        ensureSimulationInitialized(entity);
        // Position sync packets no longer carry a velocity since 26.3, so keep the simulated one.
        Vec3 position = packet.position().endPosition();
        updateSimulation(position, simulatedDeltaMovement, packet.yRot(), packet.xRot());
        processMovement(event, packet, entity, position);
    }

    /**
     * Decides what happens to a target movement packet while backtracking is armed.
     * The rules follow the well-known backtrack behaviour:
     * - never lag behind a target that is closer than what the client shows,
     * - only hold packets while the shown target box is inside reach,
     * - otherwise let the packet through untouched and catch the client up.
     */
    private void processMovement(ReceivedPacketEvent event, Packet<?> packet, Entity entity, Vec3 realPosition) {
        long now = System.currentTimeMillis();

        if (!canBacktrack(now)) {
            stopBacktrack();
            return;
        }

        if (isRealCloserThanShown(entity, realPosition)) {
            // The enemy is actually closer than the delayed position on screen.
            // Catch up immediately and let this packet apply normally so the
            // attack lands where the server really sees the target.
            flushQueue();
            return;
        }

        boolean overflow;
        synchronized (storageLock) {
            overflow = storageEntityMove.size() >= MAX_STORED_PACKETS;
            if (!overflow) {
                event.cancel();
                storageEntityMove.addLast(new EntityPacketLoc(packet, entity, realPosition, now));
            }
        }

        if (overflow)
            flushQueue();
    }

    private boolean isRealCloserThanShown(Entity entity, Vec3 realPosition) {
        Vec3 eye = mc.player.getEyePosition();
        AABB shownBox = entity.getBoundingBox();
        AABB realBox = shownBox.move(realPosition.subtract(entity.position()));
        return realBox.distanceToSqr(eye) < shownBox.distanceToSqr(eye);
    }

    private boolean canBacktrack(long now) {
        Entity target = lastAttackedEntity;
        if (!targetAttacked || target == null || mc.player == null)
            return false;
        if (trackDelay.get() <= 0)
            return false;
        if (now - lastAttackMillis > COMBAT_WINDOW_MILLIS)
            return false;

        double distance = Math.sqrt(target.getBoundingBox().distanceToSqr(mc.player.getEyePosition()));
        if (distance >= MIN_RANGE && distance <= range.get()) {
            lastInRangeMillis = now;
            return true;
        }

        return now - lastInRangeMillis <= TRACKING_BUFFER_MILLIS;
    }

    private void rollDelay() {
        int delay = Math.clamp(trackDelay.get(), 0, 2000);
        if (delay <= 0) {
            currentDelayMillis = 0L;
            return;
        }
        // Randomised per lag window (3/4 of Track Delay .. Track Delay) so the
        // held-back stream does not become a fixed, machine-like pattern.
        int spread = Math.max(1, delay / 4);
        currentDelayMillis = delay - ThreadLocalRandom.current().nextInt(spread + 1);
    }

    private void flushDuePackets(long now) {
        long delay = currentDelayMillis;
        ArrayList<Packet<?>> due = null;
        synchronized (storageLock) {
            while (!storageEntityMove.isEmpty()) {
                EntityPacketLoc loc = storageEntityMove.peekFirst();
                if (delay > 0 && now - loc.receivedAtMillis < delay)
                    break;
                if (due == null)
                    due = new ArrayList<>();
                due.add(storageEntityMove.removeFirst().packet);
            }
        }
        if (due == null)
            return;

        for (Packet<?> packet : due)
            PacketUtil.handlePacket(packet);
    }

    private void flushQueue() {
        ArrayList<EntityPacketLoc> pendingPackets;
        synchronized (storageLock) {
            if (storageEntityMove.isEmpty())
                return;
            pendingPackets = new ArrayList<>(storageEntityMove);
            storageEntityMove.clear();
        }

        for (EntityPacketLoc pending : pendingPackets)
            PacketUtil.handlePacket(pending.packet);
    }

    private void stopBacktrack() {
        flushQueue();
        targetAttacked = false;
    }

    private boolean isLagging() {
        synchronized (storageLock) {
            return !storageEntityMove.isEmpty();
        }
    }

    private void clearTracking() {
        synchronized (storageLock) {
            storageEntityMove.clear();
        }
        resetTarget();
        simulatedPosition = null;
        simulatedDeltaMovement = Vec3.ZERO;
        simulatedYaw = 0.0F;
        simulatedPitch = 0.0F;
        targetAttacked = false;
        lastAttackMillis = 0L;
        lastInRangeMillis = 0L;
    }

    private void setTarget(Entity target) {
        boolean targetChanged = lastAttackedEntity != target;
        if (lastAttackedEntityId != -1 && lastAttackedEntityId != target.getId())
            flushQueue();

        lastAttackedEntity = target;
        lastAttackedEntityId = target.getId();
        if (targetChanged || simulatedPosition == null) {
            lastInRangeMillis = System.currentTimeMillis();
            initializeSimulation(target);
        }
    }

    private void resetTarget() {
        lastAttackedEntity = null;
        lastAttackedEntityId = -1;
    }

    private boolean isTarget(Entity entity) {
        return entity != null && entity.getId() == lastAttackedEntityId && entity == lastAttackedEntity;
    }

    private boolean validateTarget() {
        if (lastAttackedEntity == null || mc.player == null || mc.level == null) {
            stopBacktrack();
            resetTarget();
            return false;
        }

        Entity worldEntity = mc.level.getEntity(lastAttackedEntityId);
        if (worldEntity != lastAttackedEntity
                || lastAttackedEntity.isRemoved()
                || !lastAttackedEntity.isAlive()
                || mc.player.distanceTo(lastAttackedEntity) > 10.0F) {
            stopBacktrack();
            resetTarget();
            return false;
        }

        return true;
    }

    private Vec3 simulateMovePacket(Entity entity, ClientboundMoveEntityPacket packet) {
        Vec3 position = simulatedPosition != null ? simulatedPosition : entity.position();

        if (packet.hasPosition()) {
            position = packet.getPositionDelta().decode(simulatedPositionCodec).endPosition();
            simulatedPositionCodec.setBase(position);
            simulatedPosition = position;
        }

        if (packet.hasRotation()) {
            simulatedYaw = packet.getYRot();
            simulatedPitch = packet.getXRot();
        }

        return position;
    }

    private void ensureSimulationInitialized(Entity entity) {
        if (simulatedPosition == null)
            initializeSimulation(entity);
    }

    private void initializeSimulation(Entity entity) {
        Vec3 base = entity.getPositionCodec().getBase();
        if (base == null)
            base = entity.position();

        simulatedPositionCodec.setBase(base);
        simulatedPosition = entity.position();
        simulatedDeltaMovement = entity.getDeltaMovement();
        simulatedYaw = entity.getYRot();
        simulatedPitch = entity.getXRot();
    }

    private void updateSimulation(Vec3 position, Vec3 deltaMovement, float yaw, float pitch) {
        simulatedPosition = position;
        simulatedDeltaMovement = deltaMovement;
        simulatedYaw = yaw;
        simulatedPitch = pitch;
        simulatedPositionCodec.setBase(position);
    }

    private Vec3 getTrackedPosition(Entity entity) {
        if (entity == null)
            return null;

        synchronized (storageLock) {
            Iterator<EntityPacketLoc> iterator = storageEntityMove.descendingIterator();
            while (iterator.hasNext()) {
                EntityPacketLoc loc = iterator.next();
                if (loc.entity == entity)
                    return loc.position;
            }
        }

        return simulatedPosition;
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

    private static class EntityPacketLoc {
        final Packet<?> packet;
        final Entity entity;
        final Vec3 position;
        final long receivedAtMillis;

        EntityPacketLoc(Packet<?> packet, Entity entity, Vec3 position, long receivedAtMillis) {
            this.packet = packet;
            this.entity = entity;
            this.position = position;
            this.receivedAtMillis = receivedAtMillis;
        }
    }
}
