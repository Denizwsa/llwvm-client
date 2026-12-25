package gg.llwvm.gui;

import gg.llwvm.LlwvmClient;
import gg.llwvm.core.ConfigManager;
import gg.llwvm.core.Module;
import gg.llwvm.core.ModuleManager;
import gg.llwvm.core.RotationManager;
import gg.llwvm.core.Setting;
import gg.llwvm.utils.nanovg.NVGFonts;
import gg.llwvm.utils.nanovg.NanoVGManager;
import gg.llwvm.utils.render.LlwvmTheme;
import java.awt.Color;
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

/**
 * NanoVG ClickGUI: draggable category columns, center search bar and a
 * right-side settings dock, using Llwvm's own module/setting systems.
 */
public final class ClickGui extends Screen {
    private static final float COLUMN_GAP = 10f;
    private static final float COLUMN_MIN_W = 154f;
    private static final float ROW_H = 28f;
    private static final float HEADER_H = 34f;

    private final Map<Module.Category, Float> columnX = new HashMap<>();
    private final Map<Module.Category, Float> columnY = new HashMap<>();
    private final List<Control> controls = new ArrayList<>();
    private final List<ColumnRect> columnRects = new ArrayList<>();
    private ColumnDrag activeDrag;
    private record Control(float x, float y, float w, float h, Setting<?> setting, boolean numberBar) {}
    private record ColumnRect(Module.Category category, float x, float y) {}
    private record ColumnDrag(Module.Category category, float offsetX, float offsetY) {}

    private String search = "";
    private boolean searchFocused;
    private Module selected;
    private Setting.Key capturingKey;
    private Setting.Number draggingNumber;
    private float dragStartX;
    private double dragStartValue;
    private float guiW;
    private float guiH;
    private float scale = 1f;

    public ClickGui() {
        super(Component.literal("Llwvm Client"));
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    protected void init() {
        super.init();
        scale = NanoVGManager.getUiScale();
        guiW = NanoVGManager.getScaledScreenWidth();
        guiH = NanoVGManager.getScaledScreenHeight();
        float x = 32f;
        for (Module.Category c : Module.Category.values()) {
            columnX.putIfAbsent(c, x);
            columnY.putIfAbsent(c, 74f);
            x += COLUMN_MIN_W + COLUMN_GAP;
        }
        if (selected == null) selected = ModuleManager.get("KillAura");
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        guiW = NanoVGManager.getScaledScreenWidth();
        guiH = NanoVGManager.getScaledScreenHeight();
        scale = NanoVGManager.getUiScale();
        if (LlwvmClient.nanoVgManager != null) {
            LlwvmClient.nanoVgManager.load(this::render);
        }
    }

    private void render(NVGU vg) {
        controls.clear();
        columnRects.clear();
        LlwvmTheme.backdrop(vg, guiW, guiH, 14f, 120);

        renderSearch(vg);
        renderColumns(vg);
        if (selected != null) renderSettingsDock(vg);
    }

    private void renderSearch(NVGU vg) {
        float w = 280f;
        float h = 34f;
        float x = (guiW - w) / 2f;
        float y = 18f;
        LlwvmTheme.panel(vg, x, y, w, h, 17f, 235, 18);
        if (searchFocused) {
            vg.roundedRectangleBorder(x, y, w, h, 17f, 1f, LlwvmTheme.cyan(190), Border.INSIDE);
        }
        vg.roundedRectangle(x + 12f, y + 13f, 7f, 7f, 3.5f, LlwvmTheme.VIOLET);
        String shown = search.isEmpty() ? "Search modules..." : search;
        LlwvmTheme.text(vg, shown, x + 28f, y + 16f,
                search.isEmpty() ? LlwvmTheme.MUTED : LlwvmTheme.TEXT, 220, 13f, false, Alignment.LEFT_MIDDLE);
    }

    private void renderColumns(NVGU vg) {
        String q = search.trim().toLowerCase(Locale.ROOT);
        for (Module.Category c : Module.Category.values()) {
            List<Module> mods = new ArrayList<>();
            for (Module m : ModuleManager.byCategory(c)) {
                if (q.isEmpty() || m.name.toLowerCase(Locale.ROOT).contains(q)) mods.add(m);
            }
            if (!q.isEmpty() && mods.isEmpty()) continue;

            float x = columnX.getOrDefault(c, 32f);
            float y = columnY.getOrDefault(c, 74f);
            float w = COLUMN_MIN_W;
            float h = HEADER_H + mods.size() * ROW_H + 8f;
            LlwvmTheme.panel(vg, x, y, w, h, LlwvmTheme.R_PANEL, 235, 14);
            LlwvmTheme.topHighlight(vg, x, y, w, LlwvmTheme.VIOLET, 170);
            columnRects.add(new ColumnRect(c, x, y));

            LlwvmTheme.label(vg, c.name(), x + 14f, y + 12f, LlwvmTheme.MUTED, 220);
            LlwvmTheme.text(vg, String.valueOf(mods.size()), x + w - 14f, y + 11f,
                    LlwvmTheme.VIOLET, 220, 11f, true, Alignment.RIGHT_TOP);
            vg.line(x + 1f, y + HEADER_H - 0.5f, x + w - 1f, y + HEADER_H - 0.5f,
                    1f, LlwvmTheme.line(180));

            for (int i = 0; i < mods.size(); i++) {
                Module m = mods.get(i);
                float ry = y + HEADER_H + i * ROW_H;
                if (m == selected) {
                    vg.roundedRectangle(x + 4f, ry + 2f, w - 8f, ROW_H - 4f, 4f, LlwvmTheme.raised(170));
                }
                if (m.isEnabled()) {
                    vg.roundedRectangle(x + 5f, ry + 6f, 2f, ROW_H - 12f, 1f, LlwvmTheme.VIOLET);
                }
                LlwvmTheme.text(vg, m.name, x + 16f, ry + 14f,
                        m.isEnabled() ? LlwvmTheme.TEXT : LlwvmTheme.MUTED, 230, 13f,
                        false, Alignment.LEFT_MIDDLE);
                vg.roundedRectangle(x + w - 16f, ry + 12f, 6f, 6f, 3f,
                        m.isEnabled() ? LlwvmTheme.OK : LlwvmTheme.line(220));
            }
        }
    }

    private void renderSettingsDock(NVGU vg) {
        float w = 330f;
        float x = Math.max(20f, guiW - w - 24f);
        float y = 74f;
        float bodyTop = y + 46f;
        List<Row> rows = settingsRows();
        float h = Math.min(guiH - y - 24f, 46f + rows.size() * 30f + 18f);
        LlwvmTheme.panel(vg, x, y, w, h, LlwvmTheme.R_PANEL, 240, 28);
        LlwvmTheme.topHighlight(vg, x, y, w, LlwvmTheme.VIOLET, 200);

        LlwvmTheme.text(vg, selected.name, x + 16f, y + 14f,
                LlwvmTheme.VIOLET, 255, 15f, true, Alignment.LEFT_TOP);
        LlwvmTheme.text(vg, selected.category.name(), x + w - 16f, y + 17f,
                LlwvmTheme.MUTED, 210, 10f, true, Alignment.RIGHT_TOP);
        vg.line(x + 1f, y + 45f, x + w - 1f, y + 45f, 1f, LlwvmTheme.line(190));

        float sy = bodyTop + 4f;
        for (Row row : rows) {
            if (row.divider != null) {
                LlwvmTheme.label(vg, row.divider, x + 16f, sy + 4f, LlwvmTheme.VIOLET, 220);
                sy += 22f;
                continue;
            }
            Setting<?> s = row.setting;
            float rh = s instanceof Setting.Number ? 30f : 26f;
            String value = settingValue(s);
            LlwvmTheme.text(vg, s.name, x + 16f, sy + 6f, LlwvmTheme.TEXT, 225, 12.5f,
                    false, Alignment.LEFT_TOP);
            Color vc = s instanceof Setting.Bool b
                    ? (b.get() ? LlwvmTheme.OK : LlwvmTheme.MUTED)
                    : (s == capturingKey ? LlwvmTheme.CYAN : LlwvmTheme.MUTED);
            LlwvmTheme.text(vg, value, x + w - 16f, sy + 6f, vc, 235, 12.5f,
                    true, Alignment.RIGHT_TOP);
            if (s instanceof Setting.Number num) {
                float barX = x + 16f;
                float barW = w - 32f;
                float barY = sy + 23f;
                vg.roundedRectangle(barX, barY, barW, 4f, 2f, LlwvmTheme.CONTROL_TRACK);
                double ratio = (num.get() - num.min) / Math.max(1e-6, num.max - num.min);
                vg.roundedRectangle(barX, barY, (float) (barW * ratio), 4f, 2f, LlwvmTheme.sliderFill(255));
            }
            controls.add(new Control(x + 8f, sy, w - 16f, rh, s, s instanceof Setting.Number));
            sy += rh;
        }
    }

    private record Row(String divider, Setting<?> setting) {}

    private List<Row> settingsRows() {
        List<Row> rows = new ArrayList<>();
        for (Setting<?> s : selected.settings) {
            if (s.visible) rows.add(new Row(null, s));
        }
        if (selected.name.equals("KillAura")) {
            rows.add(new Row("ROTATION", null));
            rows.add(new Row(null, RotationManager.MODE));
            rows.add(new Row(null, RotationManager.SPEED));
            rows.add(new Row(null, RotationManager.SENSITIVITY_FIX));
        }
        return rows;
    }

    private static String settingValue(Setting<?> s) {
        if (s instanceof Setting.Bool b) return b.get() ? "ON" : "OFF";
        if (s instanceof Setting.Number n) return n.display();
        if (s instanceof Setting.Mode m) return m.get();
        if (s instanceof Setting.Color c) return String.format("#%06X", c.rgb());
        if (s instanceof Setting.Key k) return k.get() > 0 ? "Key " + k.get() : "None";
        return String.valueOf(s.get());
    }

    private boolean hitSearch(float mx, float my) {
        return mx >= (guiW - 280f) / 2f && mx <= (guiW + 280f) / 2f && my >= 18f && my <= 52f;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
        boolean right = event.isRightMouse();

        searchFocused = hitSearch(mx, my);
        if (searchFocused) return true;

        // Settings controls (topmost)
        for (int i = controls.size() - 1; i >= 0; i--) {
            Control c = controls.get(i);
            if (mx >= c.x && mx <= c.x + c.w && my >= c.y && my <= c.y + c.h) {
                handleSettingClick(c.setting, mx, c.x, c.w, right);
                ConfigManager.save();
                return true;
            }
        }

        // Category columns (drag by header, click/toggle rows)
        for (ColumnRect col : columnRects) {
            if (mx < col.x || mx > col.x + COLUMN_MIN_W) continue;
            if (my >= col.y && my < col.y + HEADER_H) {
                activeDrag = new ColumnDrag(col.category, mx - col.x, my - col.y);
                return true;
            }
            int idx = (int) ((my - (col.y + HEADER_H)) / ROW_H);
            if (idx >= 0) {
                String q = search.trim().toLowerCase(Locale.ROOT);
                List<Module> mods = new ArrayList<>();
                for (Module m : ModuleManager.byCategory(col.category)) {
                    if (q.isEmpty() || m.name.toLowerCase(Locale.ROOT).contains(q)) mods.add(m);
                }
                if (idx < mods.size()) {
                    Module m = mods.get(idx);
                    selected = m;
                    if (!right) {
                        m.toggle();
                        ConfigManager.save();
                    }
                }
            }
            return true;
        }
        selected = null;
        return true;
    }

    private void handleSettingClick(Setting<?> s, float mx, float x, float w, boolean right) {
        if (s instanceof Setting.Bool b) {
            b.toggle();
        } else if (s instanceof Setting.Mode m) {
            m.cycle(right ? -1 : 1);
        } else if (s instanceof Setting.Number n) {
            if (right) {
                n.reset();
            } else {
                draggingNumber = n;
                dragStartX = mx;
                dragStartValue = n.get();
                if (mx < x + 24) n.setClamped(n.get() - n.step);
                else if (mx > x + w - 24) n.setClamped(n.get() + n.step);
            }
        } else if (s instanceof Setting.Color c) {
            int r = (c.get() >> 16) & 0xFF;
            int g = (c.get() >> 8) & 0xFF;
            int b = c.get() & 0xFF;
            c.set(((g << 16) | (b << 8) | r) | 0xFF000000);
        } else if (s instanceof Setting.Key k) {
            capturingKey = capturingKey == k ? null : k;
        }
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
        if (draggingNumber != null) {
            double delta = (mx - dragStartX) / 4.0;
            draggingNumber.setClamped(dragStartValue + Math.round(delta) * draggingNumber.step);
            return true;
        }
        if (activeDrag != null) {
            columnX.put(activeDrag.category, Math.max(8f, Math.min(guiW - COLUMN_MIN_W - 8f, mx - activeDrag.offsetX)));
            columnY.put(activeDrag.category, Math.max(8f, Math.min(guiH - 40f, my - activeDrag.offsetY)));
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        draggingNumber = null;
        activeDrag = null;
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (capturingKey != null) {
            capturingKey.set(event.key() == 256 ? 0 : event.key());
            capturingKey = null;
            ConfigManager.save();
            return true;
        }
        if (searchFocused && event.key() == 259 && !search.isEmpty()) {
            search = search.substring(0, search.length() - 1);
            return true;
        }
        if (event.key() == 256) {
            LlwvmClient.toggleGui();
            return true;
        }
        return false;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (!searchFocused || capturingKey != null) return false;
        int c = event.codepoint();
        if (c >= 32 && c != 127 && search.length() < 24) {
            search += (char) c;
            return true;
        }
        return false;
    }
}
