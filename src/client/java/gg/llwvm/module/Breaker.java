package gg.llwvm.module;

import gg.llwvm.core.Module;
import gg.llwvm.core.RotationManager;
import gg.llwvm.core.Setting;
import gg.llwvm.core.event.Events;
import gg.llwvm.core.event.Subscribe;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Bed / egg breaker with 1.21.11 settings and vanilla destroy pipeline. */
public final class Breaker extends Module {
    private final Setting.Mode mode = mode("Mode", "Normal", "Normal", "Hypixel", "Cubecraft Eggwars");
    private final Setting.Mode clickMode = mode("Click Mode", "Break", "Break", "Place");
    private final Setting.Mode block = mode("Block", "Bed", "Bed", "Egg");
    private final Setting.Number range = num("Range", 4.0, 1.0, 6.0, 0.5);
    private final Setting.Mode swingOrderMode = mode("Swing Order Mode", "Normal", "Normal", "Packet", "No Order");
    private final Setting.Bool autoWhitelist = bool("Auto Whitelist", false);
    private final Setting.Bool showBlockHighlight = bool("Block Highlight", true);

    private final Set<BlockPos> whitelist = new HashSet<>();
    private BlockPos target;
    private Direction face;
    private int breakTicks;

    public Breaker() {
        super("Breaker", Category.COMBAT, 0);
        keybind.visible = false;
    }

    @Override protected void onEnable() {
        whitelist.clear();
        if (autoWhitelist.get()) scanOwnBed();
    }

    @Override protected void onDisable() {
        target = null;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) Minecraft.getInstance().gameMode.stopDestroyBlock();
    }

    @Subscribe(priority = 20)
    public void onPreTick(Events.PreTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gui.screen() != null) return;

        if (autoWhitelist.get()) scanOwnBed();
        if (target != null && !isTargetBlock(mc, target)) {
            target = null;
            breakTicks = 0;
            mc.gameMode.stopDestroyBlock();
        }
        if (target == null) {
            target = findTarget(mc, player);
            breakTicks = 0;
            if (target == null) return;
        }

        Vec3 center = Vec3.atCenterOf(target);
        float[] rot = rotationTo(player, center);
        RotationManager.request(this, rot[0], rot[1], 20, true);

        face = Direction.UP;
        for (Direction d : Direction.values()) {
            if (mc.level.getBlockState(target.relative(d)).isAir()) {
                face = d.getOpposite();
                break;
            }
        }

        if (clickMode.get().equals("Break")) {
            if (breakTicks == 0) mc.gameMode.startDestroyBlock(target, face);
            else mc.gameMode.continueDestroyBlock(target, face);
        } else {
            Vec3 hitVec = center.add(new Vec3(face.getStepX(), face.getStepY(), face.getStepZ()).scale(0.5));
            mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(hitVec, face, target.relative(face.getOpposite()), false));
        }
        breakTicks++;
    }

    private boolean isTargetBlock(Minecraft mc, BlockPos pos) {
        var state = mc.level.getBlockState(pos);
        return block.get().equals("Bed")
                ? state.is(BlockTags.BEDS)
                : state.is(Blocks.DRAGON_EGG) || state.getBlock().toString().toLowerCase().contains("egg");
    }

    private BlockPos findTarget(Minecraft mc, LocalPlayer player) {
        int r = range.getInt();
        BlockPos base = player.blockPosition();
        double best = Double.MAX_VALUE;
        BlockPos found = null;
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    BlockPos pos = base.offset(dx, dy, dz);
                    if (whitelist.contains(pos) || !isTargetBlock(mc, pos)) continue;
                    double dist = Vec3.atCenterOf(pos).distanceToSqr(player.getEyePosition());
                    if (dist > r * r || dist >= best) continue;
                    best = dist;
                    found = pos;
                }
            }
        }
        return found;
    }

    private void scanOwnBed() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        BlockPos base = mc.player.blockPosition();
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                BlockPos pos = base.offset(dx, 0, dz);
                if (mc.level.getBlockState(pos).is(BlockTags.BEDS)) whitelist.add(pos);
            }
        }
    }

    private static float[] rotationTo(LocalPlayer player, Vec3 target) {
        double dx = target.x - player.getX();
        double dy = target.y - player.getEyeY();
        double dz = target.z - player.getZ();
        float yaw = (float) Mth.wrapDegrees(Math.toDegrees(Math.atan2(-dx, dz)));
        float pitch = (float) Mth.wrapDegrees(-Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
        return new float[]{yaw, pitch};
    }
}
