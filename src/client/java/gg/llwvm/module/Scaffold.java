package gg.llwvm.module;

import gg.llwvm.LlwvmClient;
import gg.llwvm.core.Module;
import gg.llwvm.core.RotationManager;
import gg.llwvm.core.Setting;
import gg.llwvm.core.event.Events;
import gg.llwvm.core.event.Subscribe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** 1.21-style Scaffold: silent rotation, block placement, tower, expand, safewalk. */
public final class Scaffold extends Module {
    private final Setting.Mode mode = mode("Mode", "Normal", "Normal", "Telly");
    private final Setting.Bool tower = bool("Tower", true);
    private final Setting.Mode rotationMode = mode("Rotation mode", "Math", "Math", "Simple", "None");
    private final Setting.Number searchRange = num("Search range", 2.0, 0.0, 5.0, 1.0);
    private final Setting.Number expand = num("Expand", 0.0, 0.0, 6.0, 0.1);
    private final Setting.Bool safewalk = bool("Safewalk", false);
    private final Setting.Bool down = bool("Down", true);
    private final Setting.Bool sneak = bool("Sneak", false);
    private final Setting.Bool movementFix = bool("Movement fix", true);

    private BlockPos targetBlock;
    private Direction targetFace;
    private boolean placedThisTick;

    public Scaffold() {
        super("Scaffold", Category.MOVEMENT, 0);
    }

    @Override protected void onEnable() {
        targetBlock = null;
    }

    @Override protected void onDisable() {
        targetBlock = null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.options != null) mc.options.keyShift.setDown(false);
    }

    @Subscribe(priority = 50)
    public void onPreTick(Events.PreTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gui.screen() != null) {
            targetBlock = null;
            return;
        }
        placedThisTick = false;
        mc.options.keyShift.setDown(sneak.get());

        int range = searchRange.getInt();
        // Search forward from the player's feet for the first empty air position.
        float yaw = player.getYRot();
        Vec3 forward = new Vec3(-Mth.sin(yaw * Mth.PI / 180f), 0, Mth.cos(yaw * Mth.PI / 180f));
        for (int dist = 0; dist <= range; dist++) {
            for (int dy = (down.get() ? -1 : 0); dy <= 0; dy++) {
                BlockPos pos = BlockPos.containing(
                        player.getX() + forward.x * dist,
                        player.getY() - 1 + dy,
                        player.getZ() + forward.z * dist);
                if (mc.level.getBlockState(pos).isAir()
                        && hasSolidNeighbor(mc, pos)
                        && mc.level.getBlockState(pos.below()).isAir()) {
                    targetBlock = pos;
                    break;
                }
            }
            if (targetBlock != null) break;
        }
        if (targetBlock == null) return;

        // Choose a face facing the player (top preferred for normal bridging).
        Direction face = Direction.UP;
        if (!mc.level.getBlockState(targetBlock.below()).isSolid()) {
            face = findSolidFace(mc, targetBlock, player.position());
            if (face == null) return;
        }
        targetFace = face;

        // Silent rotation toward the placement face.
        if (!rotationMode.get().equals("None")) {
            Vec3 hitVec = Vec3.atCenterOf(targetBlock).add(new Vec3(face.getStepX(), face.getStepY(), face.getStepZ()).scale(0.5));
            float[] rot = rotationTo(player, hitVec);
            if (rotationMode.get().equals("Simple")) {
                rot[0] = yaw;
                rot[1] = 78.0F;
            }
            RotationManager.request(this, rot[0], rot[1], 100, movementFix.get());
        }

        // Tower: jump while holding space when the base is solid.
        if (tower.get() && mc.options.keyJump.isDown() && player.onGround()
                && mc.level.getBlockState(targetBlock.below()).isSolid()) {
            player.jumpFromGround();
        }

        // Safewalk: do not walk off the edge of placed blocks.
        if (safewalk.get() && player.onGround() && !mc.level.getBlockState(
                BlockPos.containing(player.getX() + forward.x, player.getY() - 1, player.getZ() + forward.z)).isSolid()) {
            mc.options.keyUp.setDown(false);
        }
    }

    @Subscribe(priority = 100)
    public void onPostTick(Events.PostTickEvent event) {
        if (targetBlock == null || targetFace == null || placedThisTick) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;

        int slot = findBlockSlot(player);
        if (slot < 0) return;
        if (player.getInventory().getSelectedSlot() != slot) {
            player.getInventory().setSelectedSlot(slot);
            mc.getConnection().send(new net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket(slot));
        }
        Vec3 hitVec = Vec3.atCenterOf(targetBlock)
                .add(new Vec3(targetFace.getStepX(), targetFace.getStepY(), targetFace.getStepZ()).scale(0.5));
        BlockHitResult hit = new BlockHitResult(hitVec, targetFace, targetBlock.relative(targetFace.getOpposite()), false);
        mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
        placedThisTick = true;
    }

    private static boolean hasSolidNeighbor(Minecraft mc, BlockPos pos) {
        for (Direction d : Direction.values()) {
            if (mc.level.getBlockState(pos.relative(d)).isSolid()) return true;
        }
        return false;
    }

    private static Direction findSolidFace(Minecraft mc, BlockPos pos, Vec3 from) {
        Direction best = null;
        double bestDist = Double.MAX_VALUE;
        for (Direction d : Direction.values()) {
            BlockPos neighbor = pos.relative(d.getOpposite());
            if (!mc.level.getBlockState(neighbor).isSolid()) continue;
            double dist = Vec3.atCenterOf(neighbor).distanceToSqr(from);
            if (dist < bestDist) {
                bestDist = dist;
                best = d;
            }
        }
        return best;
    }

    private static int findBlockSlot(LocalPlayer player) {
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).getItem() instanceof BlockItem) return i;
        }
        return -1;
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
