package gg.llwvm.mixin;

import gg.llwvm.gui.AltManagerScreen;
import gg.llwvm.gui.LlwvmLogo;
import gg.llwvm.gui.NotificationHistoryScreen;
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
    private static final float HX = PX + PW + 10f;
    private static final float HW = 36f;

    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("TAIL"))
    private void llwvm$renderAltButton(GuiGraphicsExtractor extractor, CallbackInfo ci) {
        if (wsa.llwvm.hacks.features.player.OpSec.isActive()) return;
        if (Client.nanoVgManager != null) Client.nanoVgManager.load(TitleScreenMixin::renderButton);
    }

    private static void renderButton(NVGU vg) {
        panel(vg, BX, BY, BW, BH);
        WsaTheme.text(vg, "ALT MANAGER", BX + 12f, BY + 29f,
                gg.llwvm.gui.Theme.muted(), 210, 9f, true, Alignment.LEFT_MIDDLE);
        LlwvmLogo.wordmark(vg, BX + 12f, BY + 14f, 13f, gg.llwvm.gui.Theme.text());

        panel(vg, PX, BY, PW, BH);
        WsaTheme.text(vg, "SOCKS5 / SOCKS4 / HTTP", PX + 12f, BY + 29f,
                gg.llwvm.gui.Theme.muted(), 210, 8.5f, true, Alignment.LEFT_MIDDLE);
        vg.text("\ue80b", PX + 12f, BY + 14f, gg.llwvm.gui.Theme.accent(),
                NVGFonts.ICON.getIdentifier(), 13f, Alignment.LEFT_MIDDLE);
        WsaTheme.text(vg, "PROXY MANAGER", PX + 32f, BY + 15f,
                gg.llwvm.gui.Theme.text(), 235, 12f, true, Alignment.LEFT_MIDDLE);

        panel(vg, HX, BY, HW, BH);
        vg.text("\ue889", HX + HW / 2f, BY + BH / 2f, gg.llwvm.gui.Theme.muted(),
                NVGFonts.ICON.getIdentifier(), 15f, Alignment.CENTER_MIDDLE);
    }

    private static void panel(NVGU vg, float x, float y, float w, float h) {
        vg.roundedRectangle(x, y, w, h, 3f, gg.llwvm.gui.Theme.panel(235));
        vg.roundedRectangleBorder(x, y, w, h, 3f, 1f,
                gg.llwvm.gui.Theme.line(245), org.nvgu.util.Border.INSIDE);
    }

    @Inject(method = "mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z",
            at = @At("HEAD"), cancellable = true)
    private void llwvm$clickAltButton(MouseButtonEvent event, boolean doubled,
                                      CallbackInfoReturnable<Boolean> cir) {
        if (wsa.llwvm.hacks.features.player.OpSec.isActive()) return;
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
        if (my >= BY && my <= BY + BH) {
            if (mx >= BX && mx <= BX + BW) {
                Minecraft.getInstance().gui.setScreen(new AltManagerScreen());
                cir.setReturnValue(true);
            } else if (mx >= PX && mx <= PX + PW) {
                Minecraft.getInstance().gui.setScreen(new ProxyManagerScreen());
                cir.setReturnValue(true);
            } else if (mx >= HX && mx <= HX + HW) {
                Minecraft.getInstance().gui.setScreen(new NotificationHistoryScreen());
                cir.setReturnValue(true);
            }
        }
    }
}
