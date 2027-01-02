package wsa.llwvm.hacks.features.movement;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import wsa.llwvm.events.features.MotionEvent;
import wsa.llwvm.mixin.injector.LocalPlayerAccessor;
import wsa.llwvm.utils.ChatUtil;
import wsa.llwvm.utils.IMinecraft;
import wsa.llwvm.utils.move.InputUtil;
import wsa.llwvm.utils.packet.PacketUtil;

import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Shared GrimAC setback-window / SneakingEstimator resync engine.
 *
 * The engine only takes control while one of the movement modes is selected.
 * It holds the server's setback/motion/ping packets for a short window, injects
 * the spoofed edge/ground positions and then replays the held packets silently.
 */
public final class GrimResyncEngine implements IMinecraft {
    public enum Source {
        FLY("Fly"),
        SPEED("Speed"),
        SCAFFOLD("Scaffold Tower");

        private final String displayName;

        Source(String displayName) {
            this.displayName = displayName;
        }
    }

    public record Config(double speed, boolean hover, boolean autoJump, boolean tower, Runnable disableOwner) {
    }

    private static final double AIR_FRICTION = 0.91;
    private static final double VERTICAL_DRAG = 0.98;
    private static final double EDGE_REACH = 0.58;
    private static final double OVERHANG = 0.78;
    private static final double SHUFFLE = 0.004;
    private static final double GLIDE_DECAY = 0.99;
    private static final double GLIDE_SUM = 0.99 + 0.98;
    private static final int MAX_WAIT_TICKS = 40;

    private enum Phase { IDLE, INJECTING, COMMITTING, RECOVERING }
    private enum Intent { INIT, BOOST, HOVER, BRAKE }

    private record Step(Vec3 pos, boolean onGround) {
    }

    private record Probe(Intent intent, ArrayDeque<Step> steps, Vec3 velTarget, Vec3 room, int sx, int sz,
                         double fallAfter) {
    }

    private static final EnumMap<Source, Config> configs = new EnumMap<>(Source.class);
    private static final Set<Source> warnedSources = EnumSet.noneOf(Source.class);

    private static Source activeSource;
    private static Config config;

    private static final ArrayDeque<Packet<?>> heldPackets = new ArrayDeque<>();
    private static LocalPlayer pilot;
    private static Phase phase = Phase.IDLE;
    private static Probe probe;
    private static Step currentStep;

    private static boolean initialized;
    private static boolean tickActive;
    private static boolean sendGlide;
    private static boolean sendJump;
    private static boolean sendSneak;
    private static boolean jumpCooldown = true;
    private static boolean boostNext;
    private static boolean forcePos;
    private static boolean externalPush;
    private static boolean gotSetback;
    private static boolean gotVelocity;
    private static boolean replaying;
    private static boolean stepPacketSent;
    private static boolean glideSent;
    private static boolean inputOverridden;
    private static int ackPings;
    private static int waitTicks;
    private static int recoveryTicks;
    private static Vec3 lockedVel = Vec3.ZERO;
    private static double tickStartY;
    private static double fallTrack = EDGE_REACH;
    private static double dropTrack = 1.9;

    private GrimResyncEngine() {
    }

    public static void updateConfig(Source source, double speed, boolean hover, boolean autoJump, boolean tower,
                                    Runnable disableOwner) {
        if (source == null) return;

        Config nextConfig = new Config(speed, hover, autoJump, tower, disableOwner);
        configs.put(source, nextConfig);

        if (!warnedSources.contains(source) && mc.player != null) {
            warnedSources.add(source);
            warnVersion(source);
        }

        Source nextSource = pickActiveSource();
        if (nextSource != activeSource) {
            reset(false);
            pilot = null;
            activeSource = nextSource;
            config = nextSource == null ? null : configs.get(nextSource);
        } else if (nextSource != null) {
            config = configs.get(nextSource);
        }
    }

    public static void clearConfig(Source source) {
        if (source == null || configs.remove(source) == null) return;

        Source nextSource = pickActiveSource();
        if (nextSource != activeSource) {
            reset(false);
            pilot = null;
            activeSource = nextSource;
            config = nextSource == null ? null : configs.get(nextSource);
        } else if (nextSource != null) {
            config = configs.get(nextSource);
        }
    }

    public static boolean isActive(Source source) {
        return source != null && activeSource == source && config != null;
    }

    private static Source pickActiveSource() {
        if (configs.containsKey(Source.FLY)) return Source.FLY;
        if (configs.containsKey(Source.SPEED)) return Source.SPEED;
        if (configs.containsKey(Source.SCAFFOLD)) return Source.SCAFFOLD;
        return null;
    }

    public static void onTickBegin() {
        Config cfg = config;
        if (cfg == null) {
            if (tickActive || !heldPackets.isEmpty()) reset(false);
            return;
        }
        if (mc.player == null || mc.level == null) {
            reset(true);
            pilot = null;
            return;
        }

        tryFlushAck(mc.player);
        stepBegin(mc.player);
    }

    public static void onTickEnd() {
        if (pilot == null || !tickActive || mc.player != pilot) return;
        stepEnd(pilot);
    }

    public static void applyInputOverride(LocalPlayer player) {
        if (player == null) return;
        if (config == null || player != pilot || !tickActive) {
            restoreInputIfNeeded(player);
            return;
        }

        Input base = player.input == null ? Input.EMPTY : player.input.keyPresses;
        if (base == null) base = Input.EMPTY;
        Input keys = new Input(
                base.forward(),
                base.backward(),
                base.left(),
                base.right(),
                sendJump || sendGlide,
                sendSneak,
                base.sprint()
        );
        InputUtil.applyInput(player.input, keys);
        inputOverridden = true;
    }

    /**
     * Called at the head of Player.travel for the local player.
     *
     * @return true when the vanilla travel/movement step must be skipped this tick
     */
    public static boolean onTravel(LocalPlayer player) {
        if (config == null || player == null || player != pilot || !tickActive) return false;

        if (phase == Phase.INJECTING) {
            return true;
        }
        if (phase == Phase.RECOVERING) return true;

        if (phase == Phase.COMMITTING && probe != null) {
            Vec3 cur = player.getDeltaMovement();
            Vec3 next = switch (probe.intent()) {
                case HOVER -> new Vec3(cur.x, cur.horizontalDistance() > 0.001 ? 0.000009 : 0.0006, cur.z);
                case BOOST -> solveBoost(player, cur, probe);
                case INIT, BRAKE -> cur;
            };
            player.setDeltaMovement(next);
            if (probe.intent() == Intent.BRAKE) player.setOnGround(true);
            else if (probe.intent() == Intent.BOOST) player.setOnGround(false);
        }
        return false;
    }

    /**
     * Called at the end of LocalPlayer.sendChanges(), after the vanilla movement/input
     * packets for this tick were already sent (or suppressed by onMotionEvent).
     * Every silent packet of the grimsync injection (START_FALL_FLYING + spoofed Pos)
     * is emitted here so no entity-action packet can follow the tick's movement packet,
     * which is exactly what Grim's Post check flags.
     */
    public static void afterSendChanges(LocalPlayer p) {
        if (p == null || p != pilot || !tickActive) return;
        if (phase != Phase.INJECTING) return;

        if (sendGlide && !glideSent) {
            glideSent = true;
            if (p.connection != null) {
                PacketUtil.sendPacketAsSilent(new ServerboundPlayerCommandPacket(p,
                        ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
            }
        }
        if (currentStep != null && !stepPacketSent) {
            stepPacketSent = true;
            sendStepPacket(p, currentStep);
        }
    }

    public static void onMotionEvent(MotionEvent event) {
        if (event == null || config == null || pilot == null || mc.player != pilot) return;

        if (phase == Phase.INJECTING || phase == Phase.RECOVERING) {
            event.cancel();
            return;
        }
        if (forcePos) {
            event.forcePosition = true;
            forcePos = false;
        }
    }

    public static boolean canCaptureInbound() {
        return config != null && mc.player != null && mc.getConnection() != null;
    }

    public static boolean captureInbound(Packet<?> packet) {
        if (packet == null || !canCaptureInbound()) return false;
        if (replaying || pilot != mc.player || (!tickActive && phase == Phase.IDLE)) return false;
        return captureInboundPacket(packet);
    }

    private static boolean captureInboundPacket(Packet<?> pkt) {
        if (pkt instanceof ClientboundPlayerPositionPacket pos && mc.player != null) {
            if (pos.id() >= 0) {
                if (!replaying && !heldPackets.isEmpty()) replayInbound(mc.player);
                clearPhase();
                return false;
            }
            Vec3 abs = PositionMoveRotation
                    .calculateAbsolute(PositionMoveRotation.of(mc.player), pos.change(), pos.relatives())
                    .position();
            if (phase != Phase.RECOVERING
                    && (phase != Phase.INJECTING || abs.distanceToSqr(pilot.position()) > 1.0E-8)) {
                if (!replaying && !heldPackets.isEmpty()) replayInbound(pilot);
                clearPhase();
                phase = Phase.RECOVERING;
                recoveryTicks = 5;
            }
            gotSetback = true;
            ackPings = 0;
            return heldPackets.offer(pos);
        }

        boolean hold = phase == Phase.INJECTING || phase == Phase.RECOVERING;
        if (pkt instanceof ClientboundSetEntityMotionPacket vel && mc.player != null && vel.id() == mc.player.getId()) {
            if (!hold) {
                externalPush = true;
                return false;
            }
            gotVelocity = gotSetback;
            return heldPackets.offer(vel);
        }

        if (pkt instanceof ClientboundPingPacket ping && hold) {
            ackPings++;
            return heldPackets.offer(ping);
        }
        return false;
    }

    private static void tryFlushAck(LocalPlayer p) {
        boolean ready = gotSetback && ackPings >= 1;
        if (phase == Phase.RECOVERING && (ready || --recoveryTicks <= 0)) {
            recoveryTicks = 0;
            replayInbound(p);
            forcePos = true;
            phase = Phase.IDLE;
        } else if (phase == Phase.INJECTING && probe != null && probe.steps().isEmpty() && ready) {
            replayInbound(p);
            phase = Phase.COMMITTING;
        }
    }

    private static void stepBegin(LocalPlayer p) {
        if (p != pilot) {
            pilot = p;
            reset(true);
        }
        tickActive = false;
        currentStep = null;
        stepPacketSent = false;
        glideSent = false;
        sendGlide = sendJump = sendSneak = false;

        Config cfg = config;
        if (cfg == null) return;

        if (phase == Phase.RECOVERING) {
            lockedVel = p.getDeltaMovement();
            tickActive = true;
            return;
        }

        Options o = mc.options;
        Input keys = new Input(o.keyUp.isDown(), o.keyDown.isDown(), o.keyLeft.isDown(), o.keyRight.isDown(),
                o.keyJump.isDown(), o.keyShift.isDown(), o.keySprint.isDown());
        if (!canRun(p, keys) && phase == Phase.IDLE) {
            jumpCooldown = true;
            fallTrack = EDGE_REACH;
            dropTrack = 1.9;
            externalPush = false;
            restoreInputIfNeeded(p);
            return;
        }

        lockedVel = p.getDeltaMovement();
        tickStartY = p.getY();
        tickActive = true;

        if (phase == Phase.INJECTING && probe != null) {
            if (!probe.steps().isEmpty()) currentStep = probe.steps().poll();
            else if (!(gotSetback && ackPings >= 1)) waitTicks++;
            sendSneak = probe.intent() == Intent.BOOST;
            if (waitTicks > MAX_WAIT_TICKS) {
                replayInbound(p);
                Runnable disable = cfg.disableOwner();
                reset(true);
                if (disable != null) disable.run();
                return;
            }
        } else if (phase == Phase.IDLE) {
            Probe next = selectProbe(p, keys);
            if (next != null) {
                probe = next;
                phase = Phase.INJECTING;
                sendGlide = true;
                waitTicks = 0;
                currentStep = probe.steps().poll();
            }
        }
        jumpCooldown = sendJump || sendGlide;
    }

    private static void stepEnd(LocalPlayer p) {
        if (p != pilot) return;
        if (phase == Phase.INJECTING || phase == Phase.RECOVERING) {
            p.setDeltaMovement(lockedVel);
            p.noJumpDelay = 0;
            tickActive = false;
            restoreInputIfNeeded(p);
            return;
        }
        if (!tickActive) return;

        double dy = p.getY() - tickStartY;
        if (phase == Phase.COMMITTING && probe != null) {
            initialized = true;
            if (probe.intent() != Intent.INIT) fallTrack = probe.fallAfter();
            if (probe.intent() == Intent.HOVER) {
                p.setDeltaMovement(p.getDeltaMovement().subtract(0.0, dy * VERTICAL_DRAG, 0.0));
                boostNext = true;
            }
            probe = null;
            phase = Phase.IDLE;
        }
        externalPush = false;
        fallTrack += Math.max(0.0, -dy);
        dropTrack = dy > 0.0 ? 0.0 : dropTrack - dy;
        tickActive = false;
        restoreInputIfNeeded(p);
    }

    private static Probe selectProbe(LocalPlayer p, Input keys) {
        Config cfg = config;
        if (cfg == null) return null;

        double fwd = (keys.forward() ? 1.0 : 0.0) - (keys.backward() ? 1.0 : 0.0);
        double left = (keys.left() ? 1.0 : 0.0) - (keys.right() ? 1.0 : 0.0);
        boolean moving = fwd != 0.0 || left != 0.0;
        double dirX = 0.0, dirZ = 0.0;
        if (moving) {
            double sin = Mth.sin(p.getYRot() * Mth.DEG_TO_RAD), cos = Mth.cos(p.getYRot() * Mth.DEG_TO_RAD);
            Vec3 norm = new Vec3(left * cos - fwd * sin, 0.0, fwd * cos + left * sin).normalize();
            dirX = norm.x;
            dirZ = norm.z;
        }

        Vec3 vel = p.getDeltaMovement();
        double along = vel.x * dirX + vel.z * dirZ;
        double hSpeed = Math.hypot(vel.x, vel.z);
        double drift = Math.abs(vel.x * dirZ - vel.z * dirX);
        boolean towerMode = cfg.tower();
        if (p.onGround()) {
            fallTrack = dropTrack = 0.0;
            boolean straight = hSpeed <= 0.36 || (along > 0.0 && drift <= hSpeed * 0.2);
            sendJump = towerMode || keys.jump() || (cfg.autoJump() && !wearsElytra(p) && moving && straight);
            if (sendJump || (!moving && !towerMode) || (!straight && !towerMode)) return null;
        }

        boolean quiet = !externalPush && isCleanArea(p.level(), p.getDimensions(Pose.STANDING).makeBoundingBox(p.position())
                .expandTowards(vel.x, p.onGround() ? 0.0 : vel.y, vel.z));
        Vec3 reach = (jumpCooldown || !quiet) ? null : probeReach(p, vel, dirX, dirZ);
        if (reach == null || (!p.onGround() && reach.y > vel.y)) return null;

        if (!initialized) return new Probe(Intent.INIT, new ArrayDeque<>(), Vec3.ZERO, Vec3.ZERO, 0, 0, fallTrack);

        if (cfg.hover() && !p.onGround()) {
            if (moving && boostNext) {
                Probe boost = makeBoost(p, vel, reach, dirX, dirZ, along, cfg);
                if (boost != null) {
                    boostNext = false;
                    return boost;
                }
            }
            if (vel.y > -0.05) return null;
            Probe settle = makeHover(p);
            boostNext = settle != null;
            return settle;
        }

        if (dropTrack - vel.y > 1.9 && !p.onGround()) {
            Vec3 down = probeReach(p, new Vec3(0.0, -0.9, 0.0), 0.0, 0.0);
            if (down != null && down.y <= -0.9) return makeHover(p);
        }
        if (!p.onGround() && hSpeed > 0.36 && (!moving || along < 0.0 || drift > hSpeed * 0.45))
            return makeBrake(p, vel.y);
        return moving ? makeBoost(p, vel, reach, dirX, dirZ, along, cfg) : null;
    }

    private static Probe makeHover(LocalPlayer p) {
        BlockPos block = findBlock(p, 48, pos -> isStandable(p.level(), pos));
        if (block == null) return null;
        Vec3 g = new Vec3(block.getX() + 0.5, block.getY() + 1.0, block.getZ() + 0.5);
        ArrayDeque<Step> steps = new ArrayDeque<>(3);
        steps.add(new Step(g, true));
        steps.add(new Step(g.add(SHUFFLE, 0.0, 0.0), true));
        steps.add(new Step(null, false));
        return new Probe(Intent.HOVER, steps, Vec3.ZERO, Vec3.ZERO, 0, 0, 0.0);
    }

    private static Probe makeBrake(LocalPlayer p, double vy) {
        BlockPos block = vy < 0.12 ? findBlock(p, 48, pos -> isStandable(p.level(), pos)) : null;
        if (block == null) return null;
        ArrayDeque<Step> steps = new ArrayDeque<>(2);
        steps.add(new Step(new Vec3(block.getX() + 0.5, block.getY() + 1.0, block.getZ() + 0.5), false));
        steps.add(new Step(null, true));
        return new Probe(Intent.BRAKE, steps, Vec3.ZERO, Vec3.ZERO, 0, 0,
                fallTrack + Math.max(0.0, 0.021 - vy));
    }

    private static Probe makeBoost(LocalPlayer p, Vec3 vel, Vec3 reach, double dirX, double dirZ, double along,
                                   Config cfg) {
        boolean slides = p.onGround();
        double wanted = (cfg.speed() / 20.0)
                * (slides || cfg.hover() ? 4.0 : (4.0 + 3.0) / GLIDE_SUM);
        double target = Math.min(wanted, 8.0);
        if (along > target * (slides ? AIR_FRICTION : GLIDE_DECAY)) return null;

        double firstFall = vel.y - 0.021;
        double secondFall = (firstFall - p.getGravity()) * VERTICAL_DRAG;
        double fallen = slides ? 0.0 : fallTrack + Math.max(0.0, -firstFall);
        double height = Math.max(0.05, -secondFall + 0.02);
        if (fallen + height > EDGE_REACH) return null;

        double tx = dirX * target, tz = dirZ * target;
        double mx = tx - vel.x, mz = tz - vel.z;
        int sx = Math.abs(mx) < Math.abs(mz) * 0.2 ? 0 : (int) Math.signum(mx);
        int sz = Math.abs(mz) < Math.abs(mx) * 0.2 ? 0 : (int) Math.signum(mz);
        BlockPos edgeBlock = findLedgeBlock(p, sx, sz);
        if (edgeBlock == null && sx != 0 && sz != 0) {
            boolean xFirst = Math.abs(mx) > Math.abs(mz);
            edgeBlock = findLedgeBlock(p, xFirst ? sx : 0, xFirst ? 0 : sz);
            if (edgeBlock == null) {
                xFirst = !xFirst;
                edgeBlock = findLedgeBlock(p, xFirst ? sx : 0, xFirst ? 0 : sz);
            }
            sx = xFirst ? sx : 0;
            sz = xFirst ? 0 : sz;
        }
        if (edgeBlock == null) return null;

        double f = slides ? 0.6F * 0.91F : AIR_FRICTION;
        Vec3 room = new Vec3(
                Math.max(0.15, (reach.x * sx * f - 0.03) * f) * 0.97,
                0.0,
                Math.max(0.15, (reach.z * sz * f - 0.03) * f) * 0.97
        );
        Probe job = new Probe(Intent.BOOST, new ArrayDeque<>(2), new Vec3(tx, 0.0, tz), room, sx, sz,
                fallen + Math.max(0.0, -secondFall));
        if (solveBoost(p, vel, job).equals(vel)) return null;

        double ex = edgeBlock.getX() + 0.5 + sx * OVERHANG;
        double ey = edgeBlock.getY() + 1.0 + height;
        double ez = edgeBlock.getZ() + 0.5 + sz * OVERHANG;
        job.steps().add(new Step(new Vec3(ex, ey, ez), false));
        job.steps().add(new Step(new Vec3(ex - sx * SHUFFLE, ey, ez - sz * SHUFFLE), false));
        return job;
    }

    private static BlockPos findLedgeBlock(LocalPlayer p, int sx, int sz) {
        return (sx == 0 && sz == 0) ? null : findBlock(p, 48, pos -> isLedge(p, pos, sx, sz));
    }

    private static Vec3 solveBoost(LocalPlayer p, Vec3 vel, Probe job) {
        double dx = job.sx() * Math.clamp((job.velTarget().x - vel.x) * job.sx(), 0.0, job.room().x);
        double dz = job.sz() * Math.clamp((job.velTarget().z - vel.z) * job.sz(), 0.0, job.room().z);
        for (double part = 1.0; part > 0.1; part -= 0.25) {
            Vec3 cand = new Vec3(vel.x + dx * part, vel.y, vel.z + dz * part);
            Vec3 reached = probeReach(p, cand, cand.x, cand.z);
            if (reached != null
                    && (dx == 0.0 || Math.abs(reached.x - cand.x) < 1.0E-7)
                    && (dz == 0.0 || Math.abs(reached.z - cand.z) < 1.0E-7)) {
                return cand;
            }
        }
        return vel;
    }

    private static Vec3 probeReach(LocalPlayer p, Vec3 vel, double dx, double dz) {
        AABB box = p.getDimensions(Pose.STANDING).makeBoundingBox(p.position());
        Vec3 wanted = new Vec3(vel.x + dx * 0.13, vel.y, vel.z + dz * 0.13);
        if (p.level().getChunkSource().getChunkNow(
                SectionPos.blockToSectionCoord((int) Math.floor(box.getCenter().x + wanted.x)),
                SectionPos.blockToSectionCoord((int) Math.floor(box.getCenter().z + wanted.z))) == null) return null;

        Vec3 moved = Entity.collideBoundingBox(p, wanted, box, p.level(), List.of());
        boolean bx = Math.abs(moved.x - wanted.x) > 1.0E-7;
        boolean bz = Math.abs(moved.z - wanted.z) > 1.0E-7;
        if (bx || bz) {
            Vec3 raised = Entity.collideBoundingBox(p, new Vec3(wanted.x, 0.0, wanted.z),
                    box.move(0.0, p.maxUpStep(), 0.0), p.level(), List.of());
            if (raised.horizontalDistanceSqr() > moved.horizontalDistanceSqr() + 1.0E-7) return null;
        }
        return new Vec3(bx ? 0.0 : vel.x, moved.y, bz ? 0.0 : vel.z);
    }

    private static BlockPos findBlock(LocalPlayer p, int radius, Predicate<BlockPos> test) {
        BlockPos c = p.blockPosition();
        Level lvl = p.level();
        for (int r = 0; r <= radius; r++) {
            for (int i = -r; i <= (r == 0 ? 0 : r - 1); i++) {
                int[][] cols = r == 0 ? new int[][]{{0, 0}}
                        : new int[][]{{i, -r}, {r, i}, {-i, r}, {-r, -i}};
                for (int[] off : cols) {
                    int x = c.getX() + off[0], z = c.getZ() + off[1];
                    LevelChunk chunk = lvl.getChunkSource().getChunkNow(
                            SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
                    if (chunk == null) continue;
                    BlockPos top = new BlockPos(x,
                            chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
                    if (test.test(top)) return top;
                    if (r <= 10) {
                        for (int dy = 5; dy >= -10; dy--) {
                            BlockPos indoor = new BlockPos(x, c.getY() + dy, z);
                            if (test.test(indoor)) return indoor;
                        }
                    }
                }
            }
        }
        return null;
    }

    private static boolean isStandable(Level lvl, BlockPos pos) {
        AABB box = new AABB(pos.getX() + 0.2, pos.getY() + 1.0, pos.getZ() + 0.2,
                pos.getX() + 0.8, pos.getY() + 2.8, pos.getZ() + 0.8);
        return isPlainBlock(lvl, pos) && lvl.noBlockCollision(null, box) && isCleanArea(lvl, box);
    }

    private static boolean isLedge(LocalPlayer p, BlockPos pos, int sx, int sz) {
        Level lvl = p.level();
        if (!isPlainBlock(lvl, pos)) return false;
        if ((sx != 0 && !isAir(lvl, pos.offset(sx, 0, 0)))
                || (sz != 0 && !isAir(lvl, pos.offset(0, 0, sz)))) return false;

        double fx = pos.getX() + 0.5 + sx * OVERHANG;
        double fy = pos.getY() + 1.0;
        double fz = pos.getZ() + 0.5 + sz * OVERHANG;
        AABB box = new AABB(fx - 0.3, fy, fz - 0.3, fx + 0.3, fy + 1.8 + EDGE_REACH, fz + 0.3);
        if (!lvl.noBlockCollision(null, box) || !isCleanArea(lvl, box)) return false;

        AABB below = box.move(0.0, -p.maxUpStep(), 0.0);
        double fxFar = 0.05 + Math.clamp((fx - p.getX()) * sx, 0.0, 16.0);
        double fzFar = 0.05 + Math.clamp((fz - p.getZ()) * sz, 0.0, 16.0);
        return (sx == 0 || (lvl.noBlockCollision(null, below.move(sx * 0.05, 0.0, 0.0))
                && lvl.noBlockCollision(null, below.move(sx * fxFar, 0.0, 0.0))))
                && (sz == 0 || (lvl.noBlockCollision(null, below.move(0.0, 0.0, sz * 0.05))
                && lvl.noBlockCollision(null, below.move(0.0, 0.0, sz * fzFar))));
    }

    private static boolean isCleanArea(Level lvl, AABB box) {
        return lvl.getBlockStates(box.inflate(1.0)).allMatch(s -> {
            if (s.isAir()) return true;
            Block b = s.getBlock();
            return s.getFluidState().isEmpty() && !s.is(BlockTags.CLIMBABLE) && !(b instanceof BedBlock)
                    && b.getFriction() == 0.6F && b.getSpeedFactor() == 1.0F
                    && b != Blocks.COBWEB && b != Blocks.SWEET_BERRY_BUSH && b != Blocks.POWDER_SNOW;
        });
    }

    private static boolean isPlainBlock(Level lvl, BlockPos pos) {
        LevelChunk c = lvl.getChunkSource().getChunkNow(
                SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        if (c == null) return false;
        BlockState s = c.getBlockState(pos);
        return s.isCollisionShapeFullBlock(lvl, pos) && s.getBlock().getFriction() == 0.6F
                && s.getBlock().getSpeedFactor() == 1.0F && c.getBlockState(pos.above()).isAir();
    }

    private static boolean isAir(Level lvl, BlockPos pos) {
        LevelChunk c = lvl.getChunkSource().getChunkNow(
                SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        return c == null || c.getBlockState(pos).isAir();
    }

    private static void sendStepPacket(LocalPlayer p, Step step) {
        if (step == null) return;
        Packet<?> packet;
        if (step.pos() != null) {
            packet = new ServerboundMovePlayerPacket.Pos(step.pos().x, step.pos().y, step.pos().z,
                    step.onGround(), false);
        } else {
            packet = new ServerboundMovePlayerPacket.StatusOnly(step.onGround(), false);
        }
        PacketUtil.sendPacketAsSilent(packet);
    }

    private static void replayInbound(LocalPlayer p) {
        if (p == null) {
            heldPackets.clear();
            gotSetback = gotVelocity = false;
            ackPings = 0;
            return;
        }
        LocalPlayerAccessor accessor = (LocalPlayerAccessor) p;
        float yaw = p.getYRot();
        float pitch = p.getXRot();
        p.setYRot(accessor.krs$getYRotLast());
        p.setXRot(accessor.krs$getXRotLast());
        replaying = true;
        try {
            while (!heldPackets.isEmpty()) {
                Packet<?> packet = heldPackets.poll();
                if (packet != null) PacketUtil.handlePacket(packet);
            }
        } finally {
            replaying = false;
            heldPackets.clear();
            gotSetback = gotVelocity = false;
            ackPings = 0;
            p.setYRot(yaw);
            p.setXRot(pitch);
        }
    }

    private static void clearPhase() {
        heldPackets.clear();
        gotSetback = gotVelocity = false;
        ackPings = 0;
        phase = Phase.IDLE;
        probe = null;
        currentStep = null;
        tickActive = forcePos = false;
        recoveryTicks = 0;
        stepPacketSent = false;
        glideSent = false;
    }

    private static void reset(boolean dropInbound) {
        if (!dropInbound && !replaying && pilot != null && !heldPackets.isEmpty()) {
            replayInbound(pilot);
        }
        clearPhase();
        initialized = boostNext = externalPush = false;
        fallTrack = EDGE_REACH;
        dropTrack = 1.9;
        waitTicks = 0;
        restoreInputIfNeeded(pilot);
    }

    private static void restoreInputIfNeeded(LocalPlayer p) {
        if (!inputOverridden) return;
        inputOverridden = false;
        if (p == null || p.input == null) return;
        Options o = mc.options;
        if (o == null) return;
        Input physical = new Input(
                o.keyUp.isDown(),
                o.keyDown.isDown(),
                o.keyLeft.isDown(),
                o.keyRight.isDown(),
                o.keyJump.isDown(),
                o.keyShift.isDown(),
                o.keySprint.isDown()
        );
        InputUtil.applyInput(p.input, physical);
    }

    private static boolean canRun(LocalPlayer p, Input k) {
        Config cfg = config;
        if (cfg == null) return false;
        if (cfg.tower()) {
            return mc.gui.screen() == null && p.isAlive() && p.connection != null && p.connection.hasClientLoaded()
                    && !p.isPassenger() && !p.isSleeping() && !p.isSpectator()
                    && !p.getAbilities().flying && !p.isFallFlying() && !p.isInWater() && !p.isInLava()
                    && !p.onClimbable();
        }
        return mc.gui.screen() == null && p.isAlive() && p.connection != null && p.connection.hasClientLoaded()
                && !p.isPassenger() && !p.isSleeping() && !p.isSpectator() && !p.getAbilities().mayfly
                && !p.getAbilities().flying && !p.isFallFlying() && !p.isInWater() && !p.isInLava()
                && !p.onClimbable() && !k.shift() && (p.onGround() || !wearsElytra(p));
    }

    private static boolean wearsElytra(LocalPlayer p) {
        return EquipmentSlot.VALUES.stream().anyMatch(slot -> LivingEntity.canGlideUsing(p.getItemBySlot(slot), slot));
    }

    private static void warnVersion(Source source) {
        String version = detectedTargetVersionName();
        boolean v18 = is18Version(version);
        String message;
        if (v18) {
            message = source.displayName
                    + ": 1.8 target version detected. This mode uses the setback-window and "
                    + "SneakingEstimator exploit in old/unpatched GrimAC builds. It will not work on "
                    + "current GrimAC versions because the exploit was patched (after PR #3173).";
        } else {
            String shown = version == null ? "unknown" : version;
            message = source.displayName
                    + ": Non-1.8 target version detected (" + shown + "). This mode only works on "
                    + "old/unpatched GrimAC builds and is blocked on current GrimAC versions.";
        }
        ChatUtil.printModifiedChat(Component.literal("[Grim Resync] ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(message).withStyle(ChatFormatting.YELLOW)));
    }

    private static String detectedTargetVersionName() {
        try {
            Class<?> viaFabricPlus = Class.forName("com.viaversion.viafabricplus.ViaFabricPlus");
            Object api = viaFabricPlus.getMethod("api").invoke(null);
            if (api == null) return null;
            Object translation = api.getClass().getMethod("protocolTranslation").invoke(api);
            if (translation == null) return null;

            Object version = null;
            Connection connection = mc.getConnection() == null ? null : mc.getConnection().getConnection();
            if (connection != null) {
                try {
                    version = translation.getClass().getMethod("targetVersion", Connection.class)
                            .invoke(translation, connection);
                } catch (ReflectiveOperationException ignored) {
                }
            }
            if (version == null) {
                version = translation.getClass().getMethod("targetVersion").invoke(translation);
            }
            if (version == null) return null;
            return String.valueOf(version.getClass().getMethod("getName").invoke(version));
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return null;
        }
    }

    private static boolean is18Version(String version) {
        if (version == null) return false;
        String normalized = version.trim();
        return normalized.equals("1.8") || normalized.startsWith("1.8.") || normalized.startsWith("1.8-")
                || normalized.startsWith("1.8 ");
    }
}
