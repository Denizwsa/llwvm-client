package gg.llwvm.mixin;

import gg.llwvm.gui.Hud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public class MouseHandlerMixin {
    @Inject(method = "onButton(JLnet/minecraft/client/input/MouseButtonInfo;I)V",
            at = @At("HEAD"), cancellable = true)
    private void llwvm$hudButton(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        boolean editor = Hud.isEditorActive();
        if (!editor && (mc.gui.screen() != null || !info.isMiddleMouse())) {
            if (action == 0) Hud.endDrag();
            return;
        }
        double mx = wsa.llwvm.utils.nanovg.NanoVGManager.toScaledMouseX(
                mc.mouseHandler.getScaledXPos(mc.getWindow()));
        double my = wsa.llwvm.utils.nanovg.NanoVGManager.toScaledMouseY(
                mc.mouseHandler.getScaledYPos(mc.getWindow()));
        if (action == 1) {
            Hud.beginDrag(mx, my);
            if (Hud.isDragging()) ci.cancel();
        } else if (action == 0) {
            if (Hud.isDragging()) ci.cancel();
            Hud.endDrag();
        }
    }

    @Inject(method = "onMove(JDDDD)V", at = @At("HEAD"))
    private void llwvm$hudMove(long window, double x, double y, double dx, double dy, CallbackInfo ci) {
        if (!Hud.isDragging()) return;
        Minecraft mc = Minecraft.getInstance();
        Hud.updateDrag(wsa.llwvm.utils.nanovg.NanoVGManager.toScaledMouseX(
                        mc.mouseHandler.getScaledXPos(mc.getWindow())),
                wsa.llwvm.utils.nanovg.NanoVGManager.toScaledMouseY(
                        mc.mouseHandler.getScaledYPos(mc.getWindow())));
    }
}
