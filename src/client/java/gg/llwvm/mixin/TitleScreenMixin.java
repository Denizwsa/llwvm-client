package gg.llwvm.mixin;

import gg.llwvm.gui.AltManagerScreen;
import gg.llwvm.gui.NotificationHistoryScreen;
import gg.llwvm.gui.ProxyManagerScreen;
import gg.llwvm.gui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonEvent;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;
import org.nvgu.util.Border;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wsa.llwvm.Client;
import wsa.llwvm.utils.nanovg.MaterialIcon;
import wsa.llwvm.utils.nanovg.NVGFonts;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.WsaTheme;

/** NanoVG Alt Manager and Proxy Manager capsules at the top-left of the title screen. */
@Mixin(TitleScreen.class)
public class TitleScreenMixin {
    private static final float BX = 16f;
    private static final float BY = 16f;
    private static final float BW = 178f;
    private static final float BH = 42f;
    private static final float PX = BX + BW + 8f;
    private static final float PW = 186f;
    private static final float HX = PX + PW + 8f;
    private static final float HW = 42f;

    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("TAIL"))
    private void llwvm$renderAltButton(GuiGraphicsExtractor extractor, CallbackInfo ci) {
        if (Client.nanoVgManager != null) Client.nanoVgManager.load(TitleScreenMixin::renderButton);
    }

    private static float[] mouse() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.mouseHandler == null || mc.getWindow() == null) return null;
            return new float[] {
                    NanoVGManager.toScaledMouseX(mc.mouseHandler.getScaledXPos(mc.getWindow())),
                    NanoVGManager.toScaledMouseY(mc.mouseHandler.getScaledYPos(mc.getWindow()))
            };
        } catch (Exception ignored) {
            return null;
        }
    }

    private static boolean hover(float[] mouse, float x, float y, float w, float h) {
        if (mouse == null) return false;
        return mouse[0] >= x && mouse[0] <= x + w && mouse[1] >= y && mouse[1] <= y + h;
    }

    private static void renderButton(NVGU vg) {
        float[] mouse = mouse();
        capsule(vg, BX, BY, BW, BH, MaterialIcon.PERSON, "Alt Manager", "Accounts & sessions",
                hover(mouse, BX, BY, BW, BH));
        capsule(vg, PX, BY, PW, BH, MaterialIcon.PUBLIC, "Proxy Manager", "SOCKS5 · SOCKS4 · HTTP",
                hover(mouse, PX, BY, PW, BH));
        iconCapsule(vg, HX, BY, HW, BH, MaterialIcon.CLOCK, hover(mouse, HX, BY, HW, BH));
    }

    private static void capsule(NVGU vg, float x, float y, float w, float h, String icon,
                                String title, String subtitle, boolean hover) {
        surface(vg, x, y, w, h, hover);
        float tileR = 14f;
        float tx = x + 10f + tileR;
        float ty = y + h / 2f;
        vg.circle(tx, ty, tileR, Theme.primaryContainer());
        vg.text(icon, tx, ty, Theme.onPrimaryContainer(),
                NVGFonts.ICON.getIdentifier(), 14f, Alignment.CENTER_MIDDLE);
        float textX = x + 8f + tileR * 2f + 9f;
        float maxW = Math.max(40f, x + w - 12f - textX);
        WsaTheme.text(vg, fit(vg, title, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 11.5f, maxW),
                textX, y + 13f, Theme.text(), 242, 11.5f, true, Alignment.LEFT_MIDDLE);
        WsaTheme.text(vg, fit(vg, subtitle, NVGFonts.INTER.getIdentifier(), 8.8f, maxW),
                textX, y + 28f, Theme.muted(), hover ? 215 : 185, 8.8f, false, Alignment.LEFT_MIDDLE);
    }

    private static void iconCapsule(NVGU vg, float x, float y, float w, float h, String icon, boolean hover) {
        surface(vg, x, y, w, h, hover);
        vg.text(icon, x + w / 2f, y + h / 2f, hover ? Theme.accent() : Theme.muted(),
                NVGFonts.ICON.getIdentifier(), 16f, Alignment.CENTER_MIDDLE);
    }

    private static void surface(NVGU vg, float x, float y, float w, float h, boolean hover) {
        float radius = h / 2f;
        if (WsaTheme.effectsEnabled()) {
            vg.beginEffectBatch();
            WsaTheme.renderPanelEffects(vg, x, y, w, h, radius, 0.82f);
            vg.flushEffectBatch();
            vg.roundedRectangle(x, y, w, h, radius,
                    hover ? Theme.surfaceContainerHighest(235) : Theme.surfaceContainerHigh(215));
        } else {
            vg.roundedRectangle(x, y, w, h, radius,
                    hover ? Theme.surfaceContainerHighest() : Theme.surfaceContainerHigh());
        }
    }

    private static String fit(NVGU vg, String text, String id, float size, float maxWidth) {
        if (vg.textWidth(text, id, size) <= maxWidth) return text;
        String value = text;
        while (value.length() > 1 && vg.textWidth(value + "…", id, size) > maxWidth)
            value = value.substring(0, value.length() - 1);
        return value + "…";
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
            } else if (mx >= HX && mx <= HX + HW) {
                Minecraft.getInstance().gui.setScreen(new NotificationHistoryScreen());
                cir.setReturnValue(true);
            }
        }
    }
}
