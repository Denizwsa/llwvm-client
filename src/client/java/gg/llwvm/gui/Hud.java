package gg.llwvm.gui;

import gg.llwvm.LlwvmClient;
import gg.llwvm.core.Module;
import gg.llwvm.core.ModuleManager;
import gg.llwvm.core.Setting;
import gg.llwvm.core.event.Events;
import gg.llwvm.core.event.Subscribe;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Watermark and enabled-module ArrayList; drag with middle mouse to reposition. */
public final class Hud {
    public static final Setting.Bool WATERMARK = new Setting.Bool("Watermark", true);
    public static final Setting.Number ARRAY_X = new Setting.Number("ArrayList X", 12.0, 0.0, 600.0, 1.0);
    public static final Setting.Number ARRAY_Y = new Setting.Number("ArrayList Y", 12.0, 0.0, 600.0, 1.0);
    private static final int ACCENT = 0xFF7C9CFF;
    private static final int TEXT = 0xFFE6EAF2;
    private static final int PANEL = 0xB010141C;
    private static final int BORDER = 0xFF2C3545;

    private static boolean dragging;
    private static double dragOffsetX;
    private static double dragOffsetY;

    public Hud() {
        LlwvmClient.BUS.subscribeAll(this);
    }

    public static boolean isDragging() { return dragging; }

    public static void beginDrag(double mouseX, double mouseY) {
        double right = Minecraft.getInstance().getWindow().getGuiScaledWidth() - ARRAY_X.get();
        if (mouseX >= right - 180 && mouseX <= right && mouseY >= ARRAY_Y.get() - 4
                && mouseY <= ARRAY_Y.get() + activeModules().size() * 16.0 + 4) {
            dragging = true;
            dragOffsetX = mouseX - right;
            dragOffsetY = mouseY - ARRAY_Y.get();
        }
    }

    public static void updateDrag(double mouseX, double mouseY) {
        if (!dragging) return;
        int maxW = Minecraft.getInstance().getWindow().getGuiScaledWidth();
        ARRAY_X.setClamped(maxW - mouseX + dragOffsetX);
        ARRAY_Y.setClamped(mouseY - dragOffsetY);
    }

    public static void endDrag() {
        if (dragging) {
            dragging = false;
            gg.llwvm.core.ConfigManager.save();
        }
    }

    private static List<Module> activeModules() {
        List<Module> out = new ArrayList<>();
        for (Module m : ModuleManager.all()) {
            if (m.isEnabled()) out.add(m);
        }
        out.sort(Comparator.comparingInt((Module m) -> m.name.length()).reversed());
        return out;
    }

    @Subscribe(priority = 0)
    public void onRenderOverlay(Events.RenderOverlayEvent event) {
        if (!LlwvmClient.HUD_ENABLED.get()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() != null) return;
        GuiGraphicsExtractor g = event.extractor;
        int w = g.guiWidth();

        if (WATERMARK.get()) {
            g.fill(10, 10, 92, 28, PANEL);
            g.outline(10, 10, 92, 28, BORDER);
            g.text(mc.font, "LLWVM", 18, 14, ACCENT);
        }

        List<Module> active = activeModules();
        int right = w - ARRAY_X.getInt();
        int y = ARRAY_Y.getInt();
        for (Module m : active) {
            int tw = mc.font.width(m.name);
            g.fill(right - tw - 8, y - 2, right + 2, y + 12, PANEL);
            g.text(mc.font, m.name, right - tw - 3, y, TEXT);
            y += 16;
        }
    }
}
