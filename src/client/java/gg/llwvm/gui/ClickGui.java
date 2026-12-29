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
import gg.llwvm.feature.music.MusicPlayer;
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
        Color base = switch (category) {
            case Combat -> new Color(0xB5, 0x6A, 0x5E);
            case Movement -> new Color(0x7E, 0x9B, 0x76);
            case Player -> new Color(0xA9, 0x8A, 0x56);
            case World -> new Color(0x5E, 0x7F, 0xB5);
            case Exploit -> new Color(0xC0, 0x8A, 0x5A);
            case Render -> new Color(0x6F, 0x9A, 0x93);
            case Dev -> new Color(0x8A, 0x8F, 0x9C);
        };
        return Theme.mix(base, ACCENT, 0.22f);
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

    public void openHudTab() { tab = Tab.HUD; resetFocus(); }
    public void openMusicTab() { tab = Tab.MUSIC; resetFocus(); }
    public void openToolsTab() { tab = Tab.TOOLS; resetFocus(); }
    public void openThemeTab() { tab = Tab.THEME; resetFocus(); }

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
        musicBrowserOpen = false;
        musicBrowserHits.clear();
        if (minecraft != null) minecraft.onTextInputFocusChange(this, false);
    }

    private String search = "";
    private boolean searchFocused;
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
    private long lastRenderNanos;
    private float frameDt;
    private final Map<Module, Float> switchAnim = new HashMap<>();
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
    private float sidebarW;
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
    private String musicFeedback = "";
    private boolean musicBrowserOpen;
    private Path musicBrowserDir;
    private List<Path> musicBrowserEntries = new ArrayList<>();
    private float musicBrowserScroll;
    private float musicBrowserMaxScroll;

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
        screenOpenedAt = System.currentTimeMillis();
        lastRenderNanos = System.nanoTime();
        if (settingsModule == null && focusModule != null) settingsModule = focusModule;
        if (Client.nanoVgManager != null) Client.nanoVgManager.load(this::render);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        guiW = NanoVGManager.getScaledScreenWidth();
        guiH = NanoVGManager.getScaledScreenHeight();
        if (Client.nanoVgManager != null) Client.nanoVgManager.load(this::render);
    }

    private void computeLayout() {
        winX = 16f;
        winY = 16f;
        winW = Math.max(420f, guiW - 32f);
        winH = Math.max(280f, guiH - 32f);
        sidebarW = Math.clamp(winW * 0.185f, 152f, 206f);
        contentX = winX + sidebarW + 20f;
        contentW = Math.max(220f, winW - sidebarW - 40f);
        contentY = winY + 66f;
        contentH = Math.max(160f, winY + winH - 30f - contentY);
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
        Theme.backdrop(vg, guiW, guiH, 14f, 122);
        computeLayout();
        renderShell(vg);
        switch (tab) {
            case MODULES -> renderModules(vg);
            case CONFIGS -> renderConfigs(vg);
            case HUD -> renderHudSettings(vg);
            case PROFILES -> renderProfiles(vg);
            case MUSIC -> renderMusic(vg);
            case TOOLS -> renderTools(vg);
            case THEME -> renderTheme(vg);
        }
        if (colorSetting != null) renderColorPicker(vg);
        renderFooter(vg);
        if (tab == Tab.MUSIC && musicBrowserOpen) renderMusicBrowser(vg);
    }

    private void renderShell(NVGU vg) {
        GuiKit.glow(vg, winX, winY, winW, winH, 16f, ACCENT, 30);
        GuiKit.panel(vg, winX, winY, winW, winH, 16f, 248);
        if (GuiKit.glass()) {
            GuiKit.wash(vg, winX + 1f, winY + 1f, sidebarW - 1f, winH - 2f,
                    15f, 0f, 0f, 15f, ACCENT, 46, 10);
            GuiKit.wash(vg, contentX - 4f, winY + 1f, winW - (contentX - winX) - 1f, 64f,
                    0f, 15f, 0f, 0f, ACCENT, 34, 0);
        } else {
            vg.roundedRectangle(winX + 1f, winY + 1f, sidebarW - 1f, winH - 2f,
                    15f, 15f, 0f, 0f, Theme.row(255));
        }
        vg.line(winX + sidebarW, winY + 16f, winX + sidebarW, winY + winH - 16f,
                1f, Theme.line(170));
        vg.line(winX + 18f, winY + 1f, winX + winW - 18f, winY + 1f, 1f, GuiKit.a(ACCENT, 95));

        // Brand
        LlwvmLogo.wordmark(vg, winX + 18f, winY + 27f, 14f, TEXT);
        WsaTheme.label(vg, "FABRIC 26.4.1", winX + 19f, winY + 42f, MUTED, 190);
        GuiKit.hairline(vg, winX + 16f, winX + sidebarW - 16f, winY + 60f, 145);

        // Navigation
        float nx = winX + 12f;
        float nw = sidebarW - 24f;
        float ny = winY + 72f;
        float navAvailable = (winY + winH - 56f - 8f) - ny;
        float tabStep = Math.clamp(navAvailable / (float) Tab.values().length, 21f, 36f);
        float tabH = Math.min(34f, tabStep - 4f);
        float tabMid = tabH / 2f;
        for (Tab t : Tab.values()) {
            boolean active = t == tab;
            boolean hover = contains(nx, ny, nw, tabH, lastMouseX, lastMouseY);
            if (active) {
                GuiKit.glow(vg, nx, ny, nw, tabH, 10f, ACCENT, 22);
                if (GuiKit.glass()) {
                    GuiKit.wash(vg, nx, ny, nw, tabH, 10f, 10f, 10f, 10f, ACCENT, 78, 34);
                } else {
                    vg.roundedRectangle(nx, ny, nw, tabH, 10f, Theme.rowHover(255));
                }
                vg.roundedRectangleBorder(nx, ny, nw, tabH, 10f, 1f, GuiKit.a(ACCENT, 150), Border.INSIDE);
                vg.roundedRectangle(nx + 1f, ny + (tabH - 16f) / 2f, 3f, 16f, 1.5f, ACCENT);
            } else if (hover) {
                vg.roundedRectangle(nx, ny, nw, tabH, 10f, Theme.row(GuiKit.glass() ? 150 : 255));
            }
            GuiKit.icon(vg, tabIcon(t), nx + 17f, ny + tabMid, 15f,
                    active ? ACCENT : MUTED, active ? 245 : 200, Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, tabTitle(t), nx + 33f, ny + tabMid,
                    active ? TEXT : (hover ? TEXT : MUTED), active ? 240 : 220,
                    11.5f, active, Alignment.LEFT_MIDDLE);
            if (t == Tab.MODULES) {
                int enabled = 0;
                int total = 0;
                for (Module m : WsaBridge.allModules()) {
                    total++;
                    if (m.tempEnabled) enabled++;
                }
                String badge = enabled + "/" + total;
                WsaTheme.text(vg, badge, nx + nw - 10f, ny + tabMid,
                        active ? ACCENT : MUTED, active ? 230 : 175, 9f, true,
                        Alignment.RIGHT_MIDDLE);
            }
            tabHits.add(new RectHit(nx, ny, nw, tabH, t.name()));
            ny += tabStep;
        }

        // Signed-in account
        String account = "Offline";
        try {
            var user = net.minecraft.client.Minecraft.getInstance().getUser();
            if (user != null && user.getName() != null) account = user.getName();
        } catch (Exception ignored) {
        }
        float acY = winY + winH - 56f;
        vg.roundedRectangle(winX + 12f, acY, sidebarW - 24f, 42f, 11f,
                Theme.row(GuiKit.glass() ? 130 : 255));
        vg.roundedRectangleBorder(winX + 12f, acY, sidebarW - 24f, 42f, 11f, 1f,
                GuiKit.a(ACCENT, GuiKit.glass() ? 90 : 130), Border.INSIDE);
        GuiKit.avatar(vg, winX + 32f, acY + 21f, 11f, account, true);
        WsaTheme.label(vg, "SIGNED IN", winX + 50f, acY + 8f, MUTED, 180);
        WsaTheme.text(vg, GuiKit.fit(vg, account, NVGFonts.INTER_MEDIUM.getIdentifier(), 10.5f, sidebarW - 84f),
                winX + 50f, acY + 22f, TEXT, 235, 10.5f, false, Alignment.LEFT_MIDDLE);

        // Header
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
        WsaTheme.text(vg, title, contentX, winY + 20f, TEXT, 245, 18f, true, Alignment.LEFT_TOP);
        WsaTheme.text(vg, subtitle, contentX, winY + 44f, MUTED, 200, 10f, false, Alignment.LEFT_TOP);

        float cx = winX + winW - 40f;
        float cy = winY + 17f;
        boolean closeHover = contains(cx, cy, 26f, 26f, lastMouseX, lastMouseY);
        vg.roundedRectangle(cx, cy, 26f, 26f, 9f,
                closeHover ? GuiKit.a(DANGER, 95) : Theme.input(GuiKit.glass() ? 120 : 255));
        vg.roundedRectangleBorder(cx, cy, 26f, 26f, 9f, 1f,
                closeHover ? GuiKit.a(DANGER, 210) : Theme.line(150), Border.INSIDE);
        GuiKit.icon(vg, MaterialIcon.CLOSE, cx + 13f, cy + 13f, 14f,
                closeHover ? TEXT : MUTED, 230, Alignment.CENTER_MIDDLE);
        closeHit = new RectHit(cx, cy, 26f, 26f, "CLOSE");
    }

    private void renderFooter(NVGU vg) {
        String hint = switch (tab) {
            case MODULES -> "Click to inspect  ·  Switch to toggle  ·  Middle-click to favorite  ·  ↑↓ Enter Tab  ·  Esc closes";
            case CONFIGS -> "Select a preset to load  ·  Save captures your current modules  ·  Esc closes";
            case HUD -> "Click to toggle or step  ·  Right-click a number to reset  ·  Scroll to browse";
            case PROFILES -> "Profiles apply automatically when the server host matches  ·  Esc closes";
            case MUSIC -> "Click a track to play  ·  Space toggles playback  ·  Drag the seek bar  ·  Esc closes";
            case TOOLS -> "Lab scenarios run through real movement paths  ·  Esc closes";
            case THEME -> "Theme is stored in llwvm/theme.json  ·  Esc closes";
        };
        String shown = GuiKit.fit(vg, hint, NVGFonts.INTER.getIdentifier(), 9.2f, contentW);
        float tw = vg.textWidth(shown, NVGFonts.INTER.getIdentifier(), 9.2f);
        float pillW = Math.min(contentW, tw + 26f);
        float pillX = contentX + (contentW - pillW) / 2f;
        float pillY = winY + winH - 25f;
        vg.roundedRectangle(pillX, pillY, pillW, 19f, 9.5f,
                Theme.input(GuiKit.glass() ? 90 : 255));
        vg.roundedRectangleBorder(pillX, pillY, pillW, 19f, 9.5f, 1f,
                Theme.line(GuiKit.glass() ? 120 : 200), Border.INSIDE);
        WsaTheme.text(vg, shown, contentX + contentW / 2f, winY + winH - 15f,
                MUTED, 175, 9.2f, false, Alignment.CENTER_MIDDLE);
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
        focusCategory = m.moduleCategory;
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
        GuiKit.card(vg, browserX, browserY, browserW, browserH, 14f, Theme.input(), 195, 185);
        if (GuiKit.glass()) {
            GuiKit.wash(vg, browserX + 1f, browserY + 1f, browserW - 2f, 116f, 13f, 13f, 0f, 0f,
                    categoryColor(filterCategory), 42, 0);
        }

        // Search
        searchX = browserX + 12f;
        searchY = browserY + 12f;
        searchW = browserW - 24f;
        searchH = 34f;
        vg.roundedRectangle(searchX, searchY, searchW, searchH, 10f,
                Theme.input(searchFocused ? 240 : 205));
        vg.roundedRectangleBorder(searchX, searchY, searchW, searchH, 10f, 1f,
                searchFocused ? ACCENT : Theme.line(190), Border.INSIDE);
        GuiKit.icon(vg, MaterialIcon.SEARCH, searchX + 16f, searchY + searchH / 2f, 13f,
                searchFocused ? ACCENT : MUTED, 220, Alignment.CENTER_MIDDLE);
        String searchText = search.isEmpty() ? "Search modules..." : search;
        WsaTheme.text(vg, GuiKit.fit(vg, searchText + (searchFocused ? "_" : ""),
                        NVGFonts.INTER.getIdentifier(), 11.5f, searchW - 40f),
                searchX + 31f, searchY + searchH / 2f,
                search.isEmpty() ? MUTED : TEXT, 230, 11.5f, false, Alignment.LEFT_MIDDLE);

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
                chipY += 27f;
            }
            boolean active = c == filterCategory && search.isBlank();
            boolean hover = contains(chipX, chipY, cw, 22f, lastMouseX, lastMouseY);
            Color cat = categoryColor(c);
            vg.roundedRectangle(chipX, chipY, cw, 22f, 11f,
                    active ? GuiKit.a(cat, 62) : (hover ? Theme.rowHover(GuiKit.glass() ? 150 : 255)
                            : Theme.input(GuiKit.glass() ? 110 : 255)));
            vg.roundedRectangleBorder(chipX, chipY, cw, 22f, 11f, 1f,
                    active ? GuiKit.a(cat, 190) : Theme.line(150), Border.INSIDE);
            if (active) vg.circle(chipX + 8f, chipY + 11f, 2.2f, cat);
            WsaTheme.text(vg, label, chipX + cw / 2f + (active ? 3f : 0f), chipY + 11f,
                    active ? GuiKit.a(Theme.mix(TEXT, cat, 0.28f), 250)
                            : (hover ? TEXT : MUTED), active ? 245 : 215, 9.5f, active,
                    Alignment.CENTER_MIDDLE);
            chipHits.add(new RectHit(chipX, chipY, cw, 22f, "CAT:" + c.name()));
            chipX += cw + 6f;
        }

        float listTop = chipY + 22f + 10f;
        float listBottom = browserY + browserH - 12f;
        moduleViewY = listTop;
        moduleViewH = Math.max(36f, listBottom - listTop);
        List<Module> mods = browserModules();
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
                    if (selected) {
                        if (GuiKit.glass()) {
                            GuiKit.wash(vg, rx, ry, rw, 32f, 9f, 9f, 9f, 9f, cat, 66, 28);
                        } else {
                            vg.roundedRectangle(rx, ry, rw, 32f, 9f, Theme.rowHover(255));
                        }
                        vg.roundedRectangleBorder(rx, ry, rw, 32f, 9f, 1f, GuiKit.a(cat, 155), Border.INSIDE);
                        vg.roundedRectangle(rx + 1f, ry + 8f, 2.5f, 16f, 1.25f, cat);
                    } else if (hover) {
                        vg.roundedRectangle(rx, ry, rw, 32f, 9f,
                                Theme.row(GuiKit.glass() ? 145 : 255));
                    }
                    if (focused && !selected) {
                        vg.roundedRectangleBorder(rx, ry, rw, 32f, 9f, 1f, Theme.line(230), Border.INSIDE);
                    }
                    boolean fav = favs.contains(m.moduleName);
                    float starX = rx + 7f;
                    float starY = ry + 6f;
                    boolean starHover = contains(starX, starY, 20f, 20f, lastMouseX, lastMouseY);
                    GuiKit.icon(vg, MaterialIcon.FAVORITE, starX + 10f, starY + 10f, 12f,
                            fav ? ACCENT : MUTED, fav ? 235 : (starHover ? 170 : 70),
                            Alignment.CENTER_MIDDLE);

                    float nameX = rx + 28f;
                    float toggleW = 30f;
                    float toggleH = 16f;
                    float toggleX = rx + rw - 10f - toggleW;
                    float toggleY = ry + (32f - toggleH) / 2f;
                    float rightTextX = toggleX - 8f;
                    float nameMax = rightTextX - nameX - (m.key > 0 ? 42f : 0f);
                    WsaTheme.text(vg, GuiKit.fit(vg, m.moduleName, NVGFonts.INTER_MEDIUM.getIdentifier(),
                                    11.5f, Math.max(40f, nameMax)),
                            nameX, ry + 16f, m.tempEnabled ? Theme.mix(TEXT, cat, 0.14f) : MUTED,
                            m.tempEnabled ? 245 : 215, 11.5f, m.tempEnabled, Alignment.LEFT_MIDDLE);
                    if (m.key > 0 && toggleX - nameX > 120f) {
                        WsaTheme.text(vg, WsaBridge.keyName(m.key), rightTextX, ry + 16f,
                                MUTED, 180, 8.5f, true, Alignment.RIGHT_MIDDLE);
                    }
                    float anim = animToggle(m);
                    GuiKit.pillTrack(vg, toggleX, toggleY, toggleW, toggleH, anim, 245, cat);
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
                vg.roundedRectangle(browserX + browserW - 6f, trackY, 3f, trackH, 1.5f, Theme.line(150));
                boolean thumbHover = draggingModuleScrollbar
                        || contains(browserX + browserW - 10f, moduleThumbY, 10f, moduleThumbH, lastMouseX, lastMouseY);
                vg.roundedRectangle(browserX + browserW - 6f, moduleThumbY, 3f, moduleThumbH, 1.5f,
                        thumbHover ? ACCENT : Theme.muted(160));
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
        GuiKit.card(vg, insX, contentY, insW, contentH, 14f, Theme.input(), 178, 185);

        if (settingsModule == null) {
            GuiKit.icon(vg, MaterialIcon.TUNE, insX + insW / 2f, contentY + contentH * 0.42f,
                    28f, MUTED, 90, Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, "Select a module", insX + insW / 2f, contentY + contentH * 0.42f + 32f,
                    MUTED, 210, 12f, true, Alignment.CENTER_MIDDLE);
            return;
        }
        renderInspector(vg);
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
        if (GuiKit.glass()) {
            GuiKit.wash(vg, x + 1f, y + 1f, w - 2f, headerH, 13f, 13f, 0f, 0f, cat, 52, 0);
        }

        float swW = 40f;
        float swH = 20f;
        float swX = x + w - pad - swW;
        float swY = y + 24f;
        float anim = animToggle(m);
        GuiKit.pillTrack(vg, swX, swY, swW, swH, anim, 250, cat);
        moduleSwitch = new Control(swX - 6f, swY - 6f, swW + 12f, swH + 12f, null, m, 0f, 0f);

        float favX = swX - 34f;
        float favY = y + 21f;
        boolean fav = favorites().contains(m.moduleName);
        boolean favHover = contains(favX, favY, 24f, 24f, lastMouseX, lastMouseY);
        vg.roundedRectangle(favX, favY, 24f, 24f, 8f, favHover ? Theme.rowHover(220) : Theme.input(125));
        GuiKit.icon(vg, MaterialIcon.FAVORITE, favX + 12f, favY + 12f, 13f,
                fav ? ACCENT : MUTED, fav ? 240 : (favHover ? 205 : 135), Alignment.CENTER_MIDDLE);
        inspectorFavHit = new RectHit(favX, favY, 24f, 24f, "FAV");

        vg.circle(x + pad + 3f, y + 21f, 3f, cat);
        WsaTheme.label(vg, m.moduleCategory.name(), x + pad + 12f, y + 17f, Theme.mix(ACCENT, cat, 0.55f), 242);
        if (m.key > 0) {
            float labelW = vg.textWidth(m.moduleCategory.name().toUpperCase(Locale.ROOT),
                    NVGFonts.INTER_SEMIBOLD.getIdentifier(), 10f);
            String keyLabel = "KEY " + WsaBridge.keyName(m.key).toUpperCase(Locale.ROOT);
            WsaTheme.text(vg, keyLabel, x + pad + 12f + labelW + 10f, y + 17f, MUTED, 190, 8.5f, true,
                    Alignment.LEFT_TOP);
        }
        WsaTheme.text(vg, GuiKit.fit(vg, m.moduleName, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 17f,
                        Math.max(80f, favX - (x + pad) - 12f)),
                x + pad, y + 31f, TEXT, 245, 17f, true, Alignment.LEFT_TOP);
        float dy = y + 55f;
        for (String line : descLines) {
            WsaTheme.text(vg, line, x + pad, dy, MUTED, 205, 10.3f, false, Alignment.LEFT_TOP);
            dy += 14f;
        }
        vg.line(x + 14f, y + headerH, x + w - 14f, y + headerH, 1f, GuiKit.a(cat, 120));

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
                        vg.roundedRectangle(x + 11f, rowY, w - 22f, rh, 10f,
                                Theme.row(GuiKit.glass() ? 120 : 255));
                        vg.roundedRectangleBorder(x + 11f, rowY, w - 22f, rh, 10f, 1f,
                                GuiKit.a(cat, 80), Border.INSIDE);
                    }
                    renderSettingRow(vg, s, rowY, rh, x + pad, w - pad * 2f);
                }
                sy[0] += rh + SETTING_ROW_GAP;
            }
        });

        if (settingsMaxScroll > 0f) {
            vg.roundedRectangle(settingsThumbX, settingsTrackY, settingsThumbW, settingsTrackH,
                    1.5f, Theme.line(150));
            boolean thumbHover = draggingSettingsScrollbar
                    || contains(settingsThumbX - 4f, settingsThumbY, settingsThumbW + 8f,
                            settingsThumbH, lastMouseX, lastMouseY);
            vg.roundedRectangle(settingsThumbX, settingsThumbY, settingsThumbW, settingsThumbH,
                    1.5f, thumbHover ? ACCENT : Theme.muted(165));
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
            float swW = 38f;
            float swH = 20f;
            float sx = innerX + innerW - swW;
            float sy = midY - swH / 2f;
            GuiKit.pillTrack(vg, sx, sy, swW, swH, on ? 1f : 0f, 245);
            WsaTheme.text(vg, on ? "ON" : "OFF", sx - 10f, midY,
                    on ? OK : MUTED, 210, 9f, true, Alignment.RIGHT_MIDDLE);
            controls.add(new Control(innerX - 8f, rowY, innerW + 16f, rh, s, null, 0f, 0f));
            return;
        }
        if (WsaBridge.isNumber(s)) {
            WsaTheme.text(vg, s.name, innerX, rowY + 10f, TEXT, 235, 12f, false, Alignment.LEFT_TOP);
            WsaTheme.text(vg, settingDisplay(s), innerX + innerW, rowY + 10f, ACCENT, 240,
                    11.5f, true, Alignment.RIGHT_TOP);
            float barX = innerX;
            float barW = innerW;
            float barY = rowY + 38f;
            float ratio = (float) WsaBridge.ratio(s);
            vg.roundedRectangle(barX, barY, barW, 5f, 2.5f, Theme.track());
            if (ratio > 0.001f) {
                vg.roundedRectangle(barX, barY, Math.max(5f, barW * ratio), 5f, 2.5f, ACCENT);
            }
            float kx = barX + barW * ratio;
            boolean active = draggingNumber == s;
            vg.circle(kx, barY + 2.5f, active ? 6.2f : 5.4f, Theme.panel(255));
            vg.circle(kx, barY + 2.5f, active ? 4.1f : 3.6f, ACCENT);
            controls.add(new Control(innerX - 8f, rowY, innerW + 16f, rh, s, null, barX, barW));
            return;
        }
        if (s instanceof ListValue) {
            WsaTheme.text(vg, s.name, innerX, midY, TEXT, 235, 12f, false, Alignment.LEFT_MIDDLE);
            String value = settingDisplay(s);
            float pillW = Math.clamp(vg.textWidth(value, NVGFonts.INTER_MEDIUM.getIdentifier(), 10.5f) + 50f,
                    92f, Math.max(92f, innerW * 0.58f));
            float px = innerX + innerW - pillW;
            float ph = 26f;
            float py = midY - ph / 2f;
            boolean hover = contains(px, py, pillW, ph, lastMouseX, lastMouseY);
            vg.roundedRectangle(px, py, pillW, ph, 13f, Theme.input(hover ? 235 : 190));
            vg.roundedRectangleBorder(px, py, pillW, ph, 13f, 1f,
                    hover ? Theme.accent(145) : Theme.line(175), Border.INSIDE);
            GuiKit.icon(vg, MaterialIcon.LEFT_ARROW, px + 12f, midY, 9.5f, MUTED, 195, Alignment.CENTER_MIDDLE);
            GuiKit.icon(vg, MaterialIcon.RIGHT_ARROW, px + pillW - 12f, midY, 9.5f, MUTED, 195, Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, GuiKit.fit(vg, value, NVGFonts.INTER_MEDIUM.getIdentifier(), 10.5f, pillW - 34f),
                    px + pillW / 2f, midY, TEXT, 230, 10.5f, true, Alignment.CENTER_MIDDLE);
            controls.add(new Control(innerX - 8f, rowY, innerW + 16f, rh, s, null, 0f, 0f));
            return;
        }
        if (WsaBridge.isKey(s)) {
            WsaTheme.text(vg, s.name, innerX, midY, TEXT, 235, 12f, false, Alignment.LEFT_MIDDLE);
            boolean capturing = s == capturingKey;
            String label = capturing ? "Press a key…" : WsaBridge.keyName(
                    ((wsa.llwvm.utils.value.KeyBindValue) s).get());
            float pillW = Math.clamp(vg.textWidth(label, NVGFonts.INTER_MEDIUM.getIdentifier(), 10.5f) + 42f,
                    92f, Math.max(92f, innerW * 0.58f));
            float px = innerX + innerW - pillW;
            float ph = 26f;
            float py = midY - ph / 2f;
            boolean hover = contains(px, py, pillW, ph, lastMouseX, lastMouseY);
            vg.roundedRectangle(px, py, pillW, ph, 13f,
                    capturing ? Theme.accent(55) : Theme.input(hover ? 235 : 190));
            vg.roundedRectangleBorder(px, py, pillW, ph, 13f, 1f,
                    capturing ? ACCENT : (hover ? Theme.accent(145) : Theme.line(175)), Border.INSIDE);
            GuiKit.icon(vg, MaterialIcon.KEY, px + 14f, midY, 11f,
                    capturing ? ACCENT : MUTED, 220, Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, GuiKit.fit(vg, label, NVGFonts.INTER_MEDIUM.getIdentifier(), 10.5f, pillW - 34f),
                    px + pillW / 2f + 6f, midY, capturing ? ACCENT : TEXT, 235, 10.5f, true,
                    Alignment.CENTER_MIDDLE);
            controls.add(new Control(innerX - 8f, rowY, innerW + 16f, rh, s, null, 0f, 0f));
            return;
        }
        if (WsaBridge.isText(s)) {
            WsaTheme.text(vg, s.name, innerX, rowY + 10f, TEXT, 235, 12f, false, Alignment.LEFT_TOP);
            boolean editing = s == editingText;
            float fy = rowY + 28f;
            float fh = 28f;
            vg.roundedRectangle(innerX, fy, innerW, fh, 9f, Theme.input(editing ? 240 : 200));
            vg.roundedRectangleBorder(innerX, fy, innerW, fh, 9f, 1f,
                    editing ? ACCENT : Theme.line(175), Border.INSIDE);
            String value = editing ? textBuffer + "_" : settingDisplay(s);
            WsaTheme.text(vg, GuiKit.fit(vg, value.isEmpty() && !editing ? "Empty" : value,
                            NVGFonts.INTER.getIdentifier(), 11f, innerW - 22f),
                    innerX + 11f, fy + fh / 2f, value.isEmpty() && !editing ? MUTED : TEXT,
                    230, 11f, false, Alignment.LEFT_MIDDLE);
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
            vg.roundedRectangle(sx, sy, swatch, swatch, 5f, GuiKit.a(rgb, 255));
            vg.roundedRectangleBorder(sx, sy, swatch, swatch, 5f, active ? 2f : 1f,
                    active ? ACCENT : Theme.line(230), Border.INSIDE);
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
        if (s == capturingKey) return "Press a key…";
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
        float y = Math.clamp(settingsPanelY + settingsHeaderH + 10f, 10f, Math.max(10f, guiH - h - 10f));
        GuiKit.panel(vg, x, y, w, h, 12f, 252);
        Color current = ((wsa.llwvm.utils.value.ColorValue) colorSetting).get();
        Color rgb = new Color(current.getRed(), current.getGreen(), current.getBlue());
        vg.roundedRectangle(x + 14f, y + 12f, 18f, 18f, 5f, GuiKit.a(rgb, 255));
        vg.roundedRectangleBorder(x + 14f, y + 12f, 18f, 18f, 5f, 1f, Theme.line(220), Border.INSIDE);
        WsaTheme.text(vg, "Color", x + 40f, y + 21f, TEXT, 240, 11.5f, true, Alignment.LEFT_MIDDLE);
        WsaTheme.text(vg, WsaBridge.display(colorSetting), x + w - 14f, y + 21f, ACCENT, 235, 10f, true,
                Alignment.RIGHT_MIDDLE);
        String[] names = {"R", "G", "B"};
        Color[] tones = {DANGER, OK, ACCENT};
        for (int i = 0; i < 3; i++) {
            float ry = y + 40f + i * 28f;
            WsaTheme.text(vg, names[i], x + 14f, ry + 10f, i == draggingColorComponent ? TEXT : MUTED,
                    230, 10.5f, true, Alignment.LEFT_MIDDLE);
            float barX = x + 34f;
            float barW = w - 48f;
            float ratio = WsaBridge.colorComponent(colorSetting, i);
            vg.roundedRectangle(barX, ry + 6f, barW, 8f, 4f, Theme.track());
            vg.roundedRectangle(barX, ry + 6f, Math.max(8f, barW * ratio), 8f, 4f, tones[i]);
            float kx = barX + barW * ratio;
            vg.circle(kx, ry + 10f, 5.4f, Theme.panel(255));
            vg.circle(kx, ry + 10f, 3.4f, tones[i]);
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
        GuiKit.card(vg, lx, ly, leftW, lh, 14f, Theme.input(), 185, 185);
        WsaTheme.label(vg, onlineTab ? "ONLINE LIBRARY" : "LOCAL CONFIGS", lx + 16f, ly + 14f, ACCENT, 225);
        boolean hasFeedback = !configFeedback.isBlank();
        String modeText = hasFeedback ? configFeedback : (onlineTab ? "Cloud presets" : "Saved on this PC");
        float labelBlockW = vg.textWidth(onlineTab ? "ONLINE LIBRARY" : "LOCAL CONFIGS",
                NVGFonts.INTER_SEMIBOLD.getIdentifier(), 10f) + 28f;
        WsaTheme.text(vg, GuiKit.fit(vg, modeText, NVGFonts.INTER.getIdentifier(), 9.2f,
                        Math.max(60f, leftW - labelBlockW - 24f)),
                lx + leftW - 14f, ly + 16f, hasFeedback ? ACCENT : MUTED, hasFeedback ? 225 : 185,
                9.2f, false, Alignment.RIGHT_MIDDLE);

        float segY = ly + 34f;
        float segW = (leftW - 24f - 6f) / 2f;
        for (int i = 0; i < 2; i++) {
            boolean online = i == 1;
            boolean active = online == onlineTab;
            float sx = lx + 12f + i * (segW + 6f);
            boolean hover = contains(sx, segY, segW, 28f, lastMouseX, lastMouseY);
            vg.roundedRectangle(sx, segY, segW, 28f, 14f,
                    active ? Theme.rowHover(242) : (hover ? Theme.row(170) : Theme.input(130)));
            vg.roundedRectangleBorder(sx, segY, segW, 28f, 14f, 1f,
                    active ? Theme.accent(145) : Theme.line(140), Border.INSIDE);
            GuiKit.icon(vg, online ? MaterialIcon.PUBLIC : MaterialIcon.FILE_OPEN,
                    sx + segW / 2f - (online ? 24f : 26f), segY + 14f, 11f,
                    active ? ACCENT : MUTED, active ? 235 : 180, Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, online ? "Online" : "Local", sx + segW / 2f + 6f, segY + 14f,
                    active ? TEXT : MUTED, active ? 240 : 210, 10f, active, Alignment.CENTER_MIDDLE);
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
                            vg.roundedRectangle(rx, rowY, rw, rowH, 10f, Theme.rowHover(242));
                            vg.roundedRectangleBorder(rx, rowY, rw, rowH, 10f, 1.5f, Theme.accent(170), Border.INSIDE);
                        } else if (current) {
                            vg.roundedRectangle(rx, rowY, rw, rowH, 10f, Theme.rowHover(205));
                        } else if (hover) {
                            vg.roundedRectangle(rx, rowY, rw, rowH, 10f, Theme.row(170));
                        }
                        GuiKit.icon(vg, MaterialIcon.FILE_OPEN, rx + 18f, rowY + rowH / 2f, 12f,
                                current ? ACCENT : MUTED, current ? 235 : 185, Alignment.CENTER_MIDDLE);
                        String shown = GuiKit.fit(vg, name, NVGFonts.INTER_MEDIUM.getIdentifier(), 11.5f,
                                Math.max(60f, rw - 112f));
                        WsaTheme.text(vg, shown, rx + 34f, rowY + rowH / 2f,
                                current ? TEXT : Theme.text(225), 235, 11.5f, current, Alignment.LEFT_MIDDLE);
                        String right = current ? "CURRENT" : "LOAD";
                        WsaTheme.text(vg, right, rx + rw - 12f, rowY + rowH / 2f,
                                current ? ACCENT : (hover ? TEXT : MUTED), current ? 230 : 200,
                                8.5f, true, Alignment.RIGHT_MIDDLE);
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
                            vg.roundedRectangle(rx, rowY, rw, rowH, 10f, Theme.rowHover(242));
                            vg.roundedRectangleBorder(rx, rowY, rw, rowH, 10f, 1.5f, Theme.accent(170), Border.INSIDE);
                        } else if (hover) {
                            vg.roundedRectangle(rx, rowY, rw, rowH, 10f, Theme.row(170));
                        }
                        GuiKit.icon(vg, MaterialIcon.PUBLIC, rx + 18f, rowY + rowH / 2f, 12f,
                                selected ? ACCENT : MUTED, selected ? 235 : 185, Alignment.CENTER_MIDDLE);
                        String shown = GuiKit.fit(vg, name, NVGFonts.INTER_MEDIUM.getIdentifier(), 11.5f,
                                Math.max(60f, rw - 132f));
                        WsaTheme.text(vg, shown, rx + 34f, rowY + rowH / 2f, TEXT, 232, 11.5f,
                                selected, Alignment.LEFT_MIDDLE);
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
                        WsaTheme.text(vg, GuiKit.fit(vg, right, NVGFonts.INTER.getIdentifier(), 8.8f, 96f),
                                rx + rw - 12f, rowY + rowH / 2f, MUTED, 205, 8.8f, true,
                                Alignment.RIGHT_MIDDLE);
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
            vg.roundedRectangle(lx + leftW - 6f, listTop + 2f, 3f, trackH, 1.5f, Theme.line(140));
            vg.roundedRectangle(lx + leftW - 6f, thumbY, 3f, thumbH, 1.5f, Theme.muted(165));
        }

        if (wide) {
            float rx = lx + leftW + gap;
            float rw = contentX + contentW - rx;
            float ry = ly;
            float rh = lh;
            GuiKit.card(vg, rx, ry, rw, rh, 14f, Theme.input(), 175, 185);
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
                WsaTheme.text(vg, GuiKit.fit(vg, configFeedback, NVGFonts.INTER.getIdentifier(), 9.5f, w),
                        x, y + h - 50f, ACCENT, 220, 9.5f, false, Alignment.LEFT_MIDDLE);
            }
            drawConfigButton(vg, x, y + h - 32f, w, 32f, "Refresh online list", true, "REFRESH_ONLINE", configHits);
            return;
        }
        WsaTheme.label(vg, "CONFIG NAME", x, y, MUTED, 205);
        float fy = y + 14f;
        textField(vg, x, fy, w, 32f, configName, "new config name", editingConfigName, "EDIT_NAME", configHits);
        float hintY = fy + 42f;
        String msg = configFeedback.isEmpty() ? "Give this preset a name, then save your workspace." : configFeedback;
        WsaTheme.text(vg, GuiKit.fit(vg, msg, NVGFonts.INTER.getIdentifier(), 9.5f, w), x, hintY,
                configFeedback.isEmpty() ? MUTED : ACCENT, 205, 9.5f, false, Alignment.LEFT_MIDDLE);
        float by = y + h - 32f;
        float infoY = hintY + 18f;
        float infoH = by - infoY - 14f;
        if (infoH > 54f) {
            vg.roundedRectangle(x, infoY, w, infoH, 11f, Theme.row(125));
            vg.roundedRectangleBorder(x, infoY, w, infoH, 11f, 1f, Theme.line(145), Border.INSIDE);
            GuiKit.icon(vg, MaterialIcon.TUNE, x + 20f, infoY + 22f, 14f, ACCENT, 215, Alignment.CENTER_MIDDLE);
            WsaTheme.label(vg, "WORKSPACE", x + 36f, infoY + 13f, MUTED, 195);
            String activeName = Client.configManager.configCurrent;
            if (activeName == null || activeName.isBlank()) activeName = "default";
            WsaTheme.text(vg, GuiKit.fit(vg, activeName, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 12f, w - 52f),
                    x + 36f, infoY + 29f, TEXT, 235, 12f, true, Alignment.LEFT_MIDDLE);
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
            vg.roundedRectangle(x, y, w, h, h / 2f, hover ? ACCENT : Theme.accent(210));
            vg.roundedRectangleBorder(x, y, w, h, h / 2f, 1f, ACCENT, Border.INSIDE);
        } else {
            vg.roundedRectangle(x, y, w, h, h / 2f, hover ? Theme.rowHover(235) : Theme.row(195));
            vg.roundedRectangleBorder(x, y, w, h, h / 2f, 1f, hover ? Theme.line(235) : Theme.line(185), Border.INSIDE);
        }
        WsaTheme.text(vg, GuiKit.fit(vg, label, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 10f, w - 18f),
                x + w / 2f, y + h / 2f, primary ? Theme.onAccent() : TEXT, 238, 10f, true,
                Alignment.CENTER_MIDDLE);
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
        GuiKit.card(vg, x, y, listW, h, 14f, Theme.input(), 185, 185);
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
                    if (hover) vg.roundedRectangle(x + 11f, rowY, listW - 22f, rh, 10f, Theme.row(150));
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
                        GuiKit.pillTrack(vg, sx, syc, swW, swH, on ? 1f : 0f, 245);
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
                        vg.roundedRectangle(innerX, barY, barW, 5f, 2.5f, Theme.track());
                        if (ratio > 0.001f) {
                            vg.roundedRectangle(innerX, barY, Math.max(5f, barW * ratio), 5f, 2.5f, ACCENT);
                        }
                        float kx = innerX + barW * ratio;
                        vg.circle(kx, barY + 2.5f, 5.4f, Theme.panel(255));
                        vg.circle(kx, barY + 2.5f, 3.6f, ACCENT);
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
            vg.roundedRectangle(x + listW - 6f, trackY, 3f, trackH, 1.5f, Theme.line(140));
            vg.roundedRectangle(x + listW - 6f, thumbY, 3f, thumbH, 1.5f, Theme.muted(165));
        }

        if (wide) {
            float ix = x + listW + gap;
            float iw = contentX + contentW - ix;
            GuiKit.card(vg, ix, y, iw, h, 14f, Theme.input(), 172, 185);
            WsaTheme.label(vg, "HUD OVERVIEW", ix + 16f, y + 14f, ACCENT, 225);
            GuiKit.hairline(vg, ix + 14f, ix + iw - 14f, y + 38f, 155);
            boolean primary = Hud.isPrimary();
            float cy = y + 52f;
            vg.roundedRectangle(ix + 14f, cy, iw - 28f, 58f, 11f, Theme.row(150));
            vg.roundedRectangleBorder(ix + 14f, cy, iw - 28f, 58f, 11f, 1f,
                    primary ? Theme.accent(130) : Theme.line(150), Border.INSIDE);
            GuiKit.icon(vg, MaterialIcon.CORDS, ix + 34f, cy + 29f, 19f, primary ? ACCENT : MUTED,
                    primary ? 235 : 175, Alignment.CENTER_MIDDLE);
            WsaTheme.label(vg, "HUD ENGINE", ix + 54f, cy + 12f, MUTED, 195);
            WsaTheme.text(vg, primary ? "Enabled" : "Disabled", ix + 54f, cy + 28f,
                    primary ? OK : MUTED, 235, 13f, true, Alignment.LEFT_TOP);
            float tx = ix + iw - 26f;
            GuiKit.pillTrack(vg, tx - 38f, cy + 21f, 38f, 20f, primary ? 1f : 0f, 245);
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
            GuiKit.card(vg, lx, ly, leftW, lh, 14f, Theme.input(), 185, 185);
            WsaTheme.label(vg, "SERVER PROFILES", lx + 16f, ly + 14f, ACCENT, 225);
            float swW = 38f;
            float swH = 20f;
            float sx = lx + leftW - 16f - swW;
            float sy = ly + 12f;
            GuiKit.pillTrack(vg, sx, sy, swW, swH, enabled ? 1f : 0f, 245);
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
                WsaTheme.text(vg, GuiKit.fit(vg, profileFeedback, NVGFonts.INTER.getIdentifier(), 9.5f, leftW - 32f),
                        lx + 16f, cy, ACCENT, 220, 9.5f, false, Alignment.LEFT_MIDDLE);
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
            GuiKit.card(vg, rx, ly, rw, lh, 14f, Theme.input(), 172, 185);
            WsaTheme.label(vg, "PROFILE LIST", rx + 16f, ly + 14f, ACCENT, 225);
            String hostNow = ServerProfiles.currentHost();
            WsaTheme.text(vg, GuiKit.fit(vg, ServerProfiles.all().size() + " profiles"
                            + (hostNow.isEmpty() ? "" : " · current: " + hostNow),
                            NVGFonts.INTER.getIdentifier(), 9f, rw - 150f),
                    rx + rw - 16f, ly + 15f, MUTED, 190, 9f, false, Alignment.RIGHT_MIDDLE);
            renderProfileList(vg, rx, ly, rw, lh, ly + 48f);
        } else {
            GuiKit.card(vg, lx, ly, leftW, lh, 14f, Theme.input(), 185, 185);
            WsaTheme.label(vg, "SERVER PROFILES", lx + 16f, ly + 14f, ACCENT, 225);
            float swW = 38f;
            float swH = 20f;
            float sx = lx + leftW - 16f - swW;
            float sy = ly + 12f;
            if (!profileFeedback.isEmpty()) {
                WsaTheme.text(vg, GuiKit.fit(vg, profileFeedback, NVGFonts.INTER.getIdentifier(), 9f,
                                Math.max(40f, sx - (lx + 120f) - 10f)),
                        sx - 10f, ly + 15f, ACCENT, 220, 9f, false, Alignment.RIGHT_MIDDLE);
            }
            GuiKit.pillTrack(vg, sx, sy, swW, swH, enabled ? 1f : 0f, 245);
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
                vg.roundedRectangle(x + 10f, cy[0], w - 20f, 38f, 10f,
                        hover ? Theme.rowHover(235) : Theme.row(180));
                vg.roundedRectangleBorder(x + 10f, cy[0], w - 20f, 38f, 10f, 1f,
                        hover ? Theme.line(220) : Theme.line(150), Border.INSIDE);
                GuiKit.icon(vg, MaterialIcon.PUBLIC, x + 26f, cy[0] + 19f, 12f, ACCENT, 215,
                        Alignment.CENTER_MIDDLE);
                String left = GuiKit.fit(vg, p.pattern, NVGFonts.INTER_MEDIUM.getIdentifier(), 10.5f, w - 160f);
                WsaTheme.text(vg, left, x + 40f, cy[0] + 19f, TEXT, 235, 10.5f, true, Alignment.LEFT_MIDDLE);
                String cfg = GuiKit.fit(vg, p.config, NVGFonts.INTER_MEDIUM.getIdentifier(), 9.5f, 96f);
                float cfgW = Math.max(44f, vg.textWidth(cfg, NVGFonts.INTER_MEDIUM.getIdentifier(), 9.5f) + 16f);
                float cfgX = x + w - 48f - cfgW;
                vg.roundedRectangle(cfgX, cy[0] + 10f, cfgW, 18f, 9f, Theme.accent(36));
                vg.roundedRectangleBorder(cfgX, cy[0] + 10f, cfgW, 18f, 9f, 1f, Theme.accent(120), Border.INSIDE);
                WsaTheme.text(vg, cfg, cfgX + cfgW / 2f, cy[0] + 19f, ACCENT, 230, 8.8f, true,
                        Alignment.CENTER_MIDDLE);
                float dx = x + w - 38f;
                boolean dh = contains(dx, cy[0] + 7f, 24f, 24f, lastMouseX, lastMouseY);
                if (dh) vg.roundedRectangle(dx, cy[0] + 7f, 24f, 24f, 8f, Theme.rowHover(235));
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
            vg.roundedRectangle(x + w - 6f, trackY, 3f, trackH, 1.5f, Theme.line(140));
            vg.roundedRectangle(x + w - 6f, thumbY, 3f, thumbH, 1.5f, Theme.muted(165));
        }
    }

    private float textField(NVGU vg, float x, float y, float w, float h, String value,
                            String placeholder, boolean focused, String hitId, List<RectHit> hits) {
        vg.roundedRectangle(x, y, w, h, 10f, Theme.input(focused ? 240 : 205));
        vg.roundedRectangleBorder(x, y, w, h, 10f, 1f, focused ? ACCENT : Theme.line(175), Border.INSIDE);
        String shown = value.isEmpty() ? placeholder : value + (focused ? "_" : "");
        WsaTheme.text(vg, GuiKit.fit(vg, shown, NVGFonts.INTER.getIdentifier(), 10.8f, w - 22f),
                x + 11f, y + h / 2f, value.isEmpty() ? MUTED : TEXT, 230, 10.8f, false,
                Alignment.LEFT_MIDDLE);
        if (hitId != null && hits != null) hits.add(new RectHit(x, y, w, h, hitId));
        return y + h;
    }

    private void pillAction(NVGU vg, float x, float y, float w, float h, String label, boolean primary,
                            String hitId, List<RectHit> hits) {
        boolean hover = contains(x, y, w, h, lastMouseX, lastMouseY);
        if (primary) {
            vg.roundedRectangle(x, y, w, h, h / 2f, hover ? ACCENT : Theme.accent(210));
            vg.roundedRectangleBorder(x, y, w, h, h / 2f, 1f, ACCENT, Border.INSIDE);
        } else {
            vg.roundedRectangle(x, y, w, h, h / 2f, hover ? Theme.rowHover(235) : Theme.row(190));
            vg.roundedRectangleBorder(x, y, w, h, h / 2f, 1f, hover ? Theme.line(230) : Theme.line(180), Border.INSIDE);
        }
        WsaTheme.text(vg, GuiKit.fit(vg, label, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 9.8f, w - 16f),
                x + w / 2f, y + h / 2f, primary ? Theme.onAccent() : TEXT, 235, 9.8f, true,
                Alignment.CENTER_MIDDLE);
        if (hits != null && hitId != null) hits.add(new RectHit(x, y, w, h, hitId));
    }

    private void renderMusic(NVGU vg) {
        musicHits.clear();
        boolean wide = contentW >= 560f;
        float gap = 12f;
        if (wide) {
            float nowW = Math.clamp(contentW * 0.40f, 258f, 372f);
            renderMusicNow(vg, contentX, contentY, nowW, contentH);
            renderMusicLibrary(vg, contentX + nowW + gap, contentY,
                    contentW - nowW - gap, contentH);
        } else {
            float nowH = Math.max(168f, Math.min(contentH * 0.58f, 248f));
            renderMusicNow(vg, contentX, contentY, contentW, nowH);
            renderMusicLibrary(vg, contentX, contentY + nowH + gap, contentW,
                    Math.max(72f, contentH - nowH - gap));
        }
    }

    private void renderMusicNow(NVGU vg, float x, float y, float w, float h) {
        GuiKit.card(vg, x, y, w, h, 14f, Theme.input(), 185, 185);
        WsaTheme.label(vg, "NOW PLAYING", x + 16f, y + 14f, ACCENT, 225);
        MusicPlayer.Track track = MusicPlayer.current();
        boolean playing = MusicPlayer.isPlaying();
        WsaTheme.text(vg, track == null ? "IDLE" : (playing ? "PLAYING" : "PAUSED"),
                x + w - 16f, y + 17f, playing ? OK : MUTED, 210, 8.8f, true,
                Alignment.RIGHT_MIDDLE);
        GuiKit.hairline(vg, x + 14f, x + w - 14f, y + 38f, 155);

        float bottom = y + h;
        float progressY = bottom - 110f;
        float controlsCy = bottom - 62f;
        float volumeCy = bottom - 26f;

        float topArea = y + 48f;
        float artSize = Math.clamp(progressY - topArea - 18f, 36f, 64f);
        float artX = x + 18f;
        float artY = topArea + Math.max(0f, (progressY - 14f - topArea - artSize) * 0.35f);
        vg.roundedRectangle(artX, artY, artSize, artSize, 14f, Theme.row(205));
        vg.roundedRectangleBorder(artX, artY, artSize, artSize, 14f, 1f, Theme.line(180), Border.INSIDE);
        if (track != null) {
            GuiKit.wash(vg, artX, artY, artSize, artSize, 14f, 14f, 14f, 14f, ACCENT, 48, 10);
        }
        GuiKit.icon(vg, track != null && playing ? MaterialIcon.GRAPHIC_EQ : MaterialIcon.MUSIC_NOTE,
                artX + artSize / 2f, artY + artSize / 2f, artSize * 0.42f,
                track == null ? MUTED : ACCENT, 235, Alignment.CENTER_MIDDLE);

        float tx = artX + artSize + 14f;
        float tw = Math.max(40f, x + w - 18f - tx);
        WsaTheme.text(vg, GuiKit.fit(vg, track == null ? "No track selected" : track.displayName(),
                        NVGFonts.INTER_SEMIBOLD.getIdentifier(), 12.5f, tw),
                tx, artY + 10f, track == null ? MUTED : TEXT, 245, 12.5f, true,
                Alignment.LEFT_MIDDLE);
        String sub = track == null
                ? "Import a file from your library"
                : track.format() + "  ·  " + formatTime(track.durationMs()) + "  ·  "
                        + (MusicPlayer.currentIndex() + 1) + "/" + MusicPlayer.tracks().size();
        WsaTheme.text(vg, GuiKit.fit(vg, sub, NVGFonts.INTER.getIdentifier(), 9.4f, tw),
                tx, artY + 28f, MUTED, 210, 9.4f, false, Alignment.LEFT_MIDDLE);
        if (track != null) {
            String mode = MusicPlayer.repeatMode() == MusicPlayer.Repeat.OFF
                    ? (MusicPlayer.shuffle() ? "Shuffle" : "Library llwvm/music")
                    : "Repeat " + MusicPlayer.repeatMode().name().toLowerCase(Locale.ROOT);
            WsaTheme.text(vg, GuiKit.fit(vg, mode, NVGFonts.INTER.getIdentifier(), 8.8f, tw),
                    tx, artY + 43f, MUTED, 165, 8.8f, false, Alignment.LEFT_MIDDLE);
        }

        float sx = x + 18f;
        float sw = Math.max(20f, w - 36f);
        long duration = track == null ? 0L : track.durationMs();
        float ratio;
        if (draggingMusicSeek && musicPendingSeek >= 0f) {
            ratio = musicPendingSeek;
        } else {
            ratio = duration > 0L ? (float) MusicPlayer.positionMs() / (float) duration : 0f;
        }
        ratio = Math.clamp(ratio, 0f, 1f);
        musicSeekX = sx;
        musicSeekW = sw;
        boolean seekHover = contains(sx - 4f, progressY - 9f, sw + 8f, 28f, lastMouseX, lastMouseY);
        vg.roundedRectangle(sx, progressY, sw, 5f, 2.5f, Theme.track());
        if (ratio > 0f) {
            vg.roundedRectangle(sx, progressY, Math.max(5f, sw * ratio), 5f, 2.5f, ACCENT);
        }
        float knobR = seekHover || draggingMusicSeek ? 6.2f : 5.2f;
        vg.circle(sx + sw * ratio, progressY + 2.5f, knobR, Theme.panel(255));
        vg.circle(sx + sw * ratio, progressY + 2.5f, knobR - 1.8f, ACCENT);
        musicHits.add(new RectHit(sx - 4f, progressY - 9f, sw + 8f, 28f, "SEEK"));
        long shownPos = draggingMusicSeek && musicPendingSeek >= 0f
                ? Math.round(duration * musicPendingSeek) : MusicPlayer.positionMs();
        WsaTheme.text(vg, formatTime(shownPos), sx, progressY + 17f, MUTED, 205, 9f, true,
                Alignment.LEFT_MIDDLE);
        WsaTheme.text(vg, formatTime(duration), sx + sw, progressY + 17f, MUTED, 205, 9f, true,
                Alignment.RIGHT_MIDDLE);

        float ccx = x + w / 2f;
        boolean noTracks = MusicPlayer.tracks().isEmpty();
        musicCircleButton(vg, x + 32f, controlsCy, 28f, MaterialIcon.SHUFFLE,
                false, MusicPlayer.shuffle(), "SHUFFLE", noTracks);
        musicCircleButton(vg, ccx - 58f, controlsCy, 34f, MaterialIcon.SKIP_PREVIOUS,
                false, false, "PREV", noTracks);
        musicCircleButton(vg, ccx, controlsCy, 44f, playing ? MaterialIcon.PAUSE : MaterialIcon.PLAY_ARROW,
                true, false, "PLAY", noTracks);
        musicCircleButton(vg, ccx + 58f, controlsCy, 34f, MaterialIcon.SKIP_NEXT,
                false, false, "NEXT", noTracks);
        String repeatGlyph = MusicPlayer.repeatMode() == MusicPlayer.Repeat.ONE
                ? MaterialIcon.REPEAT_ONE : MaterialIcon.REPEAT;
        musicCircleButton(vg, x + w - 32f, controlsCy, 28f, repeatGlyph,
                false, MusicPlayer.repeatMode() != MusicPlayer.Repeat.OFF, "REPEAT", noTracks);

        float vx = x + 42f;
        float vw = Math.max(16f, w - 92f);
        float vol = MusicPlayer.volume();
        musicVolumeX = vx;
        musicVolumeW = vw;
        boolean volHover = contains(vx - 4f, volumeCy - 10f, vw + 8f, 26f, lastMouseX, lastMouseY);
        GuiKit.icon(vg, vol <= 0.001f ? MaterialIcon.VOLUME_OFF : MaterialIcon.VOLUME_UP,
                x + 24f, volumeCy, 14f, volHover || draggingMusicVolume ? TEXT : MUTED, 220,
                Alignment.CENTER_MIDDLE);
        vg.roundedRectangle(vx, volumeCy - 2.5f, vw, 5f, 2.5f, Theme.track());
        if (vol > 0f) {
            vg.roundedRectangle(vx, volumeCy - 2.5f, Math.max(5f, vw * vol), 5f, 2.5f, ACCENT);
        }
        float volKnobR = volHover || draggingMusicVolume ? 6.2f : 5.2f;
        vg.circle(vx + vw * vol, volumeCy, volKnobR, Theme.panel(255));
        vg.circle(vx + vw * vol, volumeCy, volKnobR - 1.8f, ACCENT);
        WsaTheme.text(vg, Math.round(vol * 100f) + "%", x + w - 18f, volumeCy, MUTED, 200, 9f,
                true, Alignment.RIGHT_MIDDLE);
        musicHits.add(new RectHit(vx - 4f, volumeCy - 10f, vw + 8f, 26f, "VOLUME"));
    }

    private void musicCircleButton(NVGU vg, float cx, float cy, float size, String glyph,
                                   boolean primary, boolean active, String id, boolean disabled) {
        boolean hover = !disabled && contains(cx - size / 2f, cy - size / 2f, size, size,
                lastMouseX, lastMouseY);
        if (primary) {
            Color fill = disabled ? Theme.row(180) : (hover ? Theme.accentBright() : ACCENT);
            vg.circle(cx, cy, size / 2f, fill);
            vg.circleBorder(cx, cy, size / 2f, 1f,
                    GuiKit.a(disabled ? Theme.line() : Color.WHITE, disabled ? 120 : 90));
        } else {
            Color fill = disabled ? Theme.row(140) : (active ? ACCENT
                    : (hover ? Theme.rowHover(235) : Theme.row(190)));
            vg.circle(cx, cy, size / 2f, fill);
            vg.circleBorder(cx, cy, size / 2f, 1f,
                    active && !disabled ? ACCENT : Theme.line(hover ? 225 : 175));
        }
        Color glyphColor = primary || active
                ? (disabled ? MUTED : Theme.onAccent())
                : (disabled ? MUTED : (hover ? TEXT : MUTED));
        GuiKit.icon(vg, glyph, cx, cy, size * 0.5f, glyphColor, disabled ? 130 : 245,
                Alignment.CENTER_MIDDLE);
        musicHits.add(new RectHit(cx - size / 2f, cy - size / 2f, size, size, id));
    }

    private void renderMusicLibrary(NVGU vg, float x, float y, float w, float h) {
        GuiKit.card(vg, x, y, w, h, 14f, Theme.input(), 170, 185);
        WsaTheme.label(vg, "LIBRARY", x + 16f, y + 14f, ACCENT, 225);
        List<MusicPlayer.Track> tracks = MusicPlayer.tracks();
        float btnH = 24f;
        float importW = 78f;
        float rescanW = 30f;
        float bx = x + w - 16f - importW;
        boolean importHover = contains(bx, y + 8f, importW, btnH, lastMouseX, lastMouseY);
        vg.roundedRectangle(bx, y + 8f, importW, btnH, btnH / 2f,
                importHover ? Theme.accentBright() : ACCENT);
        vg.roundedRectangleBorder(bx, y + 8f, importW, btnH, btnH / 2f, 1f, ACCENT, Border.INSIDE);
        GuiKit.icon(vg, MaterialIcon.FOLDER_OPEN, bx + 17f, y + 8f + btnH / 2f, 12f,
                Theme.onAccent(), 235, Alignment.CENTER_MIDDLE);
        WsaTheme.text(vg, "Import", bx + 28f, y + 8f + btnH / 2f, Theme.onAccent(), 240, 9.2f,
                true, Alignment.LEFT_MIDDLE);
        musicHits.add(new RectHit(bx, y + 8f, importW, btnH, "IMPORT"));

        float rx = bx - 6f - rescanW;
        boolean rescanHover = contains(rx, y + 8f, rescanW, btnH, lastMouseX, lastMouseY);
        vg.roundedRectangle(rx, y + 8f, rescanW, btnH, btnH / 2f,
                rescanHover ? Theme.rowHover(235) : Theme.row(190));
        vg.roundedRectangleBorder(rx, y + 8f, rescanW, btnH, btnH / 2f, 1f,
                rescanHover ? Theme.line(230) : Theme.line(175), Border.INSIDE);
        GuiKit.icon(vg, MaterialIcon.RELOAD, rx + rescanW / 2f, y + 8f + btnH / 2f, 12f,
                rescanHover ? TEXT : MUTED, 230, Alignment.CENTER_MIDDLE);
        musicHits.add(new RectHit(rx, y + 8f, rescanW, btnH, "RESCAN"));

        if (w >= 280f) {
            String count = tracks.size() + (tracks.size() == 1 ? " TRACK" : " TRACKS");
            WsaTheme.text(vg, count, rx - 8f, y + 20f, MUTED, 195, 8.8f, true,
                    Alignment.RIGHT_MIDDLE);
        }
        GuiKit.hairline(vg, x + 14f, x + w - 14f, y + 38f, 155);

        String error = MusicPlayer.errorMessage();
        String note = !error.isBlank() ? error : musicFeedback;
        float footerH = note.isBlank() ? 8f : 24f;
        musicListX = x;
        musicListY = y + 46f;
        musicListW = w;
        musicListH = Math.max(20f, h - 46f - footerH - 4f);
        float rowH = 42f;
        float contentH = tracks.size() * rowH + 2f;
        musicMaxScroll = Math.max(0f, contentH - musicListH);
        musicScroll = Math.clamp(musicScroll, 0f, musicMaxScroll);
        int currentIndex = MusicPlayer.currentIndex();
        final float[] ryv = { musicListY - musicScroll };
        List<RectHit> raw = new ArrayList<>();
        final float viewTop = musicListY;
        final float viewBottom = musicListY + musicListH;
        vg.scissor(x + 2f, musicListY, w - 4f, musicListH, () -> {
            float ry = ryv[0];
            for (int i = 0; i < tracks.size(); i++) {
                if (ry + rowH > viewTop - 2f && ry < viewBottom + 2f) {
                    renderMusicRow(vg, x + 10f, ry, w - 20f, rowH, i, tracks.get(i),
                            i == currentIndex, raw);
                }
                ry += rowH;
            }
            if (tracks.isEmpty()) {
                float mid = viewTop + musicListH * 0.5f;
                GuiKit.icon(vg, MaterialIcon.QUEUE_MUSIC, x + w / 2f, mid - 28f, 28f,
                        MUTED, 170, Alignment.CENTER_MIDDLE);
                WsaTheme.text(vg, "Your library is empty", x + w / 2f, mid, TEXT, 220, 11f,
                        true, Alignment.CENTER_MIDDLE);
                WsaTheme.text(vg, GuiKit.fit(vg, "Import MP3 or WAV files, or drop them on the window",
                                NVGFonts.INTER.getIdentifier(), 9.2f, w - 32f),
                        x + w / 2f, mid + 17f, MUTED, 195, 9.2f, false,
                        Alignment.CENTER_MIDDLE);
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
            vg.roundedRectangle(trackX, trackY, 3f, trackH, 1.5f, Theme.line(140));
            vg.roundedRectangle(trackX, thumbY, 3f, thumbH, 1.5f, Theme.muted(165));
        }
        if (!note.isBlank()) {
            WsaTheme.text(vg, GuiKit.fit(vg, note, NVGFonts.INTER.getIdentifier(), 9f, w - 32f),
                    x + 16f, y + h - 15f, error.isBlank() ? MUTED : DANGER, 210, 9f, false,
                    Alignment.LEFT_MIDDLE);
        }
    }

    private void renderMusicRow(NVGU vg, float x, float y, float w, float h, int index,
                                MusicPlayer.Track track, boolean current, List<RectHit> raw) {
        boolean playing = current && MusicPlayer.isPlaying();
        boolean hover = contains(x, y + 2f, w, h - 4f, lastMouseX, lastMouseY);
        if (current) {
            if (GuiKit.glass()) {
                GuiKit.wash(vg, x, y + 2f, w, h - 4f, 10f, 10f, 10f, 10f, ACCENT, 62, 24);
            } else {
                vg.roundedRectangle(x, y + 2f, w, h - 4f, 10f, Theme.rowHover(235));
            }
        } else if (hover) {
            vg.roundedRectangle(x, y + 2f, w, h - 4f, 10f, Theme.row(185));
        }
        if (current || hover) {
            vg.roundedRectangleBorder(x, y + 2f, w, h - 4f, 10f, 1f,
                    current ? GuiKit.a(ACCENT, 150) : Theme.line(190), Border.INSIDE);
        }
        float cx = x + 24f;
        float cy = y + h / 2f;
        vg.roundedRectangle(cx - 12f, cy - 12f, 24f, 24f, 8f,
                current ? GuiKit.a(ACCENT, 70) : Theme.row(170));
        GuiKit.icon(vg, playing ? MaterialIcon.GRAPHIC_EQ : MaterialIcon.MUSIC_NOTE,
                cx, cy, 13f, current ? ACCENT : MUTED, 235, Alignment.CENTER_MIDDLE);
        WsaTheme.text(vg, GuiKit.fit(vg, track.displayName(), NVGFonts.INTER_MEDIUM.getIdentifier(),
                        10.8f, Math.max(30f, w - 150f)),
                x + 44f, cy - 6f, hover || current ? TEXT : Theme.text(), 235, 10.8f, current,
                Alignment.LEFT_MIDDLE);
        WsaTheme.text(vg, track.format() + "  ·  " + formatTime(track.durationMs()),
                x + 44f, cy + 9f, MUTED, 185, 8.8f, false, Alignment.LEFT_MIDDLE);
        if (current) {
            GuiKit.icon(vg, playing ? MaterialIcon.PAUSE : MaterialIcon.PLAY_ARROW,
                    x + w - 48f, cy, 13f, ACCENT, 230, Alignment.CENTER_MIDDLE);
        }
        WsaTheme.text(vg, formatTime(track.durationMs()), x + w - 16f, cy, MUTED, 185, 9f, true,
                Alignment.RIGHT_MIDDLE);
        raw.add(new RectHit(x, y, w, h, "TRACK:" + index));
    }

    private void openMusicBrowser() {
        Path home = Path.of(System.getProperty("user.home", ".")).toAbsolutePath();
        Path start = firstExistingDir(home.resolve("Music"), home.resolve("Müzik"),
                home.resolve("Downloads"), home.resolve("İndirilenler"), home, Path.of("/"));
        musicBrowserOpen = true;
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
        vg.rectangle(0f, 0f, guiW, guiH, new Color(8, 9, 10, 155));
        float mw = Math.min(guiW - 40f, 700f);
        float mh = Math.min(guiH - 48f, 500f);
        float mx = (guiW - mw) * 0.5f;
        float my = (guiH - mh) * 0.5f;
        if (GuiKit.glass()) {
            vg.beginEffectBatch();
            WsaTheme.renderPanelEffects(vg, mx, my, mw, mh, 16f, 0.92f);
            vg.flushEffectBatch();
        }
        vg.roundedRectangle(mx, my, mw, mh, 16f, Theme.panel(GuiKit.glass() ? 238 : 255));
        vg.roundedRectangleBorder(mx, my, mw, mh, 16f, 1f, Theme.line(210), Border.INSIDE);
        WsaTheme.label(vg, "IMPORT MUSIC", mx + 18f, my + 14f, ACCENT, 235);
        float closeX = mx + mw - 34f;
        float closeY = my + 8f;
        boolean closeHover = contains(closeX, closeY, 24f, 24f, lastMouseX, lastMouseY);
        vg.roundedRectangle(closeX, closeY, 24f, 24f, 8f,
                closeHover ? Theme.rowHover(235) : Theme.row(170));
        GuiKit.icon(vg, MaterialIcon.CLOSE, closeX + 12f, closeY + 12f, 13f,
                closeHover ? TEXT : MUTED, 230, Alignment.CENTER_MIDDLE);
        musicBrowserHits.add(new RectHit(closeX, closeY, 24f, 24f, "CLOSE"));

        String pathText = musicBrowserDir == null ? "" : musicBrowserDir.toString();
        WsaTheme.text(vg, fitTail(vg, pathText, NVGFonts.INTER.getIdentifier(), 10f, mw - 36f),
                mx + 18f, my + 40f, MUTED, 220, 10f, false, Alignment.LEFT_MIDDLE);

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
            vg.roundedRectangle(qx, qy, qw, 24f, 12f,
                    hover ? Theme.rowHover(235) : Theme.row(180));
            vg.roundedRectangleBorder(qx, qy, qw, 24f, 12f, 1f,
                    hover ? Theme.line(225) : Theme.line(170), Border.INSIDE);
            WsaTheme.text(vg, quickLabels.get(i), qx + qw / 2f, qy + 12f,
                    hover ? TEXT : MUTED, 230, 8.6f, true, Alignment.CENTER_MIDDLE);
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
            vg.roundedRectangle(trackX, trackY, 3f, trackH, 1.5f, Theme.line(150));
            vg.roundedRectangle(trackX, thumbY, 3f, thumbH, 1.5f, Theme.accent(190));
        }
        pillAction(vg, mx + mw - 108f, my + mh - 40f, 94f, 28f, "Cancel", false, "CLOSE",
                musicBrowserHits);
        WsaTheme.text(vg, GuiKit.fit(vg, "Folders open on click  ·  MP3 / WAV files import into llwvm/music",
                        NVGFonts.INTER.getIdentifier(), 9f, mw - 140f),
                mx + 18f, my + mh - 26f, MUTED, 185, 9f, false, Alignment.LEFT_MIDDLE);
    }

    private void renderMusicBrowserRow(NVGU vg, float x, float y, float w, float h,
                                       List<RectHit> raw, boolean directory, boolean parentRow,
                                       Path path, String name, int index) {
        boolean hover = contains(x, y, w, h, lastMouseX, lastMouseY);
        vg.roundedRectangle(x + 2f, y + 2f, w - 4f, h - 4f, 8f,
                hover ? Theme.rowHover(220) : Theme.row(90));
        if (hover) {
            vg.roundedRectangleBorder(x + 2f, y + 2f, w - 4f, h - 4f, 8f, 1f,
                    GuiKit.a(ACCENT, 130), Border.INSIDE);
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
        WsaTheme.text(vg, fitTail(vg, label, NVGFonts.INTER.getIdentifier(), 10.4f, w - 104f),
                x + 32f, iy, hover ? TEXT : MUTED, 235, 10.4f, false, Alignment.LEFT_MIDDLE);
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
            tab = Tab.MUSIC;
            resetFocus();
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
        MusicPlayer.setVolume(Math.clamp((mx - musicVolumeX) / musicVolumeW, 0f, 1f));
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

    private static String fitTail(NVGU vg, String text, String font, float size, float maxWidth) {
        if (text == null || text.isEmpty()) return "";
        if (maxWidth <= 0f) return "";
        if (vg.textWidth(text, font, size) <= maxWidth) return text;
        String value = text;
        while (value.length() > 1 && vg.textWidth("…" + value, font, size) > maxWidth) {
            value = value.substring(1);
        }
        return "…" + value;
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
        GuiKit.card(vg, x, y, colW, h, 14f, Theme.input(), 185, 185);
        GuiKit.icon(vg, MaterialIcon.BOLT, x + 26f, y + 20f, 14f, ACCENT, 230, Alignment.CENTER_MIDDLE);
        WsaTheme.label(vg, "BYPASS LAB", x + 38f, y + 14f, ACCENT, 225);
        GuiKit.hairline(vg, x + 14f, x + colW - 14f, y + 38f, 155);
        float cy = y + 52f;
        String status = BypassLab.running()
                ? "Running " + BypassLab.activeName() + "  " + (int) (BypassLab.progress() * 100) + "%"
                : BypassLab.status();
        WsaTheme.text(vg, GuiKit.fit(vg, status, NVGFonts.INTER.getIdentifier(), 10f, colW - 32f),
                x + 16f, cy, MUTED, 220, 10f, false, Alignment.LEFT_MIDDLE);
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
        WsaTheme.text(vg, GuiKit.fit(vg, BypassLab.lastResult(), NVGFonts.INTER.getIdentifier(), 9.5f, colW - 32f),
                x + 16f, cy, BypassLab.hasResult() ? (BypassLab.lastPassed() ? OK : DANGER) : MUTED,
                220, 9.5f, false, Alignment.LEFT_MIDDLE);
        cy += 20f;
        GuiKit.hairline(vg, x + 14f, x + colW - 14f, cy, 145);
        cy += 12f;
        WsaTheme.label(vg, "GRIM FEEDBACK", x + 16f, cy, ACCENT, 225);
        float clearW = 54f;
        float clearH = 22f;
        float clearX = x + colW - 16f - clearW;
        float clearY = cy - 6f;
        boolean ch = contains(clearX, clearY, clearW, clearH, lastMouseX, lastMouseY);
        vg.roundedRectangle(clearX, clearY, clearW, clearH, 11f, ch ? Theme.rowHover(235) : Theme.row(170));
        vg.roundedRectangleBorder(clearX, clearY, clearW, clearH, 11f, 1f, Theme.line(165), Border.INSIDE);
        WsaTheme.text(vg, "Clear", clearX + clearW / 2f, clearY + clearH / 2f, ch ? TEXT : MUTED, 225,
                9f, true, Alignment.CENTER_MIDDLE);
        toolHits.add(new RectHit(clearX, clearY, clearW, clearH, "GRIM_CLEAR"));
        cy += 16f;
        WsaTheme.text(vg, GuiKit.fit(vg, GrimFeedback.summary(), NVGFonts.INTER.getIdentifier(), 9.5f, colW - 32f),
                x + 16f, cy, GrimFeedback.total() == 0 ? MUTED : TEXT, 215, 9.5f, false,
                Alignment.LEFT_MIDDLE);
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
                WsaTheme.text(vg, GuiKit.fit(vg, e.type() + "  " + e.detail(),
                                NVGFonts.INTER.getIdentifier(), 10f, colW - 82f),
                        x + 30f, cy + 7f, TEXT, 225, 10f, false, Alignment.LEFT_MIDDLE);
                WsaTheme.text(vg, GuiKit.fit(vg, e.modules(), NVGFonts.INTER.getIdentifier(), 8.5f, 68f),
                        x + colW - 16f, cy + 7f, MUTED, 190, 8.5f, false, Alignment.RIGHT_MIDDLE);
                cy += 18f;
                shown++;
            }
        }

        // Right: conflicts + stability
        float rx = x + colW + gap;
        GuiKit.card(vg, rx, y, colW, h, 14f, Theme.input(), 175, 185);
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
                vg.roundedRectangle(rx + 12f, ry - 4f, colW - 24f, 28f, 9f, Theme.row(185));
                vg.roundedRectangleBorder(rx + 12f, ry - 4f, colW - 24f, 28f, 9f, 1f, Theme.line(145), Border.INSIDE);
                String key = GuiBridgeKeyName(c.key());
                WsaTheme.text(vg, GuiKit.fit(vg, key, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 8.8f, 50f),
                        rx + 20f, ry + 10f, DANGER, 235, 8.8f, true, Alignment.LEFT_MIDDLE);
                String names = GuiKit.fit(vg, String.join(", ", c.names()), NVGFonts.INTER.getIdentifier(),
                        9.5f, colW - 92f);
                WsaTheme.text(vg, names, rx + 78f, ry + 10f, TEXT, 220, 9.5f, false, Alignment.LEFT_MIDDLE);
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
        GuiKit.pillTrack(vg, swX, swY, swW, swH, auto ? 1f : 0f, 245);
        WsaTheme.text(vg, auto ? "ON" : "OFF", swX - 10f, sy, auto ? OK : MUTED, 210, 9f, true,
                Alignment.RIGHT_MIDDLE);
        toolHits.add(new RectHit(swX - 6f, swY - 5f, swW + 12f, swH + 10f, "AUTORECONNECT"));
        sy += 28f;
        WsaTheme.text(vg, "Quick accounts  ·  " + WsaBridge.keyName(LlwvmClient.ACCOUNT_SWITCH_KEY.get()),
                rx + 16f, sy, MUTED, 210, 9.8f, false, Alignment.LEFT_MIDDLE);
        sy += 24f;
        String crash = gg.llwvm.core.CrashGuard.recovered()
                ? gg.llwvm.core.CrashGuard.recoveryMessage() : "Crash guard armed";
        WsaTheme.text(vg, GuiKit.fit(vg, crash, NVGFonts.INTER.getIdentifier(), 9.2f, colW - 32f),
                rx + 16f, sy, gg.llwvm.core.CrashGuard.recovered() ? DANGER : MUTED, 200, 9.2f, false,
                Alignment.LEFT_MIDDLE);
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
        GuiKit.card(vg, x, y, leftW, h, 14f, Theme.input(), 185, 185);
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
            vg.roundedRectangle(sx, sy, segW, segH, segH / 2f, Theme.input(segHover ? 235 : 190));
            vg.roundedRectangleBorder(sx, sy, segW, segH, segH / 2f, 1f, Theme.line(190), Border.INSIDE);
            float halfW = segW / 2f - 3f;
            float activeX = sx + 3f + (light ? halfW + 0f : 0f);
            vg.roundedRectangle(activeX, sy + 3f, halfW, segH - 6f, (segH - 6f) / 2f, Theme.rowHover(245));
            WsaTheme.text(vg, "Dark", sx + segW * 0.25f, cy, light ? MUTED : TEXT, light ? 200 : 235,
                    9.5f, !light, Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, "Light", sx + segW * 0.75f, cy, light ? TEXT : MUTED, light ? 235 : 200,
                    9.5f, light, Alignment.CENTER_MIDDLE);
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
                float py = cy + row * 38f;
                boolean selected = Theme.matchesPreset(preset.name());
                boolean hover = contains(px, py, pw, 32f, lastMouseX, lastMouseY);
                vg.roundedRectangle(px, py, pw, 32f, 10f,
                        selected ? Theme.rowHover(240) : (hover ? Theme.row(185) : Theme.row(130)));
                vg.roundedRectangleBorder(px, py, pw, 32f, 10f, 1f,
                        selected ? Theme.accent(180) : (hover ? Theme.line(220) : Theme.line(145)), Border.INSIDE);
                Color swatch = new Color(preset.rgb());
                vg.circle(px + 14f, py + 16f, 5.2f, swatch);
                vg.circleBorder(px + 14f, py + 16f, 5.2f, 1f, GuiKit.a(Color.WHITE, 45));
                WsaTheme.text(vg, GuiKit.fit(vg, preset.name(), NVGFonts.INTER_MEDIUM.getIdentifier(), 9.4f,
                                pw - 42f),
                        px + 24f, py + 16f, selected || hover ? TEXT : MUTED, 230, 9.4f, selected,
                        Alignment.LEFT_MIDDLE);
                if (selected) {
                    GuiKit.icon(vg, MaterialIcon.CHECK, px + pw - 13f, py + 16f, 11f, ACCENT, 235,
                            Alignment.CENTER_MIDDLE);
                }
                rawThemeHits.add(new RectHit(px, py, pw, 32f, "PRESET:" + preset.name()));
                col++;
            }
            cy += ((presets + 2) / 3) * 38f + 2f;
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
                WsaTheme.text(vg, GuiKit.fit(vg, themeFeedback, NVGFonts.INTER.getIdentifier(), 9.3f, leftW - 32f),
                        x + 16f, cy, MUTED, 215, 9.3f, false, Alignment.LEFT_MIDDLE);
            }
            cy += 16f;
            pillAction(vg, x + 16f, cy, leftW - 32f, 28f, "Reset to Brass Dark", false, "RESET", rawThemeHits);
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
            vg.roundedRectangle(x + leftW - 7f, trackY, 3f, trackH, 1.5f, Theme.line(140));
            vg.roundedRectangle(x + leftW - 7f, thumbY, 3f, thumbH, 1.5f, Theme.muted(165));
        }

        if (wide) {
            float rx = x + leftW + gap;
            float rw = contentX + contentW - rx;
            GuiKit.card(vg, rx, y, rw, h, 14f, Theme.input(), 170, 185);
            WsaTheme.label(vg, "PREVIEW", rx + 16f, y + 14f, ACCENT, 225);
            GuiKit.hairline(vg, rx + 14f, rx + rw - 14f, y + 38f, 155);
            float px = rx + 16f;
            float py = y + 52f;
            float pwid = rw - 32f;
            float ph = Math.max(60f, Math.min(h - 72f, 248f));
            vg.roundedRectangle(px, py, pwid, ph, 12f, Theme.panel(255));
            vg.roundedRectangleBorder(px, py, pwid, ph, 12f, 1f, Theme.line(210), Border.INSIDE);
            WsaTheme.label(vg, "SAMPLE PANEL", px + 14f, py + 14f, MUTED, 195);
            WsaTheme.text(vg, "Modern controls", px + 14f, py + 30f, Theme.text(), 240, 13f, true,
                    Alignment.LEFT_TOP);
            float rowY = py + 58f;
            WsaTheme.text(vg, "Active toggle", px + 14f, rowY + 10f, Theme.text(), 230, 10.5f, false,
                    Alignment.LEFT_MIDDLE);
            GuiKit.pillTrack(vg, px + pwid - 52f, rowY, 38f, 20f, 1f, 245);
            rowY += 32f;
            WsaTheme.text(vg, "Accent button", px + 14f, rowY + 15f, Theme.onAccent(), 245, 9.5f, true,
                    Alignment.LEFT_MIDDLE);
            vg.roundedRectangle(px + pwid - 106f, rowY, 92f, 28f, 14f, Theme.accent());
            WsaTheme.text(vg, "Action", px + pwid - 60f, rowY + 14f, Theme.onAccent(), 245, 9.5f, true,
                    Alignment.CENTER_MIDDLE);
            rowY += 40f;
            vg.roundedRectangle(px + 14f, rowY, pwid - 28f, 5f, 2.5f, Theme.track());
            vg.roundedRectangle(px + 14f, rowY, Math.max(5f, (pwid - 28f) * 0.62f), 5f, 2.5f, Theme.accent());
            vg.circle(px + 14f + (pwid - 28f) * 0.62f, rowY + 2.5f, 5.2f, Theme.panel(255));
            vg.circle(px + 14f + (pwid - 28f) * 0.62f, rowY + 2.5f, 3.4f, Theme.accent());
            rowY += 26f;
            WsaTheme.label(vg, "PALETTE", px + 14f, rowY, MUTED, 195);
            rowY += 16f;
            Color[] palette = {Theme.accent(), Theme.ok(), Theme.danger(), Theme.text(), Theme.muted()};
            float sw = Math.min(44f, (pwid - 28f - 24f) / 5f);
            for (int i = 0; i < palette.length; i++) {
                float tx = px + 14f + i * (sw + 6f);
                vg.roundedRectangle(tx, rowY, sw, 24f, 7f, GuiKit.a(palette[i], 255));
                vg.roundedRectangleBorder(tx, rowY, sw, 24f, 7f, 1f, Theme.line(165), Border.INSIDE);
            }
            WsaTheme.text(vg, Theme.isLight() ? "Light surface" : "Dark surface",
                    rx + 16f, py + ph + 18f, MUTED, 195, 9.5f, false, Alignment.LEFT_MIDDLE);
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
                tab = Tab.valueOf(r.id());
                setSearchFocused(false);
                resetFocus();
                return true;
            }
        }

        if (tab == Tab.MUSIC) {
            for (int i = musicHits.size() - 1; i >= 0; i--) {
                RectHit r = musicHits.get(i);
                if (!contains(r, mx, my)) continue;
                String id = r.id();
                if (id.equals("PLAY")) {
                    MusicPlayer.toggle();
                } else if (id.equals("PREV")) {
                    MusicPlayer.previous();
                } else if (id.equals("NEXT")) {
                    MusicPlayer.next();
                } else if (id.equals("SHUFFLE")) {
                    MusicPlayer.toggleShuffle();
                } else if (id.equals("REPEAT")) {
                    MusicPlayer.cycleRepeat();
                } else if (id.equals("IMPORT")) {
                    openMusicBrowser();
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
                    configFeedback = "Refreshing online list...";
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
            if (musicPendingSeek >= 0f) MusicPlayer.seekRatio(musicPendingSeek);
            musicPendingSeek = -1f;
            draggingMusicSeek = false;
        }
        draggingMusicVolume = false;
        if (pendingHudSetting != null) {
            if ("EDITOR".equals(pendingHudSetting)) {
                pendingHudSetting = null;
                if (minecraft != null) minecraft.gui.setScreen(new wsa.llwvm.screen.HudEditorScreen(this));
                return true;
            }
            Setting<?> s = Hud.uiSettings().stream().filter(x -> x.name.equals(pendingHudSetting))
                    .findFirst().orElse(null);
            if (s instanceof Setting.Bool b) b.toggle();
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
            } else if (WsaBridge.isColor(setting)) colorSetting = setting;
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
            MusicPlayer.toggle();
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
