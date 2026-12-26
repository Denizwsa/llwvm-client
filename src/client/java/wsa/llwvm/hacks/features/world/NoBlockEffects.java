package wsa.llwvm.hacks.features.world;

import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.utils.input.Keys;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.block.Blocks;

public class NoBlockEffects extends Module {

    public NoBlockEffects() {
        super("No Block Effects", ModuleCategory.World, Keys.KEY_UNKNOWN, false, true);
    }

    public static boolean shouldIgnore(Object entity) {
        return entity instanceof LocalPlayer && ModuleManager.getModuleState(NoBlockEffects.class);
    }

    public static float normalFriction() {
        return Blocks.STONE.getFriction();
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onDisable() {
    }
}
