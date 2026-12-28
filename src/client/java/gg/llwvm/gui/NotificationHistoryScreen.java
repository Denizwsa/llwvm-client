package gg.llwvm.gui;

import com.mojang.blaze3d.platform.InputConstants;
import gg.llwvm.LlwvmClient;
import gg.llwvm.core.NotificationLog;
import java.awt.Color;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;
import org.nvgu.util.Border;
import wsa.llwvm.utils.nanovg.MaterialIcon;
import wsa.llwvm.utils.nanovg.NVGFonts;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.WsaTheme;

/** Scrollable history of every notification the client produced this session. */
public final class NotificationHistoryScreen extends Screen {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss")
            .withZone(ZoneId.systemDefault());
    private static final float ROW_H = 48f;

    private float guiW;
    private float guiH;
    private float lastMouseX = -1000f;
    private float lastMouseY = -1000f;
    private float scroll;
    private float maxScroll;
    private float listX, listY, listW, listH;
    private boolean clearHover;
    private final long openedAt = System.currentTimeMillis();

    public NotificationHistoryScreen() {
        super(Component.literal("Notification History"));
    }

    public static void open() {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc != null) mc.gui.setScreen(new NotificationHistoryScreen());
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        guiW = NanoVGManager.getScaledScreenWidth();
        guiH = NanoVGManager.getScaledScreenHeight();
        if (wsa.llwvm.Client.nanoVgManager != null)
            wsa.llwvm.Client.nanoVgManager.load(this::render);
    }

    private void render(NVGU vg) {
        if (minecraft != null && minecraft.mouseHandler != null && minecraft.getWindow() != null) {
            lastMouseX = NanoVGManager.toScaledMouseX(minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()));
            lastMouseY = NanoVGManager.toScaledMouseY(minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()));
        }
        Theme.backdrop(vg, guiW, guiH, 14f, 120);
        float appear = WsaTheme.easeOutCubic((System.currentTimeMillis() - openedAt) / 180f);
        float offY = (1f - appear) * 10f;
        float pad = 24f;
        float x = pad;
        float width = guiW - pad * 2f;
        float headerY = 20f + offY;
        float headerH = 44f;
        vg.roundedRectangle(x, headerY, width, headerH, 14f, Theme.panel(225));
        vg.roundedRectangleBorder(x, headerY, width, headerH, 14f, 1f, Theme.line(235), Border.INSIDE);
        float cy = headerY + headerH / 2f;
        LlwvmLogo.wordmark(vg, x + 16f, cy, 14f, Theme.text());
        float tx = x + 16f + LlwvmLogo.wordmarkWidth(vg, 14f) + 10f;
        WsaTheme.text(vg, "/  NOTIFICATIONS", tx, cy, Theme.muted(), 225, 11f, false, Alignment.LEFT_MIDDLE);

        float closeSize = 28f;
        float closeX = x + width - 12f - closeSize;
        float closeY = headerY + (headerH - closeSize) / 2f;
        boolean closeHover = inRect(lastMouseX, lastMouseY, closeX, closeY, closeSize, closeSize);
        vg.roundedRectangle(closeX, closeY, closeSize, closeSize, 9f,
                closeHover ? Theme.rowHover() : Theme.row());
        vg.roundedRectangleBorder(closeX, closeY, closeSize, closeSize, 9f, 1f,
                Theme.line(closeHover ? 255 : 200), Border.INSIDE);
        vg.text(MaterialIcon.CLOSE, closeX + closeSize / 2f, closeY + closeSize / 2f,
                closeHover ? Theme.text() : Theme.muted(), NVGFonts.ICON.getIdentifier(), 11f,
                Alignment.CENTER_MIDDLE);

        float clearHoverT = WsaTheme.approach(clearHover ? 1f : 0f, clearHover ? 1f : 0f, 1f, 20f);
        float clearW = 74f;
        float clearH = 24f;
        float clearX = closeX - 10f - clearW;
        clearHover = inRect(lastMouseX, lastMouseY, clearX, headerY + (headerH - clearH) / 2f, clearW, clearH);
        boolean clearHot = clearHover;
        vg.roundedRectangle(clearX, headerY + (headerH - clearH) / 2f, clearW, clearH, 12f,
                clearHot ? Theme.rowHover() : Theme.row());
        vg.roundedRectangleBorder(clearX, headerY + (headerH - clearH) / 2f, clearW, clearH, 12f, 1f,
                Theme.line(200), Border.INSIDE);
        WsaTheme.text(vg, "CLEAR", clearX + clearW / 2f, headerY + headerH / 2f,
                clearHot ? Theme.text() : Theme.muted(), 235, 9f, true, Alignment.CENTER_MIDDLE);

        List<NotificationLog.Entry> entries = new ArrayList<>(NotificationLog.all());
        float panelY = headerY + headerH + 12f;
        float panelH = Math.max(120f, headerY + guiH - panelY - 24f);
        listX = x;
        listY = panelY + 8f;
        listW = width;
        listH = panelH - 16f;
        vg.roundedRectangle(x, panelY, width, panelH, 14f, Theme.panel(200));
        vg.roundedRectangleBorder(x, panelY, width, panelH, 14f, 1f, Theme.line(220), Border.INSIDE);

        float contentH = Math.max(0f, entries.size() * ROW_H - 4f);
        maxScroll = Math.max(0f, contentH - listH);
        scroll = Math.clamp(scroll, 0f, maxScroll);

        if (entries.isEmpty()) {
            WsaTheme.text(vg, "No notifications yet", x + width / 2f, panelY + panelH / 2f,
                    Theme.muted(), 200, 12f, false, Alignment.CENTER_MIDDLE);
            return;
        }

        final float baseScroll = scroll;
        vg.scissor(listX, listY, listW, listH, () -> {
            float ry = listY - baseScroll;
            for (NotificationLog.Entry entry : entries) {
                if (ry + ROW_H > listY && ry < listY + listH) {
                    boolean hover = inRect(lastMouseX, lastMouseY, listX + 8f, ry, listW - 16f, ROW_H - 4f);
                    if (hover) {
                        vg.roundedRectangle(listX + 8f, ry, listW - 16f, ROW_H - 4f, 9f, Theme.row());
                    }
                    Color dot = entry.ok() ? Theme.ok() : Theme.danger();
                    vg.circle(listX + 24f, ry + 16f, 3.2f, dot);
                    float titleW = listW - 16f - 146f;
                    String title = fit(vg, entry.title(), NVGFonts.INTER_SEMIBOLD.getIdentifier(), 11.5f, titleW);
                    String msg = fit(vg, entry.message(), NVGFonts.INTER.getIdentifier(), 10.5f, titleW);
                    WsaTheme.text(vg, title, listX + 36f, ry + 14f, Theme.text(), 235, 11.5f, true,
                            Alignment.LEFT_MIDDLE);
                    WsaTheme.text(vg, msg, listX + 36f, ry + 30f, Theme.muted(), 215, 10.5f, false,
                            Alignment.LEFT_MIDDLE);
                    WsaTheme.text(vg, TIME.format(Instant.ofEpochMilli(entry.time())),
                            listX + listW - 20f, ry + 16f, Theme.dim(), 200, 9.5f, false,
                            Alignment.RIGHT_MIDDLE);
                }
                ry += ROW_H;
            }
        });

        if (maxScroll > 1f) {
            float trackX = x + width - 8f;
            float trackY = listY + 2f;
            float trackH = listH - 4f;
            float thumbH = Math.max(24f, trackH * (listH / Math.max(listH, contentH)));
            float thumbY = trackY + (scroll / maxScroll) * (trackH - thumbH);
            vg.roundedRectangle(trackX, trackY, 3f, trackH, 1.5f, Theme.line(160));
            vg.roundedRectangle(trackX, thumbY, 3f, thumbH, 1.5f, Theme.accent(200));
        }
    }

    private static boolean inRect(float mx, float my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static String fit(NVGU vg, String text, String font, float size, float maxWidth) {
        if (text == null || text.isEmpty()) return "";
        if (vg.textWidth(text, font, size) <= maxWidth) return text;
        String value = text;
        while (value.length() > 1 && vg.textWidth(value + "…", font, size) > maxWidth)
            value = value.substring(0, value.length() - 1);
        return value + "…";
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
        float pad = 24f;
        float width = guiW - pad * 2f;
        float headerY = 20f;
        float closeX = pad + width - 12f - 28f;
        if (inRect(mx, my, closeX, headerY + 8f, 28f, 28f)) {
            LlwvmClient.clientGuiClose(this);
            return true;
        }
        float clearW = 74f;
        float clearX = closeX - 10f - clearW;
        if (inRect(mx, my, clearX, headerY + 10f, clearW, 24f)) {
            NotificationLog.clear();
            scroll = 0f;
            return true;
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        scroll = Math.clamp(scroll - (float) verticalAmount * 44f, 0f, maxScroll);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE) {
            LlwvmClient.clientGuiClose(this);
            return true;
        }
        return super.keyPressed(event);
    }
}
