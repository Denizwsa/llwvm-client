package gg.llwvm.gui;

import gg.llwvm.LlwvmClient;
import gg.llwvm.bridge.WsaBridge;
import gg.llwvm.core.ConfigManager;
import gg.llwvm.core.Setting;
import gg.llwvm.core.event.Events;
import gg.llwvm.core.event.Subscribe;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;
import wsa.llwvm.Client;
import wsa.llwvm.utils.nanovg.NVGFonts;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.WsaTheme;

/** Unified NanoVG HUD backed by the wsa.llwvm module core. */
public final class Hud {
    public static final Setting.Bool WATERMARK = new Setting.Bool("Watermark", true);
    public static final Setting.Number ARRAY_X = new Setting.Number("ArrayList X", 12.0, 0.0, 600.0, 1.0);
    public static final Setting.Number ARRAY_Y = new Setting.Number("ArrayList Y", 12.0, 0.0, 600.0, 1.0);
    private static final float ROW_H = 18f;
    private static final float FONT_SIZE = 12f;

    private static boolean dragging;
    private static double dragOffsetX;
    private static double dragOffsetY;

    public Hud() { LlwvmClient.BUS.subscribeAll(this); }

    public static boolean isDragging() { return dragging; }

    public static void beginDrag(double mouseX, double mouseY) {
        List<wsa.llwvm.hacks.Module> active = activeModules();
        if (active.isEmpty()) return;
        float right = NanoVGManager.getScaledScreenWidth() - ARRAY_X.getFloat();
        if (mouseX >= right - 200 && mouseX <= right && mouseY >= ARRAY_Y.get()
                && mouseY <= ARRAY_Y.get() + active.size() * ROW_H + 8f) {
            dragging = true;
            dragOffsetX = mouseX - right;
            dragOffsetY = mouseY - ARRAY_Y.get();
        }
    }

    public static void updateDrag(double mouseX, double mouseY) {
        if (!dragging) return;
        float maxW = NanoVGManager.getScaledScreenWidth();
        ARRAY_X.setClamped(maxW - mouseX + dragOffsetX);
        ARRAY_Y.setClamped(mouseY - dragOffsetY);
    }

    public static void endDrag() {
        if (dragging) {
            dragging = false;
            ConfigManager.save();
        }
    }

    private static List<wsa.llwvm.hacks.Module> activeModules() {
        List<wsa.llwvm.hacks.Module> out = new ArrayList<>();
        for (wsa.llwvm.hacks.Module m : WsaBridge.allModules()) {
            if (m.tempEnabled && m.showOnArray) out.add(m);
        }
        out.sort(Comparator.comparingInt((wsa.llwvm.hacks.Module m) -> m.moduleName.length()).reversed());
        return out;
    }

    @Subscribe(priority = 0)
    public void onRenderOverlay(Events.RenderOverlayEvent event) {
        if (!LlwvmClient.HUD_ENABLED.get()) return;
        if (Minecraft.getInstance().gui.screen() != null || Client.nanoVgManager == null) return;
        Client.nanoVgManager.load(this::render);
    }

    private void render(NVGU vg) {
        if (WATERMARK.get()) {
            WsaTheme.panel(vg, 12f, 12f, 84f, 26f, 5f, 205, 0);
            WsaTheme.topHighlight(vg, 12f, 12f, 84f, WsaTheme.VIOLET, 180);
            WsaTheme.text(vg, "LLWVM", 22f, 25f, WsaTheme.VIOLET, 245, 12f, true,
                    Alignment.LEFT_MIDDLE);
        }
        List<wsa.llwvm.hacks.Module> active = activeModules();
        if (active.isEmpty()) return;
        float right = NanoVGManager.getScaledScreenWidth() - ARRAY_X.getFloat();
        float y = ARRAY_Y.getFloat();
        List<WsaTheme.ConnectedGlassRect> rows = new ArrayList<>();
        for (int i = 0; i < active.size(); i++) {
            String name = active.get(i).moduleName;
            float tw = vg.textWidth(name, NVGFonts.INTER_MEDIUM.getIdentifier(), FONT_SIZE);
            rows.add(new Row(right - tw - 22f, y + i * ROW_H, tw + 22f, ROW_H - 2f));
        }
        // 1.21.11 style: connected stepped rows with alternating accent bars, no outer box.
        WsaTheme.renderConnected(vg, rows, WsaTheme.R_HUD_SAFE, 0.80f);
        for (int i = 0; i < rows.size(); i++) {
            Row r = (Row) rows.get(i);
            java.awt.Color accent = i % 2 == 0 ? WsaTheme.VIOLET : WsaTheme.CYAN;
            vg.roundedRectangle(r.x() + r.width() - 3f, r.y(), 2f, r.height(), 1f, accent);
            WsaTheme.text(vg, active.get(i).moduleName, right - 12f,
                    r.y() + r.height() / 2f, WsaTheme.TEXT, 245, FONT_SIZE,
                    false, Alignment.RIGHT_MIDDLE);
        }
        WsaTheme.text(vg, active.size() + " ACTIVE", right - 8f,
                y + rows.size() * ROW_H + 2f, WsaTheme.MUTED, 205, 10f,
                true, Alignment.RIGHT_TOP);
    }

    private record Row(float x, float y, float width, float height) implements WsaTheme.ConnectedGlassRect {}
}
