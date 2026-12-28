package gg.llwvm.mixin;

import gg.llwvm.gui.AltManagerScreen;
import gg.llwvm.gui.LlwvmLogo;
import gg.llwvm.gui.ProxyManagerScreen;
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

/** NanoVG Alt Manager and Proxy Manager buttons at the top-left of the title screen. */
@Mixin(TitleScreen.class)
public class TitleScreenMixin {
    private static final float BX = 16f;
    private static final float BY = 16f;
    private static final float BW = 144f;
    private static final float BH = 40f;
    private static final float PX = BX + BW + 10f;
    private static final float PW = 156f;

    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("TAIL"))
    private void llwvm$renderAltButton(GuiGraphicsExtractor extractor, CallbackInfo ci) {
        if (Client.nanoVgManager != null) Client.nanoVgManager.load(TitleScreenMixin::renderButton);
    }

    private static void renderButton(NVGU vg) {
        panel(vg, BX, BY, BW, BH);
        WsaTheme.text(vg, "ALT MANAGER", BX + 12f, BY + 29f,
                new java.awt.Color(0x9A, 0x9A, 0x96), 210, 9f, true, Alignment.LEFT_MIDDLE);
        LlwvmLogo.wordmark(vg, BX + 12f, BY + 14f, 13f, LlwvmLogo.TEXT);

        panel(vg, PX, BY, PW, BH);
        WsaTheme.text(vg, "SOCKS5 / SOCKS4 / HTTP", PX + 12f, BY + 29f,
                new java.awt.Color(0x9A, 0x9A, 0x96), 210, 8.5f, true, Alignment.LEFT_MIDDLE);
        vg.text("\ue80b", PX + 12f, BY + 14f, new java.awt.Color(0xA9, 0x8A, 0x56, 235),
                NVGFonts.ICON.getIdentifier(), 13f, Alignment.LEFT_MIDDLE);
        WsaTheme.text(vg, "PROXY MANAGER", PX + 32f, BY + 15f,
                new java.awt.Color(0xEB, 0xEB, 0xE8), 235, 12f, true, Alignment.LEFT_MIDDLE);
    }

    private static void panel(NVGU vg, float x, float y, float w, float h) {
        vg.roundedRectangle(x, y, w, h, 3f, new java.awt.Color(0x19, 0x1A, 0x1C, 235));
        vg.roundedRectangleBorder(x, y, w, h, 3f, 1f,
                new java.awt.Color(0x2E, 0x2E, 0x30, 245), org.nvgu.util.Border.INSIDE);
    }

    @Inject(method = "mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z",
            at = @At("HEAD"), cancellable = true)
    private void llwvm$clickAltButton(MouseButtonEvent event, boolean doubled,
                                      CallbackInfoReturnable<Boolean> cir) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
        if (my >= BY && my <= BY + BH) {
            if (mx >= BX && mx <= BX + BW) {
                Minecraft.getInstance().gui.setScreen(new AltManagerScreen());
                cir.setReturnValue(true);
            } else if (mx >= PX && mx <= PX + PW) {
                Minecraft.getInstance().gui.setScreen(new ProxyManagerScreen());
                cir.setReturnValue(true);
            }
        }
    }
}
