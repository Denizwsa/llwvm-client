package gg.llwvm.mixin;

import com.mojang.blaze3d.Blaze3D;
import gg.llwvm.feature.update.GitHubUpdateChecker;
import gg.llwvm.gui.AltManagerScreen;
import gg.llwvm.gui.NotificationHistoryScreen;
import gg.llwvm.gui.ProxyManagerScreen;
import gg.llwvm.gui.Theme;
import java.net.URI;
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
    private static final float UX = HX + HW + 8f;
    private static final float UW = 190f;
    private static long shownAt;
    private static long lastAnimNanos;
    private static final java.util.Map<String, Float> HOVER_ANIM = new java.util.HashMap<>();

    @Inject(method = "init()V", at = @At("TAIL"))
    private void llwvm$onTitleInit(CallbackInfo ci) {
        shownAt = System.currentTimeMillis();
        HOVER_ANIM.clear();
        GitHubUpdateChecker.checkAsync();
    }

    private static float animHover(String key, boolean hover, float dt) {
        float target = hover ? 1f : 0f;
        float current = HOVER_ANIM.getOrDefault(key, 0f);
        float value = WsaTheme.approach(current, target, dt, 18f);
        if (Math.abs(target - value) < 0.002f) value = target;
        HOVER_ANIM.put(key, value);
        return value;
    }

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
        long now = System.currentTimeMillis();
        if (shownAt == 0L) shownAt = now;
        long nowNanos = System.nanoTime();
        float dt = lastAnimNanos == 0L ? 0.016f
                : Math.clamp((nowNanos - lastAnimNanos) / 1_000_000_000f, 0f, 0.05f);
        lastAnimNanos = nowNanos;
        float enter = Math.clamp(WsaTheme.easeEmphasizedDecelerate((now - shownAt) / 320f), 0f, 1f);
        float offY = (1f - enter) * 10f;
        final float alpha = enter;
        vg.globalAlpha(alpha, () -> {
            float h1 = animHover("alt", hover(mouse, BX, BY, BW, BH), dt);
            float h2 = animHover("proxy", hover(mouse, PX, BY, PW, BH), dt);
            float h3 = animHover("history", hover(mouse, HX, BY, HW, BH), dt);
            boolean hasUpdate = GitHubUpdateChecker.hasUpdate();
            float h4 = hasUpdate ? animHover("update", hover(mouse, UX, BY, UW, BH), dt) : 0f;
            if (WsaTheme.effectsEnabled()) {
                vg.beginEffectBatch();
                try {
                    surfaceEffect(vg, BX, BY + offY, BW, BH);
                    surfaceEffect(vg, PX, BY + offY, PW, BH);
                    surfaceEffect(vg, HX, BY + offY, HW, BH);
                    if (hasUpdate)
                        surfaceEffect(vg, UX, BY + offY, UW, BH);
                } finally {
                    vg.flushEffectBatch();
                }
            }
            capsule(vg, BX, BY + offY, BW, BH, MaterialIcon.PERSON, "Alt Manager", "Accounts & sessions", h1);
            capsule(vg, PX, BY + offY, PW, BH, MaterialIcon.PUBLIC, "Proxy Manager",
                    "SOCKS5 · SOCKS4 · HTTP", h2);
            iconCapsule(vg, HX, BY + offY, HW, BH, MaterialIcon.CLOCK, h3);
            if (hasUpdate) {
                capsule(vg, UX, BY + offY, UW, BH, MaterialIcon.AUTO_RENEW, "Update Available",
                        "v" + GitHubUpdateChecker.latestVersion() + " · GitHub Releases", h4);
            }
        });
    }

    private static void capsule(NVGU vg, float x, float y, float w, float h, String icon,
                                String title, String subtitle, float hoverT) {
        surface(vg, x, y, w, h, hoverT);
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
                textX, y + 28f, Theme.muted(), Math.round(185 + 30 * hoverT), 8.8f, false,
                Alignment.LEFT_MIDDLE);
    }

    private static void iconCapsule(NVGU vg, float x, float y, float w, float h, String icon, float hoverT) {
        surface(vg, x, y, w, h, hoverT);
        if (hoverT > 0.01f) {
            vg.circle(x + w / 2f, y + h / 2f, h * 0.42f, Theme.onSurface(Math.round(18f * hoverT)));
        }
        vg.text(icon, x + w / 2f, y + h / 2f, Theme.mix(Theme.muted(), Theme.accent(), hoverT),
                NVGFonts.ICON.getIdentifier(), 16f, Alignment.CENTER_MIDDLE);
    }

    private static void surfaceEffect(NVGU vg, float x, float y, float w, float h) {
        WsaTheme.renderPanelEffects(vg, x, y, w, h, h / 2f, 1f);
    }

    private static void surface(NVGU vg, float x, float y, float w, float h, float hoverT) {
        float radius = h / 2f;
        if (WsaTheme.effectsEnabled()) {
            vg.roundedRectangle(x, y, w, h, radius,
                    Theme.mix(Theme.surfaceContainerHigh(104), Theme.surfaceContainerHighest(122), hoverT));
        } else {
            vg.roundedRectangle(x, y, w, h, radius,
                    Theme.mix(Theme.surfaceContainerHigh(), Theme.surfaceContainerHighest(), hoverT));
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
            } else if (GitHubUpdateChecker.hasUpdate()
                    && mx >= UX && mx <= UX + UW) {
                try {
                    String url = GitHubUpdateChecker.releaseUrl();
                    if (!url.isEmpty()) Blaze3D.openUri(new URI(url));
                } catch (Exception ignored) {
                }
                cir.setReturnValue(true);
            }
        }
    }
}
