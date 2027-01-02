package wsa.llwvm.hacks.features.combat;

import wsa.llwvm.utils.render.RenderColors;
import wsa.llwvm.events.features.AttackEvent;
import wsa.llwvm.events.features.MotionEvent;
import wsa.llwvm.events.features.ReceivedPacketEvent;
import wsa.llwvm.events.features.Render3DEvent;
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
    private static final double REACH_MARGIN = 0.3D;
    private static final double MAX_DRIFT = 4.0D;
    private static final double ESP_ECHO_MIN_DISTANCE_SQUARED = 0.08D * 0.08D;
    private static final int MAX_ESP_ECHOES = 8;
    private static final float READY_ATTACK_STRENGTH = 0.9F;

    @Setting
    private final IntValue trackDelay = new IntValue("Track Delay", 200, 0, 2000, "ms");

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
    private volatile boolean needFreeze = false;
    private long lastAttackMillis;
    private boolean targetAttacked;

    public Backtrack() {
        super("Backtrack", ModuleCategory.Combat, Keys.KEY_UNKNOWN, false, true);
    }

    public boolean isBacktracking() {
        return tempEnabled && needFreeze;
    }

    @Override
    public String tag() {
        return trackDelay.get() + "ms";
    }

    @Override
    public void onEnable() {
        clearTracking();
    }

    @Override
    public void onDisable() {
        releasePackets();
        clearTracking();
        BacktrackEsp.hide(this);
        PathLines.hide(this, TARGET_LINE);
        PathLines.hide(this, SELF_LINE);
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        Entity target = lastAttackedEntity;
        boolean tracking = target != null && (needFreeze || targetAttacked)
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
        synchronized (storageLock) {
            storageEntityMove.clear();
        }
        BacktrackEsp.hide(this);
        clearTracking();
    }

    @Override
    public void onAttack(AttackEvent event) {
        Entity target = event.entity;
        if (target != null && target != mc.player && !(target instanceof FakePlayerEntity)) {
            setTarget(target);
            lastAttackMillis = System.currentTimeMillis();
            targetAttacked = true;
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
            releasePackets();
        }
    }

    @Override
    public void onMotion(MotionEvent event) {
        if (mc.player == null || mc.level == null || !needFreeze)
            return;

        try {
            long now = System.currentTimeMillis();
            // Roll the delayed packets forward like a lag window instead of dumping
            // the whole buffer at once when the timer ends. This keeps the target
            // delayed by roughly trackDelay ms for as long as combat lasts.
            flushDuePackets(now);
            if (!needFreeze)
                return;
            if (!validateTarget())
                return;

            if (now - lastAttackMillis > COMBAT_WINDOW_MILLIS) {
                releasePackets();
                return;
            }

            boolean pendingEmpty;
            synchronized (storageLock) {
                pendingEmpty = storageEntityMove.isEmpty();
            }
            if (pendingEmpty) {
                needFreeze = false;
                return;
            }

            Entity target = lastAttackedEntity;
            Vec3 position = getTrackedPosition(target);
            if (target == null || position == null || shouldRelease(target, position)) {
                releasePackets();
            }
        } catch (Exception ignored) {
            releasePackets();
        }
    }

    private void handleEntityMovePacket(ReceivedPacketEvent event, ClientboundMoveEntityPacket packet) {
        Entity entity = packet.getEntity(mc.level);
        if (!(entity instanceof Player) || !isTarget(entity))
            return;

        ensureSimulationInitialized(entity);
        Vec3 afterPosition = simulateMovePacket(entity, packet);

        if (!needFreeze) {
            if (!packet.hasPosition() || !shouldStartFreeze(entity, afterPosition))
                return;
            startFreeze();
        }

        storePacket(event, packet, entity, afterPosition);
    }

    private void handleTeleportPacket(ReceivedPacketEvent event, ClientboundTeleportEntityPacket packet) {
        Entity entity = mc.level.getEntity(packet.id());
        if (!(entity instanceof Player) || !isTarget(entity))
            return;

        ensureSimulationInitialized(entity);
        PositionMoveRotation current = new PositionMoveRotation(simulatedPosition, simulatedDeltaMovement, simulatedYaw, simulatedPitch);
        PositionMoveRotation next = PositionMoveRotation.calculateAbsolute(current, packet.change(), packet.relatives());
        updateSimulation(next.position(), next.deltaMovement(), next.yRot(), next.xRot());

        if (!needFreeze) {
            if (!shouldStartFreeze(entity, next.position()))
                return;
            startFreeze();
        }

        storePacket(event, packet, entity, next.position());
    }

    private void handlePositionSyncPacket(ReceivedPacketEvent event, ClientboundEntityPositionSyncPacket packet) {
        Entity entity = mc.level.getEntity(packet.id());
        if (!(entity instanceof Player) || !isTarget(entity))
            return;

        // Position sync packets no longer carry a velocity since 26.3, so keep the simulated one.
        Vec3 position = packet.position().endPosition();
        updateSimulation(position, simulatedDeltaMovement, packet.yRot(), packet.xRot());

        if (!needFreeze) {
            if (!shouldStartFreeze(entity, position))
                return;
            startFreeze();
        }

        storePacket(event, packet, entity, position);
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

    private void storePacket(ReceivedPacketEvent event, Packet<?> packet, Entity entity, Vec3 position) {
        int delay = Math.clamp(trackDelay.get(), 0, 2000);
        if (delay <= 0) {
            releasePackets();
            return;
        }
        long releaseAt = System.currentTimeMillis() + delay
                + ThreadLocalRandom.current().nextLong(delay / 5L + 1L);
        boolean overflow;
        synchronized (storageLock) {
            if (!needFreeze)
                return;
            overflow = storageEntityMove.size() >= MAX_STORED_PACKETS;

            if (!overflow) {
                event.cancel();
                storageEntityMove.addLast(new EntityPacketLoc(packet, entity, position, releaseAt));
            }
        }

        if (overflow) {
            releasePackets();
            return;
        }

        if (needFreeze && shouldRelease(entity, position))
            releasePackets();
    }

    private boolean shouldStartFreeze(Entity entity, Vec3 position) {
        if (needFreeze || !targetAttacked)
            return false;
        if (trackDelay.get() <= 0)
            return false;
        if (System.currentTimeMillis() - lastAttackMillis > COMBAT_WINDOW_MILLIS * 2L)
            return false;
        return position.distanceToSqr(mc.player.getEyePosition()) <= 10.0D * 10.0D;
    }

    private boolean shouldRelease(Entity target, Vec3 serverPosition) {
        if (serverPosition.distanceTo(target.position()) > MAX_DRIFT)
            return true;
        return serverPosition.distanceToSqr(mc.player.getEyePosition()) > 10.0D * 10.0D;
    }

    private void startFreeze() {
        needFreeze = true;
    }

    private void flushDuePackets(long now) {
        ArrayList<Packet<?>> due = null;
        synchronized (storageLock) {
            while (!storageEntityMove.isEmpty()
                    && storageEntityMove.peekFirst().releaseAtMillis <= now) {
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

    private void releasePackets() {
        ArrayList<EntityPacketLoc> pendingPackets;
        synchronized (storageLock) {
            pendingPackets = new ArrayList<>(storageEntityMove);
            storageEntityMove.clear();
            needFreeze = false;
        }

        for (EntityPacketLoc pending : pendingPackets)
            PacketUtil.handlePacket(pending.packet);
        targetAttacked = false;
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
        needFreeze = false;
    }

    private void setTarget(Entity target) {
        if (lastAttackedEntityId != -1 && lastAttackedEntityId != target.getId()) {
            releasePackets();
        }

        boolean targetChanged = lastAttackedEntity != target;
        lastAttackedEntity = target;
        lastAttackedEntityId = target.getId();
        if (targetChanged || simulatedPosition == null)
            initializeSimulation(target);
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
            if (needFreeze)
                releasePackets();
            resetTarget();
            targetAttacked = false;
            return false;
        }

        Entity worldEntity = mc.level.getEntity(lastAttackedEntityId);
        if (worldEntity != lastAttackedEntity
                || lastAttackedEntity.isRemoved()
                || !lastAttackedEntity.isAlive()
                || mc.player.distanceTo(lastAttackedEntity) > 10.0F) {
            if (needFreeze)
                releasePackets();
            resetTarget();
            targetAttacked = false;
            return false;
        }

        return true;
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

    private int getCalculatedMaxHurtTime() {
        return 6;
    }

    private static class EntityPacketLoc {
        final Packet<?> packet;
        final Entity entity;
        final Vec3 position;
        final long releaseAtMillis;

        EntityPacketLoc(Packet<?> packet, Entity entity, Vec3 position, long releaseAtMillis) {
            this.packet = packet;
            this.entity = entity;
            this.position = position;
            this.releaseAtMillis = releaseAtMillis;
        }
    }
}
