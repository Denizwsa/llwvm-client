package wsa.llwvm.hacks.features.player;



import wsa.llwvm.events.features.MotionEvent;
import wsa.llwvm.events.features.RenderHudEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import com.mojang.blaze3d.platform.InputConstants;
import wsa.llwvm.utils.input.Keys;

public class SneakSpam extends Module {

    public SneakSpam() {
        super("Sneak Spam", ModuleCategory.Player, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public void onDisable() {
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onMotion(MotionEvent event) {
        if (mc.player == null || InputConstants.isKeyDown(InputConstants.getKey(mc.options.keyShift.saveString()).getValue())) return;

        mc.options.keyShift.setDown(!mc.options.keyShift.isDown());
    }
}
