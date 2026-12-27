package gg.llwvm.mixin;

import gg.llwvm.gui.AltManagerScreen;
import gg.llwvm.gui.LlwvmLogo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonEvent;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wsa.llwvm.Client;
import wsa.llwvm.utils.nanovg.NVGFonts;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.WsaTheme;

/** Single NanoVG Alt Manager button at the top-left of the title screen. */
@Mixin(TitleScreen.class)
public class TitleScreenMixin {
    private static final float BX = 16f;
    private static final float BY = 16f;
    private static final float BW = 144f;
    private static final float BH = 40f;

    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("TAIL"))
    private void llwvm$renderAltButton(GuiGraphicsExtractor extractor, CallbackInfo ci) {
        if (Client.nanoVgManager != null) Client.nanoVgManager.load(TitleScreenMixin::renderButton);
    }

    private static void renderButton(NVGU vg) {
        vg.roundedRectangle(BX, BY, BW, BH, 3f, new java.awt.Color(0x19, 0x1A, 0x1C, 235));
        vg.roundedRectangleBorder(BX, BY, BW, BH, 3f, 1f,
                new java.awt.Color(0x2E, 0x2E, 0x30, 245), org.nvgu.util.Border.INSIDE);
        WsaTheme.text(vg, "ALT MANAGER", BX + 12f, BY + 29f,
                new java.awt.Color(0x9A, 0x9A, 0x96), 210, 9f, true, Alignment.LEFT_MIDDLE);
        LlwvmLogo.wordmark(vg, BX + 12f, BY + 14f, 13f, LlwvmLogo.TEXT);
    }

    @Inject(method = "mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z",
            at = @At("HEAD"), cancellable = true)
    private void llwvm$clickAltButton(MouseButtonEvent event, boolean doubled,
                                      CallbackInfoReturnable<Boolean> cir) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
        if (mx >= BX && mx <= BX + BW && my >= BY && my <= BY + BH) {
            Minecraft.getInstance().gui.setScreen(new AltManagerScreen());
            cir.setReturnValue(true);
        }
    }
}
