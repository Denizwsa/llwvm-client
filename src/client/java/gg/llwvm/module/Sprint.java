package gg.llwvm.module;

import com.mojang.blaze3d.platform.InputConstants;
import gg.llwvm.core.Module;
import gg.llwvm.core.Setting;
import gg.llwvm.core.event.Events;
import gg.llwvm.core.event.Subscribe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/** Key-driven sprint: vanilla still owns acceleration and sprint packets. */
public final class Sprint extends Module {
    private final Setting.Bool autoSprint = bool("Auto sprint", true);
    private final Setting.Number hitCutMs = num("Aura hit cut (ms)", 350.0, 0.0, 1000.0, 50.0);

    public Sprint() {
        super("Sprint", Category.MOVEMENT, 0);
        keybind.visible = false;
        setEnabled(true);
    }

    @Override protected void onEnable() {}

    @Override protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options != null) {
            boolean physical = InputConstants.isKeyDown(mc.options.keySprint.getDefaultKey().getValue());
            mc.options.keySprint.setDown(physical);
        }
    }

    @Subscribe(priority = 0)
    public void onPreTick(Events.PreTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.options == null) return;

        boolean want = autoSprint.get()
                && mc.gui.screen() == null
                && mc.options.keyUp.isDown()
                && !mc.options.keyShift.isDown()
                && !player.isPassenger()
                && !player.isSprinting();

        // Brief stand-down right after a KillAura hit, matching vanilla's sprint release.
        if (want && hitCutMs.get() > 0.0 && System.currentTimeMillis() - KillAura.lastHitTime() < hitCutMs.get()) {
            want = false;
        }
        mc.options.keySprint.setDown(want);
    }
}
