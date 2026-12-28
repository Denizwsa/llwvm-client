package gg.llwvm.gui;

import com.mojang.blaze3d.platform.InputConstants;
import gg.llwvm.LlwvmClient;
import gg.llwvm.core.ConfigManager;
import gg.llwvm.bridge.WsaBridge;
import gg.llwvm.core.Setting;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import wsa.llwvm.utils.input.Keys;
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
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.WsaTheme;
import wsa.llwvm.utils.value.SettingValue;

/** NanoVG ClickGUI for the wsa.llwvm core: modules, configs and HUD. */
public final class ClickGui extends Screen {
    private static final float COLUMN_GAP = 10f;
    private static final float COLUMN_W = 164f;
    private static final float ROW_H = 26f;
    private static final float HEADER_H = 32f;

    private static final java.util.Map<ModuleCategory, Setting.Number> COL_X =
            new java.util.EnumMap<>(ModuleCategory.class);
    private static final java.util.Map<ModuleCategory, Setting.Number> COL_Y =
            new java.util.EnumMap<>(ModuleCategory.class);

    static {
        int i = 0;
        for (ModuleCategory c : ModuleCategory.values()) {
            COL_X.put(c, new Setting.Number("Col " + c.name() + " X",
                    24f + i * (COLUMN_W + COLUMN_GAP), 0.0, 4000.0, 1.0));
            COL_Y.put(c, new Setting.Number("Col " + c.name() + " Y", 72.0, 0.0, 4000.0, 1.0));
            i++;
        }
    }

    private static final Setting.Text FAVORITES = new Setting.Text("Favorite Modules", "");

    private static java.util.Set<String> favorites() {
        java.util.Set<String> out = new java.util.HashSet<>();
        String raw = FAVORITES.get();
        if (raw != null && !raw.isBlank()) {
            for (String n : raw.split(",")) {
                String t = n.trim();
                if (!t.isEmpty()) out.add(t);
            }
        }
        return out;
    }

    private static void toggleFavorite(wsa.llwvm.hacks.Module m) {
        java.util.Set<String> favs = favorites();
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

    public static java.util.List<Setting<?>> columnSettings() {
        java.util.List<Setting<?>> out = new ArrayList<>();
        for (ModuleCategory c : ModuleCategory.values()) {
            out.add(COL_X.get(c));
            out.add(COL_Y.get(c));
        }
        out.add(FAVORITES);
        return out;
    }

    private static final java.awt.Color ACCENT = new java.awt.Color(0xA9, 0x8A, 0x56);
    private static final java.awt.Color TEXT = new java.awt.Color(0xEB, 0xEB, 0xE8);
    private static final java.awt.Color MUTED = new java.awt.Color(0x9A, 0x9A, 0x96);
    private static final java.awt.Color OK = new java.awt.Color(0x7E, 0x9B, 0x76);
    private static final java.awt.Color LINE = new java.awt.Color(0x2E, 0x2E, 0x30);
    private static final java.awt.Color DANGER = new java.awt.Color(0xB5, 0x6A, 0x5E);

    private final List<ModuleCategory> columnOrder = new ArrayList<>(Arrays.asList(ModuleCategory.values()));
    private final Map<ModuleCategory, Float> columnX = new HashMap<>();
    private final Map<ModuleCategory, Float> columnY = new HashMap<>();
    private final Map<ModuleCategory, Float> columnScroll = new HashMap<>();
    private final Map<ModuleCategory, Float> columnMaxScroll = new HashMap<>();
    private final Map<ModuleCategory, float[]> columnThumb = new HashMap<>();
    private ModuleCategory draggingColumnScrollbar;
    private float columnScrollbarOffsetY;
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
    private final List<ColumnRect> columnRects = new ArrayList<>();
    private final List<RectHit> tabHits = new ArrayList<>();
    private final List<RectHit> configHits = new ArrayList<>();
    private final List<RectHit> hudHits = new ArrayList<>();
    private final List<RectHit> colorHits = new ArrayList<>();

    private record Control(float x, float y, float w, float h, SettingValue<?> setting,
                           wsa.llwvm.hacks.Module toggleModule, float barX, float barW) {}
    private record ColumnRect(ModuleCategory category, float x, float y, float h, float scroll) {}
    private record ColumnDrag(ModuleCategory category, float offsetX, float offsetY) {}
    private record RectHit(float x, float y, float w, float h, String id) {}

    private enum Tab { MODULES, CONFIGS, HUD }
    private Tab tab = Tab.MODULES;
    private String search = "";
    private boolean searchFocused;
    private wsa.llwvm.hacks.Module settingsModule;
    private float panelAnchorX;
    private float panelAnchorY;
    private ModuleCategory focusCategory = ModuleCategory.Combat;
    private wsa.llwvm.hacks.Module focusModule;
    private long panelOpenedAt;
    private ColumnDrag activeDrag;
    private Control moduleSwitch;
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
    private float tabIndicatorX = -1f;
    private final Map<wsa.llwvm.hacks.Module, Float> switchAnim = new HashMap<>();
    private double dragStartX;
    private double dragStartValue;
    private float settingsScroll;
    private float settingsMaxScroll;
    private float settingsPanelX;
    private float settingsPanelY;
    private float settingsPanelW;
    private float settingsPanelH;
    private float settingsHeaderH = 34f;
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

    public ClickGui() { super(Component.literal("Llwvm Client")); }

    @Override public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (closeRequested) {
            closeRequested = false;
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
        if (columnX.isEmpty()) {
            boolean custom = false;
            for (ModuleCategory c : ModuleCategory.values()) {
                float dx = 24f + c.ordinal() * (COLUMN_W + COLUMN_GAP);
                if (Math.abs(COL_X.get(c).getFloat() - dx) > 0.5f
                        || Math.abs(COL_Y.get(c).getFloat() - 72f) > 0.5f) custom = true;
            }
            if (custom) {
                for (ModuleCategory c : ModuleCategory.values()) {
                    columnX.put(c, COL_X.get(c).getFloat());
                    columnY.put(c, COL_Y.get(c).getFloat());
                }
            } else {
                float x = 24f;
                float y = 72f;
                float lineH = 0f;
                float maxH = Math.max(120f, guiH - 96f);
                for (ModuleCategory c : columnOrder) {
                    float contentH = Math.min(maxH, HEADER_H + WsaBridge.byCategory(c).size() * ROW_H + 8f);
                    if (x + COLUMN_W > guiW - 16f && x > 24f) {
                        x = 24f;
                        y += lineH + COLUMN_GAP;
                        lineH = 0f;
                    }
                    columnX.put(c, x);
                    columnY.put(c, y);
                    lineH = Math.max(lineH, contentH);
                    x += COLUMN_W + COLUMN_GAP;
                }
                for (ModuleCategory c : ModuleCategory.values()) {
                    COL_X.get(c).setClamped(columnX.getOrDefault(c, 24f));
                    COL_Y.get(c).setClamped(columnY.getOrDefault(c, 72f));
                }
            }
        }
        screenOpenedAt = System.currentTimeMillis();
        lastRenderNanos = System.nanoTime();
        if (Client.nanoVgManager != null) Client.nanoVgManager.load(this::render);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        guiW = NanoVGManager.getScaledScreenWidth();
        guiH = NanoVGManager.getScaledScreenHeight();
        if (Client.nanoVgManager != null) Client.nanoVgManager.load(this::render);
    }

    private void render(NVGU vg) {
        controls.clear();
        columnRects.clear();
        tabHits.clear();
        configHits.clear();
        hudHits.clear();
        colorHits.clear();
        moduleSwitch = null;
        long nowNanos = System.nanoTime();
        frameDt = lastRenderNanos == 0 ? 0.016f
                : Math.clamp((nowNanos - lastRenderNanos) / 1_000_000_000f, 0f, 0.05f);
        lastRenderNanos = nowNanos;
        if (minecraft != null && minecraft.mouseHandler != null && minecraft.getWindow() != null) {
            lastMouseX = NanoVGManager.toScaledMouseX(minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()));
            lastMouseY = NanoVGManager.toScaledMouseY(minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()));
        }
        WsaTheme.backdrop(vg, guiW, guiH, 14f, 120);
        renderTopBar(vg);
        switch (tab) {
            case MODULES -> {
                renderSearch(vg);
                renderColumns(vg);
                if (settingsModule != null) renderSettingsPanel(vg);
            }
            case CONFIGS -> renderConfigs(vg);
            case HUD -> renderHudSettings(vg);
        }
        if (colorSetting != null) renderColorPicker(vg);
        WsaTheme.text(vg, "RShift / ESC: close   ·   Right-click module: settings   ·   Wheel / drag: scroll   ·   Drag sliders",
                guiW / 2f, guiH - 14f, MUTED, 170, 10f, false, Alignment.CENTER_MIDDLE);
    }

    private void renderTopBar(NVGU vg) {
        panel(vg, 24f, 14f, 128f, 38f, 235);
        LlwvmLogo.wordmark(vg, 38f, 33f, 14f, TEXT);
        float tx = guiW - 302f;
        float tabTargetX = tx + 44f + tab.ordinal() * 94f;
        if (tabIndicatorX < 0f) tabIndicatorX = tabTargetX;
        tabIndicatorX = tabTargetX;
        for (Tab t : Tab.values()) {
            boolean active = t == tab;
            boolean hover = contains(tx, 14f, 88f, 38f, lastMouseX, lastMouseY);
            panel(vg, tx, 14f, 88f, 38f, active || hover ? 245 : 212);
            WsaTheme.text(vg, t.name(), tx + 44f, 33f, active ? TEXT : MUTED,
                    240, 11f, true, Alignment.CENTER_MIDDLE);
            tabHits.add(new RectHit(tx, 14f, 88f, 38f, t.name()));
            tx += 94f;
        }
        vg.roundedRectangle(tabIndicatorX - 10f, 47f, 20f, 3f, 1.5f, ACCENT);
    }

    private void renderSearch(NVGU vg) {
        float w = 280f;
        float h = 34f;
        float x = (guiW - w) / 2f;
        float y = 16f;
        vg.roundedRectangle(x, y, w, h, 4f, new java.awt.Color(0x19, 0x1A, 0x1C, 235));
        vg.roundedRectangleBorder(x, y, w, h, 4f, 1f,
                new java.awt.Color(0x2E, 0x2E, 0x30, 240), Border.INSIDE);
        if (searchFocused) vg.roundedRectangleBorder(x, y, w, h, 4f, 1f, ACCENT, Border.INSIDE);
        vg.roundedRectangle(x + 12f, y + 13f, 7f, 7f, 3.5f, ACCENT);
        WsaTheme.text(vg, search.isEmpty() ? "Search modules..." : search, x + 28f, y + 17f,
                search.isEmpty() ? MUTED : TEXT, 225, 13f, false, Alignment.LEFT_MIDDLE);
    }

    private List<wsa.llwvm.hacks.Module> visibleModules(ModuleCategory category) {
        String q = search.trim().toLowerCase(Locale.ROOT);
        List<wsa.llwvm.hacks.Module> out = new ArrayList<>();
        for (wsa.llwvm.hacks.Module m : WsaBridge.byCategory(category)) {
            if (q.isEmpty() || fuzzyMatch(q, m.moduleName.toLowerCase(Locale.ROOT))) out.add(m);
        }
        if (q.isEmpty()) {
            java.util.Set<String> favs = favorites();
            if (!favs.isEmpty())
                out.sort((a, b) -> Boolean.compare(favs.contains(b.moduleName), favs.contains(a.moduleName)));
        }
        return out;
    }

    private void renderColumns(NVGU vg) {
        for (int ci = 0; ci < columnOrder.size(); ci++) {
            ModuleCategory c = columnOrder.get(ci);
            List<wsa.llwvm.hacks.Module> mods = visibleModules(c);
            if (!search.isBlank() && mods.isEmpty()) continue;
            float x = Math.clamp(columnX.getOrDefault(c, 24f), 8f,
                    Math.max(8f, guiW - COLUMN_W - 8f));
            float rawY = columnY.getOrDefault(c, 72f);
            float enter = 1f;
            float maxPanelH = Math.max(HEADER_H + ROW_H, guiH - rawY - 14f);
            float contentH = HEADER_H + mods.size() * ROW_H + 8f;
            float h = Math.min(contentH, maxPanelH);
            float y = Math.clamp(rawY, 60f, Math.max(60f, guiH - HEADER_H - 8f)) + (1f - enter) * 12f;
            float maxScroll = Math.max(0f, contentH - h);
            float scroll = Math.clamp(columnScroll.getOrDefault(c, 0f), 0f, maxScroll);
            columnScroll.put(c, scroll);
            columnMaxScroll.put(c, maxScroll);
            boolean active = activeDrag != null && activeDrag.category() == c;
            column(vg, x, y, COLUMN_W, h, (int) ((active ? 250 : 228) * (0.35f + 0.65f * enter)));
            columnRects.add(new ColumnRect(c, x, y, h, scroll));

            WsaTheme.label(vg, c.name(), x + 12f, y + 10f, MUTED, 220);
            long enabledCount = mods.stream().filter(m -> m.tempEnabled).count();
            String countText = enabledCount > 0 ? enabledCount + "/" + mods.size()
                    : String.valueOf(mods.size());
            WsaTheme.text(vg, countText, x + COLUMN_W - 12f, y + 9f,
                    ACCENT, 220, 11f, true, Alignment.RIGHT_TOP);
            vg.line(x + 1f, y + HEADER_H - 0.5f, x + COLUMN_W - 1f, y + HEADER_H - 0.5f,
                    1f, LINE);

            final float fx = x;
            final float fy = y;
            final float fh = h;
            final float fscroll = scroll;
            final java.util.Set<String> favs = favorites();
            vg.scissor(fx + 2f, fy + HEADER_H, COLUMN_W - 4f, fh - HEADER_H, () -> {
                for (int i = 0; i < mods.size(); i++) {
                    wsa.llwvm.hacks.Module m = mods.get(i);
                    float ry = fy + HEADER_H + i * ROW_H - fscroll;
                    if (ry + ROW_H < fy + HEADER_H || ry > fy + fh) continue;
                    if (m == settingsModule) vg.roundedRectangle(fx + 4f, ry + 2f, COLUMN_W - 8f, ROW_H - 4f, 4f, new java.awt.Color(0x22, 0x26, 0x34, 220));
                    else if (contains(fx + 4f, ry + 2f, COLUMN_W - 8f, ROW_H - 4f, lastMouseX, lastMouseY))
                        vg.roundedRectangle(fx + 4f, ry + 2f, COLUMN_W - 8f, ROW_H - 4f, 4f, new java.awt.Color(255, 255, 255, 16));
                    if (m == focusModule) vg.roundedRectangleBorder(fx + 4f, ry + 2f, COLUMN_W - 8f, ROW_H - 4f, 4f, 1f, new java.awt.Color(0xC9, 0xCC, 0xD2, 150), Border.INSIDE);
                    if (m.tempEnabled) vg.roundedRectangle(fx + 5f, ry + 6f, 2f, ROW_H - 12f, 1f, new java.awt.Color(0xC9, 0xCC, 0xD2));
                    boolean fav = favs.contains(m.moduleName);
                    if (fav) WsaTheme.text(vg, "★", fx + 12f, ry + 13f,
                            ACCENT, 235, 10f, true, Alignment.LEFT_MIDDLE);
                    WsaTheme.text(vg, m.moduleName, fx + (fav ? 24f : 14f), ry + 13f,
                            m.tempEnabled ? TEXT : MUTED, 235, 12f, false, Alignment.LEFT_MIDDLE);
                    if (m.key > 0) {
                        float nameW = vg.textWidth(m.moduleName,
                                wsa.llwvm.utils.nanovg.NVGFonts.INTER_MEDIUM.getIdentifier(), 12f);
                        if (fx + 14f + nameW < fx + COLUMN_W - 52f) {
                            WsaTheme.text(vg, WsaBridge.keyName(m.key), fx + COLUMN_W - 24f, ry + 13f,
                                    MUTED, 200, 9.5f, true, Alignment.RIGHT_MIDDLE);
                        }
                    }
                    vg.roundedRectangle(fx + COLUMN_W - 14f, ry + 10f, 6f, 6f, 1f,
                            m.tempEnabled ? OK : LINE);
                }
            });
            if (maxScroll > 0f) {
                float trackY = y + HEADER_H + 4f;
                float trackH = h - HEADER_H - 8f;
                float viewH = h - HEADER_H;
                float thumbH = Math.max(18f, trackH * viewH / (viewH + maxScroll));
                float thumbY = trackY + (trackH - thumbH) * (scroll / maxScroll);
                columnThumb.put(c, new float[]{x + COLUMN_W - 6f, trackY, 3f, trackH, thumbH});
                boolean thumbActive = draggingColumnScrollbar == c
                        || contains(x + COLUMN_W - 9f, thumbY, 9f, thumbH, lastMouseX, lastMouseY);
                vg.roundedRectangle(x + COLUMN_W - 6f, trackY, 3f, trackH, 1.5f, LINE);
                vg.roundedRectangle(x + COLUMN_W - 6f, thumbY, 3f, thumbH, 1.5f,
                        new java.awt.Color(0x8A, 0x8F, 0x99, thumbActive ? 255 : 170));
            } else {
                columnThumb.remove(c);
            }
        }
    }

    private void renderSettingsPanel(NVGU vg) {
        float w = 252f;
        List<SettingValue<?>> settings = WsaBridge.settings(settingsModule);
        String description = settingsModule.description();
        float headerH = description == null || description.isBlank() ? 34f : 46f;
        float contentH = 10f;
        for (SettingValue<?> s : settings) contentH += WsaBridge.isNumber(s) ? 30f : 26f;
        float viewH = Math.max(40f, Math.min(contentH, guiH - 120f));
        float h = headerH + viewH;

        float reveal = 1f;
        float x = panelAnchorX + 6f;
        if (x + w > guiW - 14f) x = panelAnchorX - w - 6f;
        x = Math.clamp(x, 10f, Math.max(10f, guiW - w - 10f));
        float y = Math.clamp(panelAnchorY - 3f, 10f, Math.max(10f, guiH - h - 10f));
        y += (1f - reveal) * 8f;

        settingsPanelX = x;
        settingsPanelY = y;
        settingsPanelW = w;
        settingsPanelH = h;
        settingsHeaderH = headerH;
        settingsViewH = viewH;
        settingsMaxScroll = Math.max(0f, contentH - viewH);
        settingsScroll = Math.clamp(settingsScroll, 0f, settingsMaxScroll);

        settingsTrackY = y + headerH + 4f;
        settingsTrackH = Math.max(0f, viewH - 8f);
        settingsThumbH = settingsMaxScroll > 0f
                ? Math.max(20f, settingsTrackH * viewH / (viewH + settingsMaxScroll)) : settingsTrackH;
        settingsThumbY = settingsTrackY + (settingsMaxScroll > 0f
                ? (settingsTrackH - settingsThumbH) * (settingsScroll / settingsMaxScroll) : 0f);
        settingsThumbX = x + w - 6f;
        settingsThumbW = 3f;

        int panelAlpha = (int) (252 * reveal);
        panel(vg, x, y, w, h, panelAlpha);
        int textAlpha = (int) (255 * reveal);
        WsaTheme.text(vg, settingsModule.moduleName, x + 14f, y + 9f,
                ACCENT, textAlpha, 12.5f, true, Alignment.LEFT_TOP);
        if (headerH > 34f) {
            String desc = description.length() > 52 ? description.substring(0, 52) : description;
            WsaTheme.text(vg, desc, x + 14f, y + 27f, MUTED, (int) (180 * reveal), 9.5f,
                    false, Alignment.LEFT_TOP);
        }
        float swW = 36f;
        float swX = x + w - swW - 12f;
        float swY = y + 8f;
        float switchPos = switchAnim.getOrDefault(settingsModule, settingsModule.tempEnabled ? 1f : 0f);
        float switchTarget = settingsModule.tempEnabled ? 1f : 0f;
        switchPos = switchTarget;
        switchAnim.put(settingsModule, switchPos);
        vg.roundedRectangle(swX, swY, swW, 18f, 3f, switchPos > 0.5f ? ACCENT : LINE);
        vg.roundedRectangle(swX + 3f + switchPos * (swW - 15f), swY + 3f, 12f, 12f, 2f,
                switchPos > 0.5f ? new java.awt.Color(0x12, 0x14, 0x1C) : TEXT);
        moduleSwitch = new Control(swX, y, x + w - swX, 34f, null, settingsModule, 0f, 0f);
        vg.line(x + 1f, y + headerH - 0.5f, x + w - 1f, y + headerH - 0.5f, 1f, LINE);

        final float px = x;
        final float py = y;
        final float ph = h;
        final int rowAlpha = (int) (235 * reveal);
        final float[] sy = { y + headerH + 4f - settingsScroll };
        vg.scissor(px + 2f, py + headerH, w - 4f, viewH, () -> {
            for (SettingValue<?> s : settings) {
                float rh = WsaBridge.isNumber(s) ? 30f : 26f;
                float rowY = sy[0];
                if (rowY + rh > py + headerH && rowY < py + ph) {
                    if (contains(px + 6f, rowY, w - 12f, rh, lastMouseX, lastMouseY)) {
                        vg.roundedRectangle(px + 6f, rowY + 1f, w - 12f, rh - 2f, 4f,
                                new java.awt.Color(255, 255, 255, 14));
                    }
                    WsaTheme.text(vg, s.name, px + 14f, rowY + 6f, TEXT, rowAlpha, 12f,
                            false, Alignment.LEFT_TOP);
                    boolean isBool = WsaBridge.isBoolean(s);
                    if (isBool) {
                        float trackX = px + w - 42f;
                        float trackY = rowY + 7f;
                        boolean on = WsaBridge.boolOn(s);
                        vg.roundedRectangle(trackX, trackY, 26f, 14f, 3f, on ? ACCENT : LINE);
                        vg.roundedRectangle(trackX + (on ? 14f : 2f), trackY + 2f, 10f, 10f, 2f,
                                on ? new java.awt.Color(0x12, 0x14, 0x1C) : TEXT);
                    } else {
                        String value = settingDisplay(s);
                        java.awt.Color vc = (s == capturingKey || s == editingText || s == colorSetting)
                                ? ACCENT : MUTED;
                        WsaTheme.text(vg, value, px + w - 14f, rowY + 6f, vc, rowAlpha, 12f,
                                true, Alignment.RIGHT_TOP);
                    }
                    float barX = 0f;
                    float barW = 0f;
                    if (WsaBridge.isNumber(s)) {
                        barX = px + 14f;
                        barW = w - 28f;
                        float barY = rowY + 23f;
                        float ratio = (float) WsaBridge.ratio(s);
                        vg.roundedRectangle(barX, barY, barW, 4f, 2f, LINE);
                        vg.roundedRectangle(barX, barY, barW * ratio, 4f, 2f, ACCENT);
                        float knobX = barX + barW * ratio;
                        float thumbW = draggingNumber == s ? 10f : 8f;
                        vg.roundedRectangle(knobX - thumbW / 2f, barY - 4f, thumbW, 12f, 1f, TEXT);
                        if (draggingNumber == s) {
                            vg.roundedRectangleBorder(knobX - thumbW / 2f, barY - 4f, thumbW, 12f,
                                    1f, 1f, ACCENT, Border.INSIDE);
                        }
                    }
                    controls.add(new Control(px + 6f, rowY, w - 12f, rh, s, null, barX, barW));
                }
                sy[0] += rh;
            }
        });
        if (settingsMaxScroll > 0f) {
            vg.roundedRectangle(settingsThumbX, settingsTrackY, settingsThumbW, settingsTrackH,
                    1.5f, LINE);
            boolean thumbActive = draggingSettingsScrollbar
                    || contains(settingsThumbX - 3f, settingsThumbY, settingsThumbW + 6f,
                            settingsThumbH, lastMouseX, lastMouseY);
            vg.roundedRectangle(settingsThumbX, settingsThumbY, settingsThumbW, settingsThumbH,
                    1.5f, new java.awt.Color(0x8A, 0x8F, 0x99, thumbActive ? 255 : 170));
        }
    }

    private String settingDisplay(SettingValue<?> s) {
        if (s == capturingKey) return "Press key...";
        if (s == editingText) return textBuffer + "_";
        if (s == colorSetting) return WsaBridge.display(s);
        if (s instanceof wsa.llwvm.utils.value.ListValue l) return "< " + l.get() + " >";
        if (WsaBridge.isKey(s)) return WsaBridge.keyName(((wsa.llwvm.utils.value.KeyBindValue) s).get());
        return WsaBridge.display(s);
    }

    private void renderColorPicker(NVGU vg) {
        float w = 220f;
        float h = 96f;
        float x = Math.clamp(settingsPanelX + 16f, 10f, guiW - w - 10f);
        float y = Math.clamp(settingsPanelY + settingsPanelH - h - 10f, 10f, guiH - h - 10f);
        panel(vg, x, y, w, h, 250);
        String[] names = {"R", "G", "B"};
        for (int i = 0; i < 3; i++) {
            float ry = y + 12f + i * 26f;
            WsaTheme.text(vg, names[i], x + 12f, ry + 6f, WsaTheme.TEXT, 230, 12f, true, Alignment.LEFT_TOP);
            float barX = x + 32f;
            float barW = w - 44f;
            vg.roundedRectangle(barX, ry + 8f, barW, 6f, 3f, WsaTheme.CONTROL_TRACK);
            vg.roundedRectangle(barX, ry + 8f, barW * WsaBridge.colorComponent(colorSetting, i), 6f, 3f,
                    i == 0 ? DANGER : i == 1 ? OK : ACCENT);
            colorHits.add(new RectHit(barX, ry, barW, 20f, String.valueOf(i)));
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
        float x = 24f;
        float y = 72f;
        float w = 330f;
        float h = Math.min(guiH - 96f, 440f);
        configPanelX = x;
        configPanelY = y;
        configPanelW = w;
        configPanelH = h;
        panel(vg, x, y, w, h, 185);
        WsaTheme.label(vg, "CONFIGS", x + 16f, y + 12f, ACCENT, 220);
        if (!configFeedback.isEmpty()) {
            String fb = configFeedback.length() > 34 ? configFeedback.substring(0, 34) : configFeedback;
            WsaTheme.text(vg, fb, x + w - 16f, y + 13f, MUTED, 200, 9.5f,
                    false, Alignment.RIGHT_TOP);
        }
        // Local / Online sub-tabs (online list ported from the 1.21.11 ClickGui)
        float segY = y + 34f;
        float segW = (w - 36f) / 2f;
        for (int i = 0; i < 2; i++) {
            boolean online = i == 1;
            boolean active = online == onlineTab;
            float sx = x + 12f + i * (segW + 12f);
            vg.roundedRectangle(sx, segY, segW, 24f, 12f,
                    active ? new java.awt.Color(0x22, 0x26, 0x34, 220)
                            : new java.awt.Color(255, 255, 255, 10));
            WsaTheme.text(vg, online ? "ONLINE" : "LOCAL", sx + segW / 2f, segY + 12f,
                    active ? TEXT : MUTED, 235, 10.5f, true, Alignment.CENTER_MIDDLE);
            configHits.add(new RectHit(sx, segY, segW, 24f, online ? "TAB_ONLINE" : "TAB_LOCAL"));
        }

        float by = y + h - 80f;
        float listTop = y + 68f;
        float viewListH = Math.max(20f, by - 6f - listTop);
        final float[] ry = { listTop - configScroll };

        if (!onlineTab) {
            File dir = new File(Client.configManager.BASE_DIR, "module_configs");
            File[] files = dir != null && dir.isDirectory()
                    ? dir.listFiles((d, n) -> n.toLowerCase(Locale.ROOT).endsWith(".json")) : null;
            List<File> list = files == null ? List.of() : Arrays.asList(files);
            list.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            configMaxScroll = Math.max(0f, list.size() * 28f - viewListH);
            configScroll = Math.clamp(configScroll, 0f, configMaxScroll);
            vg.scissor(x + 2f, listTop, w - 4f, viewListH, () -> {
                for (File file : list) {
                    float rowY = ry[0];
                    if (rowY + 26f > listTop && rowY < listTop + viewListH) {
                        String name = file.getName().replaceFirst("\\.json$", "");
                        boolean current = name.equalsIgnoreCase(Client.configManager.configCurrent);
                        if (current) vg.roundedRectangle(x + 8f, rowY, w - 16f, 26f, 8f,
                                new java.awt.Color(255, 255, 255, 10));
                        if (("LOCAL:" + name).equals(selectedConfig)) {
                            vg.roundedRectangleBorder(x + 6f, rowY - 1f, w - 12f, 28f, 9f, 1.5f,
                                    ACCENT, Border.INSIDE);
                        }
                        String shown = name.length() > 24 ? name.substring(0, 24) : name;
                        WsaTheme.text(vg, shown, x + 16f, rowY + 13f, TEXT, 230, 12.5f,
                                false, Alignment.LEFT_MIDDLE);
                        if (current) {
                            WsaTheme.text(vg, "CURRENT", x + w - 72f, rowY + 13f,
                                    ACCENT, 220, 9f, true, Alignment.RIGHT_MIDDLE);
                        }
                        WsaTheme.text(vg, "LOAD", x + w - 16f, rowY + 13f,
                                TEXT, 235, 10f, true, Alignment.RIGHT_MIDDLE);
                        configHits.add(new RectHit(x + 8f, rowY, w - 16f, 26f, "LOAD:" + name));
                    }
                    ry[0] += 28f;
                }
            });
            if (list.isEmpty()) {
                WsaTheme.text(vg, "No local configs yet", x + w / 2f, listTop + 24f,
                        MUTED, 190, 11.5f, false, Alignment.CENTER_MIDDLE);
            }
            panel(vg, x + 12f, by, w - 24f, 30f, 175);
            if (editingConfigName) vg.roundedRectangleBorder(x + 12f, by, w - 24f, 30f, 12f, 1f, ACCENT, Border.INSIDE);
            WsaTheme.text(vg, configName + (editingConfigName ? "_" : ""), x + 22f, by + 15f,
                    TEXT, 235, 12.5f, false, Alignment.LEFT_MIDDLE);
            configHits.add(new RectHit(x + 12f, by, w - 24f, 30f, "EDIT_NAME"));
            drawConfigButton(vg, x + 12f, by + 36f, (w - 32f) / 2f, 28f, "Save", "SAVE", configHits);
            drawConfigButton(vg, x + 20f + (w - 32f) / 2f, by + 36f, (w - 32f) / 2f, 28f, "Delete", "DELETE", configHits);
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
            configMaxScroll = Math.max(0f, names.size() * 28f - viewListH);
            configScroll = Math.clamp(configScroll, 0f, configMaxScroll);
            vg.scissor(x + 2f, listTop, w - 4f, viewListH, () -> {
                for (String name : names) {
                    float rowY = ry[0];
                    if (rowY + 26f > listTop && rowY < listTop + viewListH) {
                        if (("ONLINE:" + name).equals(selectedConfig)) {
                            vg.roundedRectangleBorder(x + 6f, rowY - 1f, w - 12f, 28f, 9f, 1.5f,
                                    ACCENT, Border.INSIDE);
                        }
                        String shown = name.length() > 26 ? name.substring(0, 26) : name;
                        WsaTheme.text(vg, shown, x + 16f, rowY + 13f, TEXT, 230, 12.5f,
                                false, Alignment.LEFT_MIDDLE);
                        Long updated = wsa.llwvm.utils.network.FileUtil.INSTANCE
                                .cachedOnlineConfigUpdatedAt(name);
                        String right = updated != null
                                ? java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd")
                                        .format(java.time.Instant.ofEpochMilli(updated)
                                                .atZone(java.time.ZoneId.systemDefault()))
                                : "LOAD";
                        int modCount = onlineModuleCount(name);
                        if (modCount >= 0)
                            right = updated != null ? right + " \u00b7 " + modCount + " mods" : modCount + " mods";
                        WsaTheme.text(vg, right, x + w - 16f, rowY + 13f,
                                MUTED, 210, 10f, true, Alignment.RIGHT_MIDDLE);
                        configHits.add(new RectHit(x + 8f, rowY, w - 16f, 26f, "ONLINE:" + name));
                    }
                    ry[0] += 28f;
                }
            });
            if (names.isEmpty()) {
                WsaTheme.text(vg, "No online configs loaded", x + w / 2f, listTop + 24f,
                        MUTED, 190, 11.5f, false, Alignment.CENTER_MIDDLE);
            }
            WsaTheme.text(vg, "Click a config to download and load it",
                    x + w / 2f, by + 15f, MUTED, 180, 10.5f, false, Alignment.CENTER_MIDDLE);
            drawConfigButton(vg, x + 12f, by + 36f, w - 24f, 28f, "Refresh list", "REFRESH_ONLINE", configHits);
        }
    }

    private void drawConfigButton(NVGU vg, float x, float y, float w, float h, String label,
                                  String id, List<RectHit> hits) {
        panel(vg, x, y, w, h, 235);
        WsaTheme.text(vg, label, x + w / 2f, y + h / 2f, TEXT, 235, 12f,
                true, Alignment.CENTER_MIDDLE);
        hits.add(new RectHit(x, y, w, h, id));
    }

    private void renderHudSettings(NVGU vg) {
        float x = 24f;
        float y = 72f;
        float w = 320f;
        List<Setting<?>> settings = Hud.uiSettings();
        float contentH = 8f;
        for (Setting<?> s : settings) contentH += s instanceof Setting.Number ? 30f : 26f;
        float viewH = Math.min(contentH, guiH - 142f);
        float h = 46f + viewH;
        hudMaxScroll = Math.max(0f, contentH - viewH);
        hudScroll = Math.clamp(hudScroll, 0f, hudMaxScroll);
        hudPanelX = x;
        hudPanelY = y;
        hudPanelW = w;
        hudPanelH = h;
        panel(vg, x, y, w, h, 240);
        WsaTheme.label(vg, "HUD WIDGETS", x + 16f, y + 12f, ACCENT, 220);
        vg.line(x + 1f, y + 38f, x + w - 1f, y + 38f, 1f, LINE);
        hudHits.clear();
        final float[] sy = { y + 46f - hudScroll };
        vg.scissor(x + 2f, y + 38f, w - 4f, viewH, () -> {
            for (Setting<?> s : settings) {
                float rh = s instanceof Setting.Number ? 30f : 26f;
                float rowY = sy[0];
                if (rowY + rh > y + 38f && rowY < y + h) {
                    String value = s instanceof Setting.Bool bs ? (bs.get() ? "ON" : "OFF")
                            : s instanceof Setting.Number n ? n.display() : String.valueOf(s.get());
                    WsaTheme.text(vg, s.name, x + 16f, rowY + 6f, TEXT, 225, 12f,
                            false, Alignment.LEFT_TOP);
                    WsaTheme.text(vg, value, x + w - 16f, rowY + 6f,
                            s instanceof Setting.Bool bs && bs.get() ? OK : MUTED,
                            235, 12f, true, Alignment.RIGHT_TOP);
                    if (s instanceof Setting.Number n) {
                        float barW = w - 32f;
                        vg.roundedRectangle(x + 16f, rowY + 23f, barW, 4f, 2f, LINE);
                        vg.roundedRectangle(x + 16f, rowY + 23f,
                                (float) (barW * (n.get() - n.min) / Math.max(1e-6, n.max - n.min)),
                                4f, 2f, ACCENT);
                    }
                    hudHits.add(new RectHit(x + 8f, rowY, w - 16f, rh, s.name));
                }
                sy[0] += rh;
            }
        });
        if (hudMaxScroll > 0f) {
            float trackH = viewH - 8f;
            float thumbH = Math.max(20f, trackH * viewH / (viewH + hudMaxScroll));
            float thumbY = y + 42f + (trackH - thumbH) * (hudScroll / hudMaxScroll);
            vg.roundedRectangle(x + w - 5f, thumbY, 3f, thumbH, 1.5f, ACCENT);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
        boolean right = event.isRightMouse();
        lastMouseX = mx;
        lastMouseY = my;

        for (int i = tabHits.size() - 1; i >= 0; i--) {
            RectHit r = tabHits.get(i);
            if (contains(r, mx, my)) {
                tab = Tab.valueOf(r.id());
                setSearchFocused(false);
                settingsModule = null;
                colorSetting = null;
                editingText = null;
                capturingKey = null;
                editingConfigName = false;
                return true;
            }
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
            for (RectHit r : hudHits) {
                if (!contains(r, mx, my)) continue;
                pendingHudSetting = r.id();
                pendingHudY = my;
                return true;
            }
            return true;
        }

        // MODULES tab
        setSearchFocused(mx >= (guiW - 280f) / 2f && mx <= (guiW + 280f) / 2f && my >= 16f && my <= 50f);
        if (searchFocused) return true;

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

        if (moduleSwitch != null && mx >= moduleSwitch.x && mx <= moduleSwitch.x + moduleSwitch.w
                && my >= moduleSwitch.y && my <= moduleSwitch.y + moduleSwitch.h) {
            moduleSwitch.toggleModule().toggle();
            Client.configManager.saveCurrentIfFilesExist();
            return true;
        }
        for (int i = controls.size() - 1; i >= 0; i--) {
            Control c = controls.get(i);
            if (!contains(c.x, c.y, c.w, c.h, mx, my)) continue;
            if (WsaBridge.isNumber(c.setting) && !right) {
                // Sliders drag directly from the press point along the track.
                draggingNumber = c.setting;
                draggingBarX = c.barX();
                draggingBarW = Math.max(1f, c.barW());
                WsaBridge.setByRatio(c.setting, (mx - c.barX()) / draggingBarW);
                pendingControl = null;
                return true;
            }
            // Defer other clicks to mouseReleased: a vertical drag scrolls the panel instead.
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
        for (int ci = columnRects.size() - 1; ci >= 0; ci--) {
            ColumnRect col = columnRects.get(ci);
            if (mx < col.x || mx > col.x + COLUMN_W) continue;
            float[] thumb = columnThumb.get(col.category());
            float colMax = columnMaxScroll.getOrDefault(col.category(), 0f);
            if (thumb != null && colMax > 0f && !right
                    && mx >= col.x + COLUMN_W - 12f
                    && my >= col.y() + HEADER_H && my <= col.y() + col.h()) {
                draggingColumnScrollbar = col.category();
                float trackY = thumb[1];
                float trackH = thumb[3];
                float thumbH = thumb[4];
                float range = Math.max(1f, trackH - thumbH);
                float thumbY = trackY + range
                        * (columnScroll.getOrDefault(col.category(), 0f) / colMax);
                columnScrollbarOffsetY = my >= thumbY && my <= thumbY + thumbH
                        ? my - thumbY : thumbH / 2f;
                float top = Math.clamp(my - columnScrollbarOffsetY, trackY, trackY + range);
                columnScroll.put(col.category(), (top - trackY) / range * colMax);
                return true;
            }
            if (my >= col.y && my < col.y + HEADER_H) {
                activeDrag = new ColumnDrag(col.category, mx - col.x, my - col.y);
                columnOrder.remove(col.category);
                columnOrder.add(col.category);
                return true;
            }
            int idx = (int) ((my - (col.y() + HEADER_H) + col.scroll()) / ROW_H);
            if (idx >= 0) {
                List<wsa.llwvm.hacks.Module> mods = visibleModules(col.category);
                if (idx < mods.size()) {
                    wsa.llwvm.hacks.Module m = mods.get(idx);
                    focusCategory = col.category();
                    focusModule = m;
                    if (event.button() == Keys.MOUSE_BUTTON_MIDDLE) {
                        toggleFavorite(m);
                    } else if (right) {
                        settingsModule = m;
                        settingsScroll = 0f;
                        capturingKey = null;
                        editingText = null;
                        colorSetting = null;
                        panelAnchorX = col.x + COLUMN_W;
                        panelAnchorY = col.y + HEADER_H + idx * ROW_H;
                        panelOpenedAt = System.currentTimeMillis();
                    } else {
                        m.toggle();
                        Client.configManager.saveCurrentIfFilesExist();
                    }
                } else settingsModule = null;
            }
            return true;
        }
        settingsModule = null;
        return true;
    }

    private static void panel(NVGU vg, float x, float y, float w, float h, int alpha) {
        vg.roundedRectangle(x, y, w, h, 4f, new java.awt.Color(0x19, 0x1A, 0x1C, alpha));
        vg.roundedRectangleBorder(x, y, w, h, 4f, 1f,
                new java.awt.Color(0x2E, 0x2E, 0x30, Math.min(255, alpha + 15)),
                Border.INSIDE);
    }

    private static void column(NVGU vg, float x, float y, float w, float h, int alpha) {
        panel(vg, x, y, w, h, alpha);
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


    private void navigateFocus(int dir) {
        List<wsa.llwvm.hacks.Module> list = visibleModules(focusCategory);
        int idx = list.indexOf(focusModule);
        if (idx < 0) idx = dir > 0 ? -1 : 0;
        int next = idx + dir;
        if (next < 0 || next >= list.size()) {
            int ci = columnOrder.indexOf(focusCategory) + dir;
            while (ci >= 0 && ci < columnOrder.size()) {
                ModuleCategory cat = columnOrder.get(ci);
                List<wsa.llwvm.hacks.Module> l = visibleModules(cat);
                if (!l.isEmpty()) {
                    focusCategory = cat;
                    focusModule = dir > 0 ? l.get(0) : l.get(l.size() - 1);
                    ensureFocusVisible();
                    return;
                }
                ci += dir;
            }
            return;
        }
        focusModule = list.get(next);
        ensureFocusVisible();
    }

    private void ensureFocusVisible() {
        List<wsa.llwvm.hacks.Module> list = visibleModules(focusCategory);
        int idx = list.indexOf(focusModule);
        if (idx < 0) return;
        float colY = columnY.getOrDefault(focusCategory, 72f);
        float viewH = Math.max(ROW_H, guiH - colY - HEADER_H - 22f);
        float top = idx * ROW_H;
        float sc = columnScroll.getOrDefault(focusCategory, 0f);
        if (top < sc) sc = top;
        else if (top + ROW_H > sc + viewH) sc = top + ROW_H - viewH;
        columnScroll.put(focusCategory, sc);
    }

    private void openSettingsFor(wsa.llwvm.hacks.Module m, ModuleCategory cat) {
        settingsModule = m;
        settingsScroll = 0f;
        capturingKey = null;
        editingText = null;
        colorSetting = null;
        int idx = visibleModules(cat).indexOf(m);
        panelAnchorX = columnX.getOrDefault(cat, 24f) + COLUMN_W;
        panelAnchorY = columnY.getOrDefault(cat, 72f) + HEADER_H + Math.max(0, idx) * ROW_H;
        panelOpenedAt = System.currentTimeMillis();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        float mx = NanoVGManager.toScaledMouseX(mouseX);
        float my = NanoVGManager.toScaledMouseY(mouseY);
        lastMouseX = mx;
        lastMouseY = my;
        if (tab == Tab.MODULES && settingsModule != null
                && mx >= settingsPanelX && mx <= settingsPanelX + settingsPanelW
                && my >= settingsPanelY && my <= settingsPanelY + settingsPanelH) {
            settingsScroll = Math.clamp(settingsScroll - (float) verticalAmount * 42f,
                    0f, settingsMaxScroll);
            return true;
        }
        if (tab == Tab.HUD
                && mx >= hudPanelX && mx <= hudPanelX + hudPanelW
                && my >= hudPanelY && my <= hudPanelY + hudPanelH) {
            hudScroll = Math.clamp(hudScroll - (float) verticalAmount * 42f, 0f, hudMaxScroll);
            return true;
        }
        if (tab == Tab.CONFIGS
                && mx >= configPanelX && mx <= configPanelX + configPanelW
                && my >= configPanelY && my <= configPanelY + configPanelH) {
            configScroll = Math.clamp(configScroll - (float) verticalAmount * 42f,
                    0f, configMaxScroll);
            return true;
        }
        if (tab == Tab.MODULES) {
            for (int ci = columnRects.size() - 1; ci >= 0; ci--) {
                ColumnRect col = columnRects.get(ci);
                if (mx >= col.x() && mx <= col.x() + COLUMN_W
                        && my >= col.y() && my <= col.y() + col.h()) {
                    float max = columnMaxScroll.getOrDefault(col.category(), 0f);
                    columnScroll.put(col.category(), Math.clamp(
                            columnScroll.getOrDefault(col.category(), 0f)
                                    - (float) verticalAmount * 42f, 0f, max));
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
        lastMouseX = mx;
        lastMouseY = my;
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
        if (scrollingPanel) {
            settingsScroll = Math.clamp(scrollStartValue - (my - scrollStartY), 0f, settingsMaxScroll);
            return true;
        }
        if (scrollingHud) {
            hudScroll = Math.clamp(hudScrollStartValue - (my - hudScrollStartY), 0f, hudMaxScroll);
            return true;
        }
        if (draggingColumnScrollbar != null) {
            float[] thumb = columnThumb.get(draggingColumnScrollbar);
            float colMax = columnMaxScroll.getOrDefault(draggingColumnScrollbar, 0f);
            if (thumb != null && colMax > 0f) {
                float range = Math.max(1f, thumb[3] - thumb[4]);
                float top = Math.clamp(my - columnScrollbarOffsetY, thumb[1], thumb[1] + range);
                columnScroll.put(draggingColumnScrollbar, (top - thumb[1]) / range * colMax);
            }
            return true;
        }
        if (activeDrag != null) {
            columnX.put(activeDrag.category, Math.max(8f, Math.min(guiW - COLUMN_W - 8f, mx - activeDrag.offsetX)));
            columnY.put(activeDrag.category, Math.max(8f, Math.min(guiH - 40f, my - activeDrag.offsetY)));
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (pendingHudSetting != null) {
            Setting<?> s = Hud.uiSettings().stream().filter(x -> x.name.equals(pendingHudSetting)).findFirst().orElse(null);
            if (s instanceof Setting.Bool b) b.toggle();
            else if (s instanceof Setting.Number n && !pendingRight) n.setClamped(Math.min(n.max, n.get() + n.step));
            else if (s instanceof Setting.Number n && pendingRight) n.reset();
            pendingHudSetting = null;
            ConfigManager.save();
        }
        if (pendingControl != null) {
            Control c = pendingControl;
            pendingControl = null;
            if (WsaBridge.isKey(c.setting)) capturingKey = c.setting;
            else if (WsaBridge.isText(c.setting)) {
                editingText = c.setting;
                textBuffer = String.valueOf(c.setting.get());
                if (minecraft != null) minecraft.onTextInputFocusChange(this, true);
            } else if (WsaBridge.isColor(c.setting)) colorSetting = c.setting;
            else {
                if (WsaBridge.isNumber(c.setting)) {
                    if (pendingRight) WsaBridge.click(c.setting, true);
                    else WsaBridge.setByRatio(c.setting,
                            (pendingX - c.barX()) / Math.max(1f, c.barW()));
                } else {
                    WsaBridge.click(c.setting, pendingRight);
                }
                Client.configManager.saveCurrentIfFilesExist();
            }
        }
        if (draggingNumber != null) Client.configManager.saveCurrentIfFilesExist();
        draggingColor = null;
        draggingNumber = null;
        draggingSettingsScrollbar = false;
        scrollingPanel = false;
        scrollingHud = false;
        draggingColumnScrollbar = null;
        if (activeDrag != null) {
            COL_X.get(activeDrag.category()).setClamped(columnX.getOrDefault(activeDrag.category(), 24f));
            COL_Y.get(activeDrag.category()).setClamped(columnY.getOrDefault(activeDrag.category(), 72f));
            ConfigManager.save();
        }
        activeDrag = null;
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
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
        if (tab == Tab.MODULES && !searchFocused) {
            int k = event.key();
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
        if (searchFocused && event.key() == InputConstants.KEY_BACKSPACE && !search.isEmpty()) {
            search = search.substring(0, search.length() - 1);
            return true;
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
        if (editingText != null && c >= 32 && c != 127 && textBuffer.length() < 64) {
            textBuffer += (char) c;
            return true;
        }
        if (editingConfigName && c >= 32 && c != 127 && configName.length() < 32) {
            configName += (char) c;
            return true;
        }
        if (searchFocused && c >= 32 && c != 127 && search.length() < 24) {
            search += (char) c;
            return true;
        }
        return false;
    }
}
