package gg.llwvm.gui;

import com.mojang.blaze3d.platform.NativeImage;
import gg.llwvm.LlwvmClient;
import gg.llwvm.bridge.WsaBridge;
import gg.llwvm.core.ConfigManager;
import gg.llwvm.core.Setting;
import gg.llwvm.core.event.Events;
import gg.llwvm.core.event.Subscribe;
import java.awt.Color;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;
import wsa.llwvm.Client;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.hacks.features.combat.KillAura;
import wsa.llwvm.hacks.features.render.Performance;
import wsa.llwvm.utils.nanovg.NVGFonts;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.RenderUtil;
import wsa.llwvm.utils.render.WsaTheme;

/** NanoVG HUD: unified ArrayList, info widgets and smooth head-tracking TargetHUD. */
public final class Hud {
    private static Color ACCENT = Theme.accent();
    private static Color OK = Theme.ok();
    private static Color DANGER = Theme.danger();
    private static Color TEXT = Theme.text();
    private static Color MUTED = Theme.muted();
    private static Color TRACK = Theme.track();
    private static float snapGuideV = -1f;
    private static float snapGuideH = -1f;
    private static final float SNAP_DIST = 6f;

    private static void syncTheme() {
        ACCENT = Theme.accent();
        OK = Theme.ok();
        DANGER = Theme.danger();
        TEXT = Theme.text();
        MUTED = Theme.muted();
        TRACK = Theme.track();
    }

    public static final Setting.Bool HUD_ENABLED = LlwvmClient.HUD_ENABLED;
    public static final Setting.Bool WATERMARK = new Setting.Bool("Watermark", true);
    public static final Setting.Bool ARRAY_LIST = new Setting.Bool("ArrayList", true);
    public static final Setting.Bool COORDS = new Setting.Bool("Coords", true);
    public static final Setting.Bool FPS = new Setting.Bool("FPS", true);
    public static final Setting.Bool TPS = new Setting.Bool("TPS", false);
    public static final Setting.Bool PING = new Setting.Bool("Ping", true);
    public static final Setting.Bool TARGET_HUD = new Setting.Bool("Target HUD", true);
    public static final Setting.Bool POTION_HUD = new Setting.Bool("Potion HUD", true);
    public static final Setting.Bool NOTIFICATIONS = new Setting.Bool("Notifications", true);
    public static final Setting.Bool STATS_GRAPH = new Setting.Bool("Stats Graph", false);
    public static final Setting.Bool GRIM_HUD = new Setting.Bool("Grim / Lab HUD", true);

    // 1.21.11 Interface HUD styling, controlled from our HUD tab
    public static final Setting.Bool STYLE_SCOREBOARD = new Setting.Bool("Custom Scoreboard", true);
    public static final Setting.Bool STYLE_CHAT = new Setting.Bool("Custom Chat", false);
    public static final Setting.Bool STYLE_TABLIST = new Setting.Bool("Custom Tab List", false);
    public static final Setting.Bool STYLE_BOSSBAR = new Setting.Bool("Custom Boss Bar", false);
    public static final Setting.Bool STYLE_HOTBAR = new Setting.Bool("Custom Hotbar", false);
    public static final Setting.Bool STYLE_TITLE = new Setting.Bool("Custom Title", false);
    public static final Setting.Bool STYLE_ACTIONBAR = new Setting.Bool("Custom Action Bar", false);
    public static final Setting.Bool STYLE_DEBUG = new Setting.Bool("Custom Debug Screen", false);
    public static final Setting.Bool STYLE_TOASTS = new Setting.Bool("Custom Toasts", false);

    // ARRAY_X / INFO_X are right-edge margins; TARGET_X is a left coordinate.
    private static final Setting.Number ARRAY_X = new Setting.Number("ArrayList X", 12.0, 0.0, 4000.0, 1.0);
    private static final Setting.Number ARRAY_Y = new Setting.Number("ArrayList Y", 12.0, 0.0, 4000.0, 1.0);
    private static final Setting.Number ARRAY_SCALE = new Setting.Number("ArrayList Scale", 1.0, 0.6, 1.8, 0.05);
    private static final Setting.Number INFO_X = new Setting.Number("Info X", 12.0, 0.0, 4000.0, 1.0);
    private static final Setting.Number INFO_Y = new Setting.Number("Info Y", 44.0, 0.0, 4000.0, 1.0);
    private static final Setting.Number INFO_SCALE = new Setting.Number("Info Scale", 1.0, 0.6, 1.8, 0.05);
    private static final Setting.Number TARGET_X = new Setting.Number("Target HUD X", 12.0, 0.0, 4000.0, 1.0);
    private static final Setting.Number TARGET_Y = new Setting.Number("Target HUD Y", 160.0, 0.0, 4000.0, 1.0);
    private static final Setting.Number TARGET_SCALE = new Setting.Number("Target HUD Scale", 1.0, 0.6, 1.8, 0.05);

    private static final List<Setting<?>> UI_SETTINGS = List.of(
            HUD_ENABLED, WATERMARK, ARRAY_LIST, COORDS, FPS, TPS, PING, TARGET_HUD, POTION_HUD, NOTIFICATIONS, STATS_GRAPH, GRIM_HUD,
            ARRAY_X, ARRAY_Y, ARRAY_SCALE, INFO_X, INFO_Y, INFO_SCALE,
            TARGET_X, TARGET_Y, TARGET_SCALE,
            STYLE_SCOREBOARD, STYLE_CHAT, STYLE_TABLIST, STYLE_BOSSBAR,
            STYLE_HOTBAR, STYLE_TITLE, STYLE_ACTIONBAR, STYLE_DEBUG, STYLE_TOASTS);

    private static final Map<String, float[]> RECTS = new HashMap<>();

    private record Toast(String title, String sub, boolean ok, long expiresAt) {}
    private static final List<Toast> TOASTS = new ArrayList<>();
    private static final Map<String, Boolean> LAST_MODULE_STATE = new HashMap<>();
    private static boolean moduleStatePrimed;
    private static final int[] FPS_HISTORY = new int[72];
    private static final int[] PING_HISTORY = new int[72];
    private static int historySize;
    private static long lastSampleAt;
    private static volatile long suppressModuleToastsUntil;

    /** Silences module-toggle toasts while a config/profile is being applied in bulk. */
    public static void suppressModuleToasts(long ms) {
        suppressModuleToastsUntil = System.currentTimeMillis() + Math.max(0L, ms);
    }

    public static void notify(String title, String sub, boolean ok) {
        gg.llwvm.core.NotificationLog.add(title, sub, ok);
        if (!NOTIFICATIONS.get()) return;
        synchronized (TOASTS) {
            TOASTS.add(0, new Toast(title, sub, ok, System.currentTimeMillis() + 2600L));
            while (TOASTS.size() > 5) TOASTS.remove(TOASTS.size() - 1);
        }
    }
    private static final Set<String> HEAD_UPLOADED = new HashSet<>();
    private static final java.util.Map<String, Long> HEAD_FAILED_AT = new HashMap<>();
    private static String dragging;
    private static String resizing;
    private static double dragOffsetX;
    private static double dragOffsetY;
    private static float resizeStartX;
    private static double resizeStartScale;

    private static UUID lastTargetId;
    private static float dispX;
    private static float dispY;
    private static float appear;
    private static long lastTargetNanos;

    public Hud() { LlwvmClient.BUS.subscribeAll(this); }

    public static List<Setting<?>> uiSettings() { return UI_SETTINGS; }
    public static boolean isPrimary() { return HUD_ENABLED.get(); }

    public static boolean isStyleEnabled(String key) {
        return switch (key) {
            case "Scoreboard" -> STYLE_SCOREBOARD.get();
            case "Chat" -> STYLE_CHAT.get();
            case "Tab List" -> STYLE_TABLIST.get();
            case "Boss Bar" -> STYLE_BOSSBAR.get();
            case "Hotbar" -> STYLE_HOTBAR.get();
            case "Title" -> STYLE_TITLE.get();
            case "Action Bar" -> STYLE_ACTIONBAR.get();
            case "Debug Screen" -> STYLE_DEBUG.get();
            case "Toasts" -> STYLE_TOASTS.get();
            default -> false;
        };
    }

    public static boolean isEditorActive() {
        return Minecraft.getInstance().gui.screen() instanceof ChatScreen;
    }

    public static boolean isDragging() { return dragging != null || resizing != null; }

    public static boolean effectsEnabled() {
        return !ModuleManager.getModuleState(Performance.class);
    }

    public static void beginDrag(double mx, double my) {
        boolean editor = isEditorActive();
        for (Map.Entry<String, float[]> e : RECTS.entrySet()) {
            float[] r = e.getValue();
            if (editor && mx >= r[0] + r[2] - 10 && mx <= r[0] + r[2] + 4
                    && my >= r[1] && my <= r[1] + r[3]) {
                resizing = e.getKey();
                resizeStartX = (float) mx;
                resizeStartScale = scaleFor(e.getKey()).get();
                dragOffsetX = mx - r[0];
                return;
            }
            if (mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3]) {
                dragging = e.getKey();
                dragOffsetX = mx - r[0];
                dragOffsetY = my - r[1];
                return;
            }
        }
    }

    public static void updateDrag(double mx, double my) {
        if (resizing != null) {
            scaleFor(resizing).setClamped(resizeStartScale + (mx - resizeStartX) / 140.0);
            return;
        }
        if (dragging == null) return;
        float[] r = RECTS.get(dragging);
        if (r == null) return;
        float screenW = NanoVGManager.getScaledScreenWidth();
        float screenH = NanoVGManager.getScaledScreenHeight();
        float desiredLeft = Math.clamp((float) (mx - dragOffsetX), 0f, Math.max(0f, screenW - r[2]));
        float desiredTop = Math.clamp((float) (my - dragOffsetY), 0f, Math.max(0f, screenH - r[3]));
        snapGuideV = -1f;
        snapGuideH = -1f;
        float[] snappedX = snapAxis(desiredLeft, r[2], screenW, true);
        float[] snappedY = snapAxis(desiredTop, r[3], screenH, false);
        desiredLeft = snappedX[0];
        desiredTop = snappedY[0];
        snapGuideV = snappedX[1];
        snapGuideH = snappedY[1];
        switch (dragging) {
            case "array" -> ARRAY_X.setClamped(screenW - desiredLeft - r[2]);
            case "target" -> TARGET_X.setClamped(desiredLeft);
            default -> INFO_X.setClamped(screenW - desiredLeft - r[2]);
        }
        posYFor(dragging).setClamped(desiredTop);
    }

    public static void endDrag() {
        if (dragging != null || resizing != null) {
            dragging = null;
            resizing = null;
            snapGuideV = -1f;
            snapGuideH = -1f;
            ConfigManager.save();
        }
    }

    /** Snaps one axis to screen edges, screen center and other widget edges; returns {value, guidePos}. */
    private static float[] snapAxis(float pos, float size, float screen, boolean horizontal) {
        float bestDelta = SNAP_DIST + 0.01f;
        float bestPos = pos;
        float guide = -1f;
        float[] targets = {screen * 0.5f, 12f, screen - 12f};
        for (float target : targets) {
            float dStart = target - pos;
            if (Math.abs(dStart) < bestDelta) { bestDelta = Math.abs(dStart); bestPos = pos + dStart; guide = target; }
            float dEnd = target - (pos + size);
            if (Math.abs(dEnd) < bestDelta) { bestDelta = Math.abs(dEnd); bestPos = pos + dEnd; guide = target; }
            float dCenter = target - (pos + size * 0.5f);
            if (Math.abs(dCenter) < bestDelta) { bestDelta = Math.abs(dCenter); bestPos = pos + dCenter; guide = target; }
        }
        for (Map.Entry<String, float[]> e : RECTS.entrySet()) {
            if (e.getKey().equals(dragging)) continue;
            float[] r = e.getValue();
            float otherPos = horizontal ? r[0] : r[1];
            float otherSize = horizontal ? r[2] : r[3];
            float[] edges = {otherPos, otherPos + otherSize, otherPos + otherSize * 0.5f};
            for (float edge : edges) {
                float dStart = edge - pos;
                if (Math.abs(dStart) < bestDelta) { bestDelta = Math.abs(dStart); bestPos = pos + dStart; guide = edge; }
                float dEnd = edge - (pos + size);
                if (Math.abs(dEnd) < bestDelta) { bestDelta = Math.abs(dEnd); bestPos = pos + dEnd; guide = edge; }
            }
        }
        bestPos = Math.clamp(bestPos, 0f, Math.max(0f, screen - size));
        return new float[]{bestPos, guide};
    }

    private static Setting.Number scaleFor(String key) {
        return switch (key) {
            case "array" -> ARRAY_SCALE;
            case "target" -> TARGET_SCALE;
            default -> INFO_SCALE;
        };
    }

    private static Setting.Number posYFor(String key) {
        return switch (key) {
            case "array" -> ARRAY_Y;
            case "target" -> TARGET_Y;
            default -> INFO_Y;
        };
    }

    @Subscribe(priority = 0)
    public void onRenderOverlay(Events.RenderOverlayEvent event) {
        if (!HUD_ENABLED.get()) return;
        if (Client.nanoVgManager == null) return;
        if (Minecraft.getInstance().gui.screen() != null && !isEditorActive()) return;
        Client.nanoVgManager.load(this::render);
    }

    private void render(NVGU vg) {
        syncTheme();
        RECTS.clear();
        float w = NanoVGManager.getScaledScreenWidth();
        float h = NanoVGManager.getScaledScreenHeight();
        boolean editor = isEditorActive();
        if (WATERMARK.get()) drawWatermark(vg);
        if (ARRAY_LIST.get()) drawArrayList(vg, w);
        if (COORDS.get() || FPS.get() || TPS.get() || PING.get() || POTION_HUD.get()) drawInfo(vg, w);
        pollModuleToggles();
        if (STATS_GRAPH.get()) drawStatsGraph(vg, w);
        drawNotifications(vg, w);
        if (TARGET_HUD.get()) drawTargetHud(vg);
        if (GRIM_HUD.get()) drawGrimWidget(vg, h);
        if (editor) {
            drawEditorGuides(vg, w, h);
            glassPanel(vg, w / 2f - 96f, 10f, 192f, 26f, 5f, 215);
            WsaTheme.text(vg, "HUD EDITOR  ·  DRAG / RESIZE", w / 2f, 23f,
                    TEXT, 230, 10f, true, Alignment.CENTER_MIDDLE);
            float hintW = 244f;
            float hx = w / 2f - hintW / 2f;
            float hy = h - 34f;
            glassPanel(vg, hx, hy, hintW, 24f, 4f, 205);
            WsaTheme.text(vg, "SNAP TO CENTER / EDGES  ·  ARRAYS SNAP NEARBY",
                    w / 2f, hy + 12f, MUTED, 215, 8.5f, true, Alignment.CENTER_MIDDLE);
        }
    }

    private void drawGrimWidget(NVGU vg, float screenH) {
        boolean running = gg.llwvm.feature.grim.BypassLab.running();
        int total = gg.llwvm.feature.grim.GrimFeedback.total();
        if (!running && total == 0) return;
        String title;
        Color dot;
        if (running) {
            title = "LAB " + gg.llwvm.feature.grim.BypassLab.activeName().toUpperCase(Locale.ROOT)
                    + "  " + (int) (gg.llwvm.feature.grim.BypassLab.progress() * 100) + "%";
            dot = ACCENT;
        } else {
            title = gg.llwvm.feature.grim.GrimFeedback.summary();
            List<gg.llwvm.feature.grim.GrimFeedback.Event> events = gg.llwvm.feature.grim.GrimFeedback.events();
            String lastType = events.isEmpty() ? "" : events.get(0).type();
            dot = lastType.equals("SETBACK") ? DANGER : lastType.equals("VELOCITY") ? ACCENT : OK;
        }
        float font = 9.5f;
        String fitted = title;
        float maxW = 240f;
        if (vg.textWidth(fitted, NVGFonts.INTER_SEMIBOLD.getIdentifier(), font) > maxW) {
            while (fitted.length() > 4 && vg.textWidth(fitted + "…", NVGFonts.INTER_SEMIBOLD.getIdentifier(), font) > maxW)
                fitted = fitted.substring(0, fitted.length() - 1);
            fitted += "…";
        }
        float bw = Math.max(96f, vg.textWidth(fitted, NVGFonts.INTER_SEMIBOLD.getIdentifier(), font) + 38f);
        float bh = running ? 30f : 26f;
        float x = 12f;
        float y = screenH - 34f - bh;
        glassPanel(vg, x, y, bw, bh, 5f, 200);
        vg.circle(x + 13f, y + 13f, 3f, dot);
        WsaTheme.text(vg, fitted, x + 22f, y + 13f, TEXT, 230, font, false, Alignment.LEFT_MIDDLE);
        if (running) {
            float barW = bw - 24f;
            vg.roundedRectangle(x + 12f, y + 22f, barW, 3f, 1.5f, TRACK);
            vg.roundedRectangle(x + 12f, y + 22f, barW * gg.llwvm.feature.grim.BypassLab.progress(),
                    3f, 1.5f, ACCENT);
        }
    }

    private void drawEditorGuides(NVGU vg, float screenW, float screenH) {
        vg.line(screenW / 2f, 0f, screenW / 2f, screenH, 1f, new Color(255, 255, 255, 22));
        vg.line(0f, screenH / 2f, screenW, screenH / 2f, 1f, new Color(255, 255, 255, 22));
        if (snapGuideV >= 0f) vg.line(snapGuideV, 0f, snapGuideV, screenH, 1f, new Color(ACCENT.getRed(), ACCENT.getGreen(), ACCENT.getBlue(), 170));
        if (snapGuideH >= 0f) vg.line(0f, snapGuideH, screenW, snapGuideH, 1f, new Color(ACCENT.getRed(), ACCENT.getGreen(), ACCENT.getBlue(), 170));
        for (Map.Entry<String, float[]> e : RECTS.entrySet()) {
            float[] r = e.getValue();
            boolean active = (dragging != null && dragging.equals(e.getKey()))
                    || (resizing != null && resizing.equals(e.getKey()));
            Color outline = active ? ACCENT : Theme.line();
            vg.roundedRectangleBorder(r[0] - 2f, r[1] - 2f, r[2] + 4f, r[3] + 4f, 6f,
                    1f, new Color(outline.getRed(), outline.getGreen(), outline.getBlue(), 220),
                    org.nvgu.util.Border.INSIDE);
            vg.roundedRectangle(r[0] + r[2] - 4f, r[1] + r[3] / 2f - 9f, 6f, 18f, 3f, ACCENT);
        }
    }

    /** One blur+glass panel; flat (no effects) while the Performance module is on. */
    private static void glassPanel(NVGU vg, float x, float y, float w, float h, float radius, int alpha) {
        if (effectsEnabled()) {
            try {
                vg.beginEffectBatch();
                vg.blurRoundedRectangle(x, y, w, h, radius, 9f, 0.7f);
                vg.flushEffectBatch();
            } catch (Exception ignored) {
            }
        }
        vg.roundedRectangle(x, y, w, h, radius, Theme.panel(alpha));
        vg.roundedRectangleBorder(x, y, w, h, radius, 1f,
                Theme.line(Math.min(255, alpha + 15)),
                org.nvgu.util.Border.INSIDE);
    }

    private static void flatPanel(NVGU vg, float x, float y, float w, float h, float radius, int alpha) {
        vg.roundedRectangle(x, y, w, h, radius, Theme.panel(alpha));
        vg.roundedRectangleBorder(x, y, w, h, radius, 1f,
                Theme.line(Math.min(255, alpha + 15)),
                org.nvgu.util.Border.INSIDE);
    }

    private void pollModuleToggles() {
        List<wsa.llwvm.hacks.Module> mods;
        try {
            mods = WsaBridge.allModules();
        } catch (Throwable ignored) {
            return;
        }
        if (mods == null) return;
        if (!moduleStatePrimed) {
            for (var m : mods) LAST_MODULE_STATE.put(m.moduleName, m.tempEnabled);
            moduleStatePrimed = true;
            return;
        }
        List<wsa.llwvm.hacks.Module> changed = new ArrayList<>();
        for (var m : mods) {
            Boolean prev = LAST_MODULE_STATE.put(m.moduleName, m.tempEnabled);
            if (prev != null && prev != m.tempEnabled) changed.add(m);
        }
        if (changed.isEmpty() || !NOTIFICATIONS.get()) return;
        if (System.currentTimeMillis() < suppressModuleToastsUntil) return;
        // Bulk changes (e.g. config loads) stay silent - no toast spam.
        if (changed.size() <= 6) {
            for (var m : changed) notify(m.moduleName, m.tempEnabled ? "Enabled" : "Disabled", m.tempEnabled);
        }
    }

    private void drawNotifications(NVGU vg, float screenW) {
        List<Toast> copy;
        long now = System.currentTimeMillis();
        synchronized (TOASTS) {
            TOASTS.removeIf(t -> now >= t.expiresAt());
            if (TOASTS.isEmpty()) return;
            copy = new ArrayList<>(TOASTS);
        }
        float screenH = NanoVGManager.getScaledScreenHeight();
        float y = screenH - 66f;
        for (Toast t : copy) {
            long remain = t.expiresAt() - now;
            float fade = Math.clamp(remain / 600f, 0f, 1f);
            long age = 2600L - remain;
            float slide = age < 160L ? (1f - age / 160f) * 18f : 0f;
            String sub = t.sub() == null ? "" : t.sub();
            float titleW = vg.textWidth(t.title(), NVGFonts.INTER_MEDIUM.getIdentifier(), 11f);
            float subW = sub.isEmpty() ? 0f : vg.textWidth(sub, NVGFonts.INTER_MEDIUM.getIdentifier(), 11f) + 6f;
            float bw = Math.max(90f, titleW + subW + 34f);
            float bh = 28f;
            float x = screenW - bw - 12f + slide;
            float ty = y - bh;
            int alpha = (int) (215 * fade);
            glassPanel(vg, x, ty, bw, bh, 6f, alpha);
            vg.roundedRectangle(x + 10f, ty + bh / 2f - 3f, 6f, 6f, 3f,
                    t.ok() ? new Color(0x7E, 0x9B, 0x76, alpha) : new Color(0xB5, 0x6A, 0x5E, alpha));
            WsaTheme.text(vg, t.title(), x + 22f, ty + bh / 2f, TEXT, alpha, 11f, true, Alignment.LEFT_MIDDLE);
            if (!sub.isEmpty()) WsaTheme.text(vg, sub, x + 22f + titleW + 6f, ty + bh / 2f,
                    MUTED, alpha, 11f, false, Alignment.LEFT_MIDDLE);
            y = ty - 6f;
        }
    }

    private static int currentPing(Minecraft mc) {
        if (mc.getConnection() == null) return 0;
        var info = mc.getConnection().getPlayerInfo(mc.getUser().getProfileId());
        return info != null ? info.getLatency() : 0;
    }

    private static void drawSparkline(NVGU vg, float x, float y, float w, float h, int[] hist, int size, Color color) {
        double max = 60;
        for (int v : hist) max = Math.max(max, v);
        int n = Math.min(size, hist.length);
        if (n < 2) return;
        int start = size - n;
        for (int i = 1; i < n; i++) {
            int prev = hist[(start + i - 1) % hist.length];
            int cur = hist[(start + i) % hist.length];
            float x1 = x + w * (i - 1) / (float) (n - 1);
            float x2 = x + w * i / (float) (n - 1);
            float y1 = y + h - (float) (prev / max) * h;
            float y2 = y + h - (float) (cur / max) * h;
            vg.line(x1, y1, x2, y2, 1.2f, color);
        }
    }

    private void drawStatsGraph(NVGU vg, float screenW) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        if (now - lastSampleAt >= 250L) {
            lastSampleAt = now;
            FPS_HISTORY[historySize % FPS_HISTORY.length] = mc.getFps();
            PING_HISTORY[historySize % PING_HISTORY.length] = currentPing(mc);
            historySize++;
        }
        float scale = INFO_SCALE.getFloat();
        float panelW = 158f * scale;
        float graphW = panelW - 66f * scale;
        float graphH = 20f * scale;
        float panelH = graphH * 2f + 26f * scale;
        float[] infoRect = RECTS.get("info");
        float x = screenW - INFO_X.getFloat() - panelW;
        float y = INFO_Y.getFloat() + (infoRect != null ? infoRect[3] + 8f : 8f);
        glassPanel(vg, x, y, panelW, panelH, 5f, 185);
        float line1Y = y + 8f * scale;
        float line2Y = line1Y + graphH + 10f * scale;
        drawSparkline(vg, x + 10f * scale, line1Y, graphW, graphH, FPS_HISTORY, historySize, ACCENT);
        drawSparkline(vg, x + 10f * scale, line2Y, graphW, graphH, PING_HISTORY, historySize, new Color(0x7E, 0x9B, 0x76));
        WsaTheme.text(vg, "FPS " + mc.getFps(), x + panelW - 10f * scale, line1Y + graphH / 2f,
                TEXT, 220, 10f * scale, true, Alignment.RIGHT_MIDDLE);
        WsaTheme.text(vg, "PING " + currentPing(mc), x + panelW - 10f * scale, line2Y + graphH / 2f,
                TEXT, 220, 10f * scale, true, Alignment.RIGHT_MIDDLE);
        RECTS.put("graph", new float[]{x, y, panelW, panelH});
    }

    private void drawWatermark(NVGU vg) {
        float x = 12f;
        float y = 12f;
        glassPanel(vg, x, y, 92f, 24f, 5f, 190);
        LlwvmLogo.wordmark(vg, x + 10f, y + 12f, 11f, TEXT);
    }

    private void drawArrayList(NVGU vg, float screenW) {
        List<wsa.llwvm.hacks.Module> active = new ArrayList<>();
        for (wsa.llwvm.hacks.Module m : WsaBridge.allModules()) {
            if (m.tempEnabled && m.showOnArray) active.add(m);
        }
        if (active.isEmpty()) return;
        active.sort(Comparator.comparingInt((wsa.llwvm.hacks.Module m) -> m.moduleName.length()).reversed());
        float scale = ARRAY_SCALE.getFloat();
        float font = 11.5f * scale;
        float rowH = 17f * scale;
        float right = screenW - ARRAY_X.getFloat();
        float y = ARRAY_Y.getFloat();
        List<Row> rows = new ArrayList<>();
        float maxW = 0f;
        for (int i = 0; i < active.size(); i++) {
            wsa.llwvm.hacks.Module m = active.get(i);
            float nameW = vg.textWidth(m.moduleName, NVGFonts.INTER_MEDIUM.getIdentifier(), font);
            String tag = m.tag();
            float tagW = (tag != null && !tag.isBlank())
                    ? 6f * scale + vg.textWidth(tag, NVGFonts.INTER_MEDIUM.getIdentifier(), 10f * scale) : 0f;
            float rowW = nameW + tagW + 20f * scale;
            maxW = Math.max(maxW, rowW);
            rows.add(new Row(right - rowW, y + i * rowH, rowW, rowH - 2f));
        }
        float totalH = rows.size() * rowH;
        float boxX = right - maxW;
        // One blur layer behind the whole connected block.
        if (effectsEnabled()) {
            try {
                vg.beginEffectBatch();
                vg.blurRoundedRectangle(boxX, y, maxW, totalH, 10f, 9f, 0.7f);
                vg.flushEffectBatch();
            } catch (Exception ignored) {
            }
        }
        // Connected stepped body (1.21.11 style), in our flat/brass styling.
        WsaTheme.renderConnected(vg, rows, WsaTheme.R_HUD_SAFE, 0.82f);
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            wsa.llwvm.hacks.Module m = active.get(i);
            vg.roundedRectangle(r.x() + r.width() - 3.5f * scale, r.y() + 3f * scale, 2f,
                    r.height() - 6f * scale, 1f, ACCENT);
            float nameW = vg.textWidth(m.moduleName, NVGFonts.INTER_MEDIUM.getIdentifier(), font);
            String tag = m.tag();
            float tagW = (tag != null && !tag.isBlank())
                    ? 6f * scale + vg.textWidth(tag, NVGFonts.INTER_MEDIUM.getIdentifier(), 10f * scale) : 0f;
            float nameX = right - 10f * scale - nameW - tagW;
            WsaTheme.text(vg, m.moduleName, nameX, r.y() + r.height() / 2f,
                    TEXT, 240, font, false, Alignment.LEFT_MIDDLE);
            if (tagW > 0f) {
                WsaTheme.text(vg, tag, nameX + nameW + 6f * scale,
                        r.y() + r.height() / 2f, MUTED, 200, 10f * scale, false, Alignment.LEFT_MIDDLE);
            }
        }
        WsaTheme.text(vg, active.size() + " ACTIVE", right - 6f, y + totalH + 2f,
                MUTED, 200, 9.5f * scale, true, Alignment.RIGHT_TOP);
        RECTS.put("array", new float[]{boxX, y, maxW, totalH});
    }

    private void drawInfo(NVGU vg, float screenW) {
        List<String> lines = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (COORDS.get() && mc.player != null) {
            lines.add(String.format(Locale.ROOT, "%.1f  %.1f  %.1f",
                    mc.player.getX(), mc.player.getY(), mc.player.getZ()));
        }
        if (FPS.get()) lines.add(mc.getFps() + " fps");
        if (TPS.get()) lines.add(String.format(Locale.ROOT, "%.1f tps", wsa.llwvm.utils.network.ServerTps.tps()));
        if (PING.get() && mc.getConnection() != null) {
            var info = mc.getConnection().getPlayerInfo(mc.getUser().getProfileId());
            lines.add((info != null ? info.getLatency() : 0) + " ms");
        }
        if (POTION_HUD.get() && mc.player != null) {
            for (var effect : mc.player.getActiveEffects()) {
                lines.add(effect.getEffect().value().getDisplayName().getString()
                        + " " + (effect.getAmplifier() + 1));
            }
        }
        if (lines.isEmpty()) return;
        float scale = INFO_SCALE.getFloat();
        float font = 11.5f * scale;
        float rowH = 17f * scale;
        float maxW = 0f;
        for (String line : lines) maxW = Math.max(maxW, vg.textWidth(line, NVGFonts.INTER_MEDIUM.getIdentifier(), font));
        float width = maxW + 20f * scale;
        float x = screenW - INFO_X.getFloat() - width;
        float y = INFO_Y.getFloat();
        float h = lines.size() * rowH + 10f * scale;
        glassPanel(vg, x, y, width, h, 5f, 185);
        for (int i = 0; i < lines.size(); i++) {
            WsaTheme.text(vg, lines.get(i), x + width - 10f * scale, y + 5f * scale + i * rowH + font / 2f,
                    TEXT, 235, font, false, Alignment.RIGHT_MIDDLE);
        }
        RECTS.put("info", new float[]{x, y, width, h});
    }

    /** Follows KillAura's target smoothly beside its head, with blur and skin face. */
    private void drawTargetHud(NVGU vg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        net.minecraft.world.entity.Entity target = null;
        var ka = ModuleManager.getModule(KillAura.class);
        if (ka != null && ka.tempEnabled) target = KillAura.closestEntity;
        if (!(target instanceof net.minecraft.world.entity.player.Player)
                && mc.crosshairPickEntity instanceof net.minecraft.world.entity.player.Player p) {
            target = p;
        }
        if (!(target instanceof net.minecraft.world.entity.player.Player player) || !player.isAlive()) {
            lastTargetId = null;
            appear = 0f;
            return;
        }

        float scale = TARGET_SCALE.getFloat();
        float w = 198f * scale;
        float h = 56f * scale;
        boolean editor = isEditorActive();
        long now = System.nanoTime();
        float dt = lastTargetNanos == 0 ? 0.016f
                : Math.clamp((now - lastTargetNanos) / 1_000_000_000f, 0f, 0.05f);
        lastTargetNanos = now;

        float desiredX = TARGET_X.getFloat();
        float desiredY = TARGET_Y.getFloat();
        if (!editor) {
            float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
            var pos = player.getPosition(partial);
            float[] screen = new float[3];
            if (RenderUtil.INSTANCE.renderedWorldToScreen(
                    pos.x, pos.y + player.getBbHeight() + 0.35, pos.z, screen)) {
                desiredX = NanoVGManager.fromFramebufferX(screen[0]) + 18f * scale;
                desiredY = NanoVGManager.fromFramebufferY(screen[1]) - h - 8f;
            }
            desiredX = Math.clamp(desiredX, 8f, NanoVGManager.getScaledScreenWidth() - w - 8f);
            desiredY = Math.clamp(desiredY, 8f, NanoVGManager.getScaledScreenHeight() - h - 8f);
        }

        UUID id = player.getUUID();
        if (!id.equals(lastTargetId)) {
            lastTargetId = id;
            dispX = desiredX;
            dispY = desiredY;
            appear = editor ? 1f : 0f;
        }
        if (editor) {
            dispX = desiredX;
            dispY = desiredY;
            appear = 1f;
        } else {
            dispX = WsaTheme.approach(dispX, desiredX, dt, 11f);
            dispY = WsaTheme.approach(dispY, desiredY, dt, 11f);
            appear = WsaTheme.approach(appear, 1f, dt, 7f);
        }
        float x = dispX;
        float y = dispY + (1f - appear) * 8f * scale;

        glassPanel(vg, x, y, w, h, 6f, (int) (205 * appear));

        float headSize = 40f * scale;
        float headX = x + 8f * scale;
        float headY = y + 8f * scale;
        String headTex = ensureHeadTexture(vg, player);
        if (headTex != null) {
            try {
                vg.texturedRoundedRectangle(headX, headY, headSize, headSize, 6f * scale, headTex);
            } catch (Exception ignored) {
                drawFallbackHead(vg, player, headX, headY, headSize, scale);
            }
        } else {
            drawFallbackHead(vg, player, headX, headY, headSize, scale);
        }

        int alpha = (int) (245 * appear);
        float textX = headX + headSize + 10f * scale;
        WsaTheme.text(vg, player.getName().getString(), textX, y + 8f * scale,
                TEXT, alpha, 12.5f * scale, true, Alignment.LEFT_TOP);
        WsaTheme.text(vg, String.format(Locale.ROOT, "%.0f/%.0f", player.getHealth(), player.getMaxHealth()),
                x + w - 10f * scale, y + 9f * scale, MUTED, (int) (225 * appear), 10.5f * scale,
                false, Alignment.RIGHT_TOP);
        float barW = w - (textX - x) - 10f * scale;
        float ratio = Math.clamp(player.getHealth() / Math.max(1f, player.getMaxHealth()), 0f, 1f);
        vg.roundedRectangle(textX, y + 30f * scale, barW, 5f * scale, 2.5f * scale, TRACK);
        vg.roundedRectangle(textX, y + 30f * scale, barW * ratio, 5f * scale, 2.5f * scale,
                ratio > 0.4f ? OK : DANGER);
        WsaTheme.text(vg, String.format(Locale.ROOT, "%.1f m", mc.player.distanceTo(player)),
                textX, y + 42f * scale, MUTED, (int) (210 * appear), 10f * scale,
                false, Alignment.LEFT_TOP);
        RECTS.put("target", new float[]{dispX, dispY, w, h});
    }

    private void drawFallbackHead(NVGU vg, net.minecraft.world.entity.player.Player player,
                                  float x, float y, float size, float scale) {
        vg.roundedRectangle(x, y, size, size, 6f * scale, ACCENT);
        String name = player.getName().getString();
        String initial = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT);
        WsaTheme.text(vg, initial, x + size / 2f, y + size / 2f,
                new Color(0x12, 0x14, 0x1C), 255, 17f * scale, true, Alignment.CENTER_MIDDLE);
    }

    /** Uploads the player's 8x8 face (+hat overlay) from the cached skin PNG, once per player. */
    private String ensureHeadTexture(NVGU vg, net.minecraft.world.entity.player.Player player) {
        String key = "llwvm-head-" + player.getUUID();
        if (HEAD_UPLOADED.contains(key)) return key;
        Long failedAt = HEAD_FAILED_AT.get(key);
        if (failedAt != null && System.currentTimeMillis() - failedAt < 30_000L) return null;
        HEAD_FAILED_AT.remove(key);
        try {
            if (!(player instanceof AbstractClientPlayer clientPlayer)) throw new IllegalStateException("not client player");
            var skin = clientPlayer.getSkin();
            if (skin == null || skin.body() == null) throw new IllegalStateException("no skin");
            String path = skin.body().texturePath().getPath();
            String hash = path.substring(path.lastIndexOf('/') + 1);
            Path file = findSkinFile(hash);
            if (file == null) throw new IllegalStateException("skin file not found");
            NativeImage image;
            try (InputStream in = Files.newInputStream(file)) {
                image = NativeImage.read(in);
            }
            try {
                if (image.getWidth() < 64 || image.getHeight() < 16) throw new IllegalStateException("skin too small");
                ByteBuffer buffer = ByteBuffer.allocate(8 * 8 * 4);
                for (int dy = 0; dy < 8; dy++) {
                    for (int dx = 0; dx < 8; dx++) {
                        int base = image.getPixel(8 + dx, 8 + dy);
                        int hat = image.getPixel(40 + dx, 8 + dy);
                        int px = (hat >>> 24) != 0 ? hat : base;
                        buffer.put((byte) (px & 0xFF));
                        buffer.put((byte) ((px >> 8) & 0xFF));
                        buffer.put((byte) ((px >> 16) & 0xFF));
                        buffer.put((byte) (px >>> 24));
                    }
                }
                buffer.flip();
                vg.createOrUpdateTextureRGBA(key, 8, 8, buffer);
            } finally {
                image.close();
            }
            HEAD_UPLOADED.add(key);
            return key;
        } catch (Exception ignored) {
            HEAD_FAILED_AT.put(key, System.currentTimeMillis());
            return null;
        }
    }

    private static Object readField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private Path findSkinFile(String hash) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || hash.isEmpty()) return null;
        // Preferred: the SkinManager's own cache root (assets/skins on disk).
        try {
            Object skinManager = readField(mc, "skinManager");
            Object cache = readField(skinManager, "skinTextures");
            Path root = (Path) readField(cache, "root");
            if (hash.length() >= 2) {
                Path direct = root.resolve(hash.substring(0, 2)).resolve(hash);
                if (Files.isRegularFile(direct)) return direct;
            }
            try (Stream<Path> stream = Files.walk(root, 3)) {
                Path found = stream.filter(Files::isRegularFile)
                        .filter(p -> {
                            String name = p.getFileName().toString();
                            return name.equals(hash) || name.equals(hash + ".png") || name.startsWith(hash);
                        })
                        .findFirst().orElse(null);
                if (found != null) return found;
            }
        } catch (Exception ignored) {
        }
        // Fallbacks: well-known cache locations.
        Path base = mc.gameDirectory.toPath();
        Path[] roots = {
                base.resolve("assets").resolve("skins"),
                base.resolve("skin"), base.resolve("skins"), base.resolve("textures")
        };
        for (Path root : roots) {
            if (!Files.isDirectory(root)) continue;
            try {
                if (hash.length() >= 2) {
                    Path direct = root.resolve(hash.substring(0, 2)).resolve(hash);
                    if (Files.isRegularFile(direct)) return direct;
                }
                try (Stream<Path> stream = Files.walk(root, 3)) {
                    Path found = stream.filter(Files::isRegularFile)
                            .filter(p -> {
                                String name = p.getFileName().toString();
                                return name.equals(hash) || name.equals(hash + ".png") || name.startsWith(hash);
                            })
                            .findFirst().orElse(null);
                    if (found != null) return found;
                }
            } catch (Exception ignored) {
            }
        }
        return null;
    }


    private record Row(float x, float y, float width, float height) implements WsaTheme.ConnectedGlassRect {}
}
