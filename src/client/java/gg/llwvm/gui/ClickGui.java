package gg.llwvm.gui;

import gg.llwvm.LlwvmClient;
import gg.llwvm.bridge.WsaBridge;
import wsa.llwvm.Client;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.WsaTheme;
import wsa.llwvm.utils.value.SettingValue;
import java.util.ArrayList;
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

/** NanoVG ClickGUI backed by the full wsa.llwvm module core (136 modules). */
public final class ClickGui extends Screen {
    private static final float COLUMN_GAP = 10f;
    private static final float COLUMN_W = 164f;
    private static final float ROW_H = 26f;
    private static final float HEADER_H = 32f;

    private final Map<ModuleCategory, Float> columnX = new HashMap<>();
    private final Map<ModuleCategory, Float> columnY = new HashMap<>();
    private final List<Control> controls = new ArrayList<>();
    private final List<ColumnRect> columnRects = new ArrayList<>();
    private record Control(float x, float y, float w, float h, SettingValue<?> setting,
                           wsa.llwvm.hacks.Module toggleModule) {}
    private record ColumnRect(ModuleCategory category, float x, float y) {}
    private record ColumnDrag(ModuleCategory category, float offsetX, float offsetY) {}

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
    private float guiW;
    private float guiH;

    public ClickGui() {
        super(Component.literal("Llwvm Client"));
    }

    @Override
    public boolean shouldCloseOnEsc() { return true; }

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
        moduleSwitch = null;
        WsaTheme.backdrop(vg, guiW, guiH, 14f, 120);
        renderSearch(vg);
        renderColumns(vg);
        if (settingsModule != null) renderSettingsPanel(vg);
    }

    private void renderSearch(NVGU vg) {
        float w = 280f;
        float h = 34f;
        float x = (guiW - w) / 2f;
        float y = 16f;
        WsaTheme.panel(vg, x, y, w, h, 17f, 235, 18);
        if (searchFocused) {
            vg.roundedRectangleBorder(x, y, w, h, 17f, 1f, WsaTheme.cyan(190), Border.INSIDE);
        }
        vg.roundedRectangle(x + 12f, y + 13f, 7f, 7f, 3.5f, WsaTheme.VIOLET);
        WsaTheme.text(vg, search.isEmpty() ? "Search modules..." : search, x + 28f, y + 17f,
                search.isEmpty() ? WsaTheme.MUTED : WsaTheme.TEXT, 225, 13f,
                false, Alignment.LEFT_MIDDLE);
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
                        m.tempEnabled ? WsaTheme.TEXT : WsaTheme.MUTED, 235, 12f,
                        false, Alignment.LEFT_MIDDLE);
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
                    String value = WsaBridge.display(s);
                    WsaTheme.text(vg, s.name, px + 14f, rowY + 6f, WsaTheme.TEXT, 225, 12f,
                            false, Alignment.LEFT_TOP);
                    java.awt.Color vc = WsaBridge.isBoolean(s)
                            ? (WsaBridge.boolOn(s) ? WsaTheme.OK : WsaTheme.MUTED) : WsaTheme.MUTED;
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

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
        boolean right = event.isRightMouse();
        setSearchFocused(mx >= (guiW - 280f) / 2f && mx <= (guiW + 280f) / 2f && my >= 16f && my <= 50f);
        if (searchFocused) return true;

        if (moduleSwitch != null && mx >= moduleSwitch.x && mx <= moduleSwitch.x + moduleSwitch.w
                && my >= moduleSwitch.y && my <= moduleSwitch.y + moduleSwitch.h) {
            moduleSwitch.toggleModule().toggle();
            wsa.llwvm.Client.configManager.saveCurrentIfFilesExist();
            return true;
        }
        for (int i = controls.size() - 1; i >= 0; i--) {
            Control c = controls.get(i);
            if (mx >= c.x && mx <= c.x + c.w && my >= c.y && my <= c.y + c.h) {
                if (WsaBridge.isNumber(c.setting) && !right) {
                    draggingNumber = c.setting;
                    dragStartX = mx;
                    dragStartValue = WsaBridge.currentNumber(c.setting);
                }
                WsaBridge.click(c.setting, right);
                return true;
            }
        }
        // Drag on the settings panel background (or its scrollbar) to scroll vertically.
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
                        panelAnchorX = col.x + COLUMN_W;
                        panelAnchorY = col.y + HEADER_H + idx * ROW_H;
                        panelOpenedAt = System.currentTimeMillis();
                    } else {
                        m.toggle();
                        wsa.llwvm.Client.configManager.saveCurrentIfFilesExist();
                    }
                } else settingsModule = null;
            }
            return true;
        }
        settingsModule = null;
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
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
        draggingNumber = null;
        scrollingPanel = false;
        activeDrag = null;
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (searchFocused && event.key() == 259 && !search.isEmpty()) {
            search = search.substring(0, search.length() - 1);
            return true;
        }
        if (event.key() == 256) {
            setSearchFocused(false);
            LlwvmClient.toggleGui();
            return true;
        }
        return false;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (!searchFocused) return false;
        int c = event.codepoint();
        if (c >= 32 && c != 127 && search.length() < 24) {
            search += (char) c;
            return true;
        }
        return false;
    }
}
