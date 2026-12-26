package gg.llwvm.gui;

import com.mojang.blaze3d.platform.InputConstants;
import gg.llwvm.LlwvmClient;
import gg.llwvm.bridge.WsaBridge;
import gg.llwvm.core.Setting;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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

    private final Map<ModuleCategory, Float> columnX = new HashMap<>();
    private final Map<ModuleCategory, Float> columnY = new HashMap<>();
    private final List<Control> controls = new ArrayList<>();
    private final List<ColumnRect> columnRects = new ArrayList<>();
    private final List<RectHit> tabHits = new ArrayList<>();
    private final List<RectHit> configHits = new ArrayList<>();
    private final List<RectHit> hudHits = new ArrayList<>();
    private final List<RectHit> colorHits = new ArrayList<>();

    private record Control(float x, float y, float w, float h, SettingValue<?> setting,
                           wsa.llwvm.hacks.Module toggleModule) {}
    private record ColumnRect(ModuleCategory category, float x, float y) {}
    private record ColumnDrag(ModuleCategory category, float offsetX, float offsetY) {}
    private record RectHit(float x, float y, float w, float h, String id) {}

    private enum Tab { MODULES, CONFIGS, HUD }
    private Tab tab = Tab.MODULES;
    private String search = "";
    private boolean searchFocused;
    private wsa.llwvm.hacks.Module settingsModule;
    private float panelAnchorX;
    private float panelAnchorY;
    private long panelOpenedAt;
    private ColumnDrag activeDrag;
    private Control moduleSwitch;
    private SettingValue<?> draggingNumber;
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
    private float scrollStartY;
    private float scrollStartValue;
    private SettingValue<?> capturingKey;
    private SettingValue<?> editingText;
    private String textBuffer = "";
    private SettingValue<?> colorSetting;
    private SettingValue<?> draggingColor;
    private int draggingColorComponent;
    private String configName = "default";
    private boolean editingConfigName;
    private float guiW;
    private float guiH;

    public ClickGui() { super(Component.literal("Llwvm Client")); }

    @Override public boolean shouldCloseOnEsc() {
        return capturingKey == null && editingText == null && colorSetting == null && !editingConfigName;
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
        float x = 24f;
        for (ModuleCategory c : ModuleCategory.values()) {
            columnX.putIfAbsent(c, x);
            columnY.putIfAbsent(c, 72f);
            x += COLUMN_W + COLUMN_GAP;
        }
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
    }

    private void renderTopBar(NVGU vg) {
        WsaTheme.panel(vg, 24f, 14f, 120f, 38f, 8f, 235, 14);
        WsaTheme.topHighlight(vg, 24f, 14f, 120f, WsaTheme.VIOLET, 180);
        WsaTheme.text(vg, "LLWVM", 38f, 33f, WsaTheme.VIOLET, 255, 14f, true, Alignment.LEFT_MIDDLE);
        float tx = guiW - 302f;
        for (Tab t : Tab.values()) {
            boolean active = t == tab;
            WsaTheme.panel(vg, tx, 14f, 88f, 38f, 8f, active ? 250 : 220, active ? 16 : 0);
            if (active) WsaTheme.topHighlight(vg, tx, 14f, 88f, WsaTheme.CYAN, 200);
            WsaTheme.text(vg, t.name(), tx + 44f, 33f, active ? WsaTheme.TEXT : WsaTheme.MUTED,
                    240, 11f, true, Alignment.CENTER_MIDDLE);
            tabHits.add(new RectHit(tx, 14f, 88f, 38f, t.name()));
            tx += 94f;
        }
    }

    private void renderSearch(NVGU vg) {
        float w = 280f;
        float h = 34f;
        float x = (guiW - w) / 2f;
        float y = 16f;
        WsaTheme.panel(vg, x, y, w, h, 17f, 235, 18);
        if (searchFocused) vg.roundedRectangleBorder(x, y, w, h, 17f, 1f, WsaTheme.cyan(190), Border.INSIDE);
        vg.roundedRectangle(x + 12f, y + 13f, 7f, 7f, 3.5f, WsaTheme.VIOLET);
        WsaTheme.text(vg, search.isEmpty() ? "Search modules..." : search, x + 28f, y + 17f,
                search.isEmpty() ? WsaTheme.MUTED : WsaTheme.TEXT, 225, 13f, false, Alignment.LEFT_MIDDLE);
    }

    private List<wsa.llwvm.hacks.Module> visibleModules(ModuleCategory category) {
        String q = search.trim().toLowerCase(Locale.ROOT);
        List<wsa.llwvm.hacks.Module> out = new ArrayList<>();
        for (wsa.llwvm.hacks.Module m : WsaBridge.byCategory(category)) {
            if (q.isEmpty() || m.moduleName.toLowerCase(Locale.ROOT).contains(q)) out.add(m);
        }
        return out;
    }

    private void renderColumns(NVGU vg) {
        for (ModuleCategory c : ModuleCategory.values()) {
            List<wsa.llwvm.hacks.Module> mods = visibleModules(c);
            if (!search.isBlank() && mods.isEmpty()) continue;
            float x = columnX.getOrDefault(c, 24f);
            float y = columnY.getOrDefault(c, 72f);
            float h = HEADER_H + mods.size() * ROW_H + 8f;
            WsaTheme.panel(vg, x, y, COLUMN_W, h, WsaTheme.R_PANEL, 235, 14);
            WsaTheme.topHighlight(vg, x, y, COLUMN_W, WsaTheme.VIOLET, 170);
            columnRects.add(new ColumnRect(c, x, y));

            WsaTheme.label(vg, c.name(), x + 12f, y + 10f, WsaTheme.MUTED, 220);
            WsaTheme.text(vg, String.valueOf(mods.size()), x + COLUMN_W - 12f, y + 9f,
                    WsaTheme.VIOLET, 220, 11f, true, Alignment.RIGHT_TOP);
            vg.line(x + 1f, y + HEADER_H - 0.5f, x + COLUMN_W - 1f, y + HEADER_H - 0.5f,
                    1f, WsaTheme.line(180));

            for (int i = 0; i < mods.size(); i++) {
                wsa.llwvm.hacks.Module m = mods.get(i);
                float ry = y + HEADER_H + i * ROW_H;
                if (m == settingsModule) vg.roundedRectangle(x + 4f, ry + 2f, COLUMN_W - 8f, ROW_H - 4f, 4f, WsaTheme.raised(170));
                if (m.tempEnabled) vg.roundedRectangle(x + 5f, ry + 5f, 2f, ROW_H - 10f, 1f, WsaTheme.VIOLET);
                WsaTheme.text(vg, m.moduleName, x + 14f, ry + 13f,
                        m.tempEnabled ? WsaTheme.TEXT : WsaTheme.MUTED, 235, 12f, false, Alignment.LEFT_MIDDLE);
                vg.roundedRectangle(x + COLUMN_W - 14f, ry + 10f, 6f, 6f, 3f,
                        m.tempEnabled ? WsaTheme.OK : WsaTheme.line(220));
            }
        }
    }

    private void renderSettingsPanel(NVGU vg) {
        float w = 252f;
        List<SettingValue<?>> settings = WsaBridge.settings(settingsModule);
        float headerH = 34f;
        float contentH = 10f;
        for (SettingValue<?> s : settings) contentH += WsaBridge.isNumber(s) ? 30f : 26f;
        float viewH = Math.min(contentH, guiH - 120f);
        float h = headerH + viewH;

        float x = panelAnchorX + 6f;
        if (x + w > guiW - 14f) x = panelAnchorX - w - 6f;
        x = Math.clamp(x, 10f, Math.max(10f, guiW - w - 10f));
        float y = Math.clamp(panelAnchorY - 3f, 10f, Math.max(10f, guiH - h - 10f));
        y += (1f - WsaTheme.easeOutCubic((float) (System.currentTimeMillis() - panelOpenedAt) / 140f)) * 6f;

        settingsPanelX = x;
        settingsPanelY = y;
        settingsPanelW = w;
        settingsPanelH = h;
        settingsHeaderH = headerH;
        settingsMaxScroll = Math.max(0f, contentH - viewH);
        settingsScroll = Math.clamp(settingsScroll, 0f, settingsMaxScroll);

        WsaTheme.panel(vg, x, y, w, h, WsaTheme.R_PANEL, 245, 28);
        WsaTheme.topHighlight(vg, x, y, w, WsaTheme.VIOLET, 200);
        WsaTheme.text(vg, settingsModule.moduleName, x + 14f, y + 10f,
                WsaTheme.VIOLET, 255, 12.5f, true, Alignment.LEFT_TOP);
        float swW = 36f;
        float swX = x + w - swW - 12f;
        float swY = y + 8f;
        vg.roundedRectangle(swX, swY, swW, 18f, 9f,
                settingsModule.tempEnabled ? WsaTheme.switchOn(240) : WsaTheme.CONTROL_TRACK);
        vg.roundedRectangle(swX + (settingsModule.tempEnabled ? swW - 15f : 3f), swY + 3f, 12f, 12f, 6f,
                settingsModule.tempEnabled ? WsaTheme.KNOB_ON_FILL : WsaTheme.KNOB_FILL);
        moduleSwitch = new Control(swX, y, x + w - swX, 34f, null, settingsModule);
        vg.line(x + 1f, y + headerH - 0.5f, x + w - 1f, y + headerH - 0.5f, 1f, WsaTheme.line(190));

        final float px = x;
        final float py = y;
        final float ph = h;
        final float[] sy = { y + headerH + 4f - settingsScroll };
        vg.scissor(px + 2f, py + headerH, w - 4f, viewH, () -> {
            for (SettingValue<?> s : settings) {
                float rh = WsaBridge.isNumber(s) ? 30f : 26f;
                float rowY = sy[0];
                if (rowY + rh > py + headerH && rowY < py + ph) {
                    String value = settingDisplay(s);
                    WsaTheme.text(vg, s.name, px + 14f, rowY + 6f, WsaTheme.TEXT, 225, 12f,
                            false, Alignment.LEFT_TOP);
                    java.awt.Color vc = WsaBridge.isBoolean(s)
                            ? (WsaBridge.boolOn(s) ? WsaTheme.OK : WsaTheme.MUTED)
                            : (s == capturingKey || s == editingText || s == colorSetting ? WsaTheme.CYAN : WsaTheme.MUTED);
                    WsaTheme.text(vg, value, px + w - 14f, rowY + 6f, vc, 235, 12f,
                            true, Alignment.RIGHT_TOP);
                    if (WsaBridge.isNumber(s)) {
                        float barX = px + 14f;
                        float barW = w - 28f;
                        float barY = rowY + 23f;
                        vg.roundedRectangle(barX, barY, barW, 4f, 2f, WsaTheme.CONTROL_TRACK);
                        vg.roundedRectangle(barX, barY, (float) (barW * WsaBridge.ratio(s)), 4f, 2f,
                                WsaTheme.sliderFill(255));
                    }
                    controls.add(new Control(px + 6f, rowY, w - 12f, rh, s, null));
                }
                sy[0] += rh;
            }
        });
        if (settingsMaxScroll > 0f) {
            float trackH = viewH - 8f;
            float thumbH = Math.max(20f, trackH * viewH / (viewH + settingsMaxScroll));
            float thumbY = y + headerH + 4f + (trackH - thumbH) * (settingsScroll / settingsMaxScroll);
            vg.roundedRectangle(x + w - 5f, thumbY, 3f, thumbH, 1.5f, WsaTheme.violet(220));
        }
    }

    private String settingDisplay(SettingValue<?> s) {
        if (s == capturingKey) return "Press key...";
        if (s == editingText) return textBuffer + "_";
        if (s == colorSetting) return WsaBridge.display(s);
        if (WsaBridge.isKey(s)) return WsaBridge.keyName(((wsa.llwvm.utils.value.KeyBindValue) s).get());
        return WsaBridge.display(s);
    }

    private void renderColorPicker(NVGU vg) {
        float w = 220f;
        float h = 96f;
        float x = Math.clamp(settingsPanelX + 16f, 10f, guiW - w - 10f);
        float y = Math.clamp(settingsPanelY + settingsPanelH - h - 10f, 10f, guiH - h - 10f);
        WsaTheme.panel(vg, x, y, w, h, 6f, 250, 20);
        String[] names = {"R", "G", "B"};
        for (int i = 0; i < 3; i++) {
            float ry = y + 12f + i * 26f;
            WsaTheme.text(vg, names[i], x + 12f, ry + 6f, WsaTheme.TEXT, 230, 12f, true, Alignment.LEFT_TOP);
            float barX = x + 32f;
            float barW = w - 44f;
            vg.roundedRectangle(barX, ry + 8f, barW, 6f, 3f, WsaTheme.CONTROL_TRACK);
            vg.roundedRectangle(barX, ry + 8f, barW * WsaBridge.colorComponent(colorSetting, i), 6f, 3f,
                    i == 0 ? WsaTheme.danger(240) : i == 1 ? WsaTheme.OK : WsaTheme.cyan(240));
            colorHits.add(new RectHit(barX, ry, barW, 20f, String.valueOf(i)));
        }
    }

    private void renderConfigs(NVGU vg) {
        float x = 24f;
        float y = 72f;
        float w = 330f;
        float h = Math.min(guiH - 96f, 440f);
        WsaTheme.panel(vg, x, y, w, h, WsaTheme.R_PANEL, 240, 18);
        WsaTheme.topHighlight(vg, x, y, w, WsaTheme.CYAN, 170);
        WsaTheme.label(vg, "CONFIGS", x + 16f, y + 12f, WsaTheme.CYAN, 220);
        File dir = Client.configManager.BASE_DIR;
        File[] files = dir != null && dir.isDirectory()
                ? dir.listFiles((d, n) -> n.toLowerCase(Locale.ROOT).endsWith(".json")) : null;
        List<File> list = files == null ? List.of() : Arrays.asList(files);
        list.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        float ry = y + 40f;
        for (File file : list) {
            if (ry + 26f > y + h - 92f) break;
            String name = file.getName().replaceFirst("\\.json$", "");
            WsaTheme.text(vg, name, x + 16f, ry + 13f, WsaTheme.TEXT, 230, 12.5f,
                    false, Alignment.LEFT_MIDDLE);
            configHits.add(new RectHit(x + 8f, ry, w - 16f, 26f, "LOAD:" + name));
            ry += 28f;
        }
        float by = y + h - 80f;
        WsaTheme.panel(vg, x + 12f, by, w - 24f, 30f, 5f, 235, 0);
        if (editingConfigName) vg.roundedRectangleBorder(x + 12f, by, w - 24f, 30f, 5f, 1f, WsaTheme.cyan(200), Border.INSIDE);
        WsaTheme.text(vg, configName + (editingConfigName ? "_" : ""), x + 22f, by + 15f,
                WsaTheme.TEXT, 235, 12.5f, false, Alignment.LEFT_MIDDLE);
        configHits.add(new RectHit(x + 12f, by, w - 24f, 30f, "EDIT_NAME"));
        drawConfigButton(vg, x + 12f, by + 36f, (w - 32f) / 2f, 28f, "Save", "SAVE", configHits);
        drawConfigButton(vg, x + 20f + (w - 32f) / 2f, by + 36f, (w - 32f) / 2f, 28f, "Delete", "DELETE", configHits);
    }

    private void drawConfigButton(NVGU vg, float x, float y, float w, float h, String label,
                                  String id, List<RectHit> hits) {
        WsaTheme.panel(vg, x, y, w, h, 5f, 235, 0);
        WsaTheme.text(vg, label, x + w / 2f, y + h / 2f, WsaTheme.TEXT, 235, 12f,
                true, Alignment.CENTER_MIDDLE);
        hits.add(new RectHit(x, y, w, h, id));
    }

    private void renderHudSettings(NVGU vg) {
        float x = 24f;
        float y = 72f;
        float w = 320f;
        List<Setting<?>> settings = Hud.uiSettings();
        float h = Math.min(guiH - 96f, 46f + settings.size() * 32f);
        WsaTheme.panel(vg, x, y, w, h, WsaTheme.R_PANEL, 240, 18);
        WsaTheme.topHighlight(vg, x, y, w, WsaTheme.CYAN, 170);
        WsaTheme.label(vg, "HUD WIDGETS", x + 16f, y + 12f, WsaTheme.CYAN, 220);
        vg.line(x + 1f, y + 38f, x + w - 1f, y + 38f, 1f, WsaTheme.line(180));
        float sy = y + 46f;
        for (Setting<?> s : settings) {
            String value = s instanceof Setting.Bool b ? (b.get() ? "ON" : "OFF")
                    : s instanceof Setting.Number n ? n.display() : String.valueOf(s.get());
            WsaTheme.text(vg, s.name, x + 16f, sy + 6f, WsaTheme.TEXT, 225, 12f,
                    false, Alignment.LEFT_TOP);
            WsaTheme.text(vg, value, x + w - 16f, sy + 6f,
                    s instanceof Setting.Bool b && b.get() ? WsaTheme.OK : WsaTheme.MUTED,
                    235, 12f, true, Alignment.RIGHT_TOP);
            if (s instanceof Setting.Number n) {
                float barW = w - 32f;
                vg.roundedRectangle(x + 16f, sy + 23f, barW, 4f, 2f, WsaTheme.CONTROL_TRACK);
                vg.roundedRectangle(x + 16f, sy + 23f,
                        (float) (barW * (n.get() - n.min) / Math.max(1e-6, n.max - n.min)), 4f, 2f,
                        WsaTheme.sliderFill(255));
            }
            hudHits.add(new RectHit(x + 8f, sy, w - 16f, s instanceof Setting.Number ? 30f : 26f, s.name));
            sy += s instanceof Setting.Number ? 30f : 26f;
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
        boolean right = event.isRightMouse();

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
                if (r.id().equals("EDIT_NAME")) {
                    editingConfigName = true;
                    if (minecraft != null) minecraft.onTextInputFocusChange(this, true);
                } else if (r.id().equals("SAVE")) {
                    Client.configManager.saveConfigFile(configName, false);
                } else if (r.id().equals("DELETE")) {
                    File f = new File(Client.configManager.BASE_DIR, configName + ".json");
                    if (f.exists()) f.delete();
                } else if (r.id().startsWith("LOAD:")) {
                    Client.configManager.loadConfig(r.id().substring(5), false);
                }
                return true;
            }
            return true;
        }

        if (tab == Tab.HUD) {
            for (RectHit r : hudHits) {
                if (!contains(r, mx, my)) continue;
                Setting<?> s = Hud.uiSettings().stream().filter(x -> x.name.equals(r.id())).findFirst().orElse(null);
                if (s instanceof Setting.Bool b) b.toggle();
                else if (s instanceof Setting.Number n && !right) n.setClamped(Math.min(n.max, n.get() + n.step));
                else if (s instanceof Setting.Number n && right) n.reset();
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

        if (moduleSwitch != null && mx >= moduleSwitch.x && mx <= moduleSwitch.x + moduleSwitch.w
                && my >= moduleSwitch.y && my <= moduleSwitch.y + moduleSwitch.h) {
            moduleSwitch.toggleModule().toggle();
            Client.configManager.saveCurrentIfFilesExist();
            return true;
        }
        for (int i = controls.size() - 1; i >= 0; i--) {
            Control c = controls.get(i);
            if (!contains(c.x, c.y, c.w, c.h, mx, my)) continue;
            if (WsaBridge.isKey(c.setting)) capturingKey = c.setting;
            else if (WsaBridge.isText(c.setting)) {
                editingText = c.setting;
                textBuffer = String.valueOf(c.setting.get());
                if (minecraft != null) minecraft.onTextInputFocusChange(this, true);
            } else if (WsaBridge.isColor(c.setting)) colorSetting = c.setting;
            else {
                if (WsaBridge.isNumber(c.setting) && !right) {
                    draggingNumber = c.setting;
                    dragStartX = mx;
                    dragStartValue = WsaBridge.currentNumber(c.setting);
                }
                WsaBridge.click(c.setting, right);
            }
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
        for (ColumnRect col : columnRects) {
            if (mx < col.x || mx > col.x + COLUMN_W) continue;
            if (my >= col.y && my < col.y + HEADER_H) {
                activeDrag = new ColumnDrag(col.category, mx - col.x, my - col.y);
                return true;
            }
            int idx = (int) ((my - (col.y + HEADER_H)) / ROW_H);
            if (idx >= 0) {
                List<wsa.llwvm.hacks.Module> mods = visibleModules(col.category);
                if (idx < mods.size()) {
                    wsa.llwvm.hacks.Module m = mods.get(idx);
                    if (right) {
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

    private static boolean contains(RectHit r, float mx, float my) {
        return contains(r.x(), r.y(), r.w(), r.h(), mx, my);
    }

    private static boolean contains(float x, float y, float w, float h, float mx, float my) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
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
        if (draggingNumber != null) {
            WsaBridge.setClamped(draggingNumber,
                    dragStartValue + (mx - dragStartX) * WsaBridge.step(draggingNumber) / 3.0);
            return true;
        }
        if (scrollingPanel) {
            settingsScroll = Math.clamp(scrollStartValue - (my - scrollStartY), 0f, settingsMaxScroll);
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
        draggingColor = null;
        draggingNumber = null;
        scrollingPanel = false;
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
            if (event.key() == InputConstants.KEY_ESCAPE || event.key() == 28 /* Enter */) {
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
            if (event.key() == InputConstants.KEY_ESCAPE || event.key() == 28) {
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
        if (searchFocused && event.key() == InputConstants.KEY_BACKSPACE && !search.isEmpty()) {
            search = search.substring(0, search.length() - 1);
            return true;
        }
        if (event.key() == InputConstants.KEY_ESCAPE) {
            setSearchFocused(false);
            LlwvmClient.toggleGui();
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
