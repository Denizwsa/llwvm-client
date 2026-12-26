package gg.llwvm.module;

import gg.llwvm.LlwvmClient;
import gg.llwvm.core.Module;
import gg.llwvm.core.Setting;
import gg.llwvm.core.event.Events;
import gg.llwvm.core.event.Subscribe;
import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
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

/**
 * 1.21.11-style Backtrack: holds incoming movement packets of the last
 * attacked player for a short window so the server sees the target at its
 * older (closer) position, then flushes them in order.
 */
public final class Backtrack extends Module {
    private static final int MAX_STORED = 512;
    private static final long COMBAT_WINDOW_MS = 1_000L;
    private static final double REACH_MARGIN = 0.3D;
    private static final double MAX_DRIFT = 4.0D;
    private static final float READY_ATTACK_STRENGTH = 0.9F;

    private final Setting.Number trackDelay = num("Track Delay", 200.0, 0.0, 2000.0, 10.0);
    private final Setting.Bool lines = bool("Lines", false);

    private final ArrayDeque<Packet<?>> storedPackets = new ArrayDeque<>();
    private final ArrayDeque<Vec3> storedPositions = new ArrayDeque<>();
    private final VecDeltaCodec positionCodec = new VecDeltaCodec();
    private final Object lock = new Object();

    private Entity target;
    private Vec3 simulatedPos;
    private Vec3 simulatedDelta = Vec3.ZERO;
    private float simulatedYaw;
    private float simulatedPitch;
    private boolean freezing;
    private boolean attackedWhileFrozen;
    private long lastAttackMs;
    private long freezeStartMs;

    public Backtrack() {
        super("Backtrack", Category.COMBAT, 0);
        keybind.visible = false;
    }

    @Override protected void onEnable() {}

    @Override protected void onDisable() {
        releasePackets();
        clearTracking();
    }

    @Subscribe(priority = 100)
    public void onAttack(Events.AttackEvent event) {
        Entity entity = event.entity;
        Minecraft mc = Minecraft.getInstance();
        if (entity == null || mc.player == null || entity == mc.player || !(entity instanceof Player)) return;
        if (freezing && isTarget(entity)) attackedWhileFrozen = true;
        target = entity;
        lastAttackMs = System.currentTimeMillis();
    }

    @Subscribe(priority = 0)
    public void onReceive(Events.ReceivePacketEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        Packet<?> packet = event.packet;
        try {
            if (packet instanceof ClientboundMoveEntityPacket move) {
                handleMove(event, mc.level, move);
            } else if (packet instanceof ClientboundTeleportEntityPacket tp) {
                handleTeleport(event, mc.level, tp);
            } else if (packet instanceof ClientboundEntityPositionSyncPacket sync) {
                handleSync(event, mc.level, sync);
            }
        } catch (Exception ignored) {
            releasePackets();
        }
    }

    @Subscribe(priority = 0)
    public void onPreTick(Events.PreTickEvent event) {
        if (!freezing) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || target == null || !target.isAlive()) {
            releasePackets();
            return;
        }
        Vec3 tracked = simulatedPos;
        if (tracked == null || attackedWhileFrozen || shouldRelease(player, tracked)) {
            attackedWhileFrozen = false;
            releasePackets();
        }
    }

    private void handleMove(Events.ReceivePacketEvent event, ClientLevel level, ClientboundMoveEntityPacket packet) {
        Entity entity = packet.getEntity(level);
        if (!(entity instanceof Player) || !isTarget(entity)) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;

        if (simulatedPos == null) {
            simulatedPos = entity.position();
            simulatedYaw = entity.getYRot();
            simulatedPitch = entity.getXRot();
            positionCodec.setBase(simulatedPos);
        }
        AABB before = makeBox(entity, simulatedPos);
        Vec3 after = simulatedPos;
        if (packet.hasPosition()) {
            positionCodec.setBase(simulatedPos);
            after = packet.getPositionDelta().decode(positionCodec).endPosition();
            simulatedPos = after;
        }
        if (packet.hasRotation()) {
            simulatedYaw = packet.getYRot();
            simulatedPitch = packet.getXRot();
        }
        double beforeRange = Math.sqrt(before.distanceToSqr(player.getEyePosition()));
        double afterRange = Math.sqrt(makeBox(entity, after).distanceToSqr(player.getEyePosition()));

        if (!freezing && packet.hasPosition() && shouldStartFreeze(beforeRange, afterRange, entity)) {
            startFreeze();
            store(event, packet, after, entity);
            return;
        }
        if (freezing && beforeRange > 8.0D && afterRange <= beforeRange) {
            releasePackets();
            return;
        }
        if (freezing) store(event, packet, after, entity);
    }

    private void handleTeleport(Events.ReceivePacketEvent event, ClientLevel level, ClientboundTeleportEntityPacket packet) {
        Entity entity = level.getEntity(packet.id());
        if (!(entity instanceof Player) || !isTarget(entity)) return;
        PositionMoveRotation current = new PositionMoveRotation(
                simulatedPos != null ? simulatedPos : entity.position(),
                simulatedDelta, simulatedYaw, simulatedPitch);
        PositionMoveRotation next = PositionMoveRotation.calculateAbsolute(current, packet.change(), packet.relatives());
        simulatedPos = next.position();
        simulatedDelta = next.deltaMovement();
        simulatedYaw = next.yRot();
        simulatedPitch = next.xRot();
        if (freezing) store(event, packet, simulatedPos, entity);
    }

    private void handleSync(Events.ReceivePacketEvent event, ClientLevel level, ClientboundEntityPositionSyncPacket packet) {
        Entity entity = level.getEntity(packet.id());
        if (!(entity instanceof Player) || !isTarget(entity)) return;
        Vec3 pos = packet.position().endPosition();
        simulatedPos = pos;
        simulatedYaw = packet.yRot();
        simulatedPitch = packet.xRot();
        if (freezing) store(event, packet, pos, entity);
    }

    private void store(Events.ReceivePacketEvent event, Packet<?> packet, Vec3 pos, Entity entity) {
        boolean overflow;
        synchronized (lock) {
            if (!freezing) return;
            overflow = storedPackets.size() >= MAX_STORED;
            if (!overflow) {
                event.cancel();
                storedPackets.add(packet);
                storedPositions.add(pos);
            }
        }
        if (overflow) {
            releasePackets();
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && shouldRelease(player, pos)) releasePackets();
    }

    private boolean shouldStartFreeze(double beforeRange, double afterRange, Entity entity) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return false;
        if (System.currentTimeMillis() - lastAttackMs > COMBAT_WINDOW_MS) return false;
        double reach = player.entityInteractionRange();
        if (beforeRange > reach + REACH_MARGIN || afterRange <= reach || afterRange > reach + MAX_DRIFT) return false;
        if (afterRange <= beforeRange + 0.02D) return false;
        if (entity instanceof Player p && p.hurtTime > 10) return false;
        return ticksUntilAttackReady() * 50L <= Math.clamp(trackDelay.get(), 0.0, 2000.0);
    }

    private boolean shouldRelease(LocalPlayer player, Vec3 serverPos) {
        if (System.currentTimeMillis() - freezeStartMs >= Math.clamp(trackDelay.get(), 0.0, 2000.0)) return true;
        double reach = player.entityInteractionRange();
        double realRange = Math.sqrt(makeBox(target, serverPos).distanceToSqr(player.getEyePosition()));
        double shownRange = Math.sqrt(target.getBoundingBox().distanceToSqr(player.getEyePosition()));
        return realRange <= reach - 0.1D
                || shownRange > reach + REACH_MARGIN
                || serverPos.distanceTo(target.position()) > MAX_DRIFT;
    }

    private static int ticksUntilAttackReady() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return 40;
        for (int ticks = 0; ticks <= 40; ticks++) {
            if (player.getAttackStrengthScale(ticks) >= READY_ATTACK_STRENGTH) return ticks;
        }
        return 40;
    }

    private void startFreeze() {
        freezeStartMs = System.currentTimeMillis();
        attackedWhileFrozen = false;
        freezing = true;
    }

    /** Replays held packets in order on the client thread. */
    private void releasePackets() {
        ArrayDeque<Packet<?>> pending;
        synchronized (lock) {
            pending = new ArrayDeque<>(storedPackets);
            storedPackets.clear();
            storedPositions.clear();
            freezing = false;
        }
        if (pending.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        Runnable flush = () -> {
            var conn = mc.getConnection();
            if (conn == null) return;
            while (!pending.isEmpty()) { @SuppressWarnings("unchecked") net.minecraft.network.protocol.Packet<net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl> typed =
                    (net.minecraft.network.protocol.Packet<net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl>) pending.removeFirst();
                typed.handle(conn);
            }
        };
        if (mc.isSameThread()) flush.run();
        else mc.execute(flush);
    }

    private void clearTracking() {
        synchronized (lock) {
            target = null;
            simulatedPos = null;
            simulatedDelta = Vec3.ZERO;
            freezing = false;
            attackedWhileFrozen = false;
        }
    }

    private boolean isTarget(Entity entity) {
        return target != null && entity.getId() == target.getId();
    }

    private static AABB makeBox(Entity entity, Vec3 pos) {
        AABB box = entity.getBoundingBox();
        return box.move(pos.x - entity.getX(), pos.y - entity.getY(), pos.z - entity.getZ());
    }
}
