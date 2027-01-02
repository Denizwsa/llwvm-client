package gg.llwvm.gui;

import gg.llwvm.LlwvmClient;
import gg.llwvm.bridge.WsaBridge;
import gg.llwvm.core.ConfigManager;
import gg.llwvm.core.Setting;
import gg.llwvm.core.event.Events;
import gg.llwvm.core.event.Subscribe;
import gg.llwvm.feature.music.SpotifyService;
import java.awt.Color;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;
import org.nvgu.util.Border;
import org.nvgu.util.NVGUColour;
import wsa.llwvm.Client;
import wsa.llwvm.feature.hud.HudLayout;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.hacks.features.combat.KillAura;
import wsa.llwvm.hacks.features.render.DynamicIsland;
import wsa.llwvm.hacks.features.render.Performance;
import wsa.llwvm.utils.nanovg.NVGFonts;
import wsa.llwvm.utils.nanovg.MaterialIcon;
import wsa.llwvm.utils.entity.StreamConverter;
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
    public static final Setting.Choice ARRAY_STYLE = new Setting.Choice("Array Style", "Glass", "Glass", "Flat", "Outline");
    public static final Setting.Choice ARRAY_SORT = new Setting.Choice("Array Sort", "Length", "Length", "Alphabet", "Category");
    public static final Setting.Bool ARRAY_ANIMATE = new Setting.Bool("Array Animations", true);
    public static final Setting.Bool ARRAY_TAGS = new Setting.Bool("Array Tags", true);
    public static final Setting.Bool ARRAY_CATEGORY_BARS = new Setting.Bool("Array Category Bars", true);
    public static final Setting.Number ARRAY_ALPHA = new Setting.Number("Array Panel Alpha", 1.0, 0.25, 1.0, 0.05);
    public static final Setting.Bool COORDS = new Setting.Bool("Coords", true);
    public static final Setting.Bool FPS = new Setting.Bool("FPS", true);
    public static final Setting.Bool TPS = new Setting.Bool("TPS", false);
    public static final Setting.Bool PING = new Setting.Bool("Ping", true);
    public static final Setting.Bool TARGET_HUD = new Setting.Bool("Target HUD", true);
    public static final Setting.Bool SPOTIFY_HUD = new Setting.Bool("Spotify HUD", true);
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
            HUD_ENABLED, WATERMARK, ARRAY_LIST, COORDS, FPS, TPS, PING, TARGET_HUD, SPOTIFY_HUD, POTION_HUD, NOTIFICATIONS, STATS_GRAPH, GRIM_HUD,
            ARRAY_STYLE, ARRAY_SORT, ARRAY_ANIMATE, ARRAY_TAGS, ARRAY_CATEGORY_BARS, ARRAY_ALPHA,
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
    private static String spotifyHudArtUrl = "";
    private static String spotifyHudArtTexture = "";
    private static final Map<UUID, Long> HEAD_FAILED_AT = new HashMap<>();
    private static UUID headRequestId;
    private static long headRequestGeneration;
    private static boolean headRequestPending;
    private static InputStream headPendingStream;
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
    private static float lastTargetHealth = -1f;
    private static float dispTargetHealth = 1f;
    private static int lastTargetHurtTime;
    private static long damageFlashStartNanos;
    private static long lastParticleNanos;
    private static final float DAMAGE_FLASH_SECONDS = 0.45f;
    private static final List<HudParticle> PARTICLES = new ArrayList<>();

    private static final class HudParticle {
        float x;
        float y;
        float vx;
        float vy;
        float size;
        float age;
        float life;
        boolean accent;
    }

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
        if (TARGET_HUD.get() && !DynamicIsland.hostsTargetHud()) drawTargetHud(vg);
        if (GRIM_HUD.get()) drawGrimWidget(vg, h);
        if (!ModuleManager.getModuleState(wsa.llwvm.hacks.features.render.Interface.class)) {
            DynamicIsland.render(vg);
        }
        if (SPOTIFY_HUD.get() && !DynamicIsland.hostsMusic()) drawSpotifyHud(vg, h);
        if (editor) {
            drawEditorGuides(vg, w, h);
            glassPanel(vg, w / 2f - 96f, 10f, 192f, 26f, 13f, 240);
            WsaTheme.text(vg, "HUD EDITOR  ·  DRAG / RESIZE", w / 2f, 23f,
                    TEXT, 230, 10f, true, Alignment.CENTER_MIDDLE);
            float hintW = 244f;
            float hx = w / 2f - hintW / 2f;
            float hy = h - 34f;
            glassPanel(vg, hx, hy, hintW, 24f, 12f, 235);
            WsaTheme.text(vg, "SNAP TO CENTER / EDGES  ·  ARRAYS SNAP NEARBY",
                    w / 2f, hy + 12f, MUTED, 215, 8.5f, true, Alignment.CENTER_MIDDLE);
        }
    }

    private static String ensureSpotifyHudArtTexture(NVGU vg, SpotifyService.NowPlaying np) {
        if (np == null || !np.hasArt()) {
            spotifyHudArtUrl = "";
            spotifyHudArtTexture = "";
            return null;
        }
        String url = np.imageUrl();
        if (!url.equals(spotifyHudArtUrl)) {
            spotifyHudArtUrl = url;
            spotifyHudArtTexture = "llwvm-hud-art-" + Integer.toHexString(url.hashCode());
        }
        byte[] bytes = SpotifyService.artworkBytes();
        if (bytes == null || bytes.length == 0)
            return null;
        String key = spotifyHudArtTexture;
        if (key.isBlank())
            return null;
        if (vg.hasTexture(key))
            return key;
        try {
            vg.createTexture(key, new ByteArrayInputStream(bytes));
        } catch (Exception ignored) {
            return null;
        }
        return vg.hasTexture(key) ? key : null;
    }

    private static String formatSpotifyTime(long ms) {
        long total = Math.max(0L, ms) / 1000L;
        long minutes = total / 60L;
        long seconds = total % 60L;
        return (minutes < 10 ? "0" : "") + minutes + ":" + (seconds < 10 ? "0" : "") + seconds;
    }

    private void drawSpotifyHud(NVGU vg, float screenH) {
        boolean connected = SpotifyService.connected();
        SpotifyService.NowPlaying np = SpotifyService.nowPlaying();
        if (!connected && np == null)
            return;
        float w = 268f;
        float h = 78f;
        float x = 12f;
        float y = Math.max(12f, screenH - h - 42f);
        HudLayout.begin(vg, HudLayout.SPOTIFY, x, y, w, h);
        try {
            boolean hasTrack = np != null;
            boolean playing = hasTrack && np.playing();
            glassPanel(vg, x, y, w, h, 18f, 232);
            float art = h - 18f;
            float artX = x + 9f;
            float artY = y + 9f;
            boolean artDrawn = false;
            String tex = ensureSpotifyHudArtTexture(vg, np);
            if (tex != null) {
                try {
                    vg.texturedRoundedRectangle(artX, artY, art, art, 13f, tex);
                    artDrawn = true;
                } catch (Exception ignored) {
                }
            }
            if (!artDrawn) {
                vg.roundedRectangle(artX, artY, art, art, 13f,
                        hasTrack ? Theme.primaryContainer(235) : Theme.surfaceContainerHighest(235));
                Color glyphColor = hasTrack ? Theme.onPrimaryContainer() : Theme.muted();
                vg.text(playing ? MaterialIcon.GRAPHIC_EQ : MaterialIcon.MUSIC_NOTE,
                        artX + art / 2f, artY + art / 2f, WsaTheme.withAlpha(glyphColor, 235),
                        NVGFonts.ICON.getIdentifier(), art * 0.42f, Alignment.CENTER_MIDDLE);
            }
            vg.roundedRectangleBorder(artX, artY, art, art, 13f, 1f,
                    Theme.outlineVariant(120), org.nvgu.util.Border.INSIDE);
            float tx = artX + art + 11f;
            float tw = Math.max(40f, x + w - 12f - tx);
            String title = hasTrack && np.title() != null && !np.title().isBlank()
                    ? np.title() : (connected ? "Spotify" : "Spotify not connected");
            String artist = hasTrack && np.artists() != null && !np.artists().isBlank()
                    ? np.artists() : (connected ? "Nothing playing" : "Click Connect to start");
            GuiKit.textFitFont(vg, title, tx, y + 21f, TEXT, 248,
                    NVGFonts.INTER_SEMIBOLD.getIdentifier(), 11.2f, Alignment.LEFT_MIDDLE, tw);
            GuiKit.textFitFont(vg, artist, tx, y + 37f, MUTED, 220,
                    NVGFonts.INTER.getIdentifier(), 9.2f, Alignment.LEFT_MIDDLE, tw);
            float barX = tx;
            float barY = y + 53f;
            float barW = tw;
            long duration = hasTrack ? np.durationMs() : 0L;
            long pos = hasTrack ? SpotifyService.positionMs() : 0L;
            float ratio = duration > 0L ? Math.clamp((float) pos / (float) duration, 0f, 1f) : 0f;
            vg.roundedRectangle(barX, barY, barW, 4f, 2f, Theme.surfaceContainerHighest(210));
            if (ratio > 0f)
                vg.roundedRectangle(barX, barY, Math.max(4f, barW * ratio), 4f, 2f, Theme.accent());
            String left = hasTrack ? formatSpotifyTime(pos) : "--:--";
            String right = hasTrack ? formatSpotifyTime(duration) : "";
            WsaTheme.text(vg, left, barX, y + 65f, MUTED, 200, 8.2f, true,
                    Alignment.LEFT_MIDDLE);
            WsaTheme.text(vg, right, barX + barW, y + 65f, MUTED, 200, 8.2f, true,
                    Alignment.RIGHT_MIDDLE);
        } finally {
            HudLayout.end(vg);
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
        glassPanel(vg, x, y, bw, bh, 12f, 235);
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
        vg.line(screenW / 2f, 0f, screenW / 2f, screenH, 1f, Theme.outlineVariant(70));
        vg.line(0f, screenH / 2f, screenW, screenH / 2f, 1f, Theme.outlineVariant(70));
        if (snapGuideV >= 0f) vg.line(snapGuideV, 0f, snapGuideV, screenH, 1f, ACCENT);
        if (snapGuideH >= 0f) vg.line(0f, snapGuideH, screenW, snapGuideH, 1f, ACCENT);
        for (Map.Entry<String, float[]> e : RECTS.entrySet()) {
            float[] r = e.getValue();
            boolean active = (dragging != null && dragging.equals(e.getKey()))
                    || (resizing != null && resizing.equals(e.getKey()));
            Color outline = active ? ACCENT : Theme.outline();
            vg.roundedRectangleBorder(r[0] - 2f, r[1] - 2f, r[2] + 4f, r[3] + 4f, 10f,
                    1.2f, outline, org.nvgu.util.Border.INSIDE);
            // M3 drag handle pill.
            vg.roundedRectangle(r[0] + r[2] - 8f, r[1] + r[3] / 2f - 11f, 10f, 22f, 5f,
                    active ? ACCENT : Theme.muted(210));
        }
    }

    /** Material 3 tonal HUD surface; blur and translucency are disabled in Performance mode. */
    private static void glassPanel(NVGU vg, float x, float y, float w, float h, float radius, int alpha) {
        if (w <= 0f || h <= 0f || alpha <= 0) return;
        if (effectsEnabled()) {
            try {
                vg.beginEffectBatch();
                WsaTheme.renderPanelEffects(vg, x, y, w, h, radius, Math.clamp(alpha / 255f, 0f, 1f));
                vg.flushEffectBatch();
            } catch (Exception ignored) {
            }
        }
        int fill = effectsEnabled() ? Math.clamp(Math.round(alpha * 0.42f), 0, 255) : 255;
        vg.roundedRectangle(x, y, w, h, radius, Theme.surfaceContainerHigh(fill));
        vg.roundedRectangleBorder(x, y, w, h, radius, 1f, Theme.outlineVariant(92),
                org.nvgu.util.Border.INSIDE);
    }

    private static void flatPanel(NVGU vg, float x, float y, float w, float h, float radius, int alpha) {
        vg.roundedRectangle(x, y, w, h, radius, Theme.surfaceContainerHigh(alpha));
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
            float enter = Math.clamp(WsaTheme.easeEmphasizedDecelerate(age / 220f), 0f, 1f);
            float slide = (1f - enter) * 18f;
            String sub = t.sub() == null ? "" : t.sub();
            boolean hasSub = !sub.isEmpty();
            float titleW = vg.textWidth(t.title(), NVGFonts.INTER_MEDIUM.getIdentifier(), 11f);
            float subW = hasSub ? vg.textWidth(sub, NVGFonts.INTER.getIdentifier(), 10f) : 0f;
            float bw = Math.max(132f, 12f + 24f + 10f + Math.max(titleW, subW) + 16f);
            float bh = hasSub ? 46f : 38f;
            float x = screenW - bw - 12f + slide;
            float ty = y - bh;
            int alpha = Math.round(255f * fade * enter);
            float radius = 19f + bh * 0.12f;
            int panelAlpha = Math.round((effectsEnabled() ? 238f : 255f) * fade * enter);
            glassPanel(vg, x, ty, bw, bh, radius, panelAlpha);
            vg.roundedRectangleBorder(x, ty, bw, bh, radius, 1f, Theme.outlineVariant(Math.round(105f * fade * enter)),
                    org.nvgu.util.Border.INSIDE);
            // Material 3 tonal icon container.
            Color container = t.ok() ? Theme.primaryContainer(alpha) : Theme.errorContainer(alpha);
            Color onContainer = t.ok() ? Theme.onPrimaryContainer() : Theme.onErrorContainer();
            float icx = x + 12f + 12f;
            float icy = ty + bh / 2f;
            vg.circle(icx, icy, 12f, container);
            GuiKit.icon(vg, t.ok() ? MaterialIcon.CHECK : MaterialIcon.WARNING, icx, icy, 13f,
                    onContainer, alpha, Alignment.CENTER_MIDDLE);
            float textX = icx + 12f + 10f;
            if (hasSub) {
                WsaTheme.text(vg, t.title(), textX, ty + bh / 2f - 8f, TEXT, alpha, 11f, true,
                        Alignment.LEFT_MIDDLE);
                WsaTheme.text(vg, sub, textX, ty + bh / 2f + 8f, MUTED, Math.round(alpha * 0.9f), 10f,
                        false, Alignment.LEFT_MIDDLE);
            } else {
                WsaTheme.text(vg, t.title(), textX, icy, TEXT, alpha, 11f, true, Alignment.LEFT_MIDDLE);
            }
            y = ty - 8f;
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
        glassPanel(vg, x, y, panelW, panelH, 16f, 230);
        float line1Y = y + 8f * scale;
        float line2Y = line1Y + graphH + 10f * scale;
        drawSparkline(vg, x + 10f * scale, line1Y, graphW, graphH, FPS_HISTORY, historySize, ACCENT);
        drawSparkline(vg, x + 10f * scale, line2Y, graphW, graphH, PING_HISTORY, historySize, Theme.success());
        WsaTheme.text(vg, "FPS " + mc.getFps(), x + panelW - 10f * scale, line1Y + graphH / 2f,
                TEXT, 220, 10f * scale, true, Alignment.RIGHT_MIDDLE);
        WsaTheme.text(vg, "PING " + currentPing(mc), x + panelW - 10f * scale, line2Y + graphH / 2f,
                TEXT, 220, 10f * scale, true, Alignment.RIGHT_MIDDLE);
        RECTS.put("graph", new float[]{x, y, panelW, panelH});
    }

    private void drawWatermark(NVGU vg) {
        float x = 12f;
        float y = 12f;
        glassPanel(vg, x, y, 92f, 24f, 12f, 230);
        LlwvmLogo.wordmark(vg, x + 10f, y + 12f, 11f, TEXT);
    }

    private static final class ArrayAnim {
        float visible;
        float width;
        boolean primed;
    }

    private static final Map<String, ArrayAnim> ARRAY_ANIMS = new HashMap<>();
    private static long arrayLastFrameAt;
    private static final Map<String, wsa.llwvm.hacks.Module> ARRAY_MODULE_BY_NAME = new HashMap<>();

    /** Eased per-row visibility/width animation; removed modules fade out first. */
    private float animateArrayRow(ArrayAnim anim, float targetVisible, float targetWidth, float dt) {
        float rate = ARRAY_ANIMATE.get() ? 22f : 1000f;
        anim.visible = WsaTheme.approach(anim.visible, targetVisible, dt, rate);
        if (!anim.primed) {
            anim.width = targetWidth;
            anim.primed = true;
        }
        anim.width = WsaTheme.approach(anim.width, targetWidth, dt, rate);
        return anim.visible;
    }

    private void drawArrayList(NVGU vg, float screenW) {
        List<wsa.llwvm.hacks.Module> active = new ArrayList<>();
        ARRAY_MODULE_BY_NAME.clear();
        for (wsa.llwvm.hacks.Module m : WsaBridge.allModules()) {
            ARRAY_MODULE_BY_NAME.put(m.moduleName, m);
            if (m.tempEnabled && m.showOnArray) active.add(m);
        }

        long now = System.currentTimeMillis();
        float dt = arrayLastFrameAt == 0L ? 1f / 60f
                : Math.clamp((now - arrayLastFrameAt) / 1000f, 0.002f, 0.05f);
        arrayLastFrameAt = now;
        float scale = ARRAY_SCALE.getFloat();
        float font = 11.5f * scale;
        float tagFont = 10f * scale;
        float rowH = 17f * scale;
        float right = screenW - ARRAY_X.getFloat();
        float startY = ARRAY_Y.getFloat();
        boolean showTags = ARRAY_TAGS.get();
        String sort = ARRAY_SORT.get();

        List<ArrayRow> entries = new ArrayList<>();
        for (wsa.llwvm.hacks.Module m : active) {
            String tag = showTags ? m.tag() : null;
            boolean hasTag = tag != null && !tag.isBlank();
            float nameW = vg.textWidth(m.moduleName, NVGFonts.INTER_MEDIUM.getIdentifier(), font);
            float tagW = hasTag ? 6f * scale + vg.textWidth(tag, NVGFonts.INTER_MEDIUM.getIdentifier(), tagFont) : 0f;
            float rowW = nameW + tagW + 20f * scale;
            entries.add(new ArrayRow(m, hasTag ? tag : null, rowW, nameW, tagW));
        }
        // Keep just-toggled-off modules around for the slide/fade-out animation.
        if (ARRAY_ANIMATE.get()) {
            for (Map.Entry<String, ArrayAnim> e : new ArrayList<>(ARRAY_ANIMS.entrySet())) {
                ArrayAnim anim = e.getValue();
                if (anim.visible <= 0.005f && entries.stream().noneMatch(r -> r.module().moduleName.equals(e.getKey()))) {
                    ARRAY_ANIMS.remove(e.getKey());
                }
            }
            for (Map.Entry<String, ArrayAnim> e : ARRAY_ANIMS.entrySet()) {
                if (entries.stream().anyMatch(r -> r.module().moduleName.equals(e.getKey()))) continue;
                wsa.llwvm.hacks.Module m = ARRAY_MODULE_BY_NAME.get(e.getKey());
                if (m == null) continue;
                String tag = showTags ? m.tag() : null;
                boolean hasTag = tag != null && !tag.isBlank();
                float nameW = vg.textWidth(m.moduleName, NVGFonts.INTER_MEDIUM.getIdentifier(), font);
                float tagW = hasTag ? 6f * scale + vg.textWidth(tag, NVGFonts.INTER_MEDIUM.getIdentifier(), tagFont) : 0f;
                entries.add(new ArrayRow(m, hasTag ? tag : null,
                        e.getValue().width > 0 ? e.getValue().width : nameW + tagW + 20f * scale, nameW, tagW));
            }
        } else if (!ARRAY_ANIMS.isEmpty()) {
            ARRAY_ANIMS.clear();
        }
        if (entries.isEmpty()) return;

        Comparator<ArrayRow> comparator = switch (sort == null ? "Length" : sort) {
            case "Alphabet" -> Comparator.comparing(r -> r.module().moduleName, String.CASE_INSENSITIVE_ORDER);
            case "Category" -> Comparator.comparingInt((ArrayRow r) ->
                    r.module().moduleCategory == null ? 0 : r.module().moduleCategory.ordinal())
                    .thenComparing(r -> r.module().moduleName, String.CASE_INSENSITIVE_ORDER);
            default -> Comparator.comparingDouble(ArrayRow::rowW).reversed()
                    .thenComparing(r -> r.module().moduleName, String.CASE_INSENSITIVE_ORDER);
        };
        entries.sort(comparator);

        String style = ARRAY_STYLE.get();
        float panelAlpha = Math.clamp(ARRAY_ALPHA.getFloat(), 0.05f, 1f);
        List<Row> rows = new ArrayList<>(entries.size());
        List<ArrayAnim> anims = new ArrayList<>(entries.size());
        float maxW = 0f;
        for (int i = 0; i < entries.size(); i++) {
            ArrayRow e = entries.get(i);
            wsa.llwvm.hacks.Module m = e.module();
            boolean on = m.tempEnabled && m.showOnArray;
            ArrayAnim anim = ARRAY_ANIMS.computeIfAbsent(m.moduleName, ignored -> new ArrayAnim());
            float visible = animateArrayRow(anim, on ? 1f : 0f, e.rowW(), dt);
            anims.add(anim);
            maxW = Math.max(maxW, anim.width);
            rows.add(new Row(right - anim.width + (ARRAY_ANIMATE.get() ? (1f - visible) * 18f : 0f),
                    startY + i * rowH, anim.width, rowH));
        }
        float totalH = rows.size() * rowH;
        float boxX = right - maxW;
        final float alpha = panelAlpha;
        vg.globalAlpha(alpha, () -> {
            boolean plain = !"Glass".equals(style);
            if (!plain && effectsEnabled()) {
                try {
                    vg.beginEffectBatch();
                    WsaTheme.renderConnectedEffects(vg, rows, WsaTheme.R_HUD_SAFE, 0.9f);
                    vg.flushEffectBatch();
                } catch (Exception ignored) {
                }
            }
            if (!plain) {
                WsaTheme.renderConnected(vg, rows, WsaTheme.R_HUD_SAFE, 0.9f);
            } else {
                for (int i = 0; i < rows.size(); i++) {
                    Row r = rows.get(i);
                    ArrayAnim anim = anims.get(i);
                    float radius = Math.min(7f * scale, r.height() * 0.34f);
                    if ("Outline".equals(style)) {
                        vg.roundedRectangle(r.x(), r.y(), r.width(), r.height(), radius,
                                Theme.panel());
                        vg.roundedRectangleBorder(r.x(), r.y(), r.width(), r.height(), radius,
                                1f, Theme.outlineVariant(Math.round(150f * anim.visible)), Border.INSIDE);
                    } else {
                        vg.roundedRectangle(r.x(), r.y(), r.width(), r.height(), radius,
                                Theme.surfaceContainerHigh());
                    }
                }
            }
            for (int i = 0; i < rows.size(); i++) {
                Row r = rows.get(i);
                ArrayRow e = entries.get(i);
                ArrayAnim anim = anims.get(i);
                float centerY = r.y() + r.height() / 2f;
                float nameX = right - 10f * scale - e.nameW() - e.tagW();
                wsa.llwvm.hacks.Module m = e.module();
                Color nameColor = m.tempEnabled ? TEXT : MUTED;
                WsaTheme.text(vg, m.moduleName, nameX, centerY,
                        nameColor, 240, font, false, Alignment.LEFT_MIDDLE);
                if (e.tag() != null) {
                    WsaTheme.text(vg, e.tag(), nameX + e.nameW() + 6f * scale, centerY,
                            MUTED, 205, tagFont, false, Alignment.LEFT_MIDDLE);
                }
                if (ARRAY_CATEGORY_BARS.get()) {
                    int categoryIndex = m.moduleCategory == null ? 0 : m.moduleCategory.ordinal();
                    Color cat = Theme.categorical(categoryIndex);
                    float barW = Math.max(2f, 2.2f * scale);
                    float barH = 9f * scale;
                    vg.roundedRectangle(right - 5.4f * scale, centerY - barH / 2f, barW, barH, barW / 2f,
                            new Color(cat.getRed(), cat.getGreen(), cat.getBlue(),
                                    Math.round(205f * Math.max(0.15f, anim.visible))));
                }
            }
            WsaTheme.text(vg, active.size() + " ACTIVE", right - 6f, startY + totalH + 2f,
                    ACCENT, 185, 9.5f * scale, true, Alignment.RIGHT_TOP);
        });
        RECTS.put("array", new float[]{boxX, startY, maxW, totalH});
    }

    private void drawInfo(NVGU vg, float screenW) {
        List<InfoRow> rows = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (COORDS.get() && mc.player != null) {
            rows.add(new InfoRow("XYZ", String.format(Locale.ROOT, "%.1f  %.1f  %.1f",
                    mc.player.getX(), mc.player.getY(), mc.player.getZ())));
        }
        if (FPS.get()) rows.add(new InfoRow("FPS", Integer.toString(mc.getFps())));
        if (TPS.get()) {
            rows.add(new InfoRow("TPS",
                    String.format(Locale.ROOT, "%.1f", wsa.llwvm.utils.network.ServerTps.tps())));
        }
        if (PING.get() && mc.getConnection() != null) {
            var info = mc.getConnection().getPlayerInfo(mc.getUser().getProfileId());
            rows.add(new InfoRow("PING", (info != null ? info.getLatency() : 0) + " ms"));
        }
        if (POTION_HUD.get() && mc.player != null) {
            for (var effect : mc.player.getActiveEffects()) {
                rows.add(new InfoRow("EFFECT",
                        effect.getEffect().value().getDisplayName().getString()
                                + " " + (effect.getAmplifier() + 1)));
            }
        }
        if (rows.isEmpty()) return;
        float scale = INFO_SCALE.getFloat();
        float labelFont = 8.6f * scale;
        float valueFont = 11.2f * scale;
        float rowH = 18f * scale;
        float padX = 11f * scale;
        float gap = 12f * scale;
        float maxLabel = 0f;
        float maxValue = 0f;
        for (InfoRow row : rows) {
            maxLabel = Math.max(maxLabel, vg.textWidth(row.label(),
                    NVGFonts.INTER_SEMIBOLD.getIdentifier(), labelFont));
            maxValue = Math.max(maxValue, vg.textWidth(row.value(),
                    NVGFonts.INTER_MEDIUM.getIdentifier(), valueFont));
        }
        float width = padX * 2f + maxLabel + gap + maxValue;
        float x = screenW - INFO_X.getFloat() - width;
        float y = INFO_Y.getFloat();
        float h = rows.size() * rowH + 9f * scale;
        glassPanel(vg, x, y, width, h, 14f, 230);
        vg.roundedRectangle(x + 7f * scale, y + 8f * scale, Math.max(2f, 2.2f * scale), h - 16f * scale,
                Math.max(1f, 1.1f * scale), ACCENT);
        for (int i = 0; i < rows.size(); i++) {
            InfoRow row = rows.get(i);
            float centerY = y + 4.5f * scale + i * rowH + rowH / 2f;
            WsaTheme.text(vg, row.label(), x + padX + 2f * scale, centerY, MUTED, 190,
                    labelFont, true, Alignment.LEFT_MIDDLE);
            WsaTheme.text(vg, row.value(), x + width - padX, centerY, TEXT, 240,
                    valueFont, false, Alignment.RIGHT_MIDDLE);
        }
        RECTS.put("info", new float[]{x, y, width, h});
    }

    /** Follows KillAura's target beside the player, with glass, face skin and hit feedback. */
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
            clearTargetState();
            return;
        }

        float scale = TARGET_SCALE.getFloat();
        float w = 226f * scale;
        float h = 68f * scale;
        float radius = 18f * scale;
        boolean editor = isEditorActive();
        long now = System.nanoTime();
        float dt = lastTargetNanos == 0 ? 0.016f
                : Math.clamp((now - lastTargetNanos) / 1_000_000_000f, 0f, 0.05f);
        lastTargetNanos = now;

        float screenW = NanoVGManager.getScaledScreenWidth();
        float screenH = NanoVGManager.getScaledScreenHeight();
        float desiredX = TARGET_X.getFloat();
        float desiredY = TARGET_Y.getFloat();
        if (!editor) {
            float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
            var pos = player.getPosition(partial);
            float[] screen = new float[3];
            if (!RenderUtil.INSTANCE.renderedWorldToScreen(
                    pos.x, pos.y + player.getBbHeight() * 0.55, pos.z, screen)) {
                clearTargetState();
                return;
            }
            float sx = NanoVGManager.fromFramebufferX(screen[0]);
            float sy = NanoVGManager.fromFramebufferY(screen[1]);
            if (sx < -96f || sx > screenW + 96f || sy < -96f || sy > screenH + 96f) {
                clearTargetState();
                return;
            }
            float sideOffset = 44f * scale;
            // Beside the target: right normally, flipping left when the panel would clip.
            desiredX = sx + sideOffset;
            if (desiredX + w > screenW - 8f) desiredX = sx - sideOffset - w;
            desiredY = sy - h * 0.5f;
            desiredX = Math.clamp(desiredX, 8f, Math.max(8f, screenW - w - 8f));
            desiredY = Math.clamp(desiredY, 8f, Math.max(8f, screenH - h - 8f));
        }

        UUID id = player.getUUID();
        float health = player.getHealth();
        float maxHealth = Math.max(1f, player.getMaxHealth());
        float ratio = Math.clamp(health / maxHealth, 0f, 1f);
        if (!id.equals(lastTargetId)) {
            resetHeadRequest();
            lastTargetId = id;
            dispX = desiredX;
            dispY = desiredY;
            appear = editor ? 1f : 0f;
            lastTargetHealth = health;
            lastTargetHurtTime = player.hurtTime;
            damageFlashStartNanos = 0L;
            dispTargetHealth = ratio;
            PARTICLES.clear();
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
        dispTargetHealth = WsaTheme.approach(dispTargetHealth, ratio, dt, 9f);
        float shownRatio = Math.clamp(dispTargetHealth, 0f, 1f);
        float x = dispX;
        float y = dispY + (1f - appear) * 10f * scale;

        // Hit feedback: health drop or a fresh hurt-time pulse on the current target.
        int hurtTime = player.hurtTime;
        boolean damaged = health < lastTargetHealth - 0.01f
                || (hurtTime > lastTargetHurtTime && hurtTime >= 8);
        if (!editor && damaged) {
            damageFlashStartNanos = now;
            lastParticleNanos = now;
            spawnDamageParticles(x, y, w, h, scale);
        }
        lastTargetHealth = health;
        lastTargetHurtTime = hurtTime;

        float flash = 0f;
        if (damageFlashStartNanos != 0L) {
            float elapsed = (now - damageFlashStartNanos) / 1_000_000_000f;
            if (elapsed >= DAMAGE_FLASH_SECONDS) {
                damageFlashStartNanos = 0L;
            } else {
                float t = 1f - elapsed / DAMAGE_FLASH_SECONDS;
                flash = t * t;
            }
        }
        float fade = Math.clamp(appear, 0f, 1f);
        Color healthColor = healthColour(ratio);
        float pulse = 0.5f + 0.5f * (float) Math.sin(now * 0.0000000032);
        Color glowColor = Theme.mix(ACCENT, healthColor, 0.55f);
        final float targetX = x;
        final float targetY = y;
        final float targetFlash = flash;
        final float healthRatio = ratio;

        vg.globalAlpha(fade, () -> {
            if (effectsEnabled()) {
                vg.beginEffectBatch();
                vg.shadowRoundedRectangle(targetX, targetY, w, h, radius, 18f * scale,
                        1.2f * scale, 0f, 1.5f * scale,
                        WsaTheme.withAlpha(glowColor, Math.round(62f + 34f * pulse)));
                if (targetFlash > 0.01f) {
                    vg.shadowRoundedRectangle(targetX - 2f * scale, targetY - 2f * scale,
                            w + 4f * scale, h + 4f * scale, radius + 2f * scale,
                            24f * scale, 2f * scale, 0f, 0f,
                            WsaTheme.withAlpha(DANGER, Math.round(150f * targetFlash)));
                }
                WsaTheme.renderPanelEffects(vg, targetX, targetY, w, h, radius, 1f);
                vg.flushEffectBatch();
            }

            Color panelTop = Theme.mix(Theme.surfaceContainerHigh(), glowColor, 0.16f);
            Color panelBottom = Theme.mix(Theme.surfaceContainerLow(), healthColor, 0.05f);
            int panelFill = effectsEnabled() ? Math.round(118f + 26f * targetFlash) : 255;
            NVGUColour panelGradient = vg.linearGradient(targetX, targetY, w, h,
                    WsaTheme.withAlpha(panelTop, panelFill), WsaTheme.withAlpha(panelBottom, panelFill),
                    org.nvgu.util.LinearGradientDirection.TOP_TO_BOTTOM);
            vg.roundedRectangle(targetX, targetY, w, h, radius, panelGradient);
            vg.roundedRectangleBorder(targetX, targetY, w, h, radius, 1f,
                    WsaTheme.withAlpha(Theme.outlineVariant(), 118), org.nvgu.util.Border.INSIDE);

            if (targetFlash > 0.01f) {
                vg.roundedRectangle(targetX, targetY, w, h, radius,
                        WsaTheme.withAlpha(DANGER, Math.round(42f * targetFlash)));
                vg.roundedRectangleBorder(targetX, targetY, w, h, radius, 1.6f * scale,
                        WsaTheme.withAlpha(DANGER, Math.round(235f * targetFlash)), org.nvgu.util.Border.INSIDE);
            }

            float headSize = 46f * scale;
            float headX = targetX + 11f * scale;
            float headY = targetY + 11f * scale;
            vg.roundedRectangle(headX - 3f * scale, headY - 3f * scale, headSize + 6f * scale,
                    headSize + 6f * scale, 15f * scale,
                    WsaTheme.withAlpha(glowColor, 44));
            String headTex = ensureHeadTexture(vg, player);
            if (headTex != null) {
                try {
                    vg.texturedRoundedRectangle(headX, headY, headSize, headSize, 12f * scale, headTex);
                } catch (Exception ignored) {
                    drawFallbackHead(vg, player, headX, headY, headSize, scale);
                }
            } else {
                drawFallbackHead(vg, player, headX, headY, headSize, scale);
            }
            vg.roundedRectangleBorder(headX - 1f, headY - 1f, headSize + 2f * scale,
                    headSize + 2f * scale, 13f * scale, 2f * scale,
                    WsaTheme.withAlpha(healthColor, Math.round(190f + 55f * targetFlash)),
                    org.nvgu.util.Border.INSIDE);

            float textX = headX + headSize + 12f * scale;
            float rightEdge = targetX + w - 12f * scale;
            String name = player.getName().getString();
            float nameSize = 13.5f * scale;
            String hpText = String.format(Locale.ROOT, "%.1f", health);
            float hpSize = 12.5f * scale;
            String hpFont = NVGFonts.INTER_MEDIUM.getIdentifier();
            float hpWidth = vg.textWidth(hpText, hpFont, hpSize);
            GuiKit.icon(vg, MaterialIcon.HEART, rightEdge - hpWidth - 4f * scale, targetY + 17f * scale,
                    10f * scale, healthColor, 240, Alignment.RIGHT_MIDDLE);
            GuiKit.textFit(vg, hpText, rightEdge, targetY + 11.5f * scale, healthColor, 250,
                    hpSize, true, Alignment.RIGHT_TOP, 58f * scale);
            float nameMax = Math.max(20f * scale, rightEdge - hpWidth - 16f * scale - textX);
            GuiKit.textFit(vg, name, textX, targetY + 10.5f * scale, TEXT, 250,
                    nameSize, true, Alignment.LEFT_TOP, nameMax);

            float barX = textX;
            float barY = targetY + 34f * scale;
            float barW = rightEdge - barX;
            float barH = 8f * scale;
            vg.roundedRectangle(barX, barY, barW, barH, barH / 2f,
                    WsaTheme.withAlpha(Theme.surfaceContainerHighest(), effectsEnabled() ? 150 : 255));
            vg.roundedRectangleBorder(barX, barY, barW, barH, barH / 2f, 1f,
                    WsaTheme.withAlpha(Theme.outlineVariant(), 70), org.nvgu.util.Border.INSIDE);
            float fillW = barW * Math.clamp(shownRatio, 0f, 1f);
            if (fillW > 0.5f) {
                float clampedFill = Math.max(fillW, barH);
                Color fillStart = Theme.mix(healthColor, Color.WHITE, 0.12f);
                Color fillEnd = healthColor;
                NVGUColour fillGradient = vg.linearGradient(barX, barY, clampedFill, barH,
                        WsaTheme.withAlpha(fillStart, 250), WsaTheme.withAlpha(fillEnd, 250),
                        org.nvgu.util.LinearGradientDirection.LEFT_TO_RIGHT);
                vg.roundedRectangle(barX, barY, Math.min(clampedFill, barW), barH, barH / 2f, fillGradient);
                float capX = barX + Math.min(clampedFill, barW) - barH / 2f;
                vg.circle(capX, barY + barH / 2f, barH * 0.30f,
                        new Color(255, 255, 255, 175));
                vg.circle(barX + Math.min(clampedFill, barW) * 0.5f, barY + barH * 0.30f,
                        barH * 0.16f, new Color(255, 255, 255, 85));
            }
            float dist = mc.player.distanceTo(player);
            GuiKit.icon(vg, MaterialIcon.CORDS, textX, targetY + 49.5f * scale, 10f * scale,
                    MUTED, 215, Alignment.LEFT_MIDDLE);
            WsaTheme.text(vg, String.format(Locale.ROOT, "%.1f m", dist),
                    textX + 13f * scale, targetY + 45f * scale, MUTED, 225,
                    9.8f * scale, false, Alignment.LEFT_TOP);
            String status = String.format(Locale.ROOT, "%.0f%%", healthRatio * 100f);
            WsaTheme.text(vg, status, rightEdge, targetY + 45f * scale, healthColor, 230,
                    9.8f * scale, true, Alignment.RIGHT_TOP);
            float dotX = textX + vg.textWidth(String.format(Locale.ROOT, "%.1f m", dist),
                    NVGFonts.INTER.getIdentifier(), 9.8f * scale) + 21f * scale;
            float dotAlpha = 130f + 110f * pulse;
            vg.circle(dotX, targetY + 50f * scale, 5.2f * scale,
                    WsaTheme.withAlpha(glowColor, Math.round(dotAlpha * 0.28f)));
            vg.circle(dotX, targetY + 50f * scale, 2.2f * scale,
                    WsaTheme.withAlpha(glowColor, Math.round(dotAlpha)));

            drawDamageParticles(vg, now, 1f);
            RECTS.put("target", new float[]{targetX, targetY, w, h});
        });
    }

    private static Color healthColour(float ratio) {
        float r = Math.clamp(ratio, 0f, 1f);
        if (r >= 0.5f) return Theme.mix(Theme.warning(), OK, (r - 0.5f) * 2f);
        return Theme.mix(DANGER, Theme.warning(), r * 2f);
    }

    private static void clearTargetState() {
        lastTargetId = null;
        lastTargetHealth = -1f;
        dispTargetHealth = 1f;
        lastTargetHurtTime = 0;
        appear = 0f;
        damageFlashStartNanos = 0L;
        PARTICLES.clear();
        resetHeadRequest();
    }

    private static void resetHeadRequest() {
        headRequestGeneration++;
        headRequestPending = false;
        closeQuietly(headPendingStream);
        headPendingStream = null;
    }

    private static void closeQuietly(InputStream stream) {
        if (stream == null) return;
        try {
            stream.close();
        } catch (IOException ignored) {
        }
    }

    private static void spawnDamageParticles(float x, float y, float w, float h, float scale) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int count = 14 + random.nextInt(5);
        for (int i = 0; i < count; i++) {
            HudParticle p = new HudParticle();
            if (random.nextFloat() < 0.55f) {
                p.x = x + random.nextFloat() * w;
                p.y = y + h * (0.15f + random.nextFloat() * 0.7f);
            } else {
                p.x = x + w * (0.1f + random.nextFloat() * 0.85f);
                p.y = y + h * (0.1f + random.nextFloat() * 0.35f);
            }
            float angle = random.nextFloat() * (float) Math.PI * 2f;
            float speed = (18f + random.nextFloat() * 52f) * scale;
            p.vx = (float) Math.cos(angle) * speed * 0.7f;
            p.vy = -(22f + random.nextFloat() * 58f) * scale;
            p.size = (1.4f + random.nextFloat() * 2.6f) * scale;
            p.life = 0.42f + random.nextFloat() * 0.32f;
            p.accent = random.nextFloat() < 0.22f;
            PARTICLES.add(p);
        }
    }

    private static void drawDamageParticles(NVGU vg, long now, float fade) {
        if (PARTICLES.isEmpty()) return;
        if (lastParticleNanos == 0L) lastParticleNanos = now;
        float step = Math.clamp((now - lastParticleNanos) / 1_000_000_000f, 0f, 0.05f);
        lastParticleNanos = now;
        if (step <= 0f) step = 0.016f;
        for (int i = PARTICLES.size() - 1; i >= 0; i--) {
            HudParticle p = PARTICLES.get(i);
            p.age += step;
            if (p.age >= p.life) {
                PARTICLES.remove(i);
                continue;
            }
            float drag = (float) Math.exp(-2.6f * step);
            p.vx *= drag;
            p.vy = p.vy * drag + 26f * step;
            p.x += p.vx * step;
            p.y += p.vy * step;
            float t = 1f - p.age / p.life;
            int alpha = (int) (235f * t * t * fade);
            if (alpha <= 2) continue;
            Color c = p.accent ? ACCENT : DANGER;
            vg.circle(p.x, p.y, Math.max(0.5f, p.size * (0.45f + 0.55f * t)),
                    new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha));
        }
    }

    private void drawFallbackHead(NVGU vg, net.minecraft.world.entity.player.Player player,
                                  float x, float y, float size, float scale) {
        vg.roundedRectangle(x, y, size, size, 11f * scale, ACCENT);
        String name = player.getName().getString();
        String initial = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT);
        WsaTheme.text(vg, initial, x + size / 2f, y + size / 2f,
                Theme.onPrimary(), 255, 17f * scale, true, Alignment.CENTER_MIDDLE);
    }

    /** Uploads the target's 8x8 face (+hat overlay) via the skin manager pipeline, once per player. */
    private String ensureHeadTexture(NVGU vg, net.minecraft.world.entity.player.Player player) {
        UUID id = player.getUUID();
        String key = "llwvm-head-" + id.toString().toLowerCase(Locale.ROOT);
        if (vg.hasTexture(key)) return key;

        if (headPendingStream != null && id.equals(headRequestId)) {
            InputStream stream = headPendingStream;
            headPendingStream = null;
            try {
                vg.createTexture(key, stream);
            } catch (Exception ignored) {
            } finally {
                closeQuietly(stream);
            }
            if (vg.hasTexture(key)) {
                HEAD_FAILED_AT.remove(id);
                return key;
            }
            HEAD_FAILED_AT.put(id, System.currentTimeMillis());
            return null;
        }

        Long failedAt = HEAD_FAILED_AT.get(id);
        if (failedAt != null && System.currentTimeMillis() - failedAt < 30_000L) return null;
        if (id.equals(headRequestId) && headRequestPending) return null;

        headRequestId = id;
        long generation = ++headRequestGeneration;
        headRequestPending = true;
        StreamConverter.getPlayerFaceAsInputStream(player, inputStream -> {
            if (generation != headRequestGeneration || !id.equals(lastTargetId)) {
                closeQuietly(inputStream);
                return;
            }
            headRequestPending = false;
            if (inputStream == null) {
                HEAD_FAILED_AT.put(id, System.currentTimeMillis());
                return;
            }
            closeQuietly(headPendingStream);
            headPendingStream = inputStream;
        });
        return null;
    }

    private record InfoRow(String label, String value) {}
    private record ArrayRow(wsa.llwvm.hacks.Module module, String tag, float rowW, float nameW, float tagW) {}
    private record Row(float x, float y, float width, float height) implements WsaTheme.ConnectedGlassRect {}
}
