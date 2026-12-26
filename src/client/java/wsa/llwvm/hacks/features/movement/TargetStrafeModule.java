package wsa.llwvm.hacks.features.movement;

import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.hacks.features.combat.KillAura;
import wsa.llwvm.hacks.features.movement.fly.FlyModule;
import wsa.llwvm.hacks.features.movement.speed.SpeedModule;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.move.MovementUtil;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.FloatValue;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/**
 * Target Strafe, ported from the 1.21.11 Wsamiaw client: orbits the KillAura
 * target at a configurable distance, flips direction on collisions or manual
 * A/D input, and refuses unsafe spots (walls, drops, lava/fire/cactus).
 * While this module is enabled it takes over from the built-in Krs strafe.
 */
public class TargetStrafeModule extends Module {

    @Setting
    private final FloatValue distance = new FloatValue("Distance", 1.5f, 0.5f, 5f, "m");

    @Setting
    private final BooleanValue holdSpace = new BooleanValue("Hold Space", true);

    @Setting
    private final BooleanValue behind = new BooleanValue("Behind", false);

    private static TargetStrafeModule instance;

    private int direction = 1;
    private long lastSwitch;
    private float radius;
    private static float plannedYaw;
    private static long lastPlanNanos;

    public TargetStrafeModule() {
        super("Target Strafe", ModuleCategory.Movement, Keys.KEY_UNKNOWN, false, true);
        instance = this;
    }

    @Override
    public String description() {
        return "Circles around your target";
    }

    @Override
    public void onEnable() {
        this.direction = 1;
        this.radius = 0f;
    }

    @Override
    public void onDisable() {
    }

    // ------------------------------------------------------- integration

    /** True while this port owns the strafe (Krs's own hook then backs off). */
    public static boolean active() {
        TargetStrafeModule module = instance;
        if (module == null || !module.tempEnabled || mc.player == null || mc.level == null) {
            return false;
        }
        if (!(KillAura.closestEntity instanceof LivingEntity target) || target.isDeadOrDying()) {
            return false;
        }
        if (module.holdSpace.value && !mc.options.keyJump.isDown()) {
            return false;
        }
        return ModuleManager.getModuleState(SpeedModule.class) || ModuleManager.getModuleState(FlyModule.class);
    }

    public static float desiredYaw() {
        if (!active()) {
            return 0f;
        }
        LivingEntity target = (LivingEntity) KillAura.closestEntity;
        instance.plan(target, 0.28);
        lastPlanNanos = System.nanoTime();
        return plannedYaw;
    }

    /** Applies the orbit motion for this tick. */
    public static void steer(double speed) {
        if (!active()) {
            return;
        }
        LivingEntity target = (LivingEntity) KillAura.closestEntity;
        instance.plan(target, speed);
        lastPlanNanos = System.nanoTime();
        if (instance.radius > 0f && !Float.isNaN(plannedYaw)) {
            MovementUtil.setSpeed(speed, plannedYaw);
        } else {
            MovementUtil.stopMoving();
        }
    }

    public static boolean recentlyPlanned() {
        return System.nanoTime() - lastPlanNanos < 500_000_000L;
    }

    // ----------------------------------------------------------- planning

    private void plan(LivingEntity entity, double moveSpeed) {
        long now = System.currentTimeMillis();
        if (mc.options.keyLeft.isDown() && now - this.lastSwitch > 500L) {
            this.direction = -1;
            this.lastSwitch = now;
        } else if (mc.options.keyRight.isDown() && now - this.lastSwitch > 500L) {
            this.direction = 1;
            this.lastSwitch = now;
        }
        if (mc.player.horizontalCollision && now - this.lastSwitch > 250L) {
            this.direction = -this.direction;
            this.lastSwitch = now;
        }

        if (this.behind.value) {
            double bx = entity.getX() + Math.sin(Math.toRadians(entity.getYRot())) * 2.0;
            double bz = entity.getZ() - Math.cos(Math.toRadians(entity.getYRot())) * 2.0;
            if (this.isSafe(bx, bz)) {
                this.radius = 2.0f;
                plannedYaw = yawTo(bx, bz);
                return;
            }
        }

        float setting = this.distance.value;
        for (float r : new float[]{setting, Math.max(0.5f, setting * 0.75f), Math.max(0.5f, setting * 0.5f)}) {
            for (int attempt = 0; attempt < 2; attempt++) {
                int dir = attempt == 0 ? this.direction : -this.direction;
                double angle = Math.atan2(mc.player.getX() - entity.getX(), mc.player.getZ() - entity.getZ());
                double lookahead = Math.max(0.6, moveSpeed * 2.5);
                double next = angle + dir * Math.min(lookahead / r, Math.PI / 3.0);
                double px = entity.getX() + Math.sin(next) * r;
                double pz = entity.getZ() + Math.cos(next) * r;
                if (this.isSafe(px, pz)) {
                    if (dir != this.direction) {
                        this.direction = dir;
                        this.lastSwitch = now;
                    }
                    this.radius = r;
                    plannedYaw = yawTo(px, pz);
                    return;
                }
            }
        }

        this.radius = 0f;
        plannedYaw = Float.NaN;
    }

    private static float yawTo(double x, double z) {
        double dx = x - mc.player.getX();
        double dz = z - mc.player.getZ();
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    private boolean isSafe(double pointX, double pointZ) {
        double px = mc.player.getX();
        double py = mc.player.getY();
        double pz = mc.player.getZ();
        if (this.blocked(pointX - px, pointZ - pz) || this.blocked((pointX - px) / 2.0, (pointZ - pz) / 2.0)) {
            return false;
        }
        if (ModuleManager.getModuleState(FlyModule.class)) {
            return true;
        }
        double ground = this.groundBelow(pointX, py + 0.6, pointZ);
        if (Double.isNaN(ground)) {
            return false;
        }
        double here = this.groundBelow(px, py, pz);
        double reference = Double.isNaN(here) ? py : here;
        if (reference - ground > 3.5) {
            return false;
        }
        var block = mc.level.getBlockState(BlockPos.containing(pointX, ground - 0.5, pointZ)).getBlock();
        return block != Blocks.LAVA && block != Blocks.FIRE && block != Blocks.SOUL_FIRE && block != Blocks.CACTUS;
    }

    private boolean blocked(double dx, double dz) {
        AABB box = mc.player.getBoundingBox().move(dx, 0.0, dz);
        return !mc.level.noCollision(mc.player, box) && !mc.level.noCollision(mc.player, box.move(0.0, 0.6, 0.0));
    }

    private double groundBelow(double x, double y, double z) {
        BlockPos start = BlockPos.containing(x, y, z);
        for (int i = 0; i < 6; i++) {
            BlockPos pos = start.below(i);
            var state = mc.level.getBlockState(pos);
            if (!state.isAir() && !state.getCollisionShape(mc.level, pos).isEmpty()) {
                return pos.getY() + 1.0;
            }
        }
        return Double.NaN;
    }
}
