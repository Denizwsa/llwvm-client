package gg.llwvm.gui;

import gg.llwvm.LlwvmClient;
import gg.llwvm.bridge.WsaBridge;
import gg.llwvm.core.ConfigManager;
import gg.llwvm.core.Setting;
import gg.llwvm.core.event.Events;
import gg.llwvm.core.event.Subscribe;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;
import wsa.llwvm.Client;
import wsa.llwvm.utils.nanovg.NVGFonts;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.WsaTheme;

/** Unified NanoVG HUD: watermark, 1.21-style ArrayList and draggable widgets. */
public final class Hud {
    private static final float ROW_H = 18f;
    private static final float FONT = 12f;

    public static final Setting.Bool HUD_ENABLED = LlwvmClient.HUD_ENABLED;
    public static final Setting.Bool WATERMARK = new Setting.Bool("Watermark", true);
    public static final Setting.Bool ARRAY_LIST = new Setting.Bool("ArrayList", true);
    public static final Setting.Bool COORDS = new Setting.Bool("Coords", true);
    public static final Setting.Bool FPS = new Setting.Bool("FPS", true);
    public static final Setting.Bool TPS = new Setting.Bool("TPS", false);
    public static final Setting.Bool PING = new Setting.Bool("Ping", true);
    public static final Setting.Bool TARGET_HUD = new Setting.Bool("Target HUD", true);
    public static final Setting.Bool POTION_HUD = new Setting.Bool("Potion HUD", true);

    private static final Setting.Number ARRAY_X = new Setting.Number("ArrayList X", 12.0, 0.0, 600.0, 1.0);
    private static final Setting.Number ARRAY_Y = new Setting.Number("ArrayList Y", 12.0, 0.0, 600.0, 1.0);
    private static final Setting.Number INFO_X = new Setting.Number("Info X", 12.0, 0.0, 600.0, 1.0);
    private static final Setting.Number INFO_Y = new Setting.Number("Info Y", 44.0, 0.0, 600.0, 1.0);
    private static final Setting.Number TARGET_X = new Setting.Number("Target HUD X", 12.0, 0.0, 600.0, 1.0);
    private static final Setting.Number TARGET_Y = new Setting.Number("Target HUD Y", 160.0, 0.0, 600.0, 1.0);

    private static final List<Setting<?>> UI_SETTINGS = List.of(
            HUD_ENABLED, WATERMARK, ARRAY_LIST, COORDS, FPS, TPS, PING, TARGET_HUD, POTION_HUD,
            ARRAY_X, ARRAY_Y, INFO_X, INFO_Y, TARGET_X, TARGET_Y);

    private static final Map<String, float[]> RECTS = new HashMap<>();
    private static String dragging;
    private static double dragOffsetX;
    private static double dragOffsetY;

    public Hud() { LlwvmClient.BUS.subscribeAll(this); }

    public static List<Setting<?>> uiSettings() { return UI_SETTINGS; }
    public static boolean isDragging() { return dragging != null; }

    public static void beginDrag(double mx, double my) {
        for (Map.Entry<String, float[]> e : RECTS.entrySet()) {
            float[] r = e.getValue();
            if (mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3]) {
                dragging = e.getKey();
                dragOffsetX = mx - r[0];
                dragOffsetY = my - r[1];
                return;
            }
        }
    }

    public static void updateDrag(double mx, double my) {
        if (dragging == null) return;
        Setting.Number x = switch (dragging) {
            case "array" -> ARRAY_X;
            case "target" -> TARGET_X;
            default -> INFO_X;
        };
        Setting.Number y = switch (dragging) {
            case "array" -> ARRAY_Y;
            case "target" -> TARGET_Y;
            default -> INFO_Y;
        };
        x.setClamped(NanoVGManager.getScaledScreenWidth() - mx + dragOffsetX);
        y.setClamped(my - dragOffsetY);
    }

    public static void endDrag() {
        if (dragging != null) {
            dragging = null;
            ConfigManager.save();
        }
    }

    @Subscribe(priority = 0)
    public void onRenderOverlay(Events.RenderOverlayEvent event) {
        if (!HUD_ENABLED.get()) return;
        if (Minecraft.getInstance().gui.screen() != null || Client.nanoVgManager == null) return;
        Client.nanoVgManager.load(this::render);
    }

    private void render(NVGU vg) {
        RECTS.clear();
        float w = NanoVGManager.getScaledScreenWidth();
        if (WATERMARK.get()) {
            float x = 12f;
            float y = 12f;
            WsaTheme.panel(vg, x, y, 84f, 26f, 5f, 205, 0);
            WsaTheme.topHighlight(vg, x, y, 84f, WsaTheme.VIOLET, 180);
            WsaTheme.text(vg, "LLWVM", x + 10f, y + 13f, WsaTheme.VIOLET, 245, 12f, true,
                    Alignment.LEFT_MIDDLE);
            RECTS.put("watermark", new float[]{x, y, 84f, 26f});
        }

        if (ARRAY_LIST.get()) drawArrayList(vg, w);
        if (COORDS.get() || FPS.get() || TPS.get() || PING.get() || POTION_HUD.get()) drawInfo(vg, w);
        if (TARGET_HUD.get()) drawTargetHud(vg);
    }

    private void drawArrayList(NVGU vg, float screenW) {
        List<wsa.llwvm.hacks.Module> active = new ArrayList<>();
        for (wsa.llwvm.hacks.Module m : WsaBridge.allModules()) {
            if (m.tempEnabled && m.showOnArray) active.add(m);
        }
        if (active.isEmpty()) return;
        active.sort(Comparator.comparingInt((wsa.llwvm.hacks.Module m) -> m.moduleName.length()).reversed());
        float right = screenW - ARRAY_X.getFloat();
        float y = ARRAY_Y.getFloat();
        List<WsaTheme.ConnectedGlassRect> rows = new ArrayList<>();
        for (int i = 0; i < active.size(); i++) {
            float tw = vg.textWidth(active.get(i).moduleName, NVGFonts.INTER_MEDIUM.getIdentifier(), FONT);
            rows.add(new Row(right - tw - 22f, y + i * ROW_H, tw + 22f, ROW_H - 2f));
        }
        WsaTheme.renderConnected(vg, rows, WsaTheme.R_HUD_SAFE, 0.80f);
        float maxW = 0f;
        for (int i = 0; i < rows.size(); i++) {
            Row r = (Row) rows.get(i);
            maxW = Math.max(maxW, r.width());
            Color accent = i % 2 == 0 ? WsaTheme.VIOLET : WsaTheme.CYAN;
            vg.roundedRectangle(r.x() + r.width() - 3f, r.y(), 2f, r.height(), 1f, accent);
            WsaTheme.text(vg, active.get(i).moduleName, right - 12f, r.y() + r.height() / 2f,
                    WsaTheme.TEXT, 245, FONT, false, Alignment.RIGHT_MIDDLE);
        }
        WsaTheme.text(vg, active.size() + " ACTIVE", right - 8f, y + rows.size() * ROW_H + 2f,
                WsaTheme.MUTED, 205, 10f, true, Alignment.RIGHT_TOP);
        RECTS.put("array", new float[]{right - maxW, y, maxW, rows.size() * ROW_H});
    }

    private void drawInfo(NVGU vg, float screenW) {
        List<String> lines = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (COORDS.get() && mc.player != null) {
            lines.add(String.format(Locale.ROOT, "XYZ %.1f / %.1f / %.1f",
                    mc.player.getX(), mc.player.getY(), mc.player.getZ()));
        }
        if (FPS.get()) lines.add("FPS " + mc.getFps());
        if (TPS.get()) lines.add(String.format(Locale.ROOT, "TPS %.1f", wsa.llwvm.utils.network.ServerTps.tps()));
        if (PING.get() && mc.getConnection() != null) {
            var info = mc.getConnection().getPlayerInfo(mc.getUser().getProfileId());
            lines.add("Ping " + (info != null ? info.getLatency() : 0) + " ms");
        }
        if (POTION_HUD.get() && mc.player != null) {
            for (var effect : mc.player.getActiveEffects()) {
                lines.add(effect.getEffect().value().getDisplayName().getString()
                        + " " + (effect.getAmplifier() + 1));
            }
        }
        if (lines.isEmpty()) return;
        float maxW = 0f;
        for (String line : lines) maxW = Math.max(maxW, vg.textWidth(line, NVGFonts.INTER_MEDIUM.getIdentifier(), FONT));
        float x = screenW - INFO_X.getFloat() - maxW - 22f;
        float y = INFO_Y.getFloat();
        float h = lines.size() * ROW_H + 8f;
        WsaTheme.panel(vg, x, y, maxW + 22f, h, 5f, 195, 0);
        WsaTheme.topHighlight(vg, x, y, maxW + 22f, WsaTheme.CYAN, 140);
        for (int i = 0; i < lines.size(); i++) {
            WsaTheme.text(vg, lines.get(i), x + maxW + 11f, y + 5f + i * ROW_H + FONT / 2f,
                    WsaTheme.TEXT, 235, FONT, false, Alignment.RIGHT_MIDDLE);
        }
        RECTS.put("info", new float[]{x, y, maxW + 22f, h});
    }

    private void drawTargetHud(NVGU vg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        var target = mc.crosshairPickEntity;
        if (!(target instanceof net.minecraft.world.entity.player.Player player) || !player.isAlive()) return;
        float x = TARGET_X.getFloat();
        float y = TARGET_Y.getFloat();
        float w = 172f;
        float h = 58f;
        WsaTheme.panel(vg, x, y, w, h, 6f, 215, 14);
        WsaTheme.topHighlight(vg, x, y, w, WsaTheme.VIOLET, 170);
        WsaTheme.text(vg, player.getName().getString(), x + 12f, y + 10f,
                WsaTheme.TEXT, 245, 12.5f, true, Alignment.LEFT_TOP);
        WsaTheme.text(vg, String.format(Locale.ROOT, "%.0f/%.0f", player.getHealth(), player.getMaxHealth()),
                x + w - 12f, y + 11f, WsaTheme.MUTED, 225, 11f, false, Alignment.RIGHT_TOP);
        float barW = w - 24f;
        vg.roundedRectangle(x + 12f, y + 30f, barW, 6f, 3f, WsaTheme.CONTROL_TRACK);
        float ratio = Math.clamp(player.getHealth() / Math.max(1f, player.getMaxHealth()), 0f, 1f);
        vg.roundedRectangle(x + 12f, y + 30f, barW * ratio, 6f, 3f,
                ratio > 0.4f ? WsaTheme.OK : WsaTheme.danger(240));
        WsaTheme.text(vg, String.format(Locale.ROOT, "%.1f m", mc.player.distanceTo(player)),
                x + 12f, y + 42f, WsaTheme.MUTED, 210, 10.5f, false, Alignment.LEFT_TOP);
        RECTS.put("target", new float[]{x, y, w, h});
    }

    private record Row(float x, float y, float width, float height) implements WsaTheme.ConnectedGlassRect {}
}
