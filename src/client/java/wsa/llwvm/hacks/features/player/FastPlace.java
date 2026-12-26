package wsa.llwvm.hacks.features.player;

import wsa.llwvm.events.features.TickEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.utils.render.BlockHighlight;
import wsa.llwvm.utils.render.RenderColors;
import wsa.llwvm.utils.value.BooleanValue;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import wsa.llwvm.utils.input.Keys;

public class FastPlace extends Module {
    private final BlockHighlight blockHighlight = new BlockHighlight(RenderColors.AIR_PLACE).visibleWhen(() -> showBlockHighlight.get());

    @Setting
    private static final BooleanValue noPlaceCooldown = new BooleanValue("No Place Cooldown", false);

    @Setting
    private static final BooleanValue airPlace = new BooleanValue("Air Place", false);

    @Setting
    private static final BooleanValue showBlockHighlight = new BooleanValue("Block Highlight", false);

    public FastPlace() {
        super("Fast Place", ModuleCategory.Player, Keys.KEY_UNKNOWN, false, true);
    }

    public static boolean isNoPlaceCooldownActive() {
        return ModuleManager.getModuleState(FastPlace.class) && noPlaceCooldown.get();
    }

    public static HitResult createPlacementHit(HitResult original, LocalPlayer player) {
        if (!ModuleManager.getModuleState(FastPlace.class)
                || !airPlace.get()
                || original == null
                || original.getType() != HitResult.Type.MISS
                || !(original instanceof BlockHitResult miss)
                || player == null
                || !(player.getMainHandItem().getItem() instanceof BlockItem)
                && !(player.getOffhandItem().getItem() instanceof BlockItem)) {
            return original;
        }

        BlockPos target = BlockPos.containing(miss.getLocation());
        return new BlockHitResult(miss.getLocation(), miss.getDirection(), target, false);
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onDisable() {
        blockHighlight.release();
    }

    @Override
    public void onWorld(WorldEvent event) {
        blockHighlight.release();
    }

    @Override
    public void onTick(TickEvent event) {
        if (!airPlace.get() || mc.level == null || mc.gui.screen() != null) {
            blockHighlight.release();
            return;
        }

        HitResult placementHit = createPlacementHit(mc.hitResult, mc.player);
        if (placementHit == mc.hitResult || !(placementHit instanceof BlockHitResult blockHit)
                || !mc.level.getBlockState(blockHit.getBlockPos()).canBeReplaced()) {
            blockHighlight.release();
            return;
        }

        blockHighlight.setTarget(blockHit.getBlockPos());
    }
}
