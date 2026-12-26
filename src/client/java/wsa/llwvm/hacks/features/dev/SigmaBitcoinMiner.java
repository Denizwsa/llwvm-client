package wsa.llwvm.hacks.features.dev;

import wsa.llwvm.utils.entity.PlayerUtil;


import wsa.llwvm.events.features.MotionEvent;
import wsa.llwvm.events.features.TickEvent;
import wsa.llwvm.events.features.UpdateEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import wsa.llwvm.utils.input.Keys;

public class SigmaBitcoinMiner extends Module {

    public SigmaBitcoinMiner() {
        super("Sigma Bitcoin Miner", ModuleCategory.Dev, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public void onDisable() {
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onUpdate(UpdateEvent event) {
    }

    @Override
    public void onMotion(MotionEvent event) {
        if (mc.player == null) return;
    }

    @Override
    public void onTick(TickEvent event) {
        /*if (mc.player == null || mc.level == null) return;

        HitResult ray = mc.player.pick(5.0D, 0.0F, false);
        if (ray.getType() != HitResult.Type.BLOCK) return;

        BlockHitResult blockHit = (BlockHitResult) ray;
        BlockPos pos = blockHit.getBlockPos();
        Direction side = blockHit.getDirection();

        MultiPlayerGameMode interactionManager = mc.gameMode;
        if (interactionManager == null) return;

        interactionManager.continueDestroyBlock(pos, side);
        PlayerUtil.INSTANCE.swingHand(InteractionHand.MAIN_HAND);*/
    }
}
