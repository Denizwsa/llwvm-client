package gg.llwvm.gui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import gg.llwvm.LlwvmClient;
import gg.llwvm.bridge.WsaBridge;
import gg.llwvm.core.ConfigManager;
import gg.llwvm.core.Setting;
import gg.llwvm.feature.grim.BypassLab;
import gg.llwvm.feature.grim.GrimFeedback;
import gg.llwvm.feature.music.LyricsService;
import gg.llwvm.feature.music.MusicPlayer;
import gg.llwvm.feature.music.SpotifyService;
import gg.llwvm.feature.profile.ServerProfiles;
import gg.llwvm.feature.tools.KeyConflicts;
import java.awt.Color;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;
import org.nvgu.util.Border;
import org.nvgu.util.LinearGradientDirection;
import org.nvgu.util.NVGUColour;
import wsa.llwvm.Client;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.nanovg.MaterialIcon;
import wsa.llwvm.utils.nanovg.NVGFonts;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.WsaTheme;
import wsa.llwvm.utils.value.ListValue;
import wsa.llwvm.utils.value.SettingValue;

/** NanoVG client workspace: modules, settings, configs, HUD, profiles, tools and theme. */
public final class ClickGui extends Screen {
    private static final float BODY_ROW_H = 36f;
    private static final float SETTING_ROW_GAP = 4f;
    private static final List<ModuleCategory> CATEGORIES = List.of(ModuleCategory.values());

    private static final Map<ModuleCategory, Setting.Number> COL_X =
            new EnumMap<>(ModuleCategory.class);
    private static final Map<ModuleCategory, Setting.Number> COL_Y =
            new EnumMap<>(ModuleCategory.class);

    static {
        int i = 0;
        for (ModuleCategory c : ModuleCategory.values()) {
            COL_X.put(c, new Setting.Number("Col " + c.name() + " X",
                    24f + i * 174f, 0.0, 4000.0, 1.0));
            COL_Y.put(c, new Setting.Number("Col " + c.name() + " Y", 72.0, 0.0, 4000.0, 1.0));
            i++;
        }
    }

    private static final Setting.Text FAVORITES = new Setting.Text("Favorite Modules", "");

    private static Set<String> favorites() {
        Set<String> out = new HashSet<>();
        String raw = FAVORITES.get();
        if (raw != null && !raw.isBlank()) {
            for (String n : raw.split(",")) {
                String t = n.trim();
                if (!t.isEmpty()) out.add(t);
            }
        }
        return out;
    }

    private static void toggleFavorite(Module m) {
        Set<String> favs = favorites();
        if (!favs.remove(m.moduleName)) favs.add(m.moduleName);
        FAVORITES.set(String.join(",", favs));
        ConfigManager.save();
    }

    private static boolean fuzzyMatch(String q, String name) {
        int j = 0;
        for (int i = 0; i < name.length() && j < q.length(); i++) {
            if (name.charAt(i) == q.charAt(j)) j++;
        }
        return j == q.length();
    }

    public static List<Setting<?>> columnSettings() {
        List<Setting<?>> out = new ArrayList<>();
        for (ModuleCategory c : ModuleCategory.values()) {
            out.add(COL_X.get(c));
            out.add(COL_Y.get(c));
        }
        out.add(FAVORITES);
        return out;
    }

    private static Color ACCENT = Theme.accent();
    private static Color TEXT = Theme.text();
    private static Color MUTED = Theme.muted();
    private static Color OK = Theme.ok();
    private static Color LINE = Theme.line();
    private static Color DANGER = Theme.danger();

    private static void syncTheme() {
        ACCENT = Theme.accent();
        TEXT = Theme.text();
        MUTED = Theme.muted();
        OK = Theme.ok();
        LINE = Theme.line();
        DANGER = Theme.danger();
    }

    private static Color categoryColor(ModuleCategory category) {
        if (category == null) return ACCENT;
        return Theme.categorical(category.ordinal());
    }

    private record Control(float x, float y, float w, float h, SettingValue<?> setting,
                           Module toggleModule, float barX, float barW) {}
    private record RectHit(float x, float y, float w, float h, String id) {}
    private record ModuleHit(Module module, ModuleCategory category,
                             float x, float y, float w, float h,
                             float toggleX, float toggleY, float toggleW, float toggleH,
                             float favX, float favY, float favW, float favH) {}

    private enum Tab { MODULES, CONFIGS, HUD, PROFILES, MUSIC, TOOLS, THEME }
    private Tab tab = Tab.MODULES;

    private void setTab(Tab next) {
        if (next == null) return;
        if (next != tab) {
            tab = next;
            tabChangedAt = System.currentTimeMillis();
        }
        resetFocus();
    }

    public void openHudTab() { setTab(Tab.HUD); }
    public void openMusicTab() { setTab(Tab.MUSIC); }
    public void openToolsTab() { setTab(Tab.TOOLS); }
    public void openThemeTab() { setTab(Tab.THEME); }

    private void resetFocus() {
        settingsModule = null;
        colorSetting = null;
        editingText = null;
        capturingKey = null;
        editingConfigName = false;
        profileFocus = 0;
        themeInputFocused = false;
        themeScroll = 0f;
        profileScroll = 0f;
        draggingNumber = null;
        draggingColor = null;
        pendingControl = null;
        draggingMusicSeek = false;
        draggingMusicVolume = false;
        musicPendingSeek = -1f;
        musicPendingVolume = -1f;
        musicBrowserOpen = false;
        musicBrowserHits.clear();
        spotifyDialogOpen = false;
        spotifyDialogHits.clear();
        if (minecraft != null) minecraft.onTextInputFocusChange(this, false);
    }

    private String search = "";
    private boolean searchFocused;
    private boolean activeOnly;
    private Module settingsModule;
    private ModuleCategory focusCategory = ModuleCategory.Combat;
    private Module focusModule;
    private ModuleCategory filterCategory = ModuleCategory.Combat;
    private long panelOpenedAt;

    private Control moduleSwitch;
    private RectHit inspectorFavHit;
    private RectHit closeHit;
    private SettingValue<?> draggingNumber;
    private float draggingBarX;
    private float draggingBarW = 1f;
    private float settingsViewH;
    private float settingsThumbX;
    private float settingsThumbY;
    private float settingsThumbW;
    private float settingsThumbH;
    private float settingsTrackY;
    private float settingsTrackH;
    private boolean draggingSettingsScrollbar;
    private float settingsScrollbarOffsetY;
    private float hudPanelX;
    private float hudPanelY;
    private float hudPanelW;
    private float hudPanelH;
    private float lastMouseX = -1000f;
    private float lastMouseY = -1000f;
    private long screenOpenedAt;
    private long tabChangedAt;
    private long colorPickerOpenedAt;
    private long musicBrowserOpenedAt;
    private boolean screenShown;
    private float contentReveal = 1f;
    private float navIndicatorX = Float.NaN;
    private float searchFocusT;
    private long lastRenderNanos;
    private float frameDt;
    private final Map<Module, Float> switchAnim = new HashMap<>();
    private final Map<String, Float> anims = new HashMap<>();
    private double dragStartX;
    private double dragStartValue;
    private float settingsScroll;
    private float settingsMaxScroll;
    private float settingsPanelX;
    private float settingsPanelY;
    private float settingsPanelW;
    private float settingsPanelH;
    private float settingsHeaderH = 78f;
    private boolean scrollingPanel;
    private float hudScroll;
    private float hudMaxScroll;
    private boolean scrollingHud;
    private float hudScrollStartY;
    private float hudScrollStartValue;
    private String pendingHudSetting;
    private float pendingHudY;
    private Control pendingControl;
    private float pendingX;
    private float pendingY;
    private boolean pendingRight;
    private float scrollStartY;
    private float scrollStartValue;
    private SettingValue<?> capturingKey;
    private SettingValue<?> editingText;
    private String textBuffer = "";
    private SettingValue<?> colorSetting;
    private SettingValue<?> draggingColor;
    private int draggingColorComponent;
    private String configName = "default";
    private boolean closeRequested;
    private boolean editingConfigName;
    private float guiW;
    private float guiH;

    private float winX;
    private float winY;
    private float winW;
    private float winH;
    private float contentX;
    private float contentY;
    private float contentW;
    private float contentH;

    private float searchX;
    private float searchY;
    private float searchW;
    private float searchH;
    private float browserX;
    private float browserY;
    private float browserW;
    private float browserH;
    private float moduleViewY;
    private float moduleViewH;
    private float moduleScroll;
    private float moduleMaxScroll;
    private float moduleTrackY;
    private float moduleTrackH;
    private float moduleThumbY;
    private float moduleThumbH;
    private boolean draggingModuleScrollbar;
    private float moduleScrollbarOffsetY;

    private float configScroll;
    private float configMaxScroll;
    private float configPanelX;
    private float configPanelY;
    private float configPanelW;
    private float configPanelH;
    private boolean onlineTab;
    private String configFeedback = "";
    private final Map<String, Integer> onlineModuleCache = new HashMap<>();
    private String selectedConfig;
    private final List<Control> controls = new ArrayList<>();
    private final List<ModuleHit> moduleHits = new ArrayList<>();
    private final List<RectHit> chipHits = new ArrayList<>();
    private final List<RectHit> tabHits = new ArrayList<>();
    private final List<RectHit> configHits = new ArrayList<>();
    private final List<RectHit> hudHits = new ArrayList<>();
    private final List<RectHit> colorHits = new ArrayList<>();
    private final List<RectHit> profileHits = new ArrayList<>();
    private final List<RectHit> toolHits = new ArrayList<>();
    private final List<RectHit> themeHits = new ArrayList<>();
    private String profilePattern = "";
    private String profileConfig = "";
    private int profileFocus;
    private String profileFeedback = "";
    private float profileScroll;
    private float profileMaxScroll;
    private float profileListX;
    private float profileListY;
    private float profileListW;
    private float profileListH;
    private String themeInput = "";
    private boolean themeInputFocused;
    private String themeFeedback = "";
    private float themeScroll;
    private float themeMaxScroll;
    private float themeCardX;
    private float themeCardY;
    private float themeCardW;
    private float themeCardH;

    private final List<RectHit> musicHits = new ArrayList<>();
    private final List<RectHit> musicBrowserHits = new ArrayList<>();
    private final List<Path> musicQuickDirs = new ArrayList<>();
    private float musicScroll;
    private float musicMaxScroll;
    private float musicListX;
    private float musicListY;
    private float musicListW;
    private float musicListH;
    private float musicSeekX;
    private float musicSeekW;
    private float musicVolumeX;
    private float musicVolumeW;
    private boolean draggingMusicSeek;
    private boolean draggingMusicVolume;
    private float musicPendingSeek = -1f;
    private float musicPendingVolume = -1f;
    private String musicFeedback = "";
    private boolean musicBrowserOpen;
    private Path musicBrowserDir;
    private List<Path> musicBrowserEntries = new ArrayList<>();
    private float musicBrowserScroll;
    private float musicBrowserMaxScroll;
    private final List<RectHit> spotifyDialogHits = new ArrayList<>();
    private boolean spotifyDialogOpen;
    private long spotifyDialogOpenedAt;

    private String musicArtUrl = "";
    private String musicArtTexture = "";
    private String spotifyFeedback = "";
    private int musicLibTab;
    private boolean musicLibDetail;
    private String musicLibDetailId = "";

    public ClickGui() { super(Component.literal("Llwvm Client")); }

    @Override public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (closeRequested) {
            closeRequested = false;
            MusicPlayer.persist();
            LlwvmClient.toggleGui();
        }
    }

    private void setSearchFocused(boolean focused) {
        if (searchFocused == focused) return;
        searchFocused = focused;
        if (minecraft != null) minecraft.onTextInputFocusChange(this, focused);
    }

    @Override
    protected void init() {
        super.init();
        guiW = NanoVGManager.getScaledScreenWidth();
        guiH = NanoVGManager.getScaledScreenHeight();
        if (!screenShown) {
            screenShown = true;
            screenOpenedAt = System.currentTimeMillis();
            tabChangedAt = screenOpenedAt;
            navIndicatorX = Float.NaN;
        }
        lastRenderNanos = System.nanoTime();
        if (settingsModule == null && focusModule != null) settingsModule = focusModule;
        if (Client.nanoVgManager != null) Client.nanoVgManager.load(this::render);
    }

    @Override
    public void removed() {
        screenShown = false;
        closeRequested = false;
        setSearchFocused(false);
        search = "";
        moduleScroll = 0f;
        super.removed();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        guiW = NanoVGManager.getScaledScreenWidth();
        guiH = NanoVGManager.getScaledScreenHeight();
        if (Client.nanoVgManager != null) Client.nanoVgManager.load(this::render);
    }

    private float animStable(String key, float target, float speed) {
        float previous = anims.getOrDefault(key, target);
        float value = WsaTheme.approach(previous, target, frameDt, speed);
        if (Math.abs(target - value) < 0.002f) value = target;
        anims.put(key, value);
        return value;
    }

    private float animFromZero(String key, float target, float speed) {
        float previous = anims.getOrDefault(key, 0f);
        float value = WsaTheme.approach(previous, target, frameDt, speed);
        if (Math.abs(target - value) < 0.002f) value = target;
        anims.put(key, value);
        return value;
    }

    private void computeLayout() {
        long now = System.currentTimeMillis();
        float appear = WsaTheme.easeEmphasizedDecelerate((now - screenOpenedAt) / 180f);
        // One bounded floating window: never stretches into the screen corners.
        float baseW = Math.min(1120f, Math.max(300f, guiW * 0.88f));
        float baseH = Math.min(680f, Math.max(260f, guiH * 0.88f));
        baseW = Math.min(baseW, Math.max(280f, guiW - 24f));
        baseH = Math.min(baseH, Math.max(240f, guiH - 24f));
        float scale = 0.97f + 0.03f * appear;
        winW = baseW * scale;
        winH = baseH * scale;
        winX = (guiW - winW) * 0.5f;
        winY = (guiH - winH) * 0.5f + (1f - appear) * 6f;
        contentX = winX + 20f;
        contentW = Math.max(220f, winW - 40f);
        contentY = winY + 82f;
        contentH = Math.max(140f, winY + winH - 30f - contentY);
    }
    private void render(NVGU vg) {
        syncTheme();
        controls.clear();
        moduleHits.clear();
        chipHits.clear();
        tabHits.clear();
        configHits.clear();
        hudHits.clear();
        colorHits.clear();
        profileHits.clear();
        toolHits.clear();
        themeHits.clear();
        musicHits.clear();
        musicBrowserHits.clear();
        spotifyDialogHits.clear();
        moduleSwitch = null;
        inspectorFavHit = null;
        closeHit = null;
        long nowNanos = System.nanoTime();
        frameDt = lastRenderNanos == 0 ? 0.016f
                : Math.clamp((nowNanos - lastRenderNanos) / 1_000_000_000f, 0f, 0.05f);
        lastRenderNanos = nowNanos;
        if (minecraft != null && minecraft.mouseHandler != null && minecraft.getWindow() != null) {
            lastMouseX = NanoVGManager.toScaledMouseX(minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()));
            lastMouseY = NanoVGManager.toScaledMouseY(minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()));
        }
        long nowMs = System.currentTimeMillis();
        float screenT = WsaTheme.easeEmphasizedDecelerate((nowMs - screenOpenedAt) / 180f);
        float revealAt = Math.max(tabChangedAt, screenOpenedAt);
        contentReveal = WsaTheme.easeEmphasizedDecelerate((nowMs - revealAt) / 140f);
        Theme.backdrop(vg, guiW, guiH, 12f, Math.round(122 * Math.clamp(screenT, 0f, 1f)));
        computeLayout();
        final float sT = Math.clamp(screenT, 0f, 1f);
        final float cT = Math.clamp(contentReveal, 0f, 1f);
        boolean glass = GuiKit.glass();
        final float screenAlpha = glass ? 0.40f + 0.60f * sT : 1f;
        final float contentAlpha = glass ? 0.55f + 0.45f * cT : 1f;
        vg.globalAlpha(screenAlpha, () -> {
            renderShell(vg);
            float savedY = contentY;
            float savedH = contentH;
            float drop = glass ? (1f - cT) * 6f : 0f;
            contentY += drop;
            contentH -= drop;
            vg.globalAlpha(contentAlpha, () -> {
                switch (tab) {
                    case MODULES -> renderModules(vg);
                    case CONFIGS -> renderConfigs(vg);
                    case HUD -> renderHudSettings(vg);
                    case PROFILES -> renderProfiles(vg);
                    case MUSIC -> renderMusic(vg);
                    case TOOLS -> renderTools(vg);
                    case THEME -> renderTheme(vg);
                }
            });
            contentY = savedY;
            contentH = savedH;
            if (colorSetting != null) renderColorPicker(vg);
            renderFooter(vg);
            if (tab == Tab.MUSIC && musicBrowserOpen) renderMusicBrowser(vg);
            if (tab == Tab.MUSIC && spotifyDialogOpen) renderSpotifyDialog(vg);
        });
    }

    private void renderShell(NVGU vg) {
        // Material 3 app shell: one floating tonal-glass window with a browser-style tab strip.
        float radius = 24f;
        Color shellColor = GuiKit.glass()
                ? Theme.mix(Theme.surfaceContainerLow(), Theme.primaryContainer(), 0.07f)
                : Theme.surfaceContainerLow();
        vg.roundedRectangle(winX, winY, winW, winH, radius,
                GuiKit.surface(shellColor, 172));
        vg.roundedRectangleBorder(winX, winY, winW, winH, radius, 1f,
                Theme.outlineVariant(GuiKit.glass() ? 112 : 130), Border.INSIDE);
        // Top browser-style tab strip
        float stripY = winY + 8f;
        float stripH = 32f;
        float closeS = 32f;
        float closeX = winX + winW - 14f - closeS;
        float closeY = stripY;
        float brandX = winX + 16f;
        float brandCy = stripY + stripH / 2f;
        float tabsStartX;
        if (winW >= 700f) {
            LlwvmLogo.wordmark(vg, brandX, brandCy, 11f, TEXT);
            tabsStartX = brandX + LlwvmLogo.wordmarkWidth(vg, 11f) + 14f;
        } else {
            float markSize = 17f;
            LlwvmLogo.mark(vg, brandX, brandCy - markSize / 2f, markSize);
            tabsStartX = brandX + markSize + 10f;
        }
        float tabsEndX = closeX - 8f;
        Tab[] tabs = Tab.values();
        float tabGap = 4f;
        float tabAreaW = Math.max(60f, tabsEndX - tabsStartX);
        float tabW = (tabAreaW - tabGap * (tabs.length - 1)) / tabs.length;
        if (tabW < 32f) {
            tabGap = 1f;
            tabW = (tabAreaW - tabGap * (tabs.length - 1)) / tabs.length;
        }
        tabW = Math.clamp(tabW, 22f, 126f);
        boolean tabIcons = tabW >= 72f;
        float targetTabX = tabsStartX + tab.ordinal() * (tabW + tabGap);
        if (Float.isNaN(navIndicatorX)) navIndicatorX = targetTabX;
        navIndicatorX = WsaTheme.approach(navIndicatorX, targetTabX, frameDt, 15f);
        if (Math.abs(navIndicatorX - targetTabX) < 0.25f) navIndicatorX = targetTabX;
        // M3 active tab indicator slides horizontally between browser tabs.
        vg.roundedRectangle(navIndicatorX, stripY, tabW, stripH, 11f,
                GuiKit.surface(Theme.secondaryContainer(), 198));
        float tx = tabsStartX;
        float tabMidY = stripY + stripH / 2f;
        for (Tab t : tabs) {
            boolean active = t == tab;
            boolean hover = contains(tx, stripY, tabW, stripH, lastMouseX, lastMouseY);
            float hoverT = animStable("navhover:" + t.name(), hover && !active ? 1f : 0f, 18f);
            if (hoverT > 0.005f) {
                vg.roundedRectangle(tx, stripY, tabW, stripH, 11f,
                        Theme.onSurface(Math.round(20f * hoverT)));
            }
            Color fg = active ? Theme.onSecondaryContainer() : Theme.mix(MUTED, TEXT, hoverT);
            int fgAlpha = active ? 255 : Math.round(220 + 30 * hoverT);
            String label = tabTitle(t);
            float textSize = 10.8f;
            float innerPad = tabW >= 52f ? 10f : 5f;
            if (tabIcons) {
                float iconSize = 13f;
                float gap = 4f;
                float labelW = vg.textWidth(label, NVGFonts.INTER_MEDIUM.getIdentifier(), textSize);
                float totalW = iconSize + gap + labelW;
                float startX = totalW <= tabW - innerPad * 2f
                        ? tx + (tabW - totalW) / 2f : tx + innerPad;
                float maxLabelW = Math.max(6f, tabW - innerPad * 2f - iconSize - gap);
                GuiKit.icon(vg, tabIcon(t), startX + iconSize / 2f, tabMidY, iconSize, fg,
                        active ? 255 : Math.round(205 + 35 * hoverT), Alignment.CENTER_MIDDLE);
                GuiKit.textFitFont(vg, label, startX + iconSize + gap, tabMidY, fg, fgAlpha,
                        NVGFonts.INTER_MEDIUM.getIdentifier(), textSize, Alignment.LEFT_MIDDLE, maxLabelW);
            } else {
                GuiKit.textFitFont(vg, label, tx + tabW / 2f, tabMidY, fg, fgAlpha,
                        NVGFonts.INTER_MEDIUM.getIdentifier(), textSize, Alignment.CENTER_MIDDLE,
                        Math.max(8f, tabW - innerPad * 2f));
            }
            tabHits.add(new RectHit(tx, stripY, tabW, stripH, t.name()));
            tx += tabW + tabGap;
        }
        boolean closeHover = contains(closeX, closeY, closeS, closeS, lastMouseX, lastMouseY);
        GuiKit.iconButton(vg, closeX + closeS / 2f, closeY + closeS / 2f, closeS, MaterialIcon.CLOSE,
                false, closeHover, false);
        closeHit = new RectHit(closeX, closeY, closeS, closeS, "CLOSE");
        // Page header row
        String title = switch (tab) {
            case MODULES -> "Modules";
            case CONFIGS -> "Configurations";
            case HUD -> "HUD & Interface";
            case PROFILES -> "Server Profiles";
            case MUSIC -> "Music";
            case TOOLS -> "Diagnostics";
            case THEME -> "Appearance";
        };
        String subtitle = switch (tab) {
            case MODULES -> "Browse, toggle and tune every module";
            case CONFIGS -> "Save and load local or cloud presets";
            case HUD -> "Widgets, positions and interface styling";
            case PROFILES -> "Bind a module config to server hosts";
            case MUSIC -> "Local MP3 and WAV playback with your own library";
            case TOOLS -> "Bypass lab, feedback and stability tools";
            case THEME -> "Surface, accent and shareable theme data";
        };
        if (tab == Tab.MODULES) {
            int enabled = 0;
            int total = 0;
            for (Module m : WsaBridge.allModules()) {
                total++;
                if (m.tempEnabled) enabled++;
            }
            subtitle = subtitle + "  ·  " + enabled + "/" + total + " enabled";
        }
        String account = "Offline";
        try {
            var user = net.minecraft.client.Minecraft.getInstance().getUser();
            if (user != null && user.getName() != null) account = user.getName();
        } catch (Exception ignored) {
        }
        float acW = Math.clamp(contentW * 0.27f, 140f, 200f);
        float acH = 34f;
        float acX = winX + winW - 20f - acW;
        float acY = winY + 45f;
        float headMaxW = Math.max(80f, acX - 14f - contentX);
        final String pageSubtitle = subtitle;
        final String accountName = account;
        vg.globalAlpha(GuiKit.glass() ? 0.55f + 0.45f * Math.clamp(contentReveal, 0f, 1f) : 1f, () -> {
            float drop = (1f - contentReveal) * 4f;
            GuiKit.textFitFont(vg, title, contentX, winY + 44f + drop, TEXT, 250,
                    NVGFonts.INTER_MEDIUM.getIdentifier(), 17f, Alignment.LEFT_TOP, headMaxW);
            GuiKit.textFitFont(vg, pageSubtitle, contentX, winY + 65f + drop, MUTED, 210,
                    NVGFonts.INTER.getIdentifier(), 10f, Alignment.LEFT_TOP, headMaxW);
            vg.roundedRectangle(acX, acY, acW, acH, 12f,
                    GuiKit.surface(Theme.surfaceContainerHigh(), 130));
            vg.roundedRectangleBorder(acX, acY, acW, acH, 12f, 1f, Theme.outlineVariant(82), Border.INSIDE);
            GuiKit.avatar(vg, acX + 17f, acY + acH / 2f, 10.5f, accountName, true);
            GuiKit.textFitFont(vg, "SIGNED IN  ·  FABRIC 26.4.1", acX + 32f, acY + 9f, MUTED, 185,
                    NVGFonts.INTER_MEDIUM.getIdentifier(), 7.6f, Alignment.LEFT_MIDDLE, acW - 42f);
            GuiKit.textFitFont(vg, accountName, acX + 32f, acY + 22.5f, TEXT, 240,
                    NVGFonts.INTER_MEDIUM.getIdentifier(), 10.8f, Alignment.LEFT_MIDDLE, acW - 42f);
        });
    }
    private void renderFooter(NVGU vg) {
        String hint = switch (tab) {
            case MODULES -> "Click to inspect  ·  Switch to toggle  ·  Middle-click to favorite";
            case CONFIGS -> "Select a preset to load  ·  Save captures your current setup";
            case HUD -> "Click to toggle  ·  Right-click a number to reset  ·  Scroll to browse";
            case PROFILES -> "Profiles apply when the server host matches";
            case MUSIC -> "Click a track to play  ·  Space pauses  ·  Drag to seek";
            case TOOLS -> "Scenarios run through real movement paths";
            case THEME -> "Saved to llwvm/theme.json";
        };
        float maxTextW = Math.max(24f, contentW - 26f);
        float tw = Math.min(maxTextW, vg.textWidth(hint, NVGFonts.INTER.getIdentifier(), 9.2f));
        float pillW = Math.min(contentW, tw + 26f);
        float pillX = contentX + (contentW - pillW) / 2f;
        float pillY = winY + winH - 25f;
        vg.roundedRectangle(pillX, pillY, pillW, 22f, 11f,
                GuiKit.surface(Theme.surfaceContainerHigh(), 130));
        GuiKit.textFitFont(vg, hint, contentX + contentW / 2f, winY + winH - 14f, MUTED, 205,
                NVGFonts.INTER.getIdentifier(), 9.2f, Alignment.CENTER_MIDDLE, maxTextW);
    }

    private static String tabTitle(Tab t) {
        return switch (t) {
            case MODULES -> "Modules";
            case CONFIGS -> "Configs";
            case HUD -> "HUD";
            case PROFILES -> "Profiles";
            case MUSIC -> "Music";
            case TOOLS -> "Tools";
            case THEME -> "Theme";
        };
    }

    private static String tabIcon(Tab t) {
        return switch (t) {
            case MODULES -> MaterialIcon.TUNE;
            case CONFIGS -> MaterialIcon.READER;
            case HUD -> MaterialIcon.CORDS;
            case PROFILES -> MaterialIcon.PUBLIC;
            case MUSIC -> MaterialIcon.MUSIC_NOTE;
            case TOOLS -> MaterialIcon.BOLT;
            case THEME -> MaterialIcon.SETTING;
        };
    }

    private float animToggle(Module m) {
        float target = m.tempEnabled ? 1f : 0f;
        float current = switchAnim.getOrDefault(m, target);
        current += (target - current) * Math.min(1f, frameDt * 18f);
        if (Math.abs(target - current) < 0.002f) current = target;
        switchAnim.put(m, current);
        return current;
    }

    private List<Module> visibleModules(ModuleCategory category) {
        String q = search.trim().toLowerCase(Locale.ROOT);
        List<Module> out = new ArrayList<>();
        for (Module m : WsaBridge.byCategory(category)) {
            if (activeOnly && !m.tempEnabled) continue;
            if (q.isEmpty() || fuzzyMatch(q, m.moduleName.toLowerCase(Locale.ROOT))) out.add(m);
        }
        if (q.isEmpty()) {
            Set<String> favs = favorites();
            if (!favs.isEmpty())
                out.sort((a, b) -> Boolean.compare(favs.contains(b.moduleName), favs.contains(a.moduleName)));
        }
        return out;
    }

    private List<Module> browserModules() {
        String q = search.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return visibleModules(filterCategory);
        List<Module> out = new ArrayList<>();
        for (Module m : WsaBridge.allModules()) {
            if (m.moduleCategory == null) continue;
            if (activeOnly && !m.tempEnabled) continue;
            if (fuzzyMatch(q, m.moduleName.toLowerCase(Locale.ROOT))) out.add(m);
        }
        Set<String> favs = favorites();
        out.sort((a, b) -> {
            int fav = Boolean.compare(favs.contains(b.moduleName), favs.contains(a.moduleName));
            if (fav != 0) return fav;
            int cat = Integer.compare(a.moduleCategory.ordinal(), b.moduleCategory.ordinal());
            return cat != 0 ? cat : a.moduleName.compareToIgnoreCase(b.moduleName);
        });
        return out;
    }

    private void ensureModuleSelection() {
        if (settingsModule == null) {
            if (focusModule != null) settingsModule = focusModule;
            else {
                List<Module> mods = visibleModules(focusCategory);
                if (!mods.isEmpty()) {
                    focusModule = mods.get(0);
                    filterCategory = focusCategory;
                    settingsModule = focusModule;
                }
            }
        }
    }

    private void selectModule(Module m) {
        if (m == null) return;
        if (editingText != null && minecraft != null) minecraft.onTextInputFocusChange(this, false);
        editingText = null;
        capturingKey = null;
        colorSetting = null;
        draggingColor = null;
        draggingNumber = null;
        settingsScroll = 0f;
        focusModule = m;
        if (m.moduleCategory != null) focusCategory = m.moduleCategory;
        settingsModule = m;
        panelOpenedAt = System.currentTimeMillis();
    }

    private void renderModules(NVGU vg) {
        moduleHits.clear();
        chipHits.clear();
        controls.clear();
        moduleSwitch = null;
        inspectorFavHit = null;
        ensureModuleSelection();

        float gap = 12f;
        browserW = Math.clamp(contentW * 0.345f, 236f, 308f);
        if (contentW < 520f) browserW = Math.max(190f, contentW * 0.42f);
        browserX = contentX;
        browserY = contentY;
        browserH = contentH;
        GuiKit.card(vg, browserX, browserY, browserW, browserH, 20f, Theme.input(), 195, 185);

        // M3 search bar
        searchX = browserX + 12f;
        searchY = browserY + 12f;
        searchW = browserW - 24f;
        searchH = 38f;
        vg.roundedRectangle(searchX, searchY, searchW, searchH, searchH / 2f,
                GuiKit.surface(Theme.surfaceContainerHighest(), 155));
        searchFocusT = animStable("search:focus", searchFocused ? 1f : 0f, 18f);
        if (searchFocusT > 0.01f) {
            vg.roundedRectangleBorder(searchX, searchY, searchW, searchH, searchH / 2f,
                    1f + searchFocusT, Theme.mix(Theme.outline(), ACCENT, searchFocusT),
                    Border.INSIDE);
        }
        GuiKit.icon(vg, MaterialIcon.SEARCH, searchX + 20f, searchY + searchH / 2f, 14f,
                Theme.mix(MUTED, ACCENT, searchFocusT), 225, Alignment.CENTER_MIDDLE);
        String searchText = search.isEmpty() ? "Search modules" : search;
        GuiKit.textFitFont(vg, searchText + (searchFocused ? "_" : ""), searchX + 38f, searchY + searchH / 2f, search.isEmpty() ? MUTED : TEXT, 235, NVGFonts.INTER.getIdentifier(), 11.5f, Alignment.LEFT_MIDDLE, searchW - 68f);
        if (!search.isEmpty()) {
            float clearX = searchX + searchW - 21f;
            float clearY = searchY + searchH / 2f;
            boolean clearHover = contains(clearX - 9f, clearY - 9f, 18f, 18f, lastMouseX, lastMouseY);
            vg.roundedRectangle(clearX - 9f, clearY - 9f, 18f, 18f, 9f,
                    clearHover ? Theme.onSurface(28) : Theme.onSurface(0));
            GuiKit.icon(vg, MaterialIcon.CLOSE, clearX, clearY, 10f,
                    clearHover ? TEXT : MUTED, 225, Alignment.CENTER_MIDDLE);
            chipHits.add(new RectHit(clearX - 9f, clearY - 9f, 18f, 18f, "SEARCH_CLEAR"));
        }
        List<Module> mods = browserModules();

        // Category chips
        float chipsX = browserX + 12f;
        float chipsY = searchY + searchH + 10f;
        float chipX = chipsX;
        float chipY = chipsY;
        float maxChipX = browserX + browserW - 12f;
        for (ModuleCategory c : CATEGORIES) {
            String label = c.name();
            float cw = Math.max(46f, vg.textWidth(label, NVGFonts.INTER_MEDIUM.getIdentifier(), 9.5f) + 20f);
            if (chipX + cw > maxChipX && chipX > chipsX) {
                chipX = chipsX;
                chipY += 31f;
            }
            boolean active = c == filterCategory && search.isBlank();
            boolean hover = contains(chipX, chipY, cw, 26f, lastMouseX, lastMouseY);
            float selT = animStable("chip:" + c.name(), active ? 1f : 0f, 16f);
            float hovT = animStable("chiphover:" + c.name(), hover ? 1f : 0f, 18f);
            GuiKit.chip(vg, chipX, chipY, cw, 26f, label, selT, hovT);
            chipHits.add(new RectHit(chipX, chipY, cw, 26f, "CAT:" + c.name()));
            chipX += cw + 6f;
        }
        {
            String label = activeOnly ? "ACTIVE " + mods.size() : "ACTIVE";
            float cw = Math.max(58f, vg.textWidth(label, NVGFonts.INTER_MEDIUM.getIdentifier(), 9.5f) + 20f);
            if (chipX + cw > maxChipX && chipX > chipsX) {
                chipX = chipsX;
                chipY += 31f;
            }
            boolean hover = contains(chipX, chipY, cw, 26f, lastMouseX, lastMouseY);
            float selT = animStable("chip:__active__", activeOnly ? 1f : 0f, 16f);
            float hovT = animStable("chiphover:__active__", hover ? 1f : 0f, 18f);
            GuiKit.chip(vg, chipX, chipY, cw, 26f, label, selT, hovT);
            chipHits.add(new RectHit(chipX, chipY, cw, 26f, "CAT:__ACTIVE__"));
        }

        float listTop = chipY + 26f + 10f;
        float listBottom = browserY + browserH - 12f;
        moduleViewY = listTop;
        moduleViewH = Math.max(36f, listBottom - listTop);
        float totalH = mods.size() * BODY_ROW_H + 8f;
        moduleMaxScroll = Math.max(0f, totalH - moduleViewH);
        moduleScroll = Math.clamp(moduleScroll, 0f, moduleMaxScroll);
        Set<String> favs = favorites();

        if (mods.isEmpty()) {
            GuiKit.icon(vg, MaterialIcon.SEARCH, browserX + browserW / 2f, listTop + moduleViewH * 0.32f,
                    26f, MUTED, 95, Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, search.isBlank() ? "No modules in this category" : "No matching modules",
                    browserX + browserW / 2f, listTop + moduleViewH * 0.32f + 30f,
                    MUTED, 205, 11f, true, Alignment.CENTER_MIDDLE);
        } else {
            vg.scissor(browserX + 2f, listTop, browserW - 4f, moduleViewH, () -> {
                for (int i = 0; i < mods.size(); i++) {
                    Module m = mods.get(i);
                    float ry = listTop + i * BODY_ROW_H - moduleScroll + 2f;
                    if (ry + 32f < listTop || ry > listTop + moduleViewH) continue;
                    float rx = browserX + 8f;
                    float rw = browserW - 16f;
                    boolean selected = m == settingsModule;
                    boolean focused = m == focusModule;
                    boolean hover = contains(rx, ry, rw, 32f, lastMouseX, lastMouseY);
                    Color cat = categoryColor(m.moduleCategory);
                    float hoverT = animStable("modhover:" + m.moduleName, hover && !selected ? 1f : 0f, 18f);
                    float selT = animStable("modsel:" + m.moduleName, selected ? 1f : 0f, 17f);
                    if (hoverT > 0.005f) {
                        vg.roundedRectangle(rx, ry, rw, 32f, 16f, Theme.onSurface(Math.round(18f * hoverT)));
                    }
                    if (selT > 0.005f) {
                        vg.roundedRectangle(rx, ry, rw, 32f, 16f,
                                Theme.secondaryContainer(Math.round(255f * selT)));
                    }
                    if (focused && !selected) {
                        vg.roundedRectangleBorder(rx, ry, rw, 32f, 16f, 1f,
                                Theme.outline(120), Border.INSIDE);
                    }
                    boolean fav = favs.contains(m.moduleName);
                    float starX = rx + 7f;
                    float starY = ry + 6f;
                    boolean starHover = contains(starX, starY, 20f, 20f, lastMouseX, lastMouseY);
                    float iconCx = starX + 10f;
                    float iconCy = starY + 10f;
                    if (fav || starHover || selected) {
                        GuiKit.icon(vg, MaterialIcon.FAVORITE, iconCx, iconCy, 12f,
                                selected ? Theme.onSecondaryContainer() : (fav ? ACCENT : MUTED),
                                selected ? 235 : (fav ? 235 : (starHover ? 190 : 70)),
                                Alignment.CENTER_MIDDLE);
                    } else {
                        vg.roundedRectangle(iconCx - 1.5f, iconCy - 6f, 3f, 12f, 1.5f,
                                new Color(cat.getRed(), cat.getGreen(), cat.getBlue(), 200));
                    }

                    float nameX = rx + 28f;
                    float toggleW = 30f;
                    float toggleH = 16f;
                    float toggleX = rx + rw - 10f - toggleW;
                    float toggleY = ry + (32f - toggleH) / 2f;
                    float rightTextX = toggleX - 8f;
                    float nameMax = rightTextX - nameX - (m.key > 0 ? 42f : 0f);
                    GuiKit.textFitFont(vg, m.moduleName, nameX, ry + 16f, selected ? Theme.onSecondaryContainer()
                                    : (m.tempEnabled ? TEXT : MUTED), selected ? 255 : (m.tempEnabled ? 245 : 215), NVGFonts.INTER_MEDIUM.getIdentifier(), 11.5f, Alignment.LEFT_MIDDLE, Math.max(40f, nameMax));
                    if (m.key > 0 && toggleX - nameX > 120f) {
                        WsaTheme.text(vg, WsaBridge.keyName(m.key), rightTextX, ry + 16f,
                                selected ? Theme.onSecondaryContainer() : MUTED, selected ? 185 : 180,
                                8.5f, true, Alignment.RIGHT_MIDDLE);
                    }
                    float anim = animToggle(m);
                    GuiKit.pillTrack(vg, toggleX, toggleY, toggleW, toggleH, anim, 245, ACCENT);
                    moduleHits.add(new ModuleHit(m, m.moduleCategory, rx, ry, rw, 32f,
                            toggleX - 4f, toggleY - 5f, toggleW + 8f, toggleH + 10f,
                            starX, starY, 20f, 20f));
                }
            });
            if (moduleMaxScroll > 0f) {
                float trackY = listTop + 2f;
                float trackH = moduleViewH - 4f;
                moduleTrackY = trackY;
                moduleTrackH = trackH;
                moduleThumbH = Math.max(20f, trackH * moduleViewH / (moduleViewH + moduleMaxScroll));
                moduleThumbY = trackY + (trackH - moduleThumbH) * (moduleScroll / moduleMaxScroll);
                vg.roundedRectangle(browserX + browserW - 6f, trackY, 4f, trackH, 2f, Theme.outlineVariant(80));
                boolean thumbHover = draggingModuleScrollbar
                        || contains(browserX + browserW - 10f, moduleThumbY, 10f, moduleThumbH, lastMouseX, lastMouseY);
                vg.roundedRectangle(browserX + browserW - 6f, moduleThumbY, 4f, moduleThumbH, 2f,
                        thumbHover ? ACCENT : Theme.muted(185));
            }
        }

        // Inspector
        float insX = browserX + browserW + gap;
        float insW = Math.max(180f, contentX + contentW - insX);
        settingsPanelX = insX;
        settingsPanelY = contentY;
        settingsPanelW = insW;
        settingsPanelH = contentH;
        settingsMaxScroll = 0f;
        GuiKit.card(vg, insX, contentY, insW, contentH, 20f, Theme.input(), 178, 185);

        if (settingsModule == null) {
            GuiKit.icon(vg, MaterialIcon.TUNE, insX + insW / 2f, contentY + contentH * 0.42f,
                    28f, MUTED, 90, Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, "Select a module", insX + insW / 2f, contentY + contentH * 0.42f + 32f,
                    MUTED, 210, 12f, true, Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, "Pick one from the list to tune its settings", insX + insW / 2f,
                    contentY + contentH * 0.42f + 50f, MUTED, 155, 9.5f, false,
                    Alignment.CENTER_MIDDLE);
            return;
        }
        long panelAt = panelOpenedAt == 0L ? screenOpenedAt : panelOpenedAt;
        float inspectorT = Math.clamp(WsaTheme.easeEmphasizedDecelerate(
                (System.currentTimeMillis() - panelAt) / 130f), 0f, 1f);
        vg.globalAlpha(GuiKit.glass() ? 0.55f + 0.45f * inspectorT : 1f, () -> renderInspector(vg));
    }

    private void renderInspector(NVGU vg) {
        Module m = settingsModule;
        float x = settingsPanelX;
        float y = settingsPanelY;
        float w = settingsPanelW;
        float h = settingsPanelH;
        float pad = 20f;
        Color cat = categoryColor(m.moduleCategory);

        String description = m.description();
        List<String> descLines = GuiKit.wrap(vg, description, NVGFonts.INTER.getIdentifier(),
                10.3f, w - pad * 2f, 2);
        float headerH = descLines.isEmpty() ? 62f : 58f + descLines.size() * 14f + 8f;
        settingsHeaderH = headerH;

        float swW = 40f;
        float swH = 20f;
        float swX = x + w - pad - swW;
        float swY = y + 24f;
        float anim = animToggle(m);
        GuiKit.pillTrack(vg, swX, swY, swW, swH, anim, 250, ACCENT);
        moduleSwitch = new Control(swX - 6f, swY - 6f, swW + 12f, swH + 12f, null, m, 0f, 0f);

        float favX = swX - 34f;
        float favY = y + 21f;
        boolean fav = favorites().contains(m.moduleName);
        boolean favHover = contains(favX, favY, 24f, 24f, lastMouseX, lastMouseY);
        if (favHover) vg.circle(favX + 12f, favY + 12f, 15f, Theme.onSurface(20));
        GuiKit.icon(vg, MaterialIcon.FAVORITE, favX + 12f, favY + 12f, 14f,
                fav ? ACCENT : MUTED, fav ? 245 : (favHover ? 230 : 165), Alignment.CENTER_MIDDLE);
        inspectorFavHit = new RectHit(favX, favY, 24f, 24f, "FAV");

        vg.circle(x + pad + 3f, y + 21f, 3f, cat);
        String categoryName = m.moduleCategory == null ? "Hidden" : m.moduleCategory.name();
        WsaTheme.label(vg, categoryName, x + pad + 12f, y + 17f, Theme.mix(ACCENT, cat, 0.55f), 242);
        if (m.key > 0) {
            float labelW = vg.textWidth(categoryName.toUpperCase(Locale.ROOT),
                    NVGFonts.INTER_SEMIBOLD.getIdentifier(), 10f);
            String keyLabel = "KEY " + WsaBridge.keyName(m.key).toUpperCase(Locale.ROOT);
            WsaTheme.text(vg, keyLabel, x + pad + 12f + labelW + 10f, y + 17f, MUTED, 190, 8.5f, true,
                    Alignment.LEFT_TOP);
        }
        GuiKit.textFitFont(vg, m.moduleName, x + pad, y + 31f, TEXT, 245, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 17f, Alignment.LEFT_TOP, Math.max(80f, favX - (x + pad) - 12f));
        float dy = y + 55f;
        for (String line : descLines) {
            WsaTheme.text(vg, line, x + pad, dy, MUTED, 205, 10.3f, false, Alignment.LEFT_TOP);
            dy += 14f;
        }
        vg.line(x + 18f, y + headerH, x + w - 18f, y + headerH, 1f, Theme.outlineVariant(160));

        List<SettingValue<?>> settings = WsaBridge.settings(m);
        float viewTop = y + headerH + 4f;
        float viewH = Math.max(24f, h - headerH - 12f);
        settingsViewH = viewH;

        if (settings.isEmpty()) {
            settingsTrackY = viewTop;
            settingsTrackH = viewH;
            settingsThumbH = 0f;
            GuiKit.icon(vg, MaterialIcon.TUNE, x + w / 2f, viewTop + viewH * 0.40f, 26f, MUTED, 85,
                    Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, "No adjustable settings", x + w / 2f, viewTop + viewH * 0.40f + 30f,
                    MUTED, 205, 11.5f, true, Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, "This module runs with its defaults.", x + w / 2f, viewTop + viewH * 0.40f + 46f,
                    MUTED, 165, 9.5f, false, Alignment.CENTER_MIDDLE);
            return;
        }

        float totalH = 8f;
        for (SettingValue<?> s : settings) totalH += settingRowHeight(s) + SETTING_ROW_GAP;
        settingsMaxScroll = Math.max(0f, totalH - viewH);
        settingsScroll = Math.clamp(settingsScroll, 0f, settingsMaxScroll);
        settingsTrackY = viewTop + 4f;
        settingsTrackH = Math.max(0f, viewH - 8f);
        settingsThumbH = settingsMaxScroll > 0f
                ? Math.max(20f, settingsTrackH * viewH / (viewH + settingsMaxScroll)) : settingsTrackH;
        settingsThumbY = settingsTrackY + (settingsMaxScroll > 0f
                ? (settingsTrackH - settingsThumbH) * (settingsScroll / settingsMaxScroll) : 0f);
        settingsThumbX = x + w - 7f;
        settingsThumbW = 3f;

        final float[] sy = { viewTop - settingsScroll + 2f };
        vg.scissor(x + 2f, viewTop, w - 4f, viewH, () -> {
            for (SettingValue<?> s : settings) {
                float rh = settingRowHeight(s);
                float rowY = sy[0];
                if (rowY + rh > viewTop && rowY < viewTop + viewH) {
                    boolean hover = contains(x + 11f, rowY, w - 22f, rh, lastMouseX, lastMouseY)
                            && contains(lastMouseX, lastMouseY, x + 2f, viewTop, w - 4f, viewH);
                    if (hover) {
                        vg.roundedRectangle(x + 11f, rowY, w - 22f, rh, 14f, Theme.onSurface(14));
                    }
                    renderSettingRow(vg, s, rowY, rh, x + pad, w - pad * 2f);
                }
                sy[0] += rh + SETTING_ROW_GAP;
            }
        });

        if (settingsMaxScroll > 0f) {
            vg.roundedRectangle(settingsThumbX, settingsTrackY, settingsThumbW, settingsTrackH,
                    2f, Theme.outlineVariant(80));
            boolean thumbHover = draggingSettingsScrollbar
                    || contains(settingsThumbX - 4f, settingsThumbY, settingsThumbW + 8f,
                            settingsThumbH, lastMouseX, lastMouseY);
            vg.roundedRectangle(settingsThumbX, settingsThumbY, settingsThumbW, settingsThumbH,
                    2f, thumbHover ? ACCENT : Theme.muted(185));
        }
    }

    private float settingRowHeight(SettingValue<?> s) {
        if (WsaBridge.isNumber(s)) return 58f;
        if (WsaBridge.isText(s)) return 66f;
        return 44f;
    }

    private void renderSettingRow(NVGU vg, SettingValue<?> s, float rowY, float rh,
                                  float innerX, float innerW) {
        float midY = rowY + rh / 2f;
        if (WsaBridge.isBoolean(s)) {
            boolean on = WsaBridge.boolOn(s);
            WsaTheme.text(vg, s.name, innerX, midY, TEXT, 235, 12f, false, Alignment.LEFT_MIDDLE);
            float swW = 40f;
            float swH = 22f;
            float sx = innerX + innerW - swW;
            float sy = midY - swH / 2f;
            float toggleT = animStable("setting:" + System.identityHashCode(s), on ? 1f : 0f, 18f);
            GuiKit.pillTrack(vg, sx, sy, swW, swH, toggleT, 255);
            controls.add(new Control(innerX - 8f, rowY, innerW + 16f, rh, s, null, 0f, 0f));
            return;
        }
        if (WsaBridge.isNumber(s)) {
            WsaTheme.text(vg, s.name, innerX, rowY + 10f, TEXT, 235, 12f, false, Alignment.LEFT_TOP);
            WsaTheme.text(vg, settingDisplay(s), innerX + innerW, rowY + 10f, ACCENT, 240,
                    11.5f, true, Alignment.RIGHT_TOP);
            float barX = innerX;
            float barW = innerW;
            float barY = rowY + 30f;
            float ratio = (float) WsaBridge.ratio(s);
            boolean active = draggingNumber == s;
            boolean barHover = contains(barX, barY, barW, 24f, lastMouseX, lastMouseY);
            String sliderKey = "slider:" + System.identityHashCode(s);
            float hovT = animStable(sliderKey + ":h", barHover || active ? 1f : 0f, 20f);
            float dragT = animStable(sliderKey + ":d", active ? 1f : 0f, 22f);
            GuiKit.slider(vg, barX, barY, barW, 24f, ratio, hovT, dragT, ACCENT);
            controls.add(new Control(innerX - 8f, rowY, innerW + 16f, rh, s, null, barX, barW));
            return;
        }
        if (s instanceof ListValue) {
            WsaTheme.text(vg, s.name, innerX, midY, TEXT, 235, 12f, false, Alignment.LEFT_MIDDLE);
            String value = settingDisplay(s);
            float pillW = Math.clamp(vg.textWidth(value, NVGFonts.INTER_MEDIUM.getIdentifier(), 10.5f) + 50f,
                    92f, Math.max(92f, innerW * 0.58f));
            float px = innerX + innerW - pillW;
            float ph = 28f;
            float py = midY - ph / 2f;
            boolean hover = contains(px, py, pillW, ph, lastMouseX, lastMouseY);
            Color listFill = hover ? Theme.mix(Theme.surfaceContainerHighest(), Theme.onSurface(), 0.06f)
                    : Theme.surfaceContainerHighest();
            vg.roundedRectangle(px, py, pillW, ph, ph / 2f, GuiKit.surface(listFill, 155));
            GuiKit.icon(vg, MaterialIcon.LEFT_ARROW, px + 13f, midY, 10f,
                    hover ? TEXT : MUTED, 220, Alignment.CENTER_MIDDLE);
            GuiKit.icon(vg, MaterialIcon.RIGHT_ARROW, px + pillW - 13f, midY, 10f,
                    hover ? TEXT : MUTED, 220, Alignment.CENTER_MIDDLE);
            GuiKit.textFitFont(vg, value, px + pillW / 2f, midY, TEXT, 230, NVGFonts.INTER_MEDIUM.getIdentifier(), 10.5f, Alignment.CENTER_MIDDLE, pillW - 34f);
            controls.add(new Control(innerX - 8f, rowY, innerW + 16f, rh, s, null, 0f, 0f));
            return;
        }
        if (WsaBridge.isKey(s)) {
            WsaTheme.text(vg, s.name, innerX, midY, TEXT, 235, 12f, false, Alignment.LEFT_MIDDLE);
            boolean capturing = s == capturingKey;
            String label = capturing ? "Press a key" : WsaBridge.keyName(
                    ((wsa.llwvm.utils.value.KeyBindValue) s).get());
            float pillW = Math.clamp(vg.textWidth(label, NVGFonts.INTER_MEDIUM.getIdentifier(), 10.5f) + 42f,
                    92f, Math.max(92f, innerW * 0.58f));
            float px = innerX + innerW - pillW;
            float ph = 28f;
            float py = midY - ph / 2f;
            boolean hover = contains(px, py, pillW, ph, lastMouseX, lastMouseY);
            vg.roundedRectangle(px, py, pillW, ph, ph / 2f,
                    GuiKit.surface(capturing ? Theme.primaryContainer() : Theme.surfaceContainerHighest(),
                            capturing ? 200 : 155));
            if (hover || capturing) {
                vg.roundedRectangleBorder(px, py, pillW, ph, ph / 2f, 1f,
                        capturing ? ACCENT : Theme.outline(), Border.INSIDE);
            }
            GuiKit.icon(vg, MaterialIcon.KEY, px + 14f, midY, 11f,
                    capturing ? Theme.onPrimaryContainer() : MUTED, 225, Alignment.CENTER_MIDDLE);
            GuiKit.textFitFont(vg, label, px + pillW / 2f + 6f, midY, capturing ? ACCENT : TEXT, 235, NVGFonts.INTER_MEDIUM.getIdentifier(), 10.5f, Alignment.CENTER_MIDDLE, pillW - 34f);
            controls.add(new Control(innerX - 8f, rowY, innerW + 16f, rh, s, null, 0f, 0f));
            return;
        }
        if (WsaBridge.isText(s)) {
            WsaTheme.text(vg, s.name, innerX, rowY + 10f, TEXT, 235, 12f, false, Alignment.LEFT_TOP);
            boolean editing = s == editingText;
            float fy = rowY + 28f;
            float fh = 30f;
            vg.roundedRectangle(innerX, fy, innerW, fh, 8f,
                    GuiKit.surface(Theme.surfaceContainerHighest(), 160));
            vg.roundedRectangleBorder(innerX, fy, innerW, fh, 8f, editing ? 2f : 1f,
                    editing ? ACCENT : Theme.outline(), Border.INSIDE);
            String value = editing ? textBuffer + "_" : settingDisplay(s);
            GuiKit.textFitFont(vg, value.isEmpty() && !editing ? "Empty" : value, innerX + 11f, fy + fh / 2f, value.isEmpty() && !editing ? MUTED : TEXT, 230, NVGFonts.INTER.getIdentifier(), 11f, Alignment.LEFT_MIDDLE, innerW - 22f);
            controls.add(new Control(innerX - 8f, rowY, innerW + 16f, rh, s, null, 0f, 0f));
            return;
        }
        if (WsaBridge.isColor(s)) {
            WsaTheme.text(vg, s.name, innerX, midY, TEXT, 235, 12f, false, Alignment.LEFT_MIDDLE);
            Color color = wsa.llwvm.utils.value.ColorValue.class.isInstance(s)
                    ? ((wsa.llwvm.utils.value.ColorValue) s).get() : ACCENT;
            Color rgb = new Color(color.getRed(), color.getGreen(), color.getBlue());
            float swatch = 18f;
            float sx = innerX + innerW - swatch;
            float sy = midY - swatch / 2f;
            boolean active = s == colorSetting;
            vg.roundedRectangle(sx, sy, swatch, swatch, 6f, GuiKit.a(rgb, 255));
            vg.roundedRectangleBorder(sx, sy, swatch, swatch, 6f, active ? 2f : 1f,
                    active ? ACCENT : Theme.outline(180), Border.INSIDE);
            WsaTheme.text(vg, WsaBridge.display(s), sx - 10f, midY, active ? ACCENT : MUTED,
                    230, 10f, true, Alignment.RIGHT_MIDDLE);
            controls.add(new Control(innerX - 8f, rowY, innerW + 16f, rh, s, null, 0f, 0f));
            return;
        }
        WsaTheme.text(vg, s.name, innerX, midY, TEXT, 235, 12f, false, Alignment.LEFT_MIDDLE);
        WsaTheme.text(vg, settingDisplay(s), innerX + innerW, midY, MUTED, 230, 11.5f, true,
                Alignment.RIGHT_MIDDLE);
        controls.add(new Control(innerX - 8f, rowY, innerW + 16f, rh, s, null, 0f, 0f));
    }

    private String settingDisplay(SettingValue<?> s) {
        if (s == capturingKey) return "Press a key";
        if (s == editingText) return textBuffer + "_";
        if (s == colorSetting) return WsaBridge.display(s);
        if (s instanceof ListValue l) return l.get();
        if (WsaBridge.isKey(s)) return WsaBridge.keyName(((wsa.llwvm.utils.value.KeyBindValue) s).get());
        return WsaBridge.display(s);
    }

    private void renderColorPicker(NVGU vg) {
        if (colorSetting == null || !WsaBridge.isColor(colorSetting)) return;
        float w = 232f;
        float h = 136f;
        float x = Math.clamp(settingsPanelX + settingsPanelW - w - 18f, 10f, Math.max(10f, guiW - w - 10f));
        float baseY = Math.clamp(settingsPanelY + settingsHeaderH + 10f, 10f, Math.max(10f, guiH - h - 10f));
        float t = Math.clamp(WsaTheme.easeEmphasizedDecelerate(
                (System.currentTimeMillis() - colorPickerOpenedAt) / 130f), 0f, 1f);
        final float fy = baseY + (1f - t) * 6f;
        vg.globalAlpha(GuiKit.glass() ? 0.55f + 0.45f * t : 1f, () -> renderColorPickerBody(vg, x, fy, w, h));
    }

    private void renderColorPickerBody(NVGU vg, float x, float y, float w, float h) {
        GuiKit.panel(vg, x, y, w, h, 24f, 252);
        Color current = ((wsa.llwvm.utils.value.ColorValue) colorSetting).get();
        Color rgb = new Color(current.getRed(), current.getGreen(), current.getBlue());
        vg.roundedRectangle(x + 14f, y + 12f, 18f, 18f, 6f, GuiKit.a(rgb, 255));
        vg.roundedRectangleBorder(x + 14f, y + 12f, 18f, 18f, 6f, 1f, Theme.outlineVariant(), Border.INSIDE);
        WsaTheme.text(vg, "Color", x + 40f, y + 21f, TEXT, 240, 11.5f, true, Alignment.LEFT_MIDDLE);
        WsaTheme.text(vg, WsaBridge.display(colorSetting), x + w - 14f, y + 21f, ACCENT, 235, 10f, true,
                Alignment.RIGHT_MIDDLE);
        String[] names = {"R", "G", "B"};
        Color[] tones = {DANGER, OK, ACCENT};
        for (int i = 0; i < 3; i++) {
            float ry = y + 38f + i * 30f;
            WsaTheme.text(vg, names[i], x + 18f, ry + 11f, i == draggingColorComponent ? TEXT : MUTED,
                    230, 10.5f, true, Alignment.LEFT_MIDDLE);
            float barX = x + 38f;
            float barW = w - 56f;
            float ratio = WsaBridge.colorComponent(colorSetting, i);
            boolean chHover = contains(barX, ry, barW, 22f, lastMouseX, lastMouseY);
            boolean chDrag = draggingColorComponent == i;
            float chHoverT = animStable("color:" + i + ":h", chHover || chDrag ? 1f : 0f, 20f);
            float chDragT = animStable("color:" + i + ":d", chDrag ? 1f : 0f, 22f);
            GuiKit.slider(vg, barX, ry, barW, 22f, ratio, chHoverT, chDragT, tones[i]);
            colorHits.add(new RectHit(barX, ry, barW, 22f, String.valueOf(i)));
        }
    }

    private int onlineModuleCount(String name) {
        Integer cached = onlineModuleCache.get(name);
        if (cached != null) return cached;
        int count = -1;
        try {
            File f = new File(new File(Client.configManager.BASE_DIR, "module_configs"),
                    Client.configManager.onlineConfigClientName(name) + ".json");
            if (f.isFile()) {
                JsonObject o = JsonParser.parseString(
                        Files.readString(f.toPath(), StandardCharsets.UTF_8)).getAsJsonObject();
                count = 0;
                for (String key : o.keySet()) if (!key.startsWith("_")) count++;
            }
        } catch (Exception ignored) {
        }
        if (count >= 0) onlineModuleCache.put(name, count);
        return count;
    }

    private void renderConfigs(NVGU vg) {
        configHits.clear();
        boolean wide = contentW >= 620f;
        float gap = 12f;
        float leftW = wide ? Math.min(430f, contentW * 0.58f) : contentW;
        float lx = contentX;
        float ly = contentY;
        float lh = contentH;
        configPanelX = lx;
        configPanelY = ly;
        configPanelW = leftW;
        configPanelH = lh;
        GuiKit.card(vg, lx, ly, leftW, lh, 20f, Theme.input(), 185, 185);
        WsaTheme.label(vg, onlineTab ? "ONLINE LIBRARY" : "LOCAL CONFIGS", lx + 16f, ly + 14f, ACCENT, 225);
        boolean hasFeedback = !configFeedback.isBlank();
        String modeText = hasFeedback ? configFeedback : (onlineTab ? "Cloud presets" : "Saved on this PC");
        float labelBlockW = vg.textWidth(onlineTab ? "ONLINE LIBRARY" : "LOCAL CONFIGS",
                NVGFonts.INTER_SEMIBOLD.getIdentifier(), 10f) + 28f;
        GuiKit.textFitFont(vg, modeText, lx + leftW - 14f, ly + 16f, hasFeedback ? ACCENT : MUTED, hasFeedback ? 225 : 185, NVGFonts.INTER.getIdentifier(), 9.2f, Alignment.RIGHT_MIDDLE, Math.max(60f, leftW - labelBlockW - 24f));

        float segY = ly + 34f;
        float segW = (leftW - 24f - 6f) / 2f;
        for (int i = 0; i < 2; i++) {
            boolean online = i == 1;
            boolean active = online == onlineTab;
            float sx = lx + 12f + i * (segW + 6f);
            boolean hover = contains(sx, segY, segW, 28f, lastMouseX, lastMouseY);
            vg.roundedRectangle(sx, segY, segW, 30f, 15f,
                    active ? GuiKit.surface(Theme.secondaryContainer(), 190)
                            : (hover ? Theme.onSurface(14) : GuiKit.surface(Theme.surfaceContainerHigh(), 160)));
            GuiKit.icon(vg, online ? MaterialIcon.PUBLIC : MaterialIcon.FILE_OPEN,
                    sx + segW / 2f - (online ? 24f : 26f), segY + 15f, 11f,
                    active ? Theme.onSecondaryContainer() : MUTED, active ? 235 : 185,
                    Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, online ? "Online" : "Local", sx + segW / 2f + 6f, segY + 15f,
                    active ? Theme.onSecondaryContainer() : MUTED, active ? 250 : 215, 10f,
                    active, Alignment.CENTER_MIDDLE);
            configHits.add(new RectHit(sx, segY, segW, 28f, online ? "TAB_ONLINE" : "TAB_LOCAL"));
        }

        float listTop;
        float listBottom;
        if (wide) {
            listTop = segY + 40f;
            listBottom = ly + lh - 12f;
        } else if (onlineTab) {
            listTop = segY + 40f;
            listBottom = ly + lh - 12f - 42f;
        } else {
            float fieldY = ly + 78f;
            float fieldH = 30f;
            float saveW = 68f;
            float delW = 62f;
            float extraW = 8f + saveW + 6f + delW;
            float fieldW = Math.max(80f, leftW - 32f - extraW);
            WsaTheme.label(vg, "CONFIG NAME", lx + 16f, ly + 64f, MUTED, 205);
            textField(vg, lx + 16f, fieldY, fieldW, fieldH, configName, "config name",
                    editingConfigName, "EDIT_NAME", configHits);
            float bx = lx + 16f + fieldW + 8f;
            drawConfigButton(vg, bx, fieldY, saveW, fieldH, "Save", true, "SAVE", configHits);
            drawConfigButton(vg, bx + saveW + 6f, fieldY, delW, fieldH, "Delete", false, "DELETE", configHits);
            listTop = fieldY + fieldH + 10f;
            listBottom = ly + lh - 12f;
        }
        float viewListH = Math.max(24f, listBottom - listTop);
        float rowStep = 42f;
        float rowH = 36f;
        float contentTotal = 0f;

        if (!onlineTab) {
            File dir = new File(Client.configManager.BASE_DIR, "module_configs");
            File[] files = dir != null && dir.isDirectory()
                    ? dir.listFiles((d, n) -> n.toLowerCase(Locale.ROOT).endsWith(".json")) : null;
            List<File> list = files == null ? List.of() : Arrays.asList(files);
            list.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            contentTotal = list.size() * rowStep + 6f;
            configMaxScroll = Math.max(0f, contentTotal - viewListH);
            configScroll = Math.clamp(configScroll, 0f, configMaxScroll);
            final float[] ry = { listTop - configScroll + 2f };
            vg.scissor(lx + 2f, listTop, leftW - 4f, viewListH, () -> {
                for (File file : list) {
                    float rowY = ry[0];
                    if (rowY + rowH > listTop && rowY < listTop + viewListH) {
                        String name = file.getName().replaceFirst("\\.json$", "");
                        boolean current = name.equalsIgnoreCase(Client.configManager.configCurrent);
                        boolean selected = ("LOCAL:" + name).equals(selectedConfig);
                        float rx = lx + 10f;
                        float rw = leftW - 20f;
                        boolean hover = contains(rx, rowY, rw, rowH, lastMouseX, lastMouseY);
                        if (selected) {
                            vg.roundedRectangle(rx, rowY, rw, rowH, 18f,
                                    GuiKit.surface(Theme.secondaryContainer(), 185));
                        } else if (current) {
                            vg.roundedRectangle(rx, rowY, rw, rowH, 18f,
                                    GuiKit.surface(Theme.primaryContainer(), 185));
                        } else if (hover) {
                            vg.roundedRectangle(rx, rowY, rw, rowH, 18f, Theme.onSurface(16));
                        }
                        GuiKit.icon(vg, MaterialIcon.FILE_OPEN, rx + 18f, rowY + rowH / 2f, 12f,
                                selected ? Theme.onSecondaryContainer() : (current ? Theme.onPrimaryContainer() : MUTED),
                                current || selected ? 240 : 185, Alignment.CENTER_MIDDLE);
                        GuiKit.textFitFont(vg, name, rx + 34f, rowY + rowH / 2f,
                                selected ? Theme.onSecondaryContainer() : (current ? Theme.onPrimaryContainer() : Theme.text(228)),
                                240, NVGFonts.INTER_MEDIUM.getIdentifier(), 11.5f, Alignment.LEFT_MIDDLE,
                                Math.max(60f, rw - 112f));
                        String right = current ? "CURRENT" : "LOAD";
                        WsaTheme.text(vg, right, rx + rw - 12f, rowY + rowH / 2f,
                                selected ? Theme.onSecondaryContainer() : (current ? Theme.onPrimaryContainer() : (hover ? TEXT : MUTED)),
                                current ? 240 : 205, 8.5f, true, Alignment.RIGHT_MIDDLE);
                        configHits.add(new RectHit(rx, rowY, rw, rowH, "LOAD:" + name));
                    }
                    ry[0] += rowStep;
                }
            });
            if (list.isEmpty()) {
                GuiKit.icon(vg, MaterialIcon.FILE_OPEN, lx + leftW / 2f, listTop + viewListH * 0.34f,
                        24f, MUTED, 85, Alignment.CENTER_MIDDLE);
                WsaTheme.text(vg, "No local configs yet", lx + leftW / 2f, listTop + viewListH * 0.34f + 28f,
                        MUTED, 195, 11f, true, Alignment.CENTER_MIDDLE);
            }
        } else {
            List<String> online = wsa.llwvm.utils.network.FileUtil.INSTANCE.getOnlineCfgs();
            List<String> names = new ArrayList<>();
            if (online != null) {
                for (String raw : online) {
                    String name = raw.endsWith(".json") ? raw.substring(0, raw.length() - 5) : raw;
                    if (!name.isBlank()) names.add(name);
                }
            }
            names.sort(String.CASE_INSENSITIVE_ORDER);
            contentTotal = names.size() * rowStep + 6f;
            configMaxScroll = Math.max(0f, contentTotal - viewListH);
            configScroll = Math.clamp(configScroll, 0f, configMaxScroll);
            final float[] ry = { listTop - configScroll + 2f };
            vg.scissor(lx + 2f, listTop, leftW - 4f, viewListH, () -> {
                for (String name : names) {
                    float rowY = ry[0];
                    if (rowY + rowH > listTop && rowY < listTop + viewListH) {
                        boolean selected = ("ONLINE:" + name).equals(selectedConfig);
                        float rx = lx + 10f;
                        float rw = leftW - 20f;
                        boolean hover = contains(rx, rowY, rw, rowH, lastMouseX, lastMouseY);
                        if (selected) {
                            vg.roundedRectangle(rx, rowY, rw, rowH, 18f,
                                    GuiKit.surface(Theme.secondaryContainer(), 185));
                        } else if (hover) {
                            vg.roundedRectangle(rx, rowY, rw, rowH, 18f, Theme.onSurface(16));
                        }
                        GuiKit.icon(vg, MaterialIcon.PUBLIC, rx + 18f, rowY + rowH / 2f, 12f,
                                selected ? Theme.onSecondaryContainer() : MUTED, selected ? 240 : 185,
                                Alignment.CENTER_MIDDLE);
                        GuiKit.textFitFont(vg, name, rx + 34f, rowY + rowH / 2f,
                                selected ? Theme.onSecondaryContainer() : TEXT, 240,
                                NVGFonts.INTER_MEDIUM.getIdentifier(), 11.5f, Alignment.LEFT_MIDDLE,
                                Math.max(60f, rw - 132f));
                        Long updated = wsa.llwvm.utils.network.FileUtil.INSTANCE
                                .cachedOnlineConfigUpdatedAt(name);
                        String right = updated != null
                                ? java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd")
                                        .format(java.time.Instant.ofEpochMilli(updated)
                                                .atZone(java.time.ZoneId.systemDefault()))
                                : "LOAD";
                        int modCount = onlineModuleCount(name);
                        if (modCount >= 0)
                            right = updated != null ? right + " · " + modCount + " mods" : modCount + " mods";
                        GuiKit.textFitFont(vg, right, rx + rw - 12f, rowY + rowH / 2f, MUTED, 205, NVGFonts.INTER.getIdentifier(), 8.8f, Alignment.RIGHT_MIDDLE, 96f);
                        configHits.add(new RectHit(rx, rowY, rw, rowH, "ONLINE:" + name));
                    }
                    ry[0] += rowStep;
                }
            });
            if (names.isEmpty()) {
                GuiKit.icon(vg, MaterialIcon.PUBLIC, lx + leftW / 2f, listTop + viewListH * 0.34f,
                        24f, MUTED, 85, Alignment.CENTER_MIDDLE);
                WsaTheme.text(vg, "No online configs loaded", lx + leftW / 2f, listTop + viewListH * 0.34f + 28f,
                        MUTED, 195, 11f, true, Alignment.CENTER_MIDDLE);
            }
        }
        if (configMaxScroll > 0f) {
            float trackH = viewListH - 4f;
            float thumbH = Math.max(20f, trackH * viewListH / (viewListH + configMaxScroll));
            float thumbY = listTop + 2f + (trackH - thumbH) * (configScroll / configMaxScroll);
            vg.roundedRectangle(lx + leftW - 6f, listTop + 2f, 4f, trackH, 2f, Theme.outlineVariant(80));
            vg.roundedRectangle(lx + leftW - 6f, thumbY, 4f, thumbH, 2f, Theme.muted(185));
        }

        if (wide) {
            float rx = lx + leftW + gap;
            float rw = contentX + contentW - rx;
            float ry = ly;
            float rh = lh;
            GuiKit.card(vg, rx, ry, rw, rh, 20f, Theme.input(), 175, 185);
            WsaTheme.label(vg, onlineTab ? "CLOUD SYNC" : "MANAGE CONFIG", rx + 16f, ry + 14f, ACCENT, 225);
            String current = Client.configManager.configCurrent;
            if (!onlineTab && current != null && !current.isBlank()) {
                WsaTheme.text(vg, "active: " + current, rx + rw - 16f, ry + 17f, MUTED, 195, 9.2f, false,
                        Alignment.RIGHT_MIDDLE);
            }
            GuiKit.hairline(vg, rx + 14f, rx + rw - 14f, ry + 38f, 155);
            renderConfigActions(vg, rx + 16f, ry + 52f, rw - 32f, rh - 70f, onlineTab);
        } else if (onlineTab) {
            GuiKit.hairline(vg, lx + 14f, lx + leftW - 14f, listBottom + 5f, 145);
            drawConfigButton(vg, lx + 14f, ly + lh - 12f - 30f, leftW - 28f, 30f,
                    "Refresh online list", true, "REFRESH_ONLINE", configHits);
        }
    }

    private void renderConfigActions(NVGU vg, float x, float y, float w, float h, boolean online) {
        if (online) {
            GuiKit.icon(vg, MaterialIcon.PUBLIC, x + 14f, y + 22f, 16f, ACCENT, 220, Alignment.CENTER_MIDDLE);
            List<String> lines = GuiKit.wrap(vg,
                    "Download shared presets into your workspace. Clicking a config loads it immediately.",
                    NVGFonts.INTER.getIdentifier(), 10f, w - 34f, 3);
            float ly = y + 42f;
            for (String line : lines) {
                WsaTheme.text(vg, line, x, ly, MUTED, 205, 10f, false, Alignment.LEFT_TOP);
                ly += 14f;
            }
            if (!configFeedback.isBlank()) {
                GuiKit.textFitFont(vg, configFeedback, x, y + h - 50f, ACCENT, 220, NVGFonts.INTER.getIdentifier(), 9.5f, Alignment.LEFT_MIDDLE, w);
            }
            drawConfigButton(vg, x, y + h - 32f, w, 32f, "Refresh online list", true, "REFRESH_ONLINE", configHits);
            return;
        }
        WsaTheme.label(vg, "CONFIG NAME", x, y, MUTED, 205);
        float fy = y + 14f;
        textField(vg, x, fy, w, 32f, configName, "new config name", editingConfigName, "EDIT_NAME", configHits);
        float hintY = fy + 42f;
        String msg = configFeedback.isEmpty() ? "Give this preset a name, then save your workspace." : configFeedback;
        GuiKit.textFitFont(vg, msg, x, hintY, configFeedback.isEmpty() ? MUTED : ACCENT, 205, NVGFonts.INTER.getIdentifier(), 9.5f, Alignment.LEFT_MIDDLE, w);
        float by = y + h - 32f;
        float infoY = hintY + 18f;
        float infoH = by - infoY - 14f;
        if (infoH > 54f) {
            vg.roundedRectangle(x, infoY, w, infoH, 18f,
                    GuiKit.surface(Theme.surfaceContainerHigh(), 125));
            GuiKit.icon(vg, MaterialIcon.TUNE, x + 20f, infoY + 22f, 14f, ACCENT, 215, Alignment.CENTER_MIDDLE);
            WsaTheme.label(vg, "WORKSPACE", x + 36f, infoY + 13f, MUTED, 195);
            String activeName = Client.configManager.configCurrent;
            if (activeName == null || activeName.isBlank()) activeName = "default";
            GuiKit.textFitFont(vg, activeName, x + 36f, infoY + 29f, TEXT, 235, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 12f, Alignment.LEFT_MIDDLE, w - 52f);
            int enabled = 0;
            int total = 0;
            for (Module m : WsaBridge.allModules()) {
                total++;
                if (m.tempEnabled) enabled++;
            }
            WsaTheme.text(vg, enabled + " of " + total + " modules enabled", x + 20f, infoY + infoH - 20f,
                    MUTED, 195, 9.5f, false, Alignment.LEFT_MIDDLE);
        }
        float bw = (w - 10f) / 2f;
        drawConfigButton(vg, x, by, bw, 32f, "Save config", true, "SAVE", configHits);
        drawConfigButton(vg, x + bw + 10f, by, bw, 32f, "Delete", false, "DELETE", configHits);
    }

    private void drawConfigButton(NVGU vg, float x, float y, float w, float h, String label,
                                  boolean primary, String id, List<RectHit> hits) {
        boolean hover = contains(x, y, w, h, lastMouseX, lastMouseY);
        if (primary) {
            GuiKit.filledButton(vg, x, y, w, h, label, hover, true);
        } else {
            GuiKit.outlinedButton(vg, x, y, w, h, label, hover, true);
        }
        hits.add(new RectHit(x, y, w, h, id));
    }

    private void renderHudSettings(NVGU vg) {
        float gap = 12f;
        boolean wide = contentW >= 620f;
        float listW = wide ? Math.min(460f, contentW * 0.58f) : contentW;
        float x = contentX;
        float y = contentY;
        float h = contentH;
        hudPanelX = x;
        hudPanelY = y;
        hudPanelW = listW;
        hudPanelH = h;
        GuiKit.card(vg, x, y, listW, h, 20f, Theme.input(), 185, 185);
        WsaTheme.label(vg, "HUD WIDGETS", x + 16f, y + 14f, ACCENT, 225);
        WsaTheme.text(vg, "Click switches · right-click numbers resets", x + listW - 16f, y + 17f,
                MUTED, 180, 8.8f, false, Alignment.RIGHT_MIDDLE);
        GuiKit.hairline(vg, x + 14f, x + listW - 14f, y + 38f, 155);

        List<Setting<?>> settings = Hud.uiSettings();
        float totalH = 8f;
        for (Setting<?> s : settings) totalH += hudRowHeight(s) + SETTING_ROW_GAP;
        float viewTop = y + 42f;
        float viewH = Math.max(24f, h - (wide ? 52f : 94f));
        hudMaxScroll = Math.max(0f, totalH - viewH);
        hudScroll = Math.clamp(hudScroll, 0f, hudMaxScroll);
        final float[] sy = { viewTop - hudScroll + 2f };
        vg.scissor(x + 2f, viewTop, listW - 4f, viewH, () -> {
            for (Setting<?> s : settings) {
                float rh = hudRowHeight(s);
                float rowY = sy[0];
                if (rowY + rh > viewTop && rowY < viewTop + viewH) {
                    boolean hover = contains(x + 11f, rowY, listW - 22f, rh, lastMouseX, lastMouseY)
                            && contains(lastMouseX, lastMouseY, x + 2f, viewTop, listW - 4f, viewH);
                    float rowHoverT = animStable("hudrow:" + s.name, hover ? 1f : 0f, 18f);
                    if (rowHoverT > 0.005f) {
                        vg.roundedRectangle(x + 11f, rowY, listW - 22f, rh, 16f,
                                Theme.onSurface(Math.round(16f * rowHoverT)));
                    }
                    float innerX = x + 22f;
                    float innerW = listW - 44f;
                    if (s instanceof Setting.Bool b) {
                        boolean on = b.get();
                        WsaTheme.text(vg, s.name, innerX, rowY + rh / 2f, TEXT, 235, 12f, false,
                                Alignment.LEFT_MIDDLE);
                        float swW = 38f;
                        float swH = 20f;
                        float sx = innerX + innerW - swW;
                        float syc = rowY + (rh - swH) / 2f;
                        float toggleT = animStable("hudbool:" + System.identityHashCode(s), on ? 1f : 0f, 18f);
                        GuiKit.pillTrack(vg, sx, syc, swW, swH, toggleT, 245);
                        WsaTheme.text(vg, on ? "ON" : "OFF", sx - 10f, rowY + rh / 2f, on ? OK : MUTED,
                                210, 9f, true, Alignment.RIGHT_MIDDLE);
                    } else if (s instanceof Setting.Number n) {
                        WsaTheme.text(vg, s.name, innerX, rowY + 10f, TEXT, 235, 12f, false,
                                Alignment.LEFT_TOP);
                        WsaTheme.text(vg, n.display(), innerX + innerW, rowY + 10f, ACCENT, 240, 11.5f, true,
                                Alignment.RIGHT_TOP);
                        float barW = innerW;
                        float barY = rowY + 38f;
                        float ratio = (float) Math.clamp((n.get() - n.min) / Math.max(1e-6, n.max - n.min), 0f, 1f);
                        vg.roundedRectangle(innerX, barY, barW, 6f, 3f,
                                GuiKit.surface(Theme.surfaceContainerHighest(), 180));
                        if (ratio > 0.001f) {
                            vg.roundedRectangle(innerX, barY, Math.max(6f, barW * ratio), 6f, 3f, ACCENT);
                        }
                        vg.circle(innerX + barW * ratio, barY + 3f, 6f, ACCENT);
                    } else if (s instanceof Setting.Choice choice) {
                        WsaTheme.text(vg, s.name, innerX, rowY + rh / 2f, TEXT, 235, 12f, false,
                                Alignment.LEFT_MIDDLE);
                        WsaTheme.text(vg, "‹", innerX + innerW - 112f, rowY + rh / 2f,
                                MUTED, 220, 13f, false, Alignment.CENTER_MIDDLE);
                        WsaTheme.text(vg, String.valueOf(choice.get()), innerX + innerW - 52f, rowY + rh / 2f,
                                ACCENT, 240, 11.5f, true, Alignment.CENTER_MIDDLE);
                        WsaTheme.text(vg, "›", innerX + innerW + 8f, rowY + rh / 2f,
                                MUTED, 220, 13f, false, Alignment.CENTER_MIDDLE);
                    } else {
                        WsaTheme.text(vg, s.name, innerX, rowY + rh / 2f, TEXT, 235, 12f, false,
                                Alignment.LEFT_MIDDLE);
                        WsaTheme.text(vg, String.valueOf(s.get()), innerX + innerW, rowY + rh / 2f,
                                MUTED, 230, 11.5f, true, Alignment.RIGHT_MIDDLE);
                    }
                    hudHits.add(new RectHit(innerX - 8f, rowY, innerW + 16f, rh, s.name));
                }
                sy[0] += rh + SETTING_ROW_GAP;
            }
        });
        if (hudMaxScroll > 0f) {
            float trackY = viewTop + 2f;
            float trackH = viewH - 4f;
            float thumbH = Math.max(20f, trackH * viewH / (viewH + hudMaxScroll));
            float thumbY = trackY + (trackH - thumbH) * (hudScroll / hudMaxScroll);
            vg.roundedRectangle(x + listW - 6f, trackY, 4f, trackH, 2f, Theme.outlineVariant(90));
            vg.roundedRectangle(x + listW - 6f, thumbY, 4f, thumbH, 2f, Theme.muted(185));
        }

        if (wide) {
            float ix = x + listW + gap;
            float iw = contentX + contentW - ix;
            GuiKit.card(vg, ix, y, iw, h, 20f, Theme.input(), 172, 185);
            WsaTheme.label(vg, "HUD OVERVIEW", ix + 16f, y + 14f, ACCENT, 225);
            GuiKit.hairline(vg, ix + 14f, ix + iw - 14f, y + 38f, 155);
            boolean primary = Hud.isPrimary();
            float cy = y + 52f;
            vg.roundedRectangle(ix + 14f, cy, iw - 28f, 58f, 18f,
                    GuiKit.surface(primary ? Theme.primaryContainer() : Theme.surfaceContainerHigh(),
                            primary ? 190 : 125));
            GuiKit.icon(vg, MaterialIcon.CORDS, ix + 34f, cy + 29f, 19f,
                    primary ? Theme.onPrimaryContainer() : MUTED, primary ? 235 : 185,
                    Alignment.CENTER_MIDDLE);
            WsaTheme.label(vg, "HUD ENGINE", ix + 54f, cy + 12f,
                    primary ? Theme.onPrimaryContainer(190) : MUTED, 195);
            WsaTheme.text(vg, primary ? "Enabled" : "Disabled", ix + 54f, cy + 28f,
                    primary ? Theme.onPrimaryContainer() : MUTED, 245, 13f, true,
                    Alignment.LEFT_TOP);
            float tx = ix + iw - 26f;
            float hudEngineT = animStable("hud:engine", primary ? 1f : 0f, 16f);
            GuiKit.pillTrack(vg, tx - 38f, cy + 21f, 38f, 20f, hudEngineT, 245);
            cy += 72f;
            int widgets = 0;
            int widgetsOn = 0;
            int styles = 0;
            int stylesOn = 0;
            for (Setting<?> s : settings) {
                if (!(s instanceof Setting.Bool b)) continue;
                if (s.name.startsWith("Custom ")) {
                    styles++;
                    if (b.get()) stylesOn++;
                } else if (!s.name.equals("HUD Enabled")) {
                    widgets++;
                    if (b.get()) widgetsOn++;
                }
            }
            WsaTheme.label(vg, "WIDGETS ENABLED", ix + 16f, cy, MUTED, 195);
            WsaTheme.text(vg, widgetsOn + " / " + widgets, ix + iw - 16f, cy, ACCENT, 235, 11f, true,
                    Alignment.RIGHT_TOP);
            cy += 16f;
            float barW = iw - 32f;
            vg.roundedRectangle(ix + 16f, cy, barW, 6f, 3f, Theme.track());
            if (widgets > 0) {
                vg.roundedRectangle(ix + 16f, cy, Math.max(6f, barW * widgetsOn / (float) widgets), 6f, 3f, ACCENT);
            }
            cy += 26f;
            WsaTheme.label(vg, "INTERFACE STYLES", ix + 16f, cy, MUTED, 195);
            WsaTheme.text(vg, stylesOn + " / " + styles, ix + iw - 16f, cy, ACCENT, 235, 11f, true,
                    Alignment.RIGHT_TOP);
            cy += 22f;
            GuiKit.hairline(vg, ix + 14f, ix + iw - 14f, cy, 145);
            cy += 14f;
            WsaTheme.label(vg, "RENDERING", ix + 16f, cy, MUTED, 195);
            cy += 16f;
            WsaTheme.text(vg, Hud.effectsEnabled() ? "Blur and transparency enabled" : "Effects off · Performance module",
                    ix + 16f, cy, MUTED, 210, 10f, false, Alignment.LEFT_TOP);
            cy += 24f;
            List<String> tips = GuiKit.wrap(vg,
                    "Toggle widgets here, then move and resize the scoreboard, target HUD and more in the editor.",
                    NVGFonts.INTER.getIdentifier(), 9.8f, iw - 32f, 4);
            for (String tip : tips) {
                if (cy + 14f > y + h - 46f) break;
                WsaTheme.text(vg, tip, ix + 16f, cy, MUTED, 180, 9.8f, false, Alignment.LEFT_TOP);
                cy += 14f;
            }
            pillAction(vg, ix + 16f, y + h - 40f, iw - 32f, 28f, "Open HUD Editor", true, "EDITOR", hudHits);
        } else {
            pillAction(vg, x + 16f, y + h - 40f, listW - 32f, 28f, "Open HUD Editor", true, "EDITOR", hudHits);
        }
    }

    private float hudRowHeight(Setting<?> s) {
        return s instanceof Setting.Number ? 58f : 42f;
    }

    private void renderProfiles(NVGU vg) {
        profileHits.clear();
        boolean wide = contentW >= 650f;
        float gap = 12f;
        float leftW = wide ? Math.min(420f, contentW * 0.55f) : contentW;
        float lx = contentX;
        float ly = contentY;
        float lh = contentH;
        boolean enabled = ServerProfiles.isEnabled();
        if (wide) {
            GuiKit.card(vg, lx, ly, leftW, lh, 20f, Theme.input(), 185, 185);
            WsaTheme.label(vg, "SERVER PROFILES", lx + 16f, ly + 14f, ACCENT, 225);
            float swW = 38f;
            float swH = 20f;
            float sx = lx + leftW - 16f - swW;
            float sy = ly + 12f;
            float profilesT = animStable("profiles:enabled", enabled ? 1f : 0f, 16f);
            GuiKit.pillTrack(vg, sx, sy, swW, swH, profilesT, 245);
            profileHits.add(new RectHit(sx - 4f, sy - 4f, swW + 8f, swH + 8f, "TOGGLE"));
            GuiKit.hairline(vg, lx + 14f, lx + leftW - 14f, ly + 42f, 155);
            float cy = ly + 54f;
            WsaTheme.label(vg, "HOST PATTERN", lx + 16f, cy, MUTED, 205);
            cy += 13f;
            cy = textField(vg, lx + 16f, cy, leftW - 32f, 32f, profilePattern,
                    "e.g. *.hypixel.net or play.example.com", profileFocus == 1, "FOCUS:1", profileHits);
            cy += 12f;
            WsaTheme.label(vg, "MODULE CONFIG", lx + 16f, cy, MUTED, 205);
            cy += 13f;
            cy = textField(vg, lx + 16f, cy, leftW - 32f, 32f, profileConfig,
                    "e.g. hypixel-legit", profileFocus == 2, "FOCUS:2", profileHits);
            cy += 14f;
            float bw = (leftW - 42f) / 2f;
            pillAction(vg, lx + 16f, cy, bw, 32f, "Add profile", true, "ADD", profileHits);
            pillAction(vg, lx + 26f + bw, cy, bw, 32f, "Assign current", false, "ASSIGN", profileHits);
            cy += 42f;
            if (!profileFeedback.isEmpty()) {
                GuiKit.textFitFont(vg, profileFeedback, lx + 16f, cy, ACCENT, 220, NVGFonts.INTER.getIdentifier(), 9.5f, Alignment.LEFT_MIDDLE, leftW - 32f);
                cy += 18f;
            }
            GuiKit.hairline(vg, lx + 14f, lx + leftW - 14f, cy, 145);
            cy += 12f;
            List<String> notes = GuiKit.wrap(vg,
                    "Patterns accept * wildcards. When enabled, joining a matching host applies the chosen module config automatically.",
                    NVGFonts.INTER.getIdentifier(), 9.5f, leftW - 32f, 4);
            for (String note : notes) {
                WsaTheme.text(vg, note, lx + 16f, cy, MUTED, 185, 9.5f, false, Alignment.LEFT_TOP);
                cy += 14f;
            }
            float rx = lx + leftW + gap;
            float rw = contentX + contentW - rx;
            GuiKit.card(vg, rx, ly, rw, lh, 20f, Theme.input(), 172, 185);
            WsaTheme.label(vg, "PROFILE LIST", rx + 16f, ly + 14f, ACCENT, 225);
            String hostNow = ServerProfiles.currentHost();
            GuiKit.textFitFont(vg, ServerProfiles.all().size() + " profiles"
                            + (hostNow.isEmpty() ? "" : " · current: " + hostNow), rx + rw - 16f, ly + 15f, MUTED, 190, NVGFonts.INTER.getIdentifier(), 9f, Alignment.RIGHT_MIDDLE, rw - 150f);
            renderProfileList(vg, rx, ly, rw, lh, ly + 48f);
        } else {
            GuiKit.card(vg, lx, ly, leftW, lh, 20f, Theme.input(), 185, 185);
            WsaTheme.label(vg, "SERVER PROFILES", lx + 16f, ly + 14f, ACCENT, 225);
            float swW = 38f;
            float swH = 20f;
            float sx = lx + leftW - 16f - swW;
            float sy = ly + 12f;
            if (!profileFeedback.isEmpty()) {
                GuiKit.textFitFont(vg, profileFeedback, sx - 10f, ly + 15f, ACCENT, 220, NVGFonts.INTER.getIdentifier(), 9f, Alignment.RIGHT_MIDDLE, Math.max(40f, sx - (lx + 120f) - 10f));
            }
            float profilesT = animStable("profiles:enabled", enabled ? 1f : 0f, 16f);
            GuiKit.pillTrack(vg, sx, sy, swW, swH, profilesT, 245);
            profileHits.add(new RectHit(sx - 4f, sy - 4f, swW + 8f, swH + 8f, "TOGGLE"));
            GuiKit.hairline(vg, lx + 14f, lx + leftW - 14f, ly + 40f, 155);
            float cy = ly + 46f;
            float fieldW = Math.max(90f, (leftW - 42f) / 2f);
            WsaTheme.label(vg, "HOST PATTERN", lx + 16f, cy, MUTED, 205);
            WsaTheme.label(vg, "MODULE CONFIG", lx + 26f + fieldW, cy, MUTED, 205);
            cy += 12f;
            textField(vg, lx + 16f, cy, fieldW, 30f, profilePattern,
                    "*.host.net", profileFocus == 1, "FOCUS:1", profileHits);
            textField(vg, lx + 26f + fieldW, cy, fieldW, 30f, profileConfig,
                    "config name", profileFocus == 2, "FOCUS:2", profileHits);
            cy += 36f;
            float bw = (leftW - 42f) / 2f;
            pillAction(vg, lx + 16f, cy, bw, 28f, "Add profile", true, "ADD", profileHits);
            pillAction(vg, lx + 26f + bw, cy, bw, 28f, "Assign current", false, "ASSIGN", profileHits);
            cy += 36f;
            GuiKit.hairline(vg, lx + 14f, lx + leftW - 14f, cy - 2f, 145);
            renderProfileList(vg, lx, ly, leftW, lh, cy + 6f);
        }
    }

    private void renderProfileList(NVGU vg, float x, float y, float w, float h, float listTop) {
        List<ServerProfiles.Profile> profiles = ServerProfiles.all();
        float bottom = y + h - 12f;
        float viewH = Math.max(20f, bottom - listTop);
        profileListX = x;
        profileListY = listTop;
        profileListW = w;
        profileListH = viewH;
        profileMaxScroll = Math.max(0f, profiles.size() * 42f + 4f - viewH);
        profileScroll = Math.clamp(profileScroll, 0f, profileMaxScroll);
        if (profiles.isEmpty()) {
            GuiKit.icon(vg, MaterialIcon.PUBLIC, x + w / 2f, listTop + Math.min(42f, viewH * 0.34f), 24f,
                    MUTED, 85, Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, "No server profiles yet", x + w / 2f,
                    listTop + Math.min(42f, viewH * 0.34f) + 26f, MUTED, 200, 11f, true,
                    Alignment.CENTER_MIDDLE);
            return;
        }
        final float[] cy = { listTop + 2f - profileScroll };
        vg.scissor(x + 2f, listTop, w - 4f, viewH, () -> {
            for (ServerProfiles.Profile p : profiles) {
                if (cy[0] + 38f < listTop || cy[0] > bottom) {
                    cy[0] += 42f;
                    continue;
                }
                boolean hover = contains(x + 10f, cy[0], w - 20f, 38f, lastMouseX, lastMouseY);
                vg.roundedRectangle(x + 10f, cy[0], w - 20f, 38f, 18f,
                        GuiKit.surface(hover ? Theme.surfaceContainerHighest() : Theme.surfaceContainerHigh(),
                                hover ? 155 : 132));
                GuiKit.icon(vg, MaterialIcon.PUBLIC, x + 26f, cy[0] + 19f, 12f,
                        Theme.onPrimaryContainer(), 230, Alignment.CENTER_MIDDLE);
                GuiKit.textFitFont(vg, p.pattern, x + 40f, cy[0] + 19f, TEXT, 235,
                        NVGFonts.INTER_MEDIUM.getIdentifier(), 10.5f, Alignment.LEFT_MIDDLE, w - 160f);
                float cfgW = Math.max(44f, Math.min(96f,
                        vg.textWidth(p.config, NVGFonts.INTER_MEDIUM.getIdentifier(), 9.5f)) + 16f);
                float cfgX = x + w - 48f - cfgW;
                vg.roundedRectangle(cfgX, cy[0] + 10f, cfgW, 18f, 9f,
                        GuiKit.surface(Theme.primaryContainer(), 195));
                GuiKit.textFitFont(vg, p.config, cfgX + cfgW / 2f, cy[0] + 19f,
                        Theme.onPrimaryContainer(), 235, NVGFonts.INTER_MEDIUM.getIdentifier(), 8.8f,
                        Alignment.CENTER_MIDDLE, cfgW - 12f);
                float dx = x + w - 38f;
                boolean dh = contains(dx, cy[0] + 7f, 24f, 24f, lastMouseX, lastMouseY);
                if (dh) vg.roundedRectangle(dx, cy[0] + 7f, 24f, 24f, 12f, Theme.onSurface(16));
                GuiKit.icon(vg, MaterialIcon.DELETE, dx + 12f, cy[0] + 19f, 12f,
                        dh ? DANGER : MUTED, dh ? 240 : 180, Alignment.CENTER_MIDDLE);
                profileHits.add(new RectHit(dx, cy[0] + 7f, 24f, 24f, "REMOVE:" + p.pattern));
                cy[0] += 42f;
            }
        });
        if (profileMaxScroll > 0f) {
            float trackY = listTop + 2f;
            float trackH = viewH - 4f;
            float thumbH = Math.max(20f, trackH * viewH / (viewH + profileMaxScroll));
            float thumbY = trackY + (trackH - thumbH) * (profileScroll / profileMaxScroll);
            vg.roundedRectangle(x + w - 6f, trackY, 4f, trackH, 2f, Theme.outlineVariant(90));
            vg.roundedRectangle(x + w - 6f, thumbY, 4f, thumbH, 2f, Theme.muted(185));
        }
    }

    private float textField(NVGU vg, float x, float y, float w, float h, String value,
                            String placeholder, boolean focused, String hitId, List<RectHit> hits) {
        vg.roundedRectangle(x, y, w, h, 12f,
                GuiKit.surface(Theme.surfaceContainerHighest(), 160));
        vg.roundedRectangleBorder(x, y, w, h, 12f, focused ? 2f : 1f,
                focused ? ACCENT : Theme.outline(), Border.INSIDE);
        String shown = value.isEmpty() ? placeholder : value + (focused ? "_" : "");
        GuiKit.textFitFont(vg, shown, x + 12f, y + h / 2f, value.isEmpty() ? MUTED : TEXT, 235, NVGFonts.INTER.getIdentifier(), 10.8f, Alignment.LEFT_MIDDLE, w - 24f);
        if (hitId != null && hits != null) hits.add(new RectHit(x, y, w, h, hitId));
        return y + h;
    }

    private void pillAction(NVGU vg, float x, float y, float w, float h, String label, boolean primary,
                            String hitId, List<RectHit> hits) {
        boolean hover = contains(x, y, w, h, lastMouseX, lastMouseY);
        if (primary) {
            GuiKit.filledButton(vg, x, y, w, h, label, hover, true);
        } else {
            GuiKit.outlinedButton(vg, x, y, w, h, label, hover, true);
        }
        if (hits != null && hitId != null) hits.add(new RectHit(x, y, w, h, hitId));
    }

    private void renderMusic(NVGU vg) {
        musicHits.clear();
        if (SpotifyService.connected()) SpotifyService.ensureDevicesLoaded();
        boolean wide = contentW >= 560f;
        float gap = 12f;
        if (wide) {
            float nowW = Math.clamp(contentW * 0.40f, 258f, 372f);
            renderMusicNow(vg, contentX, contentY, nowW, contentH);
            renderMusicLibrary(vg, contentX + nowW + gap, contentY,
                    contentW - nowW - gap, contentH);
        } else {
            float maxNowH = Math.max(168f, Math.min(320f, contentH - 150f));
            float nowH = Math.clamp(contentH * 0.60f, 168f, maxNowH);
            renderMusicNow(vg, contentX, contentY, contentW, nowH);
            renderMusicLibrary(vg, contentX, contentY + nowH + gap, contentW,
                    Math.max(72f, contentH - nowH - gap));
        }
    }

    private void renderMusicNow(NVGU vg, float x, float y, float w, float h) {
        GuiKit.card(vg, x, y, w, h, 20f, Theme.input(), 185, 185);
        WsaTheme.label(vg, "NOW PLAYING", x + 16f, y + 14f, ACCENT, 225);
        MusicPlayer.ensureActiveLyrics();
        boolean spotify = MusicPlayer.activeSpotify();
        boolean spotifyConnected = SpotifyService.connected();
        String title = MusicPlayer.activeTitle();
        boolean hasTrack = title != null && !title.isBlank();
        String artist = MusicPlayer.activeArtist();
        String album = MusicPlayer.activeAlbum();
        boolean playing = MusicPlayer.activePlaying();
        String status = !hasTrack ? "IDLE" : (spotify ? "SPOTIFY · " : "") + (playing ? "PLAYING" : "PAUSED");
        WsaTheme.text(vg, status, x + w - 16f, y + 17f,
                !hasTrack ? MUTED : (playing ? OK : MUTED), 210, 8.8f, true,
                Alignment.RIGHT_MIDDLE);
        GuiKit.hairline(vg, x + 14f, x + w - 14f, y + 38f, 155);

        float bottom = y + h;
        float progressY = bottom - 110f;
        float controlsCy = bottom - 62f;
        float volumeCy = bottom - 26f;

        float topArea = y + 48f;
        float artSize = Math.clamp(progressY - topArea - 18f, 36f, 64f);
        float artX = x + 18f;
        float artY = topArea + Math.max(0f, (progressY - 14f - topArea - artSize) * 0.15f);
        boolean artDrawn = false;
        String artTex = ensureMusicArtTexture(vg);
        if (artTex != null) {
            try {
                vg.texturedRoundedRectangle(artX, artY, artSize, artSize, 16f, artTex);
                artDrawn = true;
            } catch (Exception ignored) {
            }
        }
        if (!artDrawn) {
            vg.roundedRectangle(artX, artY, artSize, artSize, 16f,
                    GuiKit.surface(hasTrack ? Theme.primaryContainer() : Theme.surfaceContainerHighest(), 170));
            GuiKit.icon(vg, hasTrack && playing ? MaterialIcon.GRAPHIC_EQ : MaterialIcon.MUSIC_NOTE,
                    artX + artSize / 2f, artY + artSize / 2f, artSize * 0.42f,
                    hasTrack ? ACCENT : MUTED, 235, Alignment.CENTER_MIDDLE);
        }
        vg.roundedRectangleBorder(artX, artY, artSize, artSize, 16f, 1f,
                Theme.outlineVariant(120), Border.INSIDE);

        float tx = artX + artSize + 14f;
        float tw = Math.max(40f, x + w - 18f - tx);
        GuiKit.textFitFont(vg, hasTrack ? title : "No track selected", tx, artY + 10f, hasTrack ? TEXT : MUTED, 245, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 12.5f, Alignment.LEFT_MIDDLE, tw);
        long duration = hasTrack ? MusicPlayer.activeDurationMs() : 0L;
        String sub;
        if (!hasTrack) {
            sub = spotifyConnected ? "Connected to Spotify · nothing playing"
                    : "Import a file or connect Spotify";
        } else if (spotify) {
            sub = (artist == null || artist.isBlank() ? "Spotify" : artist)
                    + "  ·  " + formatTime(duration);
        } else {
            sub = MusicPlayer.current().format() + "  ·  " + formatTime(duration) + "  ·  "
                    + (MusicPlayer.currentIndex() + 1) + "/" + MusicPlayer.tracks().size();
        }
        GuiKit.textFitFont(vg, sub, tx, artY + 28f, MUTED, 210, NVGFonts.INTER.getIdentifier(), 9.4f, Alignment.LEFT_MIDDLE, tw);
        float lyricsTop = artY + artSize + 10f;
        float lyricsBottom = progressY - 14f;
        float lyricsH = lyricsBottom - lyricsTop;
        long activePos = hasTrack ? MusicPlayer.activePositionMs() : 0L;
        String currentLyric = hasTrack && lyricsH < 18f
                ? currentLyricLine(activePos, duration) : null;
        String third = null;
        boolean thirdIsLyric = false;
        if (currentLyric != null && !currentLyric.isBlank()) {
            third = currentLyric;
            thirdIsLyric = true;
        } else if (hasTrack && spotify) {
            third = (album == null || album.isBlank() ? "Spotify" : album)
                    + (LyricsService.current() != null ? "  ·  Synced lyrics"
                    : (LyricsService.loading() ? "  ·  Loading lyrics" : ""));
        } else if (hasTrack) {
            third = MusicPlayer.repeatMode() == MusicPlayer.Repeat.OFF
                    ? (MusicPlayer.shuffle() ? "Shuffle" : "Library llwvm/music")
                    : "Repeat " + MusicPlayer.repeatMode().name().toLowerCase(Locale.ROOT);
        }
        if (third != null && !third.isBlank()) {
            GuiKit.textFitFont(vg, third, tx, artY + 43f, thirdIsLyric ? ACCENT : MUTED, thirdIsLyric ? 235 : 165, NVGFonts.INTER_MEDIUM.getIdentifier(), 9.4f, Alignment.LEFT_MIDDLE, tw);
        }

        drawMusicLyrics(vg, x + 16f, lyricsTop, w - 32f, lyricsH,
                activePos, duration);

        float sx = x + 18f;
        float sw = Math.max(20f, w - 36f);
        float ratio;
        if (draggingMusicSeek && musicPendingSeek >= 0f) {
            ratio = musicPendingSeek;
        } else {
            ratio = duration > 0L ? (float) MusicPlayer.activePositionMs() / (float) duration : 0f;
        }
        ratio = Math.clamp(ratio, 0f, 1f);
        musicSeekX = sx;
        musicSeekW = sw;
        boolean seekHover = contains(sx - 4f, progressY - 9f, sw + 8f, 28f, lastMouseX, lastMouseY);
        float seekHoverT = animStable("music:seek:h", seekHover || draggingMusicSeek ? 1f : 0f, 20f);
        float seekDragT = animStable("music:seek:d", draggingMusicSeek ? 1f : 0f, 22f);
        vg.roundedRectangle(sx, progressY, sw, 5f, 2.5f,
                GuiKit.surface(Theme.surfaceContainerHighest(), 180));
        if (ratio > 0f) {
            vg.roundedRectangle(sx, progressY, Math.max(5f, sw * ratio), 5f, 2.5f, ACCENT);
        }
        float knobR = 5.4f + seekHoverT * 1.0f + seekDragT * 1.2f;
        float seekX = sx + sw * ratio;
        if (seekHoverT > 0.01f || seekDragT > 0.01f) {
            vg.circle(seekX, progressY + 2.5f, knobR + 5f + seekDragT * 2f,
                    GuiKit.a(ACCENT, Math.round(20f * seekHoverT + 18f * seekDragT)));
        }
        vg.circle(seekX, progressY + 2.5f, knobR, ACCENT);
        musicHits.add(new RectHit(sx - 4f, progressY - 9f, sw + 8f, 28f, "SEEK"));
        long shownPos = draggingMusicSeek && musicPendingSeek >= 0f
                ? Math.round(duration * musicPendingSeek) : MusicPlayer.activePositionMs();
        WsaTheme.text(vg, formatTime(shownPos), sx, progressY + 17f, MUTED, 205, 9f, true,
                Alignment.LEFT_MIDDLE);
        WsaTheme.text(vg, formatTime(duration), sx + sw, progressY + 17f, MUTED, 205, 9f, true,
                Alignment.RIGHT_MIDDLE);

        float ccx = x + w / 2f;
        boolean noTracks = !hasTrack && !spotifyConnected;
        String repeatState = MusicPlayer.activeRepeatState();
        String repeatGlyph = "track".equals(repeatState)
                ? MaterialIcon.REPEAT_ONE : MaterialIcon.REPEAT;
        musicCircleButton(vg, x + 32f, controlsCy, 28f, MaterialIcon.SHUFFLE,
                false, MusicPlayer.activeShuffle(), "SHUFFLE", noTracks);
        musicCircleButton(vg, ccx - 58f, controlsCy, 34f, MaterialIcon.SKIP_PREVIOUS,
                false, false, "PREV", noTracks);
        musicCircleButton(vg, ccx, controlsCy, 44f, playing ? MaterialIcon.PAUSE : MaterialIcon.PLAY_ARROW,
                true, false, "PLAY", noTracks);
        musicCircleButton(vg, ccx + 58f, controlsCy, 34f, MaterialIcon.SKIP_NEXT,
                false, false, "NEXT", noTracks);
        musicCircleButton(vg, x + w - 32f, controlsCy, 28f, repeatGlyph,
                false, !"off".equals(repeatState), "REPEAT", noTracks);

        float vx = x + 42f;
        float vw = Math.max(16f, w - 92f);
        float vol = MusicPlayer.activeVolume();
        musicVolumeX = vx;
        musicVolumeW = vw;
        boolean volHover = contains(vx - 4f, volumeCy - 10f, vw + 8f, 26f, lastMouseX, lastMouseY);
        GuiKit.icon(vg, vol <= 0.001f ? MaterialIcon.VOLUME_OFF : MaterialIcon.VOLUME_UP,
                x + 24f, volumeCy, 14f, volHover || draggingMusicVolume ? TEXT : MUTED, 220,
                Alignment.CENTER_MIDDLE);
        vg.roundedRectangle(vx, volumeCy - 2.5f, vw, 5f, 2.5f,
                GuiKit.surface(Theme.surfaceContainerHighest(), 180));
        if (vol > 0f) {
            vg.roundedRectangle(vx, volumeCy - 2.5f, Math.max(5f, vw * vol), 5f, 2.5f, ACCENT);
        }
        float volHoverT = animStable("music:vol:h", volHover || draggingMusicVolume ? 1f : 0f, 20f);
        float volDragT = animStable("music:vol:d", draggingMusicVolume ? 1f : 0f, 22f);
        float volKnobR = 5.4f + volHoverT * 1.0f + volDragT * 1.2f;
        float volX = vx + vw * vol;
        if (volHoverT > 0.01f || volDragT > 0.01f) {
            vg.circle(volX, volumeCy, volKnobR + 5f + volDragT * 2f,
                    GuiKit.a(ACCENT, Math.round(20f * volHoverT + 18f * volDragT)));
        }
        vg.circle(volX, volumeCy, volKnobR, ACCENT);
        WsaTheme.text(vg, Math.round(vol * 100f) + "%", x + w - 18f, volumeCy, MUTED, 200, 9f,
                true, Alignment.RIGHT_MIDDLE);
        musicHits.add(new RectHit(vx - 4f, volumeCy - 10f, vw + 8f, 26f, "VOLUME"));
    }

    private String ensureMusicArtTexture(NVGU vg) {
        String url = MusicPlayer.activeImageUrl();
        byte[] bytes = MusicPlayer.activeArtworkBytes();
        if (url == null || url.isBlank() || bytes == null || bytes.length == 0) {
            musicArtUrl = "";
            musicArtTexture = "";
            return null;
        }
        if (!url.equals(musicArtUrl)) {
            musicArtUrl = url;
            musicArtTexture = "llwvm-art-" + Integer.toHexString(url.hashCode());
        }
        String key = musicArtTexture;
        if (key.isBlank()) return null;
        if (vg.hasTexture(key)) return key;
        try {
            vg.createTexture(key, new java.io.ByteArrayInputStream(bytes));
        } catch (Exception ignored) {
            return null;
        }
        return vg.hasTexture(key) ? key : null;
    }

    private String currentLyricLine(long posMs, long durationMs) {
        LyricsService.Lyrics lyrics = LyricsService.current();
        if (lyrics == null) return null;
        List<LyricsService.Line> lines = lyrics.lines();
        if (lines.isEmpty()) return null;
        int idx;
        if (lyrics.synced()) {
            int at = lyrics.indexAt(posMs);
            idx = at < 0 ? 0 : Math.min(at, lines.size() - 1);
        } else {
            float progress = durationMs > 0L ? Math.clamp((float) posMs / (float) durationMs, 0f, 1f) : 0f;
            idx = Math.min(lines.size() - 1,
                    Math.max(0, (int) Math.floor(progress * lines.size()) - 1));
        }
        return lines.get(idx).text();
    }

    private void drawMusicLyrics(NVGU vg, float x, float y, float w, float h, long posMs, long durationMs) {
        if (h < 18f || w < 40f) return;
        LyricsService.Lyrics lyrics = LyricsService.current();
        if (lyrics == null) {
            String note = LyricsService.loading() ? "Loading lyrics"
                    : (MusicPlayer.activeTitle() != null ? "No synced lyrics found" : "");
            if (!note.isBlank()) {
                GuiKit.textFitFont(vg, note, x + w * 0.5f, y + h * 0.5f, MUTED, 150, NVGFonts.INTER.getIdentifier(), 9.2f, Alignment.CENTER_MIDDLE, w);
            }
            return;
        }
        List<LyricsService.Line> lines = lyrics.lines();
        if (lines.isEmpty()) return;
        int index = lyrics.indexAt(posMs);
        int lineCount = lines.size();
        int current;
        if (lyrics.synced()) {
            current = index < 0 ? 0 : Math.min(index, lineCount - 1);
        } else {
            float progress = durationMs > 0L ? Math.clamp((float) posMs / (float) durationMs, 0f, 1f) : 0f;
            current = Math.min(lineCount - 1,
                    Math.max(0, (int) Math.floor(progress * lineCount) - 1));
        }
        final int currentIdx = current;
        final float[] box = { y, h };
        vg.scissor(x, y, w, h, () -> {
            float lineH = Math.max(18f, Math.min(28f, box[1] / 2.6f));
            float midY = box[0] + box[1] * 0.5f;
            float currentSize = Math.clamp(lineH * 0.44f, 9.5f, 12.2f);
            String currentFont = NVGFonts.INTER_SEMIBOLD.getIdentifier();
            int range = box[1] < lineH * 2.2f ? 0 : 1;
            for (int offset = -range; offset <= range; offset++) {
                int idx = currentIdx + offset;
                if (idx < 0 || idx >= lineCount) continue;
                String text = lines.get(idx).text();
                if (offset == 0) {
                    GuiKit.textFitFont(vg, text, x + w * 0.5f, midY, ACCENT, 248, currentFont, currentSize, Alignment.CENTER_MIDDLE, w);
                } else {
                    float size = Math.clamp(lineH * 0.36f, 8.4f, 10f);
                    int alpha = offset < 0 ? 130 : 165;
                    GuiKit.textFitFont(vg, text, x + w * 0.5f, midY + offset * lineH, MUTED, alpha, NVGFonts.INTER.getIdentifier(), size, Alignment.CENTER_MIDDLE, w);
                }
            }
        });
    }

    private void musicCircleButton(NVGU vg, float cx, float cy, float size, String glyph,
                                   boolean primary, boolean active, String id, boolean disabled) {
        boolean hover = !disabled && contains(cx - size / 2f, cy - size / 2f, size, size,
                lastMouseX, lastMouseY);
        float r = size / 2f;
        if (primary) {
            Color fill = disabled ? Theme.surfaceContainerHighest()
                    : (hover ? Theme.mix(Theme.primary(), Theme.onPrimary(), 0.08f) : Theme.primary());
            vg.circle(cx, cy, r, fill);
        } else if (active) {
            vg.circle(cx, cy, r, disabled ? GuiKit.surface(Theme.surfaceContainerHighest(), 170)
                    : GuiKit.surface(Theme.secondaryContainer(), 195));
        } else {
            if (disabled) {
                vg.circle(cx, cy, r, GuiKit.surface(Theme.surfaceContainerHighest(), 170));
            } else if (hover) {
                vg.circle(cx, cy, r, Theme.onSurface(22));
            }
        }
        Color glyphColor;
        if (primary) glyphColor = disabled ? MUTED : Theme.onPrimary();
        else if (active) glyphColor = disabled ? MUTED : Theme.onSecondaryContainer();
        else glyphColor = disabled ? Theme.muted(140) : (hover ? TEXT : MUTED);
        GuiKit.icon(vg, glyph, cx, cy, size * 0.5f, glyphColor, disabled ? 150 : 250,
                Alignment.CENTER_MIDDLE);
        musicHits.add(new RectHit(cx - size / 2f, cy - size / 2f, size, size, id));
    }

    private void renderMusicLibrary(NVGU vg, float x, float y, float w, float h) {
        GuiKit.card(vg, x, y, w, h, 20f, Theme.input(), 170, 185);

        // Header: title + compact actions (import, rescan, Spotify, player).
        float headerCy = y + 22f;
        if (musicLibDetail) {
            boolean backHover = contains(x + 10f, y + 8f, 28f, 28f, lastMouseX, lastMouseY);
            GuiKit.iconButton(vg, x + 24f, headerCy, 26f, MaterialIcon.LEFT_ARROW,
                    false, backHover, false);
            musicHits.add(new RectHit(x + 10f, y + 8f, 28f, 28f, "LIB_BACK"));
            WsaTheme.text(vg, "Playlist", x + 40f, headerCy, TEXT, 248, 11.8f, true,
                    Alignment.LEFT_MIDDLE);
        } else {
            GuiKit.icon(vg, MaterialIcon.LIBRARY_MUSIC, x + 24f, headerCy, 13f,
                    ACCENT, 230, Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, "Your Library", x + 37f, headerCy, TEXT, 248, 11.8f, true,
                    Alignment.LEFT_MIDDLE);
        }

        float actionSize = Math.clamp((w - 32f - 92f - 12f) / 4f, 20f, 26f);
        float actionGap = 4f;
        float actionCx = x + w - 12f - actionSize / 2f;
        boolean playerHover = contains(actionCx - actionSize / 2f, headerCy - actionSize / 2f,
                actionSize, actionSize, lastMouseX, lastMouseY);
        vg.circle(actionCx, headerCy, actionSize / 2f,
                playerHover ? Theme.mix(Theme.primaryContainer(), Theme.onPrimaryContainer(), 0.10f)
                        : GuiKit.surface(Theme.primaryContainer(), 195));
        GuiKit.icon(vg, MaterialIcon.PLAY_ARROW, actionCx, headerCy, actionSize * 0.54f,
                Theme.onPrimaryContainer(), 240, Alignment.CENTER_MIDDLE);
        musicHits.add(new RectHit(actionCx - actionSize / 2f - 2f, headerCy - actionSize / 2f - 2f,
                actionSize + 4f, actionSize + 4f, "MUSIC_PLAYER"));
        float spotifyCx = actionCx - actionSize - actionGap;
        SpotifyService.Status spStatus = SpotifyService.status();
        musicLibraryAction(vg, spotifyCx, headerCy, actionSize,
                spStatus == SpotifyService.Status.CONNECTING ? MaterialIcon.RELOAD : MaterialIcon.MUSIC_NOTE,
                "SPOTIFY_OPEN", spStatus == SpotifyService.Status.CONNECTED,
                spStatus == SpotifyService.Status.ERROR, spStatus == SpotifyService.Status.CONNECTING);
        float rescanCx = spotifyCx - actionSize - actionGap;
        musicLibraryAction(vg, rescanCx, headerCy, actionSize, MaterialIcon.RELOAD,
                "RESCAN", false, false, false);
        float importCx = rescanCx - actionSize - actionGap;
        musicLibraryAction(vg, importCx, headerCy, actionSize, MaterialIcon.FOLDER_OPEN,
                "IMPORT", false, false, false);

        float listY;
        if (musicLibDetail) {
            GuiKit.hairline(vg, x + 14f, x + w - 14f, y + 45f, 140);
            listY = y + 52f;
        } else {
            float chipY = y + 40f;
            float chipGap = 5f;
            float chipH = 24f;
            float chipW = (w - 32f - chipGap * 3f) / 4f;
            String[] labels = { "Playlists", "Liked", "Recent", "Local" };
            for (int i = 0; i < labels.length; i++) {
                float cx = x + 16f + i * (chipW + chipGap);
                boolean hover = contains(cx, chipY, chipW, chipH, lastMouseX, lastMouseY);
                float selectT = animStable("music:lib:chip:" + i, musicLibTab == i ? 1f : 0f, 18f);
                float hoverT = animStable("music:lib:chipH:" + i, hover ? 1f : 0f, 20f);
                GuiKit.chip(vg, cx, chipY, chipW, chipH, labels[i], selectT, hoverT);
                musicHits.add(new RectHit(cx, chipY, chipW, chipH, "LIBTAB:" + i));
            }
            listY = y + 72f;
        }

        String spotifyError = SpotifyService.connected() ? SpotifyService.errorMessage() : "";
        String error = !spotifyError.isBlank() ? spotifyError : MusicPlayer.errorMessage();
        String note = !error.isBlank() ? error : musicFeedback;
        float footerH = note.isBlank() ? 8f : 24f;
        musicListX = x;
        musicListY = listY;
        musicListW = w;
        musicListH = Math.max(20f, h - (listY - y) - footerH - 4f);
        final float viewTop = musicListY;
        final float viewBottom = musicListY + musicListH;
        final List<RectHit> raw = new ArrayList<>();

        float contentH;
        if (musicLibDetail) {
            contentH = libraryDetailHeight();
        } else {
            contentH = switch (musicLibTab) {
                case 1 -> {
                    int count = SpotifyService.likedTracks().size();
                    yield count == 0 ? 0f : 66f + count * 46f + 4f;
                }
                case 2 -> SpotifyService.recentTracks().size() * 46f + 4f;
                case 3 -> MusicPlayer.tracks().size() * 42f + 2f;
                default -> {
                    int plCount = SpotifyService.playlists().size();
                    boolean pinned = !SpotifyService.likedTracks().isEmpty();
                    yield plCount == 0 ? 0f : (pinned ? 54f : 0f) + plCount * 48f + 4f;
                }
            };
        }
        musicMaxScroll = Math.max(0f, contentH - musicListH);
        musicScroll = Math.clamp(musicScroll, 0f, musicMaxScroll);
        final float scroll = musicScroll;

        vg.scissor(x + 2f, viewTop, w - 4f, musicListH, () -> {
            float ry = viewTop - scroll;
            if (musicLibDetail) {
                renderLibraryDetail(vg, x + 8f, ry, w - 16f, raw);
            } else {
                switch (musicLibTab) {
                    case 1 -> renderLikedLibrary(vg, x + 8f, ry, w - 16f, raw);
                    case 2 -> renderRecentLibrary(vg, x + 8f, ry, w - 16f, raw);
                    case 3 -> renderLocalLibrary(vg, x + 8f, ry, w - 16f, raw);
                    default -> renderPlaylistsLibrary(vg, x + 8f, ry, w - 16f, raw);
                }
            }
            // Empty, loading and error states stay fixed inside the viewport.
            if (!musicLibDetail) {
                float stateY = viewTop;
                float stateH = musicListH;
                if (musicLibTab == 0 && SpotifyService.playlists().isEmpty()) {
                    renderPlaylistsEmptyState(vg, x + 8f, stateY, w - 16f, stateH, raw);
                } else if (musicLibTab == 1 && SpotifyService.likedTracks().isEmpty()) {
                    renderLikedEmptyState(vg, x + 8f, stateY, w - 16f, stateH, raw);
                } else if (musicLibTab == 2 && SpotifyService.recentTracks().isEmpty()) {
                    renderRecentEmptyState(vg, x + 8f, stateY, w - 16f, stateH, raw);
                } else if (musicLibTab == 2 && SpotifyService.recentLoading()) {
                    drawLibrarySkeleton(vg, x + 8f, stateY, w - 16f, 4);
                } else if (musicLibTab == 3 && MusicPlayer.tracks().isEmpty()) {
                    drawLibraryState(vg, x + 8f, stateY, w - 16f, stateH,
                            MaterialIcon.FOLDER_OPEN, "No local tracks",
                            "Import MP3 or WAV files, or drop them in llwvm/music",
                            "Import", "IMPORT", ACCENT, raw);
                }
            }
        });

        for (RectHit r : raw) {
            float ny1 = Math.max(r.y(), viewTop);
            float ny2 = Math.min(r.y() + r.h(), viewBottom);
            if (ny2 > ny1) {
                musicHits.add(new RectHit(r.x(), ny1, r.w(), ny2 - ny1, r.id()));
            }
        }
        if (musicMaxScroll > 1f) {
            float trackX = x + w - 8f;
            float trackY = musicListY + 2f;
            float trackH = Math.max(12f, musicListH - 4f);
            float thumbH = Math.max(20f, trackH * musicListH / Math.max(musicListH, contentH));
            float thumbY = trackY + (trackH - thumbH) * (musicScroll / musicMaxScroll);
            vg.roundedRectangle(trackX, trackY, 4f, trackH, 2f, Theme.outlineVariant(90));
            vg.roundedRectangle(trackX, thumbY, 3f, thumbH, 1.5f, Theme.muted(165));
        }
        if (!note.isBlank()) {
            GuiKit.textFitFont(vg, note, x + 16f, y + h - 15f, error.isBlank() ? MUTED : DANGER, 210,
                    NVGFonts.INTER.getIdentifier(), 9f, Alignment.LEFT_MIDDLE, w - 32f);
        }
    }

    private void musicLibraryAction(NVGU vg, float cx, float cy, float size, String glyph, String id,
                                    boolean active, boolean alert, boolean busy) {
        boolean hover = contains(cx - size / 2f, cy - size / 2f, size, size, lastMouseX, lastMouseY);
        float r = size / 2f;
        if (hover) {
            vg.circle(cx, cy, r, Theme.onSurface(22));
        } else if (active) {
            vg.circle(cx, cy, r, GuiKit.surface(Theme.secondaryContainer(), 195));
        }
        Color fg = alert ? DANGER
                : (active ? Theme.onSecondaryContainer() : (hover ? TEXT : MUTED));
        GuiKit.icon(vg, glyph, cx, cy, size * 0.54f, fg, busy ? 135 : 235,
                Alignment.CENTER_MIDDLE);
        if (active) {
            vg.circle(cx + r * 0.62f, cy - r * 0.62f, 2.2f, OK);
        } else if (alert) {
            vg.circle(cx + r * 0.62f, cy - r * 0.62f, 2.2f, DANGER);
        }
        musicHits.add(new RectHit(cx - r - 2f, cy - r - 2f, size + 4f, size + 4f, id));
    }

    private void renderPlaylistsLibrary(NVGU vg, float x, float y, float w, List<RectHit> raw) {
        List<SpotifyService.Playlist> playlists = SpotifyService.playlists();
        if (playlists.isEmpty()) return;
        SpotifyService.NowPlaying np = SpotifyService.nowPlaying();
        String activeContext = np != null && np.contextUri() != null ? np.contextUri() : "";
        boolean activePlaying = np != null && np.playing();
        float ry = y;
        List<SpotifyService.Track> liked = SpotifyService.likedTracks();
        if (!liked.isEmpty()) {
            float rowH = 50f;
            if (rowVisible(ry, rowH)) {
            boolean hover = contains(x, ry + 2f, w, rowH - 4f, lastMouseX, lastMouseY);
            if (hover) vg.roundedRectangle(x, ry + 2f, w, rowH - 4f, 14f, Theme.onSurface(18));
            float coverSize = rowH - 14f;
            float coverX = x + 6f;
            float coverY = ry + 7f;
            NVGUColour cover = vg.linearGradient(coverX, coverY, coverSize, coverSize,
                    WsaTheme.withAlpha(Theme.primary(), 250),
                    WsaTheme.withAlpha(Theme.mix(Theme.primary(), Theme.secondary(), 0.55f), 245),
                    LinearGradientDirection.DIAGONAL_LEFT_TO_RIGHT_DOWN);
            vg.roundedRectangle(coverX, coverY, coverSize, coverSize, 10f, cover);
            GuiKit.icon(vg, MaterialIcon.HEART, coverX + coverSize / 2f, coverY + coverSize / 2f,
                    14f, Theme.onPrimary(), 240, Alignment.CENTER_MIDDLE);
            float tx = coverX + coverSize + 10f;
            float right = x + w - 10f;
            GuiKit.textFitFont(vg, "Liked Songs", tx, ry + rowH / 2f - 6f, hover ? TEXT : Theme.text(),
                    245, NVGFonts.INTER_MEDIUM.getIdentifier(), 10.6f, Alignment.LEFT_MIDDLE,
                    Math.max(30f, right - 28f - tx));
            GuiKit.textFitFont(vg, liked.size() + (liked.size() == 1 ? " song" : " songs"),
                    tx, ry + rowH / 2f + 8f, MUTED, 190,
                    NVGFonts.INTER.getIdentifier(), 8.7f, Alignment.LEFT_MIDDLE,
                    Math.max(30f, right - 28f - tx));
            if (hover) vg.circle(right - 10f, ry + rowH / 2f, 13f, Theme.onSurface(18));
            GuiKit.icon(vg, MaterialIcon.PLAY_ARROW, right - 10f, ry + rowH / 2f, 13f,
                    hover ? ACCENT : MUTED, hover ? 235 : 115, Alignment.CENTER_MIDDLE);
            raw.add(new RectHit(x, ry, w, rowH, "SP_LIKED_TAB"));
            raw.add(new RectHit(right - 26f, ry + 4f, 28f, rowH - 8f, "SP_LIKED_PLAY"));
            }
            ry += 54f;
        }
        for (int i = 0; i < playlists.size(); i++) {
            SpotifyService.Playlist playlist = playlists.get(i);
            if (rowVisible(ry, 48f)) {
                renderSpotifyPlaylistRow(vg, x, ry, w, 48f, i, playlist,
                        activePlaying && playlist.uri() != null && playlist.uri().equals(activeContext), raw);
            }
            ry += 48f;
        }
    }

    private boolean rowVisible(float y, float h) {
        return y + h >= musicListY - 2f && y <= musicListY + musicListH + 2f;
    }

    private void renderSpotifyPlaylistRow(NVGU vg, float x, float y, float w, float h, int index,
                                          SpotifyService.Playlist playlist, boolean active,
                                          List<RectHit> raw) {
        boolean hover = contains(x, y + 2f, w, h - 4f, lastMouseX, lastMouseY);
        if (active) {
            vg.roundedRectangle(x, y + 2f, w, h - 4f, 14f,
                    GuiKit.surface(Theme.secondaryContainer(), 185));
        } else if (hover) {
            vg.roundedRectangle(x, y + 2f, w, h - 4f, 14f, Theme.onSurface(18));
        }
        float coverSize = h - 14f;
        drawLibraryCover(vg, playlist.imageUrl(), x + 6f, y + 7f, coverSize, 10f,
                MaterialIcon.LIBRARY_MUSIC);
        float tx = x + 6f + coverSize + 10f;
        float right = x + w - 10f;
        boolean showEq = active;
        if (hover && !showEq) vg.circle(right - 10f, y + h / 2f, 12f, Theme.onSurface(18));
        GuiKit.icon(vg, showEq ? MaterialIcon.GRAPHIC_EQ : MaterialIcon.PLAY_ARROW,
                right - 10f, y + h / 2f, 13f,
                showEq ? ACCENT : (hover ? ACCENT : MUTED),
                showEq ? 240 : (hover ? 235 : 115), Alignment.CENTER_MIDDLE);
        float textW = Math.max(24f, right - 28f - tx);
        GuiKit.textFitFont(vg, playlist.name(), tx, y + h / 2f - 6f,
                active ? Theme.onSecondaryContainer() : (hover ? TEXT : Theme.text()),
                245, NVGFonts.INTER_MEDIUM.getIdentifier(), 10.6f, Alignment.LEFT_MIDDLE, textW);
        String owner = playlist.owner() == null || playlist.owner().isBlank()
                ? "Spotify" : playlist.owner();
        String meta = owner + "  ·  " + playlist.trackCount()
                + (playlist.trackCount() == 1 ? " track" : " tracks");
        GuiKit.textFitFont(vg, meta, tx, y + h / 2f + 8f,
                active ? Theme.onSecondaryContainer(190) : MUTED, 190,
                NVGFonts.INTER.getIdentifier(), 8.7f, Alignment.LEFT_MIDDLE, textW);
        raw.add(new RectHit(x, y, w, h, "SP_PLAYLIST:" + index));
        raw.add(new RectHit(right - 26f, y + 4f, 28f, h - 8f, "SP_PLAYLIST_PLAY:" + index));
    }

    private void renderLikedLibrary(NVGU vg, float x, float y, float w, List<RectHit> raw) {
        List<SpotifyService.Track> tracks = SpotifyService.likedTracks();
        if (tracks.isEmpty()) return;
        renderLikedHero(vg, x, y, w, 58f, Math.max(SpotifyService.likedTotal(), tracks.size()), raw);
        renderTrackListRows(vg, x, y + 66f, w, tracks, "SP_LIKED:", raw);
    }

    private void renderLikedHero(NVGU vg, float x, float y, float w, float h, int total,
                                 List<RectHit> raw) {
        boolean hover = contains(x, y, w, h, lastMouseX, lastMouseY);
        NVGUColour gradient = vg.linearGradient(x, y, w, h,
                WsaTheme.withAlpha(Theme.mix(Theme.primary(), Theme.secondary(), 0.30f), 248),
                WsaTheme.withAlpha(Theme.mix(Theme.primary(), Theme.secondary(), 0.72f), 242),
                LinearGradientDirection.LEFT_TO_RIGHT);
        vg.roundedRectangle(x, y, w, h, 16f, gradient);
        vg.circle(x + 29f, y + h / 2f, 17f, new Color(255, 255, 255, 36));
        GuiKit.icon(vg, MaterialIcon.HEART, x + 29f, y + h / 2f, 16f,
                Theme.onPrimary(), 245, Alignment.CENTER_MIDDLE);
        float tx = x + 54f;
        float right = x + w - 14f;
        float playSize = 30f;
        GuiKit.textFitFont(vg, "Liked Songs", tx, y + h / 2f - 8f, Theme.onPrimary(), 250,
                NVGFonts.INTER_SEMIBOLD.getIdentifier(), 12f, Alignment.LEFT_MIDDLE,
                Math.max(30f, right - playSize - 8f - tx));
        GuiKit.textFitFont(vg, total + (total == 1 ? " song" : " songs"), tx, y + h / 2f + 9f,
                Theme.onPrimary(205), 215, NVGFonts.INTER.getIdentifier(), 9f,
                Alignment.LEFT_MIDDLE, Math.max(30f, right - playSize - 8f - tx));
        float pcx = right - playSize / 2f;
        vg.circle(pcx, y + h / 2f, playSize / 2f + (hover ? 1.5f : 0f),
                new Color(255, 255, 255, hover ? 62 : 44));
        GuiKit.icon(vg, MaterialIcon.PLAY_ARROW, pcx, y + h / 2f, 15f,
                Theme.onPrimary(), 245, Alignment.CENTER_MIDDLE);
        raw.add(new RectHit(x, y, w, h, "SP_LIKED_PLAY"));
    }

    private void renderRecentLibrary(NVGU vg, float x, float y, float w, List<RectHit> raw) {
        List<SpotifyService.Track> tracks = SpotifyService.recentTracks();
        if (tracks.isEmpty()) return;
        renderTrackListRows(vg, x, y, w, tracks, "SP_RECENT:", raw);
    }

    private void renderTrackListRows(NVGU vg, float x, float y, float w,
                                     List<SpotifyService.Track> tracks, String hitPrefix,
                                     List<RectHit> raw) {
        SpotifyService.NowPlaying np = SpotifyService.nowPlaying();
        String activeId = np != null && np.id() != null ? np.id() : "";
        boolean playing = np != null && np.playing();
        float ry = y;
        for (int i = 0; i < tracks.size(); i++) {
            SpotifyService.Track track = tracks.get(i);
            if (rowVisible(ry, 46f)) {
                boolean active = !activeId.isBlank() && activeId.equals(track.id());
                renderSpotifyTrackRow(vg, x, ry, w, 46f, i, track, hitPrefix,
                        active, active && playing, raw);
            }
            ry += 46f;
        }
    }

    private void renderSpotifyTrackRow(NVGU vg, float x, float y, float w, float h, int index,
                                       SpotifyService.Track track, String hitPrefix,
                                       boolean active, boolean activePlaying, List<RectHit> raw) {
        boolean hover = contains(x, y + 2f, w, h - 4f, lastMouseX, lastMouseY);
        if (active) {
            vg.roundedRectangle(x, y + 2f, w, h - 4f, 14f,
                    GuiKit.surface(Theme.secondaryContainer(), 185));
        } else if (hover) {
            vg.roundedRectangle(x, y + 2f, w, h - 4f, 14f, Theme.onSurface(18));
        }
        float coverSize = h - 14f;
        drawLibraryCover(vg, track.imageUrl(), x + 6f, y + 7f, coverSize, 9f,
                MaterialIcon.MUSIC_NOTE);
        float tx = x + 6f + coverSize + 10f;
        float right = x + w - 10f;
        if (active) {
            GuiKit.icon(vg, MaterialIcon.GRAPHIC_EQ, right - 11f, y + h / 2f, 13f,
                    ACCENT, 240, Alignment.CENTER_MIDDLE);
        } else if (hover) {
            vg.circle(right - 11f, y + h / 2f, 12f, Theme.onSurface(18));
            GuiKit.icon(vg, MaterialIcon.PLAY_ARROW, right - 11f, y + h / 2f, 13f,
                    ACCENT, 235, Alignment.CENTER_MIDDLE);
        } else {
            WsaTheme.text(vg, formatTime(track.durationMs()), right, y + h / 2f, MUTED, 185,
                    8.8f, true, Alignment.RIGHT_MIDDLE);
        }
        float textW = Math.max(24f, right - 28f - tx);
        GuiKit.textFitFont(vg, track.title(), tx, y + h / 2f - 6f,
                active ? Theme.onSecondaryContainer() : (hover ? TEXT : Theme.text()),
                245, NVGFonts.INTER_MEDIUM.getIdentifier(), 10.2f, Alignment.LEFT_MIDDLE, textW);
        String artists = track.artists() == null || track.artists().isBlank()
                ? "Spotify" : track.artists();
        GuiKit.textFitFont(vg, artists, tx, y + h / 2f + 8f,
                active ? Theme.onSecondaryContainer(190) : MUTED, 190,
                NVGFonts.INTER.getIdentifier(), 8.6f, Alignment.LEFT_MIDDLE, textW);
        raw.add(new RectHit(x, y, w, h, hitPrefix + index));
    }

    private void renderLocalLibrary(NVGU vg, float x, float y, float w, List<RectHit> raw) {
        List<MusicPlayer.Track> tracks = MusicPlayer.tracks();
        if (tracks.isEmpty()) return;
        int currentIndex = MusicPlayer.currentIndex();
        float ry = y;
        for (int i = 0; i < tracks.size(); i++) {
            if (rowVisible(ry, 42f)) {
                renderMusicRow(vg, x, ry, w, 42f, i, tracks.get(i), i == currentIndex, raw);
            }
            ry += 42f;
        }
    }

    private void renderPlaylistsEmptyState(NVGU vg, float x, float y, float w, float h,
                                           List<RectHit> raw) {
        if (SpotifyService.playlistsLoading()) {
            drawLibrarySkeleton(vg, x, y, w, 4);
            return;
        }
        String error = SpotifyService.playlistsError();
        if (error != null && !error.isBlank()) {
            drawLibraryState(vg, x, y, w, h, MaterialIcon.SYNC_PROBLEM,
                    "Couldn't load playlists", error, "Retry", "LIB_REFRESH", DANGER, raw);
            return;
        }
        SpotifyService.Status status = SpotifyService.status();
        if (!SpotifyService.connected()) {
            boolean connecting = status == SpotifyService.Status.CONNECTING;
            drawLibraryState(vg, x, y, w, h, MaterialIcon.MUSIC_NOTE,
                    "Connect Spotify",
                    connecting ? "Waiting for your browser login" : "Sync playlists, liked songs and recently played",
                    connecting ? "Cancel" : "Connect", "LIB_CONNECT", ACCENT, raw);
            return;
        }
        drawLibraryState(vg, x, y, w, h, MaterialIcon.LIBRARY_MUSIC, "No playlists yet",
                "Playlists from your Spotify account will show up here", null, null, MUTED, raw);
    }

    private void renderLikedEmptyState(NVGU vg, float x, float y, float w, float h,
                                       List<RectHit> raw) {
        if (SpotifyService.likedLoading()) {
            drawLibrarySkeleton(vg, x, y, w, 4);
            return;
        }
        if (!SpotifyService.connected()) {
            boolean connecting = SpotifyService.status() == SpotifyService.Status.CONNECTING;
            drawLibraryState(vg, x, y, w, h, MaterialIcon.HEART, "Connect Spotify",
                    connecting ? "Waiting for your browser login" : "Sync playlists, liked songs and recently played",
                    connecting ? "Cancel" : "Connect", "LIB_CONNECT", ACCENT, raw);
            return;
        }
        drawLibraryState(vg, x, y, w, h, MaterialIcon.HEART, "No liked songs yet",
                "Tap the heart on any track to save it here", null, null, MUTED, raw);
    }

    private void renderRecentEmptyState(NVGU vg, float x, float y, float w, float h,
                                        List<RectHit> raw) {
        if (SpotifyService.recentLoading()) {
            drawLibrarySkeleton(vg, x, y, w, 4);
            return;
        }
        if (!SpotifyService.connected()) {
            boolean connecting = SpotifyService.status() == SpotifyService.Status.CONNECTING;
            drawLibraryState(vg, x, y, w, h, MaterialIcon.CLOCK, "Connect Spotify",
                    connecting ? "Waiting for your browser login" : "Sync playlists, liked songs and recently played",
                    connecting ? "Cancel" : "Connect", "LIB_CONNECT", ACCENT, raw);
            return;
        }
        drawLibraryState(vg, x, y, w, h, MaterialIcon.CLOCK, "Nothing played yet",
                "Play something on Spotify and it will appear here", null, null, MUTED, raw);
    }

    private void drawLibraryState(NVGU vg, float x, float y, float w, float h,
                                  String icon, String title, String body,
                                  String actionLabel, String actionId, Color tint,
                                  List<RectHit> raw) {
        boolean compact = h < 128f;
        float cy = y + (compact ? h * 0.30f : Math.min(h * 0.30f, 86f));
        float radius = compact ? 18f : 24f;
        vg.circle(x + w / 2f, cy, radius, GuiKit.surface(Theme.secondaryContainer(), 185));
        GuiKit.icon(vg, icon, x + w / 2f, cy, compact ? 15f : 20f, tint, 235,
                Alignment.CENTER_MIDDLE);
        float titleY = cy + (compact ? 25f : 37f);
        float bodyY = titleY + 16f;
        GuiKit.textFitFont(vg, title, x + w / 2f, titleY, TEXT, 240,
                NVGFonts.INTER_SEMIBOLD.getIdentifier(), compact ? 10f : 11f,
                Alignment.CENTER_MIDDLE, w - 24f);
        GuiKit.textFitFont(vg, body, x + w / 2f, bodyY, MUTED, 205,
                NVGFonts.INTER.getIdentifier(), 8.9f, Alignment.CENTER_MIDDLE, w - 30f);
        if (actionLabel != null && actionId != null) {
            if (compact) {
                raw.add(new RectHit(x, y, w, h, actionId));
            } else {
                float bw = 112f;
                float bh = 28f;
                float bx = x + (w - bw) / 2f;
                float by = bodyY + 24f;
                boolean hover = contains(bx, by, bw, bh, lastMouseX, lastMouseY);
                vg.roundedRectangle(bx, by, bw, bh, bh / 2f,
                        hover ? Theme.mix(Theme.primary(), Theme.onPrimary(), 0.10f) : Theme.primary());
                GuiKit.textFitFont(vg, actionLabel, bx + bw / 2f, by + bh / 2f,
                        Theme.onAccent(), 245, NVGFonts.INTER_MEDIUM.getIdentifier(), 9.2f,
                        Alignment.CENTER_MIDDLE, bw - 18f);
                raw.add(new RectHit(bx, by, bw, bh, actionId));
            }
        }
    }

    private void drawLibrarySkeleton(NVGU vg, float x, float y, float w, int rows) {
        float pulse = 0.55f + 0.45f * (float) (0.5 + 0.5 * Math.sin(System.nanoTime() * 0.000000004));
        int alpha = Math.round(70f + 65f * pulse);
        for (int i = 0; i < rows; i++) {
            float ry = y + 5f + i * 46f;
            vg.roundedRectangle(x + 6f, ry, 32f, 32f, 10f,
                    Theme.surfaceContainerHighest(alpha));
            vg.roundedRectangle(x + 48f, ry + 5f, Math.min(w * 0.46f, 150f), 8f, 4f,
                    Theme.surfaceContainerHighest(alpha));
            vg.roundedRectangle(x + 48f, ry + 19f, Math.min(w * 0.30f, 96f), 6f, 3f,
                    Theme.surfaceContainerHighest(Math.round(alpha * 0.72f)));
        }
    }

    private void drawLibraryCover(NVGU vg, String url, float x, float y, float size,
                                  float radius, String fallbackIcon) {
        String texture = ensureLibraryTexture(vg, url);
        boolean drawn = false;
        if (texture != null) {
            try {
                vg.texturedRoundedRectangle(x, y, size, size, radius, texture);
                drawn = true;
            } catch (Exception ignored) {
            }
        }
        if (!drawn) {
            vg.roundedRectangle(x, y, size, size, radius,
                    GuiKit.surface(Theme.surfaceContainerHighest(), 190));
            GuiKit.icon(vg, fallbackIcon, x + size / 2f, y + size / 2f, size * 0.42f,
                    MUTED, 220, Alignment.CENTER_MIDDLE);
        }
        vg.roundedRectangleBorder(x, y, size, size, radius, 1f,
                Theme.outlineVariant(95), Border.INSIDE);
    }

    private String ensureLibraryTexture(NVGU vg, String url) {
        if (url == null || url.isBlank()) return null;
        String key = "llwvm-art-" + Integer.toHexString(url.hashCode());
        if (vg.hasTexture(key)) return key;
        byte[] bytes = SpotifyService.imageBytes(url);
        if (bytes == null || bytes.length == 0) return null;
        try {
            vg.createTexture(key, new java.io.ByteArrayInputStream(bytes));
        } catch (Exception ignored) {
            return null;
        }
        return vg.hasTexture(key) ? key : null;
    }

    private float libraryDetailHeight() {
        SpotifyService.Detail detail = SpotifyService.detail();
        int count = detail == null ? 0 : detail.tracks().size();
        if (SpotifyService.detailLoading() && count == 0) return 0f;
        return 82f + Math.max(count, 1) * 46f + 4f;
    }

    private void renderLibraryDetail(NVGU vg, float x, float y, float w, List<RectHit> raw) {
        SpotifyService.Detail detail = SpotifyService.detail();
        boolean loading = SpotifyService.detailLoading();
        String error = SpotifyService.detailError();
        if (detail == null || (loading && detail.tracks().isEmpty())) {
            drawLibrarySkeleton(vg, x, y + 8f, w, 5);
            return;
        }
        if (error != null && !error.isBlank() && detail.tracks().isEmpty()) {
            drawLibraryState(vg, x, y, w, musicListH, MaterialIcon.SYNC_PROBLEM,
                    "Couldn't load playlist", error, "Retry", "LIB_DETAIL_RETRY", DANGER, raw);
            return;
        }
        float hy = y + 8f;
        drawLibraryCover(vg, detail.imageUrl(), x + 6f, hy, 56f, 14f,
                MaterialIcon.LIBRARY_MUSIC);
        float tx = x + 72f;
        float right = x + w - 8f;
        float playSize = 30f;
        float titleW = Math.max(30f, right - playSize - 8f - tx);
        GuiKit.textFitFont(vg, detail.title() == null || detail.title().isBlank() ? "Playlist" : detail.title(),
                tx, hy + 16f, TEXT, 248, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 12f,
                Alignment.LEFT_MIDDLE, titleW);
        String sub = detail.subtitle() == null || detail.subtitle().isBlank()
                ? "Spotify" : detail.subtitle();
        GuiKit.textFitFont(vg, sub, tx, hy + 34f, MUTED, 205,
                NVGFonts.INTER.getIdentifier(), 9f, Alignment.LEFT_MIDDLE, titleW);
        int count = detail.tracks().size();
        GuiKit.textFitFont(vg, count + (count == 1 ? " track" : " tracks"), tx, hy + 49f,
                MUTED, 185, NVGFonts.INTER.getIdentifier(), 8.7f, Alignment.LEFT_MIDDLE, titleW);
        float pcx = right - playSize / 2f;
        boolean playHover = contains(pcx - playSize / 2f, hy + 28f - playSize / 2f,
                playSize, playSize, lastMouseX, lastMouseY);
        vg.circle(pcx, hy + 28f, playSize / 2f,
                playHover ? Theme.mix(Theme.primary(), Theme.onPrimary(), 0.10f) : Theme.primary());
        GuiKit.icon(vg, MaterialIcon.PLAY_ARROW, pcx, hy + 28f, 15f,
                Theme.onAccent(), 245, Alignment.CENTER_MIDDLE);
        raw.add(new RectHit(pcx - playSize / 2f, hy + 28f - playSize / 2f, playSize, playSize,
                "SP_DETAIL_PLAY"));

        float rowY = y + 82f;
        if (detail.tracks().isEmpty()) {
            GuiKit.textFitFont(vg, "No tracks in this playlist", x + w / 2f,
                    rowY + 18f, MUTED, 205, NVGFonts.INTER.getIdentifier(), 9.4f,
                    Alignment.CENTER_MIDDLE, w - 24f);
            return;
        }
        SpotifyService.NowPlaying np = SpotifyService.nowPlaying();
        String activeId = np != null && np.id() != null ? np.id() : "";
        boolean playing = np != null && np.playing();
        for (int i = 0; i < detail.tracks().size(); i++) {
            SpotifyService.Track track = detail.tracks().get(i);
            if (rowVisible(rowY, 46f)) {
                boolean active = !activeId.isBlank() && activeId.equals(track.id());
                renderSpotifyTrackRow(vg, x, rowY, w, 46f, i, track, "SP_DETAIL:",
                        active, active && playing, raw);
            }
            rowY += 46f;
        }
    }

    private void playSpotifyTracks(List<SpotifyService.Track> tracks, int startIndex) {
        if (tracks == null || tracks.isEmpty()) return;
        if (!SpotifyService.connected()) {
            spotifyFeedback = "Connect Spotify to play";
            openSpotifyDialog();
            return;
        }
        List<String> uris = new ArrayList<>(tracks.size());
        for (SpotifyService.Track track : tracks) {
            if (track.uri() != null && !track.uri().isBlank()) uris.add(track.uri());
        }
        if (uris.isEmpty()) return;
        MusicPlayer.useSpotifySource();
        SpotifyService.playUris(uris, Math.clamp(startIndex, 0, uris.size() - 1), null);
    }


    private void renderMusicRow(NVGU vg, float x, float y, float w, float h, int index,
                                MusicPlayer.Track track, boolean current, List<RectHit> raw) {
        boolean playing = current && MusicPlayer.isPlaying();
        boolean hover = contains(x, y + 2f, w, h - 4f, lastMouseX, lastMouseY);
        if (current) {
            vg.roundedRectangle(x, y + 2f, w, h - 4f, 16f, GuiKit.surface(Theme.secondaryContainer(), 190));
        } else if (hover) {
            vg.roundedRectangle(x, y + 2f, w, h - 4f, 16f, Theme.onSurface(18));
        }
        float cx = x + 26f;
        float cy = y + h / 2f;
        vg.roundedRectangle(cx - 13f, cy - 13f, 26f, 26f, 13f,
                current ? Theme.primary() : GuiKit.surface(Theme.surfaceContainerHighest(), 155));
        GuiKit.icon(vg, playing ? MaterialIcon.GRAPHIC_EQ : MaterialIcon.MUSIC_NOTE,
                cx, cy, 13f, current ? Theme.onPrimary() : MUTED, 235, Alignment.CENTER_MIDDLE);
        GuiKit.textFitFont(vg, track.displayName(), x + 46f, cy - 6f, current ? Theme.onSecondaryContainer() : (hover ? TEXT : Theme.text()), 245, NVGFonts.INTER_MEDIUM.getIdentifier(), 10.8f, Alignment.LEFT_MIDDLE, Math.max(30f, w - 150f));
        WsaTheme.text(vg, track.format() + "  ·  " + formatTime(track.durationMs()),
                x + 46f, cy + 9f, current ? Theme.onSecondaryContainer(190) : MUTED, 185, 8.8f, false,
                Alignment.LEFT_MIDDLE);
        if (current) {
            GuiKit.icon(vg, playing ? MaterialIcon.PAUSE : MaterialIcon.PLAY_ARROW,
                    x + w - 48f, cy, 13f, Theme.onSecondaryContainer(), 230, Alignment.CENTER_MIDDLE);
        }
        WsaTheme.text(vg, formatTime(track.durationMs()), x + w - 16f, cy, MUTED, 185, 9f, true,
                Alignment.RIGHT_MIDDLE);
        raw.add(new RectHit(x, y, w, h, "TRACK:" + index));
    }

    private void openSpotifyDialog() {
        if (SpotifyService.connected()) MusicPlayer.useSpotifySource();
        spotifyDialogOpen = true;
        spotifyDialogOpenedAt = System.currentTimeMillis();
        spotifyFeedback = "";
    }

    private void closeSpotifyDialog() {
        spotifyDialogOpen = false;
        spotifyDialogHits.clear();
        if (minecraft != null) minecraft.onTextInputFocusChange(this, false);
    }

    private void handleSpotifyDialogHit(String id) {
        switch (id) {
            case "SP_CLOSE", "SP_CANCEL" -> closeSpotifyDialog();
            case "SP_CONNECT" -> {
                SpotifyService.Status st = SpotifyService.status();
                if (st == SpotifyService.Status.CONNECTING) {
                    spotifyFeedback = "Waiting for browser approval";
                } else if (st == SpotifyService.Status.CONNECTED) {
                    SpotifyService.disconnect();
                    spotifyFeedback = "Disconnected from Spotify";
                } else {
                    SpotifyService.connect();
                    spotifyFeedback = "Opening Spotify login in your browser";
                }
            }
            case "SP_DISCONNECT" -> {
                boolean wasConnecting = SpotifyService.status() == SpotifyService.Status.CONNECTING;
                SpotifyService.disconnect();
                spotifyFeedback = wasConnecting ? "Spotify login cancelled" : "Disconnected from Spotify";
            }
            case "SP_DEVICE" -> {
                SpotifyService.cycleDevice();
                spotifyFeedback = "Device: " + SpotifyService.deviceLabel();
            }
            default -> {
            }
        }
    }
    private void renderSpotifyDialog(NVGU vg) {
        spotifyDialogHits.clear();
        float t = Math.clamp(WsaTheme.easeEmphasizedDecelerate(
                (System.currentTimeMillis() - spotifyDialogOpenedAt) / 150f), 0f, 1f);
        Theme.backdrop(vg, guiW, guiH, 12f, Math.round(170f * t));
        vg.globalAlpha(GuiKit.glass() ? 0.55f + 0.45f * t : 1f, () -> renderSpotifyDialogBody(vg, t));
    }

    private void renderSpotifyDialogBody(NVGU vg, float open) {
        float mw = Math.min(guiW - 40f, 454f);
        float mh = Math.min(guiH - 40f, 286f);
        float mx = (guiW - mw) * 0.5f;
        float my = (guiH - mh) * 0.5f + (1f - open) * 14f;
        GuiKit.panel(vg, mx, my, mw, mh, 28f, 252);
        WsaTheme.label(vg, "SPOTIFY", mx + 18f, my + 14f, ACCENT, 235);
        float closeS = 36f;
        float closeX = mx + mw - 10f - closeS;
        float closeY = my + 8f;
        boolean closeHover = contains(closeX, closeY, closeS, closeS, lastMouseX, lastMouseY);
        GuiKit.iconButton(vg, closeX + closeS / 2f, closeY + closeS / 2f, closeS,
                MaterialIcon.CLOSE, false, closeHover, false);
        spotifyDialogHits.add(new RectHit(closeX, closeY, closeS, closeS, "SP_CLOSE"));
        SpotifyService.Status status = SpotifyService.status();
        String statusLabel = switch (status) {
            case CONNECTED -> "CONNECTED";
            case CONNECTING -> "WAITING FOR BROWSER LOGIN";
            case ERROR -> "ACTION NEEDED";
            case DISCONNECTED -> "DISCONNECTED";
        };
        Color statusColor = switch (status) {
            case CONNECTED -> OK;
            case CONNECTING -> ACCENT;
            case ERROR -> DANGER;
            case DISCONNECTED -> MUTED;
        };
        vg.circle(mx + 21f, my + 37f, 3f, statusColor);
        WsaTheme.text(vg, statusLabel, mx + 30f, my + 37f, statusColor, 235, 8.8f, true,
                Alignment.LEFT_MIDDLE);
        float ty = my + 62f;
        String[] lines = {
                "Connect with one click. Your browser opens Spotify login, then returns here.",
                "No Client ID or secret needed. Album art, playlists, search and synced lyrics",
                "work inside the native Llwvm music player."
        };
        for (String line : lines) {
            GuiKit.textFitFont(vg, line, mx + 18f, ty, MUTED, 220, NVGFonts.INTER.getIdentifier(), 9.5f, Alignment.LEFT_MIDDLE, mw - 36f);
            ty += 17f;
        }
        ty += 10f;
        vg.roundedRectangle(mx + 18f, ty, mw - 36f, 46f, 16f,
                GuiKit.surface(Theme.surfaceContainerHighest(), 155));
        GuiKit.icon(vg, status == SpotifyService.Status.CONNECTED
                        ? MaterialIcon.CHECK : MaterialIcon.MUSIC_NOTE,
                mx + 40f, ty + 23f, 16f,
                status == SpotifyService.Status.CONNECTED ? OK : ACCENT, 235,
                Alignment.CENTER_MIDDLE);
        WsaTheme.text(vg, status == SpotifyService.Status.CONNECTED
                        ? "Spotify is ready" : "Direct Connect",
                mx + 58f, ty + 16f, TEXT, 240, 10.5f, true, Alignment.LEFT_MIDDLE);
        GuiKit.textFitFont(vg, status == SpotifyService.Status.CONNECTED
                        ? "Device: " + SpotifyService.deviceLabel() + " · tap to switch"
                        : "Uses the built-in public Spotify client with PKCE", mx + 58f, ty + 31f, MUTED, 195, NVGFonts.INTER.getIdentifier(), 8.8f, Alignment.LEFT_MIDDLE, mw - 90f);
        if (status == SpotifyService.Status.CONNECTED)
            spotifyDialogHits.add(new RectHit(mx + 18f, ty, mw - 36f, 46f, "SP_DEVICE"));
        ty += 60f;
        boolean busy = status == SpotifyService.Status.CONNECTING;
        float btnH = 34f;
        float connectW = status == SpotifyService.Status.CONNECTED ? 104f : 120f;
        boolean connectHover = contains(mx + 18f, ty, connectW, btnH, lastMouseX, lastMouseY);
        Color fill = busy ? GuiKit.surface(Theme.primary(), 120)
                : (connectHover ? Theme.mix(Theme.primary(), Theme.onPrimary(), 0.10f)
                : Theme.primary());
        vg.roundedRectangle(mx + 18f, ty, connectW, btnH, btnH / 2f, fill);
        WsaTheme.text(vg, status == SpotifyService.Status.CONNECTED ? "Disconnect"
                        : (busy ? "Connecting" : "Connect"),
                mx + 18f + connectW / 2f, ty + btnH / 2f,
                busy ? Theme.onPrimary(180) : Theme.onAccent(), 245, 9.6f, true,
                Alignment.CENTER_MIDDLE);
        spotifyDialogHits.add(new RectHit(mx + 18f, ty, connectW, btnH, "SP_CONNECT"));
        if (status == SpotifyService.Status.CONNECTING) {
            float cx = mx + 18f + connectW + 10f;
            float cw = 80f;
            boolean cHover = contains(cx, ty, cw, btnH, lastMouseX, lastMouseY);
            if (cHover) vg.roundedRectangle(cx, ty, cw, btnH, btnH / 2f, Theme.danger(30));
            WsaTheme.text(vg, "Cancel", cx + cw / 2f, ty + btnH / 2f,
                    cHover ? DANGER : MUTED, 230, 9.4f, true, Alignment.CENTER_MIDDLE);
            spotifyDialogHits.add(new RectHit(cx, ty, cw, btnH, "SP_DISCONNECT"));
        }
        float cancelW = 74f;
        float cancelX = mx + mw - 18f - cancelW;
        boolean cancelHover = contains(cancelX, ty, cancelW, btnH, lastMouseX, lastMouseY);
        if (cancelHover) vg.roundedRectangle(cancelX, ty, cancelW, btnH, btnH / 2f, Theme.onSurface(18));
        WsaTheme.text(vg, "Close", cancelX + cancelW / 2f, ty + btnH / 2f,
                cancelHover ? TEXT : MUTED, 235, 9.4f, true, Alignment.CENTER_MIDDLE);
        spotifyDialogHits.add(new RectHit(cancelX, ty, cancelW, btnH, "SP_CANCEL"));
        String error = SpotifyService.errorMessage();
        String note = !error.isBlank() ? error : spotifyFeedback;
        GuiKit.textFitFont(vg, note, mx + 18f, my + mh - 18f,
                !error.isBlank() ? DANGER : MUTED, 210, NVGFonts.INTER.getIdentifier(), 9f,
                Alignment.LEFT_MIDDLE, mw - 36f);
    }
    private void openMusicBrowser() {
        Path home = Path.of(System.getProperty("user.home", ".")).toAbsolutePath();
        Path start = firstExistingDir(home.resolve("Music"), home.resolve("Müzik"),
                home.resolve("Downloads"), home.resolve("İndirilenler"), home, Path.of("/"));
        musicBrowserOpen = true;
        musicBrowserOpenedAt = System.currentTimeMillis();
        musicBrowserScroll = 0f;
        musicBrowserMaxScroll = 0f;
        loadMusicBrowserDir(start);
    }

    private void closeMusicBrowser() {
        musicBrowserOpen = false;
        musicBrowserHits.clear();
    }

    private void loadMusicBrowserDir(Path dir) {
        if (dir == null) return;
        try {
            Path real = dir.toAbsolutePath().normalize();
            if (!Files.isDirectory(real)) return;
            List<Path> items = new ArrayList<>();
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(real)) {
                for (Path entry : stream) {
                    String name = entry.getFileName() == null ? "" : entry.getFileName().toString();
                    if (name.isEmpty() || name.startsWith(".")) continue;
                    if (Files.isDirectory(entry)) {
                        items.add(entry);
                    } else if (Files.isRegularFile(entry) && MusicPlayer.isSupported(entry)) {
                        try {
                            if (Files.isReadable(entry) && Files.size(entry) <= 64L * 1024L * 1024L) {
                                items.add(entry);
                            }
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
            items.sort((a, b) -> {
                boolean da = Files.isDirectory(a);
                boolean db = Files.isDirectory(b);
                if (da != db) return da ? -1 : 1;
                String na = a.getFileName() == null ? "" : a.getFileName().toString();
                String nb = b.getFileName() == null ? "" : b.getFileName().toString();
                return na.compareToIgnoreCase(nb);
            });
            musicBrowserDir = real;
            musicBrowserEntries = items;
            musicBrowserScroll = 0f;
            musicBrowserMaxScroll = 0f;
        } catch (Exception error) {
            musicFeedback = "Cannot open folder: " + shortError(error);
        }
    }

    private void renderMusicBrowser(NVGU vg) {
        musicBrowserHits.clear();
        float t = Math.clamp(WsaTheme.easeEmphasizedDecelerate(
                (System.currentTimeMillis() - musicBrowserOpenedAt) / 150f), 0f, 1f);
        Theme.backdrop(vg, guiW, guiH, 12f, Math.round(170f * t));
        vg.globalAlpha(GuiKit.glass() ? 0.55f + 0.45f * t : 1f, () -> renderMusicBrowserBody(vg, t));
    }

    private void renderMusicBrowserBody(NVGU vg, float open) {
        float mw = Math.min(guiW - 40f, 700f);
        float mh = Math.min(guiH - 48f, 500f);
        float mx = (guiW - mw) * 0.5f;
        float my = (guiH - mh) * 0.5f + (1f - open) * 14f;
        GuiKit.panel(vg, mx, my, mw, mh, 28f, 252);
        WsaTheme.label(vg, "IMPORT MUSIC", mx + 18f, my + 14f, ACCENT, 235);
        float closeS = 36f;
        float closeX = mx + mw - 10f - closeS;
        float closeY = my + 8f;
        boolean closeHover = contains(closeX, closeY, closeS, closeS, lastMouseX, lastMouseY);
        GuiKit.iconButton(vg, closeX + closeS / 2f, closeY + closeS / 2f, closeS,
                MaterialIcon.CLOSE, false, closeHover, false);
        musicBrowserHits.add(new RectHit(closeX, closeY, closeS, closeS, "CLOSE"));

        String pathText = musicBrowserDir == null ? "" : musicBrowserDir.toString();
        GuiKit.textFitFont(vg, pathText, mx + 18f, my + 40f, MUTED, 220,
                NVGFonts.INTER.getIdentifier(), 10f, Alignment.LEFT_MIDDLE, mw - 36f);

        musicQuickDirs.clear();
        Path home = Path.of(System.getProperty("user.home", ".")).toAbsolutePath();
        List<String> quickLabels = new ArrayList<>();
        addQuickDir(quickLabels, musicQuickDirs, "HOME", home);
        addQuickDir(quickLabels, musicQuickDirs, "DOWNLOADS",
                firstExistingDir(home.resolve("Downloads"), home.resolve("İndirilenler")));
        addQuickDir(quickLabels, musicQuickDirs, "MUSIC",
                firstExistingDir(home.resolve("Music"), home.resolve("Müzik")));
        addQuickDir(quickLabels, musicQuickDirs, "DESKTOP",
                firstExistingDir(home.resolve("Desktop"), home.resolve("Masaüstü")));
        addQuickDir(quickLabels, musicQuickDirs, "ROOT", Path.of("/"));
        float qy = my + 54f;
        float qx = mx + 16f;
        for (int i = 0; i < musicQuickDirs.size(); i++) {
            float qw = 86f;
            if (qx + qw > mx + mw - 16f) break;
            boolean hover = contains(qx, qy, qw, 24f, lastMouseX, lastMouseY);
            vg.roundedRectangle(qx, qy, qw, 26f, 13f,
                    hover ? GuiKit.surface(Theme.secondaryContainer(), 190)
                            : GuiKit.surface(Theme.surfaceContainerHighest(), 170));
            WsaTheme.text(vg, quickLabels.get(i), qx + qw / 2f, qy + 13f,
                    hover ? Theme.onSecondaryContainer() : MUTED, 235, 8.6f, true,
                    Alignment.CENTER_MIDDLE);
            musicBrowserHits.add(new RectHit(qx, qy, qw, 24f, "QUICK:" + i));
            qx += qw + 6f;
        }
        GuiKit.hairline(vg, mx + 14f, mx + mw - 14f, my + 88f, 180);

        float listX = mx + 12f;
        float listY = my + 96f;
        float listW = mw - 24f;
        float listH = Math.max(40f, mh - 96f - 50f);
        float rowH = 30f;
        int rowCount = musicBrowserEntries.size()
                + (musicBrowserDir != null && musicBrowserDir.getParent() != null ? 1 : 0);
        musicBrowserMaxScroll = Math.max(0f, rowCount * rowH - listH);
        musicBrowserScroll = Math.clamp(musicBrowserScroll, 0f, musicBrowserMaxScroll);
        final float[] ryv = { listY - musicBrowserScroll };
        List<RectHit> raw = new ArrayList<>();
        final float viewTop = listY;
        final float viewBottom = listY + listH;
        vg.scissor(listX, listY, listW, listH, () -> {
            float ry = ryv[0];
            if (musicBrowserDir != null && musicBrowserDir.getParent() != null) {
                if (ry + rowH > viewTop - 2f && ry < viewBottom + 2f) {
                    renderMusicBrowserRow(vg, listX, ry, listW, rowH, raw, true, true, null,
                            "..", -1);
                }
                ry += rowH;
            }
            for (int i = 0; i < musicBrowserEntries.size(); i++) {
                Path entry = musicBrowserEntries.get(i);
                if (ry + rowH > viewTop - 2f && ry < viewBottom + 2f) {
                    boolean directory = Files.isDirectory(entry);
                    String name = entry.getFileName() == null ? "" : entry.getFileName().toString();
                    renderMusicBrowserRow(vg, listX, ry, listW, rowH, raw, directory, false, entry,
                            name, i);
                }
                ry += rowH;
            }
            if (musicBrowserEntries.isEmpty()) {
                WsaTheme.text(vg, "No folders or audio files here", listX + listW * 0.5f,
                        listY + listH * 0.5f, MUTED, 185, 10f, false, Alignment.CENTER_MIDDLE);
            }
        });
        for (RectHit r : raw) {
            float ny1 = Math.max(r.y(), viewTop);
            float ny2 = Math.min(r.y() + r.h(), viewBottom);
            if (ny2 > ny1) {
                musicBrowserHits.add(new RectHit(r.x(), ny1, r.w(), ny2 - ny1, r.id()));
            }
        }
        if (musicBrowserMaxScroll > 1f) {
            float trackX = listX + listW - 5f;
            float trackY = listY + 2f;
            float trackH = listH - 4f;
            float thumbH = Math.max(24f, trackH * listH / Math.max(listH, listH + musicBrowserMaxScroll));
            float thumbY = trackY + (musicBrowserScroll / musicBrowserMaxScroll) * (trackH - thumbH);
            vg.roundedRectangle(trackX, trackY, 4f, trackH, 2f, Theme.outlineVariant(90));
            vg.roundedRectangle(trackX, thumbY, 4f, thumbH, 2f, Theme.muted(185));
        }
        pillAction(vg, mx + mw - 108f, my + mh - 40f, 94f, 28f, "Cancel", false, "CLOSE",
                musicBrowserHits);
        GuiKit.textFitFont(vg, "Folders open on click  ·  MP3 / WAV files import into llwvm/music", mx + 18f, my + mh - 26f, MUTED, 185, NVGFonts.INTER.getIdentifier(), 9f, Alignment.LEFT_MIDDLE, mw - 140f);
    }

    private void renderMusicBrowserRow(NVGU vg, float x, float y, float w, float h,
                                       List<RectHit> raw, boolean directory, boolean parentRow,
                                       Path path, String name, int index) {
        boolean hover = contains(x, y, w, h, lastMouseX, lastMouseY);
        if (hover) {
            vg.roundedRectangle(x + 2f, y + 2f, w - 4f, h - 4f, 14f, Theme.onSurface(16));
        }
        float ix = x + 16f;
        float iy = y + h / 2f;
        if (directory) {
            float fw = 14f;
            float fh = 10f;
            float fy = iy - fh * 0.5f + 1f;
            vg.roundedRectangle(ix - fw * 0.5f, fy, fw, fh, 2f,
                    GuiKit.a(ACCENT, hover ? 220 : 170));
            vg.roundedRectangle(ix - fw * 0.5f, fy - 3f, 6.5f, 4f, 1.5f,
                    GuiKit.a(ACCENT, hover ? 220 : 170));
        } else {
            GuiKit.icon(vg, MaterialIcon.MUSIC_NOTE, ix, iy, 13f,
                    hover ? ACCENT : MUTED, 220, Alignment.CENTER_MIDDLE);
        }
        String label = directory && !parentRow && !name.endsWith("/") ? name + "/" : name;
        GuiKit.textFitFont(vg, label, x + 32f, iy, hover ? TEXT : MUTED, 235,
                NVGFonts.INTER.getIdentifier(), 10.4f, Alignment.LEFT_MIDDLE, w - 104f);
        if (!directory && path != null) {
            WsaTheme.text(vg, humanSize(path), x + w - 16f, iy, MUTED, 160, 9f, true,
                    Alignment.RIGHT_MIDDLE);
            raw.add(new RectHit(x, y, w, h, "FILE:" + index));
        } else if (directory && !parentRow) {
            raw.add(new RectHit(x, y, w, h, "DIR:" + index));
        } else if (parentRow) {
            raw.add(new RectHit(x, y, w, h, "PARENT"));
        }
    }

    private void handleMusicBrowserHit(String id) {
        if (id.equals("CLOSE")) {
            closeMusicBrowser();
            return;
        }
        if (id.equals("PARENT")) {
            Path parent = musicBrowserDir == null ? null : musicBrowserDir.getParent();
            if (parent != null) loadMusicBrowserDir(parent);
            return;
        }
        if (id.startsWith("QUICK:")) {
            int idx;
            try {
                idx = Integer.parseInt(id.substring(6));
            } catch (NumberFormatException ignored) {
                return;
            }
            if (idx >= 0 && idx < musicQuickDirs.size()) loadMusicBrowserDir(musicQuickDirs.get(idx));
            return;
        }
        if (!id.startsWith("DIR:") && !id.startsWith("FILE:")) return;
        int idx;
        try {
            idx = Integer.parseInt(id.substring(id.indexOf(':') + 1));
        } catch (NumberFormatException ignored) {
            return;
        }
        if (idx < 0 || idx >= musicBrowserEntries.size()) return;
        Path entry = musicBrowserEntries.get(idx);
        if (id.startsWith("DIR:")) {
            loadMusicBrowserDir(entry);
            return;
        }
        int added = MusicPlayer.importFile(entry);
        if (added >= 0) {
            String name = entry.getFileName() == null ? "track" : entry.getFileName().toString();
            musicFeedback = "Imported " + name;
            closeMusicBrowser();
            if (!MusicPlayer.isPlaying()) MusicPlayer.playIndex(added);
        } else {
            String error = MusicPlayer.errorMessage();
            musicFeedback = error.isBlank() ? "Could not import file" : error;
        }
    }

    @Override
    public void onFilesDrop(List<Path> paths) {
        if (paths == null || paths.isEmpty()) return;
        List<Path> accepted = new ArrayList<>();
        for (Path path : paths) {
            if (path != null && MusicPlayer.isSupported(path)) accepted.add(path);
        }
        if (accepted.isEmpty()) return;
        if (tab != Tab.MUSIC) {
            setTab(Tab.MUSIC);
        }
        int last = MusicPlayer.importFiles(accepted);
        if (last >= 0) {
            musicFeedback = "Imported " + accepted.size()
                    + (accepted.size() == 1 ? " track" : " tracks");
            if (!MusicPlayer.isPlaying()) MusicPlayer.playIndex(last);
        } else {
            String error = MusicPlayer.errorMessage();
            musicFeedback = error.isBlank() ? "Import failed" : error;
        }
    }

    private void setMusicVolumeAt(float mx) {
        if (musicVolumeW <= 0f) return;
        float value = Math.clamp((mx - musicVolumeX) / musicVolumeW, 0f, 1f);
        musicPendingVolume = value;
        MusicPlayer.previewActiveVolume(value);
    }

    private float musicSeekRatioAt(float mx) {
        if (musicSeekW <= 0f) return 0f;
        return Math.clamp((mx - musicSeekX) / musicSeekW, 0f, 1f);
    }

    private static String formatTime(long ms) {
        long total = Math.max(0L, ms) / 1000L;
        long minutes = total / 60L;
        long seconds = total % 60L;
        return (minutes < 10 ? "0" : "") + minutes + ":" + (seconds < 10 ? "0" : "") + seconds;
    }

    private static Path firstExistingDir(Path... candidates) {
        for (Path candidate : candidates) {
            if (candidate != null && Files.isDirectory(candidate)) return candidate;
        }
        return null;
    }

    private static void addQuickDir(List<String> labels, List<Path> paths, String label, Path path) {
        if (path != null && Files.isDirectory(path)) {
            labels.add(label);
            paths.add(path);
        }
    }

    private static String humanSize(Path path) {
        try {
            long size = Files.size(path);
            if (size < 1024L) return size + " B";
            if (size < 1024L * 1024L) return String.format(Locale.ROOT, "%.1f KB", size / 1024.0);
            return String.format(Locale.ROOT, "%.1f MB", size / (1024.0 * 1024.0));
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String shortError(Throwable error) {
        if (error == null) return "unknown error";
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }

    private void renderTools(NVGU vg) {
        toolHits.clear();
        float gap = 12f;
        float colW = Math.max(190f, (contentW - gap) / 2f);
        float x = contentX;
        float y = contentY;
        float h = contentH;

        // Left: Bypass lab + Grim feedback
        GuiKit.card(vg, x, y, colW, h, 20f, Theme.input(), 185, 185);
        GuiKit.icon(vg, MaterialIcon.BOLT, x + 26f, y + 20f, 14f, ACCENT, 230, Alignment.CENTER_MIDDLE);
        WsaTheme.label(vg, "BYPASS LAB", x + 38f, y + 14f, ACCENT, 225);
        GuiKit.hairline(vg, x + 14f, x + colW - 14f, y + 38f, 155);
        float cy = y + 52f;
        String status = BypassLab.running()
                ? "Running " + BypassLab.activeName() + "  " + (int) (BypassLab.progress() * 100) + "%"
                : BypassLab.status();
        GuiKit.textFitFont(vg, status, x + 16f, cy, MUTED, 220, NVGFonts.INTER.getIdentifier(), 10f, Alignment.LEFT_MIDDLE, colW - 32f);
        cy += 17f;
        if (BypassLab.running()) {
            float barW = colW - 32f;
            vg.roundedRectangle(x + 16f, cy, barW, 5f, 2.5f, Theme.track());
            vg.roundedRectangle(x + 16f, cy, Math.max(5f, barW * BypassLab.progress()), 5f, 2.5f, ACCENT);
            cy += 13f;
        }
        int idx = 0;
        float bw = (colW - 32f - 8f) / 2f;
        for (BypassLab.Scenario sc : BypassLab.SCENARIOS) {
            float bx = x + 16f + (idx % 2) * (bw + 8f);
            float by = cy + (idx / 2) * 38f;
            boolean running = BypassLab.running();
            pillAction(vg, bx, by, bw, 32f, sc.name(), false,
                    running ? null : "LAB:" + sc.name(), running ? null : toolHits);
            idx++;
        }
        cy += ((BypassLab.SCENARIOS.length + 1) / 2) * 38f + 2f;
        if (BypassLab.running()) {
            pillAction(vg, x + 16f, cy, colW - 32f, 28f, "Cancel scenario", false, "LAB_CANCEL", toolHits);
            cy += 34f;
        }
        GuiKit.textFitFont(vg, BypassLab.lastResult(), x + 16f, cy, BypassLab.hasResult() ? (BypassLab.lastPassed() ? OK : DANGER) : MUTED, 220, NVGFonts.INTER.getIdentifier(), 9.5f, Alignment.LEFT_MIDDLE, colW - 32f);
        cy += 20f;
        GuiKit.hairline(vg, x + 14f, x + colW - 14f, cy, 145);
        cy += 12f;
        WsaTheme.label(vg, "GRIM FEEDBACK", x + 16f, cy, ACCENT, 225);
        float clearW = 54f;
        float clearH = 22f;
        float clearX = x + colW - 16f - clearW;
        float clearY = cy - 6f;
        boolean ch = contains(clearX, clearY, clearW, clearH, lastMouseX, lastMouseY);
        if (ch) vg.roundedRectangle(clearX, clearY, clearW, clearH, clearH / 2f, Theme.primary(20));
        vg.roundedRectangleBorder(clearX, clearY, clearW, clearH, clearH / 2f, 1f, Theme.outline(),
                Border.INSIDE);
        WsaTheme.text(vg, "Clear", clearX + clearW / 2f, clearY + clearH / 2f,
                ch ? Theme.primary() : MUTED, 230, 9f, true, Alignment.CENTER_MIDDLE);
        toolHits.add(new RectHit(clearX, clearY, clearW, clearH, "GRIM_CLEAR"));
        cy += 16f;
        GuiKit.textFitFont(vg, GrimFeedback.summary(), x + 16f, cy, GrimFeedback.total() == 0 ? MUTED : TEXT, 215, NVGFonts.INTER.getIdentifier(), 9.5f, Alignment.LEFT_MIDDLE, colW - 32f);
        cy += 18f;
        List<GrimFeedback.Event> events = GrimFeedback.events();
        if (events.isEmpty()) {
            WsaTheme.text(vg, "Server corrections will appear here", x + 16f, cy + 10f, MUTED, 180,
                    9.5f, false, Alignment.LEFT_MIDDLE);
        } else {
            int shown = 0;
            float limit = y + h - 12f;
            for (GrimFeedback.Event e : events) {
                if (cy + 22f > limit || shown >= 8) break;
                Color dot = switch (e.type()) {
                    case "SETBACK" -> DANGER;
                    case "VELOCITY" -> ACCENT;
                    default -> OK;
                };
                vg.circle(x + 20f, cy + 7f, 2.6f, dot);
                GuiKit.textFitFont(vg, e.type() + "  " + e.detail(), x + 30f, cy + 7f, TEXT, 225, NVGFonts.INTER.getIdentifier(), 10f, Alignment.LEFT_MIDDLE, colW - 82f);
                GuiKit.textFitFont(vg, e.modules(), x + colW - 16f, cy + 7f, MUTED, 190, NVGFonts.INTER.getIdentifier(), 8.5f, Alignment.RIGHT_MIDDLE, 68f);
                cy += 18f;
                shown++;
            }
        }

        // Right: conflicts + stability
        float rx = x + colW + gap;
        GuiKit.card(vg, rx, y, colW, h, 20f, Theme.input(), 175, 185);
        WsaTheme.label(vg, "KEY CONFLICTS", rx + 16f, y + 14f, ACCENT, 225);
        GuiKit.hairline(vg, rx + 14f, rx + colW - 14f, y + 38f, 155);
        float ry = y + 50f;
        List<KeyConflicts.Conflict> conflicts = KeyConflicts.find();
        float stabY = Math.max(ry + 8f, y + h - 172f);
        if (conflicts.isEmpty()) {
            GuiKit.icon(vg, MaterialIcon.CHECK, rx + 22f, ry + 8f, 11f, OK, 220, Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, "No conflicting keybinds", rx + 34f, ry + 8f, OK, 220, 10.5f, false,
                    Alignment.LEFT_MIDDLE);
            ry += 24f;
        } else {
            for (KeyConflicts.Conflict c : conflicts) {
                if (ry + 30f > stabY - 8f) break;
                vg.roundedRectangle(rx + 12f, ry - 4f, colW - 24f, 28f, 14f, Theme.errorContainer());
                String key = GuiBridgeKeyName(c.key());
                GuiKit.textFitFont(vg, key, rx + 20f, ry + 10f, DANGER, 235, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 8.8f, Alignment.LEFT_MIDDLE, 50f);
                GuiKit.textFitFont(vg, String.join(", ", c.names()), rx + 78f, ry + 10f, TEXT, 220,
                        NVGFonts.INTER.getIdentifier(), 9.5f, Alignment.LEFT_MIDDLE, colW - 92f);
                ry += 32f;
            }
        }
        GuiKit.hairline(vg, rx + 14f, rx + colW - 14f, stabY, 145);
        float sy = stabY + 12f;
        WsaTheme.label(vg, "STABILITY", rx + 16f, sy, ACCENT, 225);
        sy += 20f;
        boolean auto = LlwvmClient.AUTO_RECONNECT.get();
        WsaTheme.text(vg, "Auto reconnect", rx + 16f, sy, TEXT, 230, 11f, false, Alignment.LEFT_MIDDLE);
        float swW = 38f;
        float swH = 20f;
        float swX = rx + colW - 16f - swW;
        float swY = sy - swH / 2f;
        float autoT = animStable("tools:auto", auto ? 1f : 0f, 16f);
        GuiKit.pillTrack(vg, swX, swY, swW, swH, autoT, 245);
        WsaTheme.text(vg, auto ? "ON" : "OFF", swX - 10f, sy, auto ? OK : MUTED, 210, 9f, true,
                Alignment.RIGHT_MIDDLE);
        toolHits.add(new RectHit(swX - 6f, swY - 5f, swW + 12f, swH + 10f, "AUTORECONNECT"));
        sy += 28f;
        WsaTheme.text(vg, "Quick accounts  ·  " + WsaBridge.keyName(LlwvmClient.ACCOUNT_SWITCH_KEY.get()),
                rx + 16f, sy, MUTED, 210, 9.8f, false, Alignment.LEFT_MIDDLE);
        sy += 24f;
        String crash = gg.llwvm.core.CrashGuard.recovered()
                ? gg.llwvm.core.CrashGuard.recoveryMessage() : "Crash guard armed";
        GuiKit.textFitFont(vg, crash, rx + 16f, sy, gg.llwvm.core.CrashGuard.recovered() ? DANGER : MUTED, 200, NVGFonts.INTER.getIdentifier(), 9.2f, Alignment.LEFT_MIDDLE, colW - 32f);
        pillAction(vg, rx + 16f, y + h - 42f, colW - 32f, 30f, "Notification history",
                false, "OPEN_HISTORY", toolHits);
    }

    private static String GuiBridgeKeyName(int key) {
        return WsaBridge.keyName(key).toUpperCase(Locale.ROOT);
    }

    private void renderTheme(NVGU vg) {
        themeHits.clear();
        boolean wide = contentW >= 620f;
        float gap = 12f;
        float leftW = wide ? Math.min(430f, contentW * 0.58f) : contentW;
        float x = contentX;
        float y = contentY;
        float h = contentH;
        GuiKit.card(vg, x, y, leftW, h, 20f, Theme.input(), 185, 185);
        WsaTheme.label(vg, "THEME", x + 16f, y + 14f, ACCENT, 225);
        WsaTheme.text(vg, Theme.presetName().toUpperCase(Locale.ROOT), x + leftW - 16f, y + 17f,
                MUTED, 210, 8.8f, true, Alignment.RIGHT_MIDDLE);
        GuiKit.hairline(vg, x + 14f, x + leftW - 14f, y + 38f, 155);
        themeCardX = x;
        themeCardY = y;
        themeCardW = leftW;
        themeCardH = h;
        final float VIEW_TOP_OFF = 44f;
        final float CONTENT_H = 380f;
        float viewTop = y + VIEW_TOP_OFF;
        float viewH = Math.max(24f, h - VIEW_TOP_OFF - 10f);
        themeMaxScroll = Math.max(0f, CONTENT_H - viewH);
        themeScroll = Math.clamp(themeScroll, 0f, themeMaxScroll);
        final float[] cyv = { viewTop + 6f - themeScroll };
        List<RectHit> rawThemeHits = new ArrayList<>();
        vg.scissor(x + 2f, viewTop, leftW - 4f, viewH, () -> {
            float cy = cyv[0];
            WsaTheme.text(vg, "Surface", x + 16f, cy, TEXT, 230, 11.5f, false, Alignment.LEFT_MIDDLE);
            boolean light = Theme.isLight();
            float segW = 118f;
            float segH = 30f;
            float sx = x + leftW - 16f - segW;
            float sy = cy - segH / 2f;
            boolean segHover = contains(sx, sy, segW, segH, lastMouseX, lastMouseY);
            float segT = animStable("theme:mode", light ? 1f : 0f, 16f);
            vg.roundedRectangleBorder(sx, sy, segW, segH, segH / 2f, 1f, Theme.outline(), Border.INSIDE);
            float halfW = segW / 2f - 3f;
            float activeX = sx + 3f + halfW * segT;
            vg.roundedRectangle(activeX, sy + 3f, halfW, segH - 6f, (segH - 6f) / 2f,
                    GuiKit.surface(Theme.secondaryContainer(), 195));
            Color darkFg = Theme.mix(Theme.onSurfaceVariant(), Theme.onSecondaryContainer(), 1f - segT);
            Color lightFg = Theme.mix(Theme.onSurfaceVariant(), Theme.onSecondaryContainer(), segT);
            WsaTheme.text(vg, "Dark", sx + segW * 0.25f, cy,
                    darkFg, Math.round(215 + 35 * (1f - segT)), 9.5f, segT < 0.5f, Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, "Light", sx + segW * 0.75f, cy,
                    lightFg, Math.round(215 + 35 * segT), 9.5f, segT > 0.5f, Alignment.CENTER_MIDDLE);
            rawThemeHits.add(new RectHit(sx, sy, segW, segH, "MODE"));
            cy += 32f;
            GuiKit.hairline(vg, x + 14f, x + leftW - 14f, cy, 145);
            cy += 12f;

            WsaTheme.label(vg, "ACCENT PRESETS", x + 16f, cy, MUTED, 205);
            cy += 15f;
            int col = 0;
            float pw = (leftW - 44f) / 3f;
            int presets = Theme.PRESETS.length;
            for (Theme.Preset preset : Theme.PRESETS) {
                int row = col / 3;
                int c = col % 3;
                float px = x + 16f + c * (pw + 6f);
                float py = cy + row * 40f;
                boolean selected = Theme.matchesPreset(preset.name());
                boolean hover = contains(px, py, pw, 34f, lastMouseX, lastMouseY);
                float selT = animStable("preset:" + preset.name(), selected ? 1f : 0f, 16f);
                float hovT = animStable("presethover:" + preset.name(), hover ? 1f : 0f, 18f);
                vg.roundedRectangle(px, py, pw, 34f, 17f,
                        GuiKit.surface(Theme.surfaceContainerHighest(), 160));
                if (hovT > 0.005f) {
                    vg.roundedRectangle(px, py, pw, 34f, 17f, Theme.onSurface(Math.round(18f * hovT)));
                }
                if (selT > 0.005f) {
                    vg.roundedRectangle(px, py, pw, 34f, 17f,
                            Theme.secondaryContainer(Math.round(255f * selT)));
                }
                Color swatch = new Color(preset.rgb());
                vg.circle(px + 14f, py + 17f, 5.2f, swatch);
                Color presetFg = Theme.mix(Theme.mix(MUTED, TEXT, hovT), Theme.onSecondaryContainer(), selT);
                GuiKit.textFitFont(vg, preset.name(), px + 24f, py + 17f, presetFg, Math.round(225 + 30 * selT), NVGFonts.INTER_MEDIUM.getIdentifier(), 9.4f, Alignment.LEFT_MIDDLE, pw - 42f);
                if (selT > 0.01f) {
                    GuiKit.icon(vg, MaterialIcon.CHECK, px + pw - 13f, py + 17f, 11f,
                            Theme.onSecondaryContainer(), Math.round(240 * selT), Alignment.CENTER_MIDDLE);
                }
                rawThemeHits.add(new RectHit(px, py, pw, 34f, "PRESET:" + preset.name()));
                col++;
            }
            cy += ((presets + 2) / 3) * 40f + 2f;
            GuiKit.hairline(vg, x + 14f, x + leftW - 14f, cy, 145);
            cy += 12f;

            WsaTheme.label(vg, "CUSTOM HEX OR THEME JSON", x + 16f, cy, MUTED, 205);
            cy += 15f;
            List<RectHit> fieldHits = new ArrayList<>();
            cy = textField(vg, x + 16f, cy, leftW - 32f, 32f, themeInput,
                    "#RRGGBB or paste theme JSON", themeInputFocused, "FOCUS", fieldHits);
            rawThemeHits.addAll(fieldHits);
            cy += 8f;
            float half = (leftW - 38f) / 2f;
            pillAction(vg, x + 16f, cy, half, 30f, "Apply", true, "APPLY", rawThemeHits);
            pillAction(vg, x + 22f + half, cy, half, 30f, "Copy JSON", false, "COPY", rawThemeHits);
            cy += 38f;
            if (!themeFeedback.isEmpty()) {
                GuiKit.textFitFont(vg, themeFeedback, x + 16f, cy, MUTED, 215, NVGFonts.INTER.getIdentifier(), 9.3f, Alignment.LEFT_MIDDLE, leftW - 32f);
            }
            cy += 16f;
            pillAction(vg, x + 16f, cy, leftW - 32f, 30f, "Reset to Pixel Blue", false, "RESET", rawThemeHits);
        });
        for (RectHit r : rawThemeHits) {
            float ny1 = Math.max(r.y(), viewTop + 1f);
            float ny2 = Math.min(r.y() + r.h(), viewTop + viewH);
            if (ny2 > ny1) themeHits.add(new RectHit(r.x(), ny1, r.w(), ny2 - ny1, r.id()));
        }
        if (themeMaxScroll > 0f) {
            float trackY = viewTop + 2f;
            float trackH = Math.max(16f, viewH - 4f);
            float thumbH = Math.max(20f, trackH * viewH / (viewH + themeMaxScroll));
            float thumbY = trackY + (trackH - thumbH) * (themeScroll / themeMaxScroll);
            vg.roundedRectangle(x + leftW - 7f, trackY, 4f, trackH, 2f, Theme.outlineVariant(80));
            vg.roundedRectangle(x + leftW - 7f, thumbY, 4f, thumbH, 2f, Theme.muted(185));
        }

        if (wide) {
            float rx = x + leftW + gap;
            float rw = contentX + contentW - rx;
            GuiKit.card(vg, rx, y, rw, h, 20f, Theme.input(), 170, 185);
            WsaTheme.label(vg, "PREVIEW", rx + 20f, y + 16f, ACCENT, 225);
            GuiKit.hairline(vg, rx + 18f, rx + rw - 18f, y + 40f, 155);
            float px = rx + 18f;
            float py = y + 54f;
            float pwid = rw - 36f;
            float ph = Math.max(60f, Math.min(h - 78f, 252f));
            vg.roundedRectangle(px, py, pwid, ph, 24f,
                    GuiKit.surface(Theme.surfaceContainerHigh(), 140));
            WsaTheme.label(vg, "SAMPLE PANEL", px + 18f, py + 16f, MUTED, 195);
            WsaTheme.text(vg, "Modern controls", px + 18f, py + 32f, Theme.text(), 245, 14f, true,
                    Alignment.LEFT_TOP);
            float rowY = py + 62f;
            WsaTheme.text(vg, "Active toggle", px + 18f, rowY + 11f, Theme.text(), 240, 11f, false,
                    Alignment.LEFT_MIDDLE);
            GuiKit.pillTrack(vg, px + pwid - 58f, rowY, 40f, 22f, 1f, 255);
            rowY += 36f;
            WsaTheme.text(vg, "Action button", px + 18f, rowY + 16f, Theme.onAccent(), 250, 10f, true,
                    Alignment.LEFT_MIDDLE);
            GuiKit.filledButton(vg, px + pwid - 104f, rowY, 86f, 32f, "Action", false, true);
            rowY += 46f;
            GuiKit.slider(vg, px + 18f, rowY, pwid - 36f, 22f, 0.62f, false, false);
            rowY += 32f;
            WsaTheme.label(vg, "TONAL PALETTE", px + 18f, rowY, MUTED, 195);
            rowY += 16f;
            Color[] palette = {Theme.primary(), Theme.secondary(), Theme.tertiary(),
                    Theme.error(), Theme.onSurface(), Theme.outline()};
            float sw = Math.min(42f, (pwid - 36f - 30f) / 6f);
            for (int i = 0; i < palette.length; i++) {
                float tx = px + 18f + i * (sw + 6f);
                vg.roundedRectangle(tx, rowY, sw, 26f, 8f, GuiKit.a(palette[i], 255));
            }
            WsaTheme.text(vg, Theme.isLight() ? "Light surface" : "Dark surface",
                    rx + 18f, py + ph + 18f, MUTED, 195, 9.5f, false, Alignment.LEFT_MIDDLE);
        }
    }

    private void applyThemeInput() {
        String raw = themeInput == null ? "" : themeInput.trim();
        if (raw.isEmpty()) {
            themeFeedback = "Enter #RRGGBB or theme JSON";
            return;
        }
        if (raw.startsWith("{")) {
            if (Theme.importJson(raw)) themeFeedback = "Theme imported";
            else themeFeedback = "Invalid theme JSON";
            return;
        }
        String hex = raw.startsWith("#") ? raw.substring(1) : raw;
        if (hex.length() == 6) {
            try {
                Theme.setAccent(Integer.parseInt(hex, 16));
                themeFeedback = "Accent set to #" + hex.toUpperCase(Locale.ROOT);
                return;
            } catch (NumberFormatException ignored) {
            }
        }
        themeFeedback = "Enter 6-digit hex or theme JSON";
    }

    private static boolean contains(RectHit r, float mx, float my) {
        return contains(r.x(), r.y(), r.w(), r.h(), mx, my);
    }

    private static boolean contains(float x, float y, float w, float h, float mx, float my) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private void applySettingsScrollbar(float my) {
        if (settingsMaxScroll <= 0f || settingsTrackH <= settingsThumbH) return;
        float range = settingsTrackH - settingsThumbH;
        float thumbTop = Math.clamp(my - settingsScrollbarOffsetY,
                settingsTrackY, settingsTrackY + range);
        settingsScroll = (thumbTop - settingsTrackY) / range * settingsMaxScroll;
    }

    private void applyModuleScrollbar(float my) {
        if (moduleMaxScroll <= 0f || moduleTrackH <= moduleThumbH) return;
        float range = moduleTrackH - moduleThumbH;
        float thumbTop = Math.clamp(my - moduleScrollbarOffsetY, moduleTrackY, moduleTrackY + range);
        moduleScroll = (thumbTop - moduleTrackY) / range * moduleMaxScroll;
    }

    private void navigateFocus(int dir) {
        List<Module> list = browserModules();
        if (list.isEmpty()) return;
        int idx = list.indexOf(focusModule);
        int next;
        if (idx < 0) next = dir > 0 ? 0 : list.size() - 1;
        else next = (idx + dir + list.size()) % list.size();
        Module m = list.get(next);
        selectModule(m);
        ensureFocusVisible(next);
    }

    private void ensureFocusVisible(int idx) {
        if (idx < 0 || moduleViewH <= 0f) return;
        float top = idx * BODY_ROW_H;
        float sc = moduleScroll;
        if (top < sc) sc = top;
        else if (top + BODY_ROW_H > sc + moduleViewH) sc = top + BODY_ROW_H - moduleViewH;
        moduleScroll = Math.clamp(sc, 0f, moduleMaxScroll);
    }

    private void openSettingsFor(Module m, ModuleCategory cat) {
        if (m == null) return;
        selectModule(m);
        focusCategory = cat;
        panelOpenedAt = System.currentTimeMillis();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
        boolean right = event.isRightMouse();
        lastMouseX = mx;
        lastMouseY = my;

        if (spotifyDialogOpen) {
            for (int i = spotifyDialogHits.size() - 1; i >= 0; i--) {
                RectHit r = spotifyDialogHits.get(i);
                if (contains(r, mx, my)) {
                    handleSpotifyDialogHit(r.id());
                    return true;
                }
            }
            return true;
        }
        if (musicBrowserOpen) {
            for (int i = musicBrowserHits.size() - 1; i >= 0; i--) {
                RectHit r = musicBrowserHits.get(i);
                if (contains(r, mx, my)) {
                    handleMusicBrowserHit(r.id());
                    return true;
                }
            }
            return true;
        }

        if (closeHit != null && contains(closeHit, mx, my)) {
            setSearchFocused(false);
            closeRequested = true;
            return true;
        }
        for (int i = tabHits.size() - 1; i >= 0; i--) {
            RectHit r = tabHits.get(i);
            if (contains(r, mx, my)) {
                setTab(Tab.valueOf(r.id()));
                setSearchFocused(false);
                return true;
            }
        }

        if (tab == Tab.MUSIC) {
            for (int i = musicHits.size() - 1; i >= 0; i--) {
                RectHit r = musicHits.get(i);
                if (!contains(r, mx, my)) continue;
                String id = r.id();
                if (id.equals("PLAY")) {
                    MusicPlayer.toggleActive();
                } else if (id.equals("PREV")) {
                    MusicPlayer.previousActive();
                } else if (id.equals("NEXT")) {
                    MusicPlayer.nextActive();
                } else if (id.equals("SHUFFLE")) {
                    MusicPlayer.toggleShuffleActive();
                } else if (id.equals("REPEAT")) {
                    MusicPlayer.cycleRepeatActive();
                } else if (id.equals("IMPORT")) {
                    openMusicBrowser();
                } else if (id.equals("SPOTIFY_OPEN")) {
                    openSpotifyDialog();
                } else if (id.equals("MUSIC_PLAYER")) {
                    if (minecraft != null) minecraft.gui.setScreen(new MusicScreen(this));
                } else if (id.equals("RESCAN")) {
                    MusicPlayer.rescan();
                    musicFeedback = "Rescanned llwvm/music";
                } else if (id.equals("SEEK")) {
                    draggingMusicSeek = true;
                    musicPendingSeek = musicSeekRatioAt(mx);
                } else if (id.equals("VOLUME")) {
                    draggingMusicVolume = true;
                    setMusicVolumeAt(mx);
                } else if (id.startsWith("TRACK:")) {
                    try {
                        MusicPlayer.playIndex(Integer.parseInt(id.substring(6)));
                    } catch (NumberFormatException ignored) {
                    }
                } else if (id.startsWith("LIBTAB:")) {
                    try {
                        int next = Integer.parseInt(id.substring(7));
                        if (next != musicLibTab || musicLibDetail) {
                            musicLibTab = Math.clamp(next, 0, 3);
                            musicScroll = 0f;
                        }
                        if (musicLibDetail) {
                            musicLibDetail = false;
                            musicLibDetailId = "";
                            SpotifyService.clearDetail();
                        }
                    } catch (NumberFormatException ignored) {
                    }
                } else if (id.equals("LIB_BACK")) {
                    musicLibDetail = false;
                    musicLibDetailId = "";
                    musicScroll = 0f;
                    SpotifyService.clearDetail();
                } else if (id.equals("LIB_REFRESH")) {
                    if (SpotifyService.connected()) SpotifyService.refreshLibrary();
                    else openSpotifyDialog();
                } else if (id.equals("LIB_CONNECT")) {
                    openSpotifyDialog();
                } else if (id.equals("LIB_DETAIL_RETRY")) {
                    if (!musicLibDetailId.isBlank()) SpotifyService.openPlaylist(musicLibDetailId);
                } else if (id.equals("SP_LIKED_TAB")) {
                    musicLibTab = 1;
                    musicScroll = 0f;
                } else if (id.equals("SP_LIKED_PLAY")) {
                    playSpotifyTracks(SpotifyService.likedTracks(), 0);
                } else if (id.startsWith("SP_LIKED:")) {
                    try {
                        playSpotifyTracks(SpotifyService.likedTracks(),
                                Integer.parseInt(id.substring(9)));
                    } catch (NumberFormatException ignored) {
                    }
                } else if (id.startsWith("SP_RECENT:")) {
                    try {
                        playSpotifyTracks(SpotifyService.recentTracks(),
                                Integer.parseInt(id.substring(10)));
                    } catch (NumberFormatException ignored) {
                    }
                } else if (id.startsWith("SP_PLAYLIST_PLAY:")) {
                    try {
                        List<SpotifyService.Playlist> playlists = SpotifyService.playlists();
                        int idx = Integer.parseInt(id.substring(17));
                        if (idx >= 0 && idx < playlists.size()) {
                            SpotifyService.Playlist playlist = playlists.get(idx);
                            if (!SpotifyService.connected()) {
                                spotifyFeedback = "Connect Spotify to play";
                                openSpotifyDialog();
                            } else {
                                MusicPlayer.useSpotifySource();
                                SpotifyService.playContext(playlist.uri());
                                musicFeedback = "Playing " + playlist.name();
                            }
                        }
                    } catch (NumberFormatException ignored) {
                    }
                } else if (id.startsWith("SP_PLAYLIST:")) {
                    try {
                        List<SpotifyService.Playlist> playlists = SpotifyService.playlists();
                        int idx = Integer.parseInt(id.substring(12));
                        if (idx >= 0 && idx < playlists.size()) {
                            SpotifyService.Playlist playlist = playlists.get(idx);
                            musicLibDetail = true;
                            musicLibDetailId = playlist.id();
                            musicScroll = 0f;
                            SpotifyService.openPlaylist(playlist.id());
                        }
                    } catch (NumberFormatException ignored) {
                    }
                } else if (id.equals("SP_DETAIL_PLAY")) {
                    SpotifyService.Detail detail = SpotifyService.detail();
                    if (detail != null) playSpotifyTracks(detail.tracks(), 0);
                } else if (id.startsWith("SP_DETAIL:")) {
                    try {
                        SpotifyService.Detail detail = SpotifyService.detail();
                        if (detail != null) {
                            int idx = Integer.parseInt(id.substring(10));
                            if (!SpotifyService.connected()) {
                                spotifyFeedback = "Connect Spotify to play";
                                openSpotifyDialog();
                            } else {
                                List<String> uris = new ArrayList<>();
                                for (SpotifyService.Track track : detail.tracks()) {
                                    if (track.uri() != null && !track.uri().isBlank()) uris.add(track.uri());
                                }
                                if (!uris.isEmpty()) {
                                    MusicPlayer.useSpotifySource();
                                    SpotifyService.playUris(uris,
                                            Math.clamp(idx, 0, uris.size() - 1),
                                            detail.contextUri());
                                }
                            }
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
                return true;
            }
            return true;
        }

        if (tab == Tab.PROFILES) {
            for (RectHit r : profileHits) {
                if (!contains(r, mx, my)) continue;
                if (r.id().equals("TOGGLE")) {
                    ServerProfiles.setEnabled(!ServerProfiles.isEnabled());
                } else if (r.id().startsWith("FOCUS:")) {
                    profileFocus = Integer.parseInt(r.id().substring(6));
                    profileFeedback = "";
                    if (minecraft != null) minecraft.onTextInputFocusChange(this, true);
                } else if (r.id().equals("ADD")) {
                    if (profilePattern.isBlank() || profileConfig.isBlank()) {
                        profileFeedback = "Enter a host pattern and a config name";
                    } else {
                        ServerProfiles.add(profilePattern, profileConfig);
                        profileFeedback = "Saved " + ServerProfiles.all().size() + " profile(s)";
                    }
                } else if (r.id().equals("ASSIGN")) {
                    profileFeedback = ServerProfiles.assignCurrent(profileConfig);
                } else if (r.id().startsWith("REMOVE:")) {
                    ServerProfiles.remove(r.id().substring(7));
                    profileFeedback = "Removed profile";
                }
                return true;
            }
            profileFocus = 0;
            if (minecraft != null) minecraft.onTextInputFocusChange(this, false);
            return true;
        }

        if (tab == Tab.TOOLS) {
            for (RectHit r : toolHits) {
                if (!contains(r, mx, my)) continue;
                String id = r.id();
                if (id.startsWith("LAB:")) {
                    BypassLab.start(id.substring(4));
                } else if (id.equals("LAB_CANCEL")) {
                    BypassLab.cancel("Cancelled");
                } else if (id.equals("GRIM_CLEAR")) {
                    GrimFeedback.clear();
                } else if (id.equals("AUTORECONNECT")) {
                    LlwvmClient.AUTO_RECONNECT.set(!LlwvmClient.AUTO_RECONNECT.get());
                    ConfigManager.save();
                } else if (id.equals("OPEN_HISTORY")) {
                    if (minecraft != null) minecraft.gui.setScreen(new NotificationHistoryScreen());
                }
                return true;
            }
            return true;
        }

        if (tab == Tab.THEME) {
            for (RectHit r : themeHits) {
                if (!contains(r, mx, my)) continue;
                String id = r.id();
                if (id.equals("MODE")) {
                    Theme.setLight(!Theme.isLight());
                    themeFeedback = "Mode: " + (Theme.isLight() ? "light" : "dark");
                } else if (id.startsWith("PRESET:")) {
                    Theme.applyPreset(id.substring(7));
                    themeFeedback = "Preset: " + Theme.presetName();
                } else if (id.equals("FOCUS")) {
                    themeInputFocused = true;
                    if (minecraft != null) minecraft.onTextInputFocusChange(this, true);
                } else if (id.equals("APPLY")) {
                    applyThemeInput();
                } else if (id.equals("COPY")) {
                    if (minecraft != null) minecraft.keyboardHandler.setClipboard(Theme.exportJson());
                    themeFeedback = "Theme JSON copied to clipboard";
                } else if (id.equals("RESET")) {
                    Theme.reset();
                    themeInput = "";
                    themeFeedback = "Reset to Brass dark";
                }
                return true;
            }
            themeInputFocused = false;
            if (minecraft != null) minecraft.onTextInputFocusChange(this, false);
            return true;
        }

        if (tab == Tab.CONFIGS) {
            if (editingConfigName) {
                editingConfigName = false;
                if (minecraft != null) minecraft.onTextInputFocusChange(this, false);
                return true;
            }
            for (RectHit r : configHits) {
                if (!contains(r, mx, my)) continue;
                if (r.id().equals("TAB_LOCAL")) {
                    onlineTab = false;
                    configScroll = 0f;
                } else if (r.id().equals("TAB_ONLINE")) {
                    onlineTab = true;
                    configScroll = 0f;
                } else if (r.id().equals("REFRESH_ONLINE")) {
                    onlineModuleCache.clear();
                    wsa.llwvm.utils.network.FileUtil.INSTANCE.doCfgNetLoaderAsync();
                    configFeedback = "Refreshing online list";
                } else if (r.id().equals("EDIT_NAME")) {
                    editingConfigName = true;
                    if (minecraft != null) minecraft.onTextInputFocusChange(this, true);
                } else if (r.id().equals("SAVE")) {
                    Client.configManager.saveConfigFile(configName, false);
                    configFeedback = "Saved: " + configName;
                } else if (r.id().equals("DELETE")) {
                    if (configName.equalsIgnoreCase(Client.configManager.configCurrent)) {
                        configFeedback = "Cannot delete the active config";
                    } else {
                        File f = new File(new File(Client.configManager.BASE_DIR, "module_configs"), configName + ".json");
                        configFeedback = f.exists() && f.delete()
                                ? "Deleted: " + configName : "Not found: " + configName;
                    }
                } else if (r.id().startsWith("LOAD:")) {
                    String name = r.id().substring(5);
                    selectedConfig = "LOCAL:" + name;
                    File f = new File(new File(Client.configManager.BASE_DIR, "module_configs"), name + ".json");
                    if (!f.isFile()) {
                        configFeedback = "Not found: " + name;
                    } else {
                        Client.configManager.loadConfig(name, false);
                        wsa.llwvm.hacks.features.render.Interface.reloadSortedModules();
                        configFeedback = "Loaded: " + name;
                    }
                } else if (r.id().startsWith("ONLINE:")) {
                    String name = r.id().substring(7);
                    selectedConfig = "ONLINE:" + name;
                    Client.configManager.saveCurrentIfFilesExist();
                    Client.configManager.loadConfig(name, true);
                    onlineModuleCache.clear();
                    configFeedback = "Downloading: " + name;
                }
                return true;
            }
            return true;
        }

        if (tab == Tab.HUD) {
            for (int i = hudHits.size() - 1; i >= 0; i--) {
                RectHit r = hudHits.get(i);
                if (!contains(r, mx, my)) continue;
                pendingHudSetting = r.id();
                pendingHudY = my;
                pendingRight = right;
                return true;
            }
            return true;
        }

        // MODULES tab
        if (colorSetting != null) {
            for (RectHit r : colorHits) {
                if (contains(r, mx, my)) {
                    draggingColor = colorSetting;
                    draggingColorComponent = Integer.parseInt(r.id());
                    WsaBridge.setColorComponent(colorSetting, draggingColorComponent,
                            (mx - r.x()) / r.w());
                    return true;
                }
            }
            colorSetting = null;
        }

        for (RectHit r : chipHits) {
            if ("SEARCH_CLEAR".equals(r.id()) && contains(r, mx, my)) {
                search = "";
                moduleScroll = 0f;
                setSearchFocused(false);
                return true;
            }
        }
        boolean overSearch = contains(searchX, searchY, searchW, searchH, mx, my);
        if (overSearch) {
            setSearchFocused(true);
            return true;
        }
        if (searchFocused) setSearchFocused(false);

        if (inspectorFavHit != null && contains(inspectorFavHit, mx, my) && settingsModule != null) {
            toggleFavorite(settingsModule);
            return true;
        }
        if (moduleSwitch != null
                && contains(moduleSwitch.x(), moduleSwitch.y(), moduleSwitch.w(), moduleSwitch.h(), mx, my)) {
            moduleSwitch.toggleModule().toggle();
            Client.configManager.saveCurrentIfFilesExist();
            return true;
        }
        if (settingsModule != null && settingsMaxScroll > 0f && !right
                && mx >= settingsPanelX + settingsPanelW - 12f
                && mx <= settingsPanelX + settingsPanelW
                && my >= settingsPanelY + settingsHeaderH
                && my <= settingsPanelY + settingsPanelH) {
            draggingSettingsScrollbar = true;
            if (my >= settingsThumbY && my <= settingsThumbY + settingsThumbH) {
                settingsScrollbarOffsetY = my - settingsThumbY;
            } else {
                settingsScrollbarOffsetY = settingsThumbH / 2f;
                applySettingsScrollbar(my);
            }
            return true;
        }
        for (int i = controls.size() - 1; i >= 0; i--) {
            Control c = controls.get(i);
            if (!contains(c.x(), c.y(), c.w(), c.h(), mx, my)) continue;
            if (WsaBridge.isNumber(c.setting()) && !right) {
                draggingNumber = c.setting();
                draggingBarX = c.barX();
                draggingBarW = Math.max(1f, c.barW());
                WsaBridge.setByRatio(c.setting(), (mx - c.barX()) / draggingBarW);
                pendingControl = null;
                return true;
            }
            pendingControl = c;
            pendingX = mx;
            pendingY = my;
            pendingRight = right;
            return true;
        }
        if (settingsModule != null && !right
                && mx >= settingsPanelX && mx <= settingsPanelX + settingsPanelW
                && my >= settingsPanelY + settingsHeaderH && my <= settingsPanelY + settingsPanelH) {
            scrollingPanel = settingsMaxScroll > 0f;
            scrollStartY = my;
            scrollStartValue = settingsScroll;
            return true;
        }

        for (RectHit r : chipHits) {
            if (!contains(r, mx, my)) continue;
            if ("CAT:__ACTIVE__".equals(r.id())) {
                activeOnly = !activeOnly;
                moduleScroll = 0f;
                return true;
            }
            if (r.id().startsWith("CAT:")) {
                ModuleCategory cat = ModuleCategory.valueOf(r.id().substring(4));
                filterCategory = cat;
                focusCategory = cat;
                search = "";
                moduleScroll = 0f;
                List<Module> mods = visibleModules(cat);
                if (mods.isEmpty()) {
                    settingsModule = null;
                    focusModule = null;
                } else {
                    selectModule(mods.get(0));
                }
            }
            return true;
        }

        if (moduleMaxScroll > 0f && !right
                && mx >= browserX + browserW - 12f && mx <= browserX + browserW
                && my >= moduleViewY && my <= moduleViewY + moduleViewH) {
            draggingModuleScrollbar = true;
            if (my >= moduleThumbY && my <= moduleThumbY + moduleThumbH) {
                moduleScrollbarOffsetY = my - moduleThumbY;
            } else {
                moduleScrollbarOffsetY = moduleThumbH / 2f;
                applyModuleScrollbar(my);
            }
            return true;
        }

        for (int i = 0; i < moduleHits.size(); i++) {
            ModuleHit hit = moduleHits.get(i);
            if (!contains(hit.x(), hit.y(), hit.w(), hit.h(), mx, my)) continue;
            Module m = hit.module();
            if (event.button() == Keys.MOUSE_BUTTON_MIDDLE) {
                toggleFavorite(m);
                return true;
            }
            if (contains(hit.toggleX(), hit.toggleY(), hit.toggleW(), hit.toggleH(), mx, my)) {
                selectModule(m);
                m.toggle();
                Client.configManager.saveCurrentIfFilesExist();
                return true;
            }
            if (contains(hit.favX(), hit.favY(), hit.favW(), hit.favH(), mx, my)) {
                toggleFavorite(m);
                return true;
            }
            selectModule(m);
            return true;
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        float mx = NanoVGManager.toScaledMouseX(mouseX);
        float my = NanoVGManager.toScaledMouseY(mouseY);
        lastMouseX = mx;
        lastMouseY = my;
        if (spotifyDialogOpen) return true;
        if (tab == Tab.MUSIC && musicBrowserOpen) {
            musicBrowserScroll = Math.clamp(musicBrowserScroll - (float) verticalAmount * 30f,
                    0f, musicBrowserMaxScroll);
            return true;
        }
        if (tab == Tab.MUSIC && contains(musicListX, musicListY, musicListW, musicListH, mx, my)) {
            musicScroll = Math.clamp(musicScroll - (float) verticalAmount * 42f, 0f, musicMaxScroll);
            return true;
        }
        if (tab == Tab.MODULES) {
            if (settingsModule != null
                    && contains(settingsPanelX, settingsPanelY, settingsPanelW, settingsPanelH, mx, my)) {
                settingsScroll = Math.clamp(settingsScroll - (float) verticalAmount * 44f,
                        0f, settingsMaxScroll);
                return true;
            }
            if (contains(browserX, browserY, browserW, browserH, mx, my)) {
                moduleScroll = Math.clamp(moduleScroll - (float) verticalAmount * BODY_ROW_H,
                        0f, moduleMaxScroll);
                return true;
            }
        }
        if (tab == Tab.HUD && contains(hudPanelX, hudPanelY, hudPanelW, hudPanelH, mx, my)) {
            hudScroll = Math.clamp(hudScroll - (float) verticalAmount * 44f, 0f, hudMaxScroll);
            return true;
        }
        if (tab == Tab.CONFIGS && contains(configPanelX, configPanelY, configPanelW, configPanelH, mx, my)) {
            configScroll = Math.clamp(configScroll - (float) verticalAmount * 42f, 0f, configMaxScroll);
            return true;
        }
        if (tab == Tab.PROFILES && contains(profileListX, profileListY, profileListW, profileListH, mx, my)) {
            profileScroll = Math.clamp(profileScroll - (float) verticalAmount * 42f, 0f, profileMaxScroll);
            return true;
        }
        if (tab == Tab.THEME && contains(themeCardX, themeCardY, themeCardW, themeCardH, mx, my)) {
            themeScroll = Math.clamp(themeScroll - (float) verticalAmount * 40f, 0f, themeMaxScroll);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
        lastMouseX = mx;
        lastMouseY = my;
        if (draggingMusicSeek) {
            musicPendingSeek = musicSeekRatioAt(mx);
            return true;
        }
        if (draggingMusicVolume) {
            setMusicVolumeAt(mx);
            return true;
        }
        if (draggingColor != null) {
            for (RectHit r : colorHits) {
                if (Integer.parseInt(r.id()) == draggingColorComponent) {
                    WsaBridge.setColorComponent(draggingColor, draggingColorComponent,
                            (mx - r.x()) / r.w());
                    break;
                }
            }
            return true;
        }
        if (pendingHudSetting != null && Math.abs(my - pendingHudY) > 6f) {
            scrollingHud = hudMaxScroll > 0f;
            hudScrollStartY = pendingHudY;
            hudScrollStartValue = hudScroll;
            pendingHudSetting = null;
        }
        if (pendingControl != null && Math.abs(my - pendingY) > 6f) {
            scrollingPanel = settingsMaxScroll > 0f;
            scrollStartY = pendingY;
            scrollStartValue = settingsScroll;
            pendingControl = null;
        }
        if (draggingNumber != null) {
            WsaBridge.setByRatio(draggingNumber, (mx - draggingBarX) / draggingBarW);
            return true;
        }
        if (draggingSettingsScrollbar) {
            applySettingsScrollbar(my);
            return true;
        }
        if (draggingModuleScrollbar) {
            applyModuleScrollbar(my);
            return true;
        }
        if (scrollingPanel) {
            settingsScroll = Math.clamp(scrollStartValue - (my - scrollStartY), 0f, settingsMaxScroll);
            return true;
        }
        if (scrollingHud) {
            hudScroll = Math.clamp(hudScrollStartValue - (my - hudScrollStartY), 0f, hudMaxScroll);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (draggingMusicSeek) {
            if (musicPendingSeek >= 0f) {
                long dur = MusicPlayer.activeDurationMs();
                if (dur > 0L) MusicPlayer.seekActiveMs(Math.round(dur * musicPendingSeek));
            }
            musicPendingSeek = -1f;
            draggingMusicSeek = false;
        }
        if (draggingMusicVolume) {
            if (musicPendingVolume >= 0f) MusicPlayer.commitActiveVolume(musicPendingVolume);
            musicPendingVolume = -1f;
            draggingMusicVolume = false;
        }
        if (pendingHudSetting != null) {
            if ("EDITOR".equals(pendingHudSetting)) {
                pendingHudSetting = null;
                if (minecraft != null) minecraft.gui.setScreen(new wsa.llwvm.screen.HudEditorScreen(this));
                return true;
            }
            Setting<?> s = Hud.uiSettings().stream().filter(x -> x.name.equals(pendingHudSetting))
                    .findFirst().orElse(null);
            if (s instanceof Setting.Bool b) b.toggle();
            else if (s instanceof Setting.Choice choice) choice.cycle(1);
            else if (s instanceof Setting.Number n && !pendingRight)
                n.setClamped(Math.min(n.max, n.get() + n.step));
            else if (s instanceof Setting.Number n && pendingRight) n.reset();
            pendingHudSetting = null;
            ConfigManager.save();
        }
        if (pendingControl != null) {
            Control c = pendingControl;
            pendingControl = null;
            SettingValue<?> setting = c.setting();
            if (WsaBridge.isKey(setting)) capturingKey = setting;
            else if (WsaBridge.isText(setting)) {
                editingText = setting;
                textBuffer = String.valueOf(setting.get());
                if (minecraft != null) minecraft.onTextInputFocusChange(this, true);
            } else if (WsaBridge.isColor(setting)) {
                if (colorSetting != setting) colorPickerOpenedAt = System.currentTimeMillis();
                colorSetting = setting;
            }
            else {
                if (WsaBridge.isNumber(setting)) {
                    if (pendingRight) WsaBridge.click(setting, true);
                    else WsaBridge.setByRatio(setting,
                            (pendingX - c.barX()) / Math.max(1f, c.barW()));
                } else {
                    WsaBridge.click(setting, pendingRight);
                }
                Client.configManager.saveCurrentIfFilesExist();
            }
        }
        if (draggingNumber != null) Client.configManager.saveCurrentIfFilesExist();
        draggingColor = null;
        draggingNumber = null;
        draggingSettingsScrollbar = false;
        draggingModuleScrollbar = false;
        scrollingPanel = false;
        scrollingHud = false;
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (spotifyDialogOpen) {
            if (event.key() == InputConstants.KEY_ESCAPE) closeSpotifyDialog();
            return true;
        }
        if (musicBrowserOpen) {
            if (event.key() == InputConstants.KEY_ESCAPE) closeMusicBrowser();
            return true;
        }
        if (profileFocus != 0) {
            String current = profileFocus == 1 ? profilePattern : profileConfig;
            if (event.key() == InputConstants.KEY_ESCAPE || event.key() == InputConstants.KEY_RETURN) {
                profileFocus = 0;
                if (minecraft != null) minecraft.onTextInputFocusChange(this, false);
            } else if (event.key() == InputConstants.KEY_BACKSPACE && !current.isEmpty()) {
                if (profileFocus == 1) profilePattern = profilePattern.substring(0, profilePattern.length() - 1);
                else profileConfig = profileConfig.substring(0, profileConfig.length() - 1);
            } else if (event.key() == InputConstants.KEY_V
                    && (event.modifiers() & InputConstants.MOD_CONTROL) != 0 && minecraft != null) {
                String clip = minecraft.keyboardHandler.getClipboard();
                if (clip != null) {
                    clip = clip.replaceAll("[\\r\\n]+", " ").trim();
                    if (profileFocus == 1) profilePattern = (profilePattern + clip);
                    else profileConfig = profileConfig + clip;
                }
            }
            return true;
        }
        if (themeInputFocused) {
            if (event.key() == InputConstants.KEY_ESCAPE) {
                themeInputFocused = false;
                if (minecraft != null) minecraft.onTextInputFocusChange(this, false);
            } else if (event.key() == InputConstants.KEY_RETURN) {
                themeInputFocused = false;
                if (minecraft != null) minecraft.onTextInputFocusChange(this, false);
                applyThemeInput();
            } else if (event.key() == InputConstants.KEY_BACKSPACE && !themeInput.isEmpty()) {
                themeInput = themeInput.substring(0, themeInput.length() - 1);
            } else if (event.key() == InputConstants.KEY_V
                    && (event.modifiers() & InputConstants.MOD_CONTROL) != 0 && minecraft != null) {
                String clip = minecraft.keyboardHandler.getClipboard();
                if (clip != null) themeInput = clip.replaceAll("[\\r\\n]+", " ").trim();
            }
            return true;
        }
        if (capturingKey != null) {
            WsaBridge.setKey(capturingKey, event.key());
            capturingKey = null;
            Client.configManager.saveCurrentIfFilesExist();
            return true;
        }
        if (editingText != null) {
            if (event.key() == InputConstants.KEY_ESCAPE || event.key() == InputConstants.KEY_RETURN) {
                WsaBridge.setText(editingText, textBuffer);
                editingText = null;
                if (minecraft != null) minecraft.onTextInputFocusChange(this, false);
                Client.configManager.saveCurrentIfFilesExist();
            } else if (event.key() == InputConstants.KEY_BACKSPACE && !textBuffer.isEmpty()) {
                textBuffer = textBuffer.substring(0, textBuffer.length() - 1);
            } else if (event.key() == InputConstants.KEY_V
                    && (event.modifiers() & InputConstants.MOD_CONTROL) != 0 && minecraft != null) {
                String clip = minecraft.keyboardHandler.getClipboard();
                if (clip != null) textBuffer += clip.replaceAll("[\\r\\n]+", " ").trim();
            }
            return true;
        }
        if (editingConfigName) {
            if (event.key() == InputConstants.KEY_ESCAPE || event.key() == InputConstants.KEY_RETURN) {
                editingConfigName = false;
                if (minecraft != null) minecraft.onTextInputFocusChange(this, false);
            } else if (event.key() == InputConstants.KEY_BACKSPACE && !configName.isEmpty()) {
                configName = configName.substring(0, configName.length() - 1);
            }
            return true;
        }
        if (colorSetting != null && event.key() == InputConstants.KEY_ESCAPE) {
            colorSetting = null;
            return true;
        }
        if (tab == Tab.MUSIC && event.key() == InputConstants.KEY_SPACE) {
            MusicPlayer.toggleActive();
            return true;
        }
        if (tab == Tab.MODULES && !searchFocused) {
            int k = event.key();
            if (k == InputConstants.KEY_F && (event.modifiers() & InputConstants.MOD_CONTROL) != 0) {
                setSearchFocused(true);
                return true;
            }
            if (k == InputConstants.KEY_UP) { navigateFocus(-1); return true; }
            if (k == InputConstants.KEY_DOWN) { navigateFocus(1); return true; }
            if ((k == InputConstants.KEY_RETURN || k == InputConstants.KEY_NUMPADENTER) && focusModule != null) {
                focusModule.toggle();
                Client.configManager.saveCurrentIfFilesExist();
                return true;
            }
            if (k == InputConstants.KEY_TAB && focusModule != null) {
                openSettingsFor(focusModule, focusCategory);
                return true;
            }
        }
        if (searchFocused) {
            if (event.key() == InputConstants.KEY_BACKSPACE && !search.isEmpty()) {
                search = search.substring(0, search.length() - 1);
                moduleScroll = 0f;
                return true;
            }
            if (event.key() == InputConstants.KEY_V
                    && (event.modifiers() & InputConstants.MOD_CONTROL) != 0 && minecraft != null) {
                String clip = minecraft.keyboardHandler.getClipboard();
                if (clip != null) search += clip.replaceAll("[\\r\\n]+", " ").trim();
                return true;
            }
            if (event.key() == InputConstants.KEY_DOWN || event.key() == InputConstants.KEY_UP) {
                navigateFocus(event.key() == InputConstants.KEY_DOWN ? 1 : -1);
                return true;
            }
            if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
                List<Module> list = browserModules();
                if (!list.isEmpty()) {
                    Module m = list.contains(focusModule) ? focusModule : list.get(0);
                    selectModule(m);
                    m.toggle();
                    Client.configManager.saveCurrentIfFilesExist();
                }
                return true;
            }
        }
        if (event.key() == InputConstants.KEY_ESCAPE) {
            // Defer closing to tick(): closing here lets vanilla open the pause menu.
            setSearchFocused(false);
            closeRequested = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        int c = event.codepoint();
        if (spotifyDialogOpen) {
            return true;
        }
        if (profileFocus != 0 && c >= 32 && c != 127) {
            String add = new String(Character.toChars(c));
            if (profileFocus == 1 && profilePattern.length() < 96) profilePattern += add;
            else if (profileFocus == 2 && profileConfig.length() < 64) profileConfig += add;
            return true;
        }
        if (themeInputFocused && c >= 32 && c != 127 && themeInput.length() < 512) {
            themeInput += new String(Character.toChars(c));
            return true;
        }
        if (editingText != null && c >= 32 && c != 127 && textBuffer.length() < 128) {
            textBuffer += (char) c;
            return true;
        }
        if (editingConfigName && c >= 32 && c != 127 && configName.length() < 32) {
            configName += (char) c;
            return true;
        }
        if (searchFocused && c >= 32 && c != 127 && search.length() < 32) {
            search += (char) c;
            moduleScroll = 0f;
            return true;
        }
        return false;
    }
}
