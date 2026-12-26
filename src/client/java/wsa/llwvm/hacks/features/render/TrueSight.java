package wsa.llwvm.hacks.features.render;

import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.input.Keys;

public class TrueSight extends Module {

    @Setting
    public static final BooleanValue entities = new BooleanValue("Entities", false);

    @Setting
    public static final BooleanValue barriers = new BooleanValue("Barriers", true);

    public TrueSight() {
        super("True Sight", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onDisable() {
    }

    public static boolean requiresTrueSight(net.minecraft.world.entity.Entity entity) {
        if (!(entity instanceof net.minecraft.world.entity.LivingEntity livingEntity)) {
            return false;
        }

        return livingEntity.isInvisible();
    }
}
