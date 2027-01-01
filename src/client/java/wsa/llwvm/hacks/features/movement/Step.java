package wsa.llwvm.hacks.features.movement;

import wsa.llwvm.events.features.UpdateEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.hacks.features.movement.fly.FlyModule;
import wsa.llwvm.hacks.features.movement.speed.SpeedModule;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.packet.PacketUtil;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.IntValue;
import wsa.llwvm.utils.value.ListValue;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.Locale;

public class Step extends Module {
    public Step() {
        super("Step", ModuleCategory.Movement, Keys.KEY_UNKNOWN, false, true);
    }

    @Setting
    private static final ListValue mode = new ListValue(
            "Mode",
            new String[]{"Vanilla", "NCP", "Hypixel"},
            "Vanilla"
    );
    @Setting
    private static final BooleanValue disableWhenSpeed = new BooleanValue("Disable when Speed", true);
    @Setting
    private static final FloatValue height = new FloatValue(
            "Height",
            2f,
            1f,
            10f,
            () -> !mode.get().equalsIgnoreCase("hypixel")
    );
    @Setting
    private static final IntValue delay = new IntValue(
            "Delay",
            1,
            1,
            10
    );

    private static final double[] NCP_JUMP_ARC = {0.41999998688698, 0.7531999805212, 1.00133597911214, 1.16610926093821, 1.24918707874468};
    private static final double[] NCP_ONE_HALF_BLOCK = {0.41999998688698, 0.7531999805212, 1.00133597911214, 1.16610926093821, 1.24918707874468, 1.1707870772188};
    private static final double[] NCP_TWO_BLOCK = {0.425, 0.821, 0.699, 0.599, 1.022, 1.372, 1.652, 1.869};
    private static final double[] HYPIXEL_OFFSETS = {0.41999998688698, 0.7531999805212, 1.001335997911214, 1.16610926093821, 1.24918707874468, 1.093955074228084};
    private static final double NCP_MAX_HEIGHT = 2.0;
    private static final double NCP_EPSILON = 1.0E-4;
    private static final double NCP_JUMP_MOTION = 0.41999998688698;
    private static final double NCP_GRAVITY = 0.08;
    private static final double NCP_DRAG = 0.9800000190734863;
    private static final double VANILLA_STEP_HEIGHT = 0.6;
    private static final double GROUND_CHECK_DEPTH = 0.01;

    private static int cooldownTicks = 0;

    private static boolean shouldStep() {
        return ModuleManager.getModuleState(Step.class)
                && mc.player != null
                && !mc.player.isShiftKeyDown()
                && mc.player.onGround()
                && !mc.player.onClimbable()
                && cooldownTicks <= 0
                && !ModuleManager.getModuleState(FlyModule.class)
                && (!disableWhenSpeed.get() || !ModuleManager.getModuleState(SpeedModule.class));
    }

    /**
     * Keeps the hook side-effect free so every maxUpStep() call inside a single
     * collide pass observes the same value.
     */
    public static float hookStepHeight(float original, LivingEntity entity) {
        if (!(entity instanceof LocalPlayer) || mc.player == null || !shouldStep())
            return original;
        return switch (mode.get().toLowerCase(Locale.ROOT)) {
            case "ncp" -> (float) Math.min(height.get(), NCP_MAX_HEIGHT);
            case "hypixel" -> 1.0f;
            default -> height.get();
        };
    }

    public static Vec3 handleCollide(LocalPlayer player, Vec3 movement, Vec3 result) {
        double stepHeight = result.y;
        if (stepHeight <= VANILLA_STEP_HEIGHT + NCP_EPSILON || stepHeight <= movement.y + NCP_EPSILON)
            return result;
        if (!hasGroundBelow(player, result))
            return result;
        if (!shouldStep())
            return result;
        String currentMode = mode.get().toLowerCase(Locale.ROOT);
        if (!currentMode.equals("vanilla")) {
            double[] offsets = switch (currentMode) {
                case "ncp" -> stepHeight > NCP_MAX_HEIGHT + NCP_EPSILON ? null : ncpOffsets(stepHeight);
                case "hypixel" -> HYPIXEL_OFFSETS;
                default -> null;
            };
            if (offsets != null && offsets.length > 0 && isPathClear(player, offsets))
                sendBypassPackets(player, offsets);
        }
        cooldownTicks = Math.max(1, delay.get());
        return result;
    }

    private static boolean hasGroundBelow(LocalPlayer player, Vec3 result) {
        AABB stepped = player.getBoundingBox().move(result);
        return !player.level().noCollision(player, stepped.move(0.0, -GROUND_CHECK_DEPTH, 0.0));
    }

    private static void sendBypassPackets(LocalPlayer player, double[] offsets) {
        Vec3 pos = player.position();
        boolean horizontalCollision = player.horizontalCollision;
        for (double offset : offsets)
            PacketUtil.sendPacket(new ServerboundMovePlayerPacket.Pos(
                    pos.x, pos.y + offset, pos.z, false, horizontalCollision));
    }

    private static boolean isPathClear(LocalPlayer player, double[] offsets) {
        AABB box = player.getBoundingBox();
        for (double offset : offsets) {
            if (!player.level().noCollision(player, box.move(0.0, offset, 0.0)))
                return false;
        }
        return true;
    }

    private static double[] ncpJumpOffsets(double stepHeight) {
        double[] offsets = new double[20];
        int count = 0;
        double y = 0.0;
        double motion = NCP_JUMP_MOTION;
        boolean falling = false;
        for (int tick = 0; tick < 20; tick++) {
            double next = y + motion;
            if (next < y)
                falling = true;
            if (!falling && next >= stepHeight - NCP_EPSILON && next <= stepHeight + 0.01D)
                return Arrays.copyOf(offsets, count);
            if (falling && next <= stepHeight + NCP_EPSILON)
                return y > stepHeight ? Arrays.copyOf(offsets, count) : null;
            if (count < offsets.length)
                offsets[count++] = next;
            y = next;
            motion = (motion - NCP_GRAVITY) * NCP_DRAG;
        }
        return null;
    }

    private static double[] ncpOffsets(double stepHeight) {
        double[] table;
        if (stepHeight <= NCP_JUMP_ARC[NCP_JUMP_ARC.length - 1] + NCP_EPSILON)
            return ncpJumpOffsets(stepHeight);
        else if (stepHeight <= 1.5 + NCP_EPSILON)
            table = NCP_ONE_HALF_BLOCK;
        else
            table = NCP_TWO_BLOCK;
        int count = 0;
        while (count < table.length && table[count] < stepHeight - NCP_EPSILON)
            count++;
        return Arrays.copyOf(table, count);
    }

    @Override
    public void onDisable() {
        cooldownTicks = 0;
    }

    @Override
    public void onEnable() {
        cooldownTicks = 0;
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        if (cooldownTicks > 0)
            cooldownTicks--;
    }
}
