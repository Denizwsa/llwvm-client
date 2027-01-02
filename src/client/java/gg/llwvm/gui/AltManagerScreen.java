package gg.llwvm.gui;

import com.mojang.blaze3d.platform.InputConstants;
import gg.llwvm.LlwvmClient;
import gg.llwvm.feature.account.LlwvmAccounts;
import gg.llwvm.feature.proxy.LlwvmProxies;
import gg.llwvm.feature.proxy.ProxyEntry;
import java.awt.Color;
import java.io.File;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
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

/** NanoVG Alt Manager: account workspace with detail inspector and session login. */
public final class AltManagerScreen extends Screen {
    private static final float ROW_STEP = 56f;
    private static final float ROW_H = 52f;

    private static Color ACCENT = Theme.accent();
    private static Color TEXT = Theme.text();
    private static Color MUTED = Theme.muted();
    private static Color LINE = Theme.line();
    private static Color OK = Theme.ok();
    private static Color DANGER = Theme.danger();

    private static void syncTheme() {
        ACCENT = Theme.accent();
        TEXT = Theme.text();
        MUTED = Theme.muted();
        LINE = Theme.line();
        OK = Theme.ok();
        DANGER = Theme.danger();
    }

    private record ClickTarget(float x, float y, float w, float h, Runnable action, Runnable secondary) {}

    private final List<ClickTarget> targets = new ArrayList<>();

    private String input = "";
    private boolean inputFocused;
    private String offlineName = "";
    private boolean offlineFocused;
    private String filter = "";
    private boolean filterFocused;
    private final long openedAt = System.currentTimeMillis();
    private float openAlpha = 1f;
    private float lastMouseX = -1000f;
    private float lastMouseY = -1000f;
    private float guiW;
    private float guiH;

    private boolean sortByName;
    private String selectedName;
    private String detailFeedback = "";
    private long detailFeedbackAt;

    private float listX;
    private float listY;
    private float listW;
    private float listH;
    private float listViewTop;
    private float listViewH;
    private float listScroll;
    private float listMaxScroll;

    private String lastRowName;
    private long lastRowAt;

    private float detailScroll;
    private float detailMaxScroll;
    private float rightX;
    private float rightY;
    private float rightW;
    private float rightH;
    private boolean clipActive;
    private float clipX;
    private float clipY;
    private float clipW;
    private float clipH;

    private boolean cookieBrowserOpen;
    private long cookieBrowserOpenedAt;
    private Path cookieDir;
    private List<Path> cookieEntries = new ArrayList<>();
    private float cookieScroll;
    private float cookieMaxScroll;
    private int cookieTargetStart = -1;
    private String cookieBrowserNotice = "";

    public AltManagerScreen() {
        super(Component.literal("Llwvm Alt Manager"));
    }

    private void setInputFocused(boolean focused) {
        if (inputFocused == focused) return;
        inputFocused = focused;
        if (focused) {
            filterFocused = false;
            offlineFocused = false;
        }
        if (minecraft != null) minecraft.onTextInputFocusChange(this, focused || filterFocused || offlineFocused);
    }

    private void setOfflineFocused(boolean focused) {
        if (offlineFocused == focused) return;
        offlineFocused = focused;
        if (focused) {
            inputFocused = false;
            filterFocused = false;
        }
        if (minecraft != null) minecraft.onTextInputFocusChange(this, focused || inputFocused || filterFocused);
    }

    private void setFilterFocused(boolean focused) {
        if (filterFocused == focused) return;
        filterFocused = focused;
        if (focused) {
            inputFocused = false;
            offlineFocused = false;
        }
        if (minecraft != null) minecraft.onTextInputFocusChange(this, focused || inputFocused || offlineFocused);
    }

    private void closeToGame() {
        setInputFocused(false);
        setOfflineFocused(false);
        setFilterFocused(false);
        LlwvmClient.clientGuiClose(this);
    }

    private void addCrackedAndClose() {
        String name = offlineName.trim();
        if (name.isEmpty()) {
            name = input.trim();
        }
        if (!name.matches("[A-Za-z0-9_]{1,16}")) {
            feedback("Cracked username must be 1-16 letters, numbers or _");
            setOfflineFocused(true);
            return;
        }
        offlineName = name;
        LlwvmAccounts.addOffline(name);
        closeToGame();
    }

    private void feedback(String message) {
        detailFeedback = message == null ? "" : message;
        detailFeedbackAt = System.currentTimeMillis();
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        guiW = NanoVGManager.getScaledScreenWidth();
        guiH = NanoVGManager.getScaledScreenHeight();
        if (wsa.llwvm.Client.nanoVgManager != null) {
            wsa.llwvm.Client.nanoVgManager.load(this::render);
        }
    }

    private List<LlwvmAccounts.Account> sortedAccounts() {
        List<LlwvmAccounts.Account> accounts = new ArrayList<>(LlwvmAccounts.all());
        accounts.sort((a, b) -> {
            boolean aa = LlwvmAccounts.isActive(a);
            boolean ab = LlwvmAccounts.isActive(b);
            if (aa != ab) return aa ? -1 : 1;
            if (!sortByName) {
                int recent = Long.compare(b.lastUsed, a.lastUsed);
                if (recent != 0) return recent;
            }
            if (a.microsoft != b.microsoft) return a.microsoft ? -1 : 1;
            return a.name.compareToIgnoreCase(b.name);
        });
        if (!filter.isBlank()) {
            String q = filter.trim().toLowerCase(Locale.ROOT);
            accounts.removeIf(a -> !a.name.toLowerCase(Locale.ROOT).contains(q));
        }
        return accounts;
    }

    private LlwvmAccounts.Account selectedAccount(List<LlwvmAccounts.Account> accounts) {
        if (selectedName != null) {
            for (LlwvmAccounts.Account a : LlwvmAccounts.all()) {
                if (a.name.equalsIgnoreCase(selectedName)) return a;
            }
        }
        if (!accounts.isEmpty()) {
            LlwvmAccounts.Account pick = accounts.get(0);
            for (LlwvmAccounts.Account a : accounts) {
                if (LlwvmAccounts.isActive(a)) {
                    pick = a;
                    break;
                }
            }
            selectedName = pick.name;
            return pick;
        }
        return null;
    }

    private void render(NVGU vg) {
        targets.clear();
        if (minecraft != null && minecraft.mouseHandler != null && minecraft.getWindow() != null) {
            lastMouseX = NanoVGManager.toScaledMouseX(minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()));
            lastMouseY = NanoVGManager.toScaledMouseY(minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()));
        }
        syncTheme();
        openAlpha = Math.clamp(WsaTheme.easeEmphasizedDecelerate(
                (float) (System.currentTimeMillis() - openedAt) / 300f), 0f, 1f);
        WsaTheme.backdrop(vg, guiW, guiH, 14f, Math.round(116f * openAlpha));
        final float openT = openAlpha;
        vg.globalAlpha(openT, () -> renderWindow(vg, openT));
        if (cookieBrowserOpen) {
            cookieTargetStart = targets.size();
            renderCookieBrowser(vg);
        } else {
            cookieTargetStart = -1;
        }
    }

    private void renderWindow(NVGU vg, float openT) {
        float winX = 16f;
        float winY = 16f + (1f - openT) * 12f;
        float winW = Math.max(520f, guiW - 32f);
        float winH = Math.max(340f, guiH - 32f);
        if (guiW < winW + 32f) {
            winX = Math.max(0f, (guiW - winW) / 2f);
        }
        GuiKit.glassPanel(vg, winX, winY, winW, winH, 24f, 248);

        // Header
        LlwvmLogo.wordmark(vg, winX + 20f, winY + 26f, 14f, TEXT);
        WsaTheme.text(vg, "/  ALT MANAGER", winX + 20f + LlwvmLogo.wordmarkWidth(vg, 14f) + 8f, winY + 26f,
                MUTED, 215, 10.5f, false, Alignment.LEFT_MIDDLE);
        String current = MinecraftName.of();
        float closeS = 38f;
        float closeX = winX + winW - 12f - closeS;
        float closeY = winY + 12f;
        boolean closeHover = contains(closeX, closeY, closeS, closeS, lastMouseX, lastMouseY);
        GuiKit.iconButton(vg, closeX + closeS / 2f, closeY + closeS / 2f, closeS,
                MaterialIcon.CLOSE, false, closeHover, false);
        targets.add(new ClickTarget(closeX, closeY, closeS, closeS,
                () -> LlwvmClient.clientGuiClose(this), null));

        float sigW = Math.min(210f, Math.max(110f, vg.textWidth(current,
                NVGFonts.INTER_SEMIBOLD.getIdentifier(), 11f) + 62f));
        float sigH = 32f;
        float sigX = closeX - 8f - sigW;
        float sigY = winY + 15f;
        vg.roundedRectangle(sigX, sigY, sigW, sigH, 16f, Theme.surfaceContainerHighest());
        GuiKit.avatar(vg, sigX + 18f, sigY + 16f, 9f, current, false);
        WsaTheme.text(vg, "SIGNED IN", sigX + 33f, sigY + 16f, MUTED, 195, 8f, true,
                Alignment.LEFT_MIDDLE);
        float signedLabelW = vg.textWidth("SIGNED IN", NVGFonts.INTER_SEMIBOLD.getIdentifier(), 8f) + 8f;
        WsaTheme.text(vg, GuiKit.fit(vg, current, NVGFonts.INTER_MEDIUM.getIdentifier(), 10f,
                        sigW - 40f - signedLabelW),
                sigX + 33f + signedLabelW, sigY + 16f, OK, 235, 10f, true, Alignment.LEFT_MIDDLE);

        float cx = winX + 20f;
        float cy = winY + 62f;
        float cw = winW - 40f;
        float ch = winH - 78f;

        boolean wide = cw >= 600f;
        float leftW = wide ? Math.clamp(cw * 0.36f, 250f, 340f)
                : Math.clamp(cw * 0.42f, 190f, 260f);
        float gap = wide ? 12f : 10f;
        renderAccountsCard(vg, cx, cy, leftW, ch);
        float rx = cx + leftW + gap;
        renderRightCard(vg, rx, cy, cx + cw - rx, ch);
    }

    private void renderRightCard(NVGU vg, float x, float y, float w, float h) {
        rightX = x;
        rightY = y;
        rightW = w;
        rightH = h;
        GuiKit.glassCard(vg, x, y, w, h, 20f, Theme.input(), 176, 185);
        final float DETAIL_H = 202f;
        final float SESSION_H = 226f;
        float contentH = DETAIL_H + SESSION_H;
        detailMaxScroll = Math.max(0f, contentH - h);
        detailScroll = Math.clamp(detailScroll, 0f, detailMaxScroll);
        List<LlwvmAccounts.Account> accounts = sortedAccounts();
        LlwvmAccounts.Account account = selectedAccount(accounts);
        float top = y - detailScroll;

        clipActive = true;
        clipX = x + 1f;
        clipY = y + 1f;
        clipW = w - 2f;
        clipH = h - 2f;
        try {
            vg.scissor(x, y, w, h, () -> {
                renderDetailSection(vg, x, top, w, account);
                GuiKit.hairline(vg, x + 14f, x + w - 14f, top + DETAIL_H - 5f, 150);
                renderSessionSection(vg, x, top + DETAIL_H, w);
            });
        } finally {
            clipActive = false;
        }
        if (detailMaxScroll > 0f) {
            float trackY = y + 8f;
            float trackH = Math.max(20f, h - 16f);
            float thumbH = Math.max(24f, trackH * h / contentH);
            float thumbY = trackY + (trackH - thumbH) * (detailScroll / detailMaxScroll);
            vg.roundedRectangle(x + w - 7f, trackY, 4f, trackH, 2f, Theme.outlineVariant(80));
            vg.roundedRectangle(x + w - 7f, thumbY, 3f, thumbH, 1.5f, Theme.muted(160));
        }
    }

    private void renderAccountsCard(NVGU vg, float x, float y, float w, float h) {
        GuiKit.glassCard(vg, x, y, w, h, 20f, Theme.input(), 185, 185);
        List<LlwvmAccounts.Account> accounts = sortedAccounts();
        int total = LlwvmAccounts.all().size();
        String count = accounts.size() == total ? String.valueOf(total) : accounts.size() + "/" + total;
        WsaTheme.label(vg, "ACCOUNTS", x + 16f, y + 16f, ACCENT, 225);
        float labelW = vg.textWidth("ACCOUNTS", NVGFonts.INTER_SEMIBOLD.getIdentifier(), 10f);
        WsaTheme.text(vg, count, x + 16f + labelW + 8f, y + 16f, MUTED, 195, 10f, true,
                Alignment.LEFT_TOP);

        // Sort pill
        float sortW = 86f;
        float sortH = 24f;
        float sortX = x + w - 14f - sortW;
        float sortY = y + 9f;
        boolean sortHover = contains(sortX, sortY, sortW, sortH, lastMouseX, lastMouseY);
        vg.roundedRectangle(sortX, sortY, sortW, sortH, 12f,
                sortHover ? Theme.surfaceContainerHighest() : Theme.surfaceContainerHigh());
        GuiKit.icon(vg, MaterialIcon.RELOAD, sortX + 14f, sortY + 12f, 10f,
                sortHover ? TEXT : MUTED, 200, Alignment.CENTER_MIDDLE);
        WsaTheme.text(vg, sortByName ? "A–Z" : "Recent", sortX + 25f, sortY + 12f,
                sortHover ? TEXT : MUTED, 220, 9.2f, true, Alignment.LEFT_MIDDLE);
        targets.add(new ClickTarget(sortX, sortY, sortW, sortH,
                () -> sortByName = !sortByName, null));

        // Filter field
        float fx = x + 14f;
        float fy = y + 44f;
        float fw = w - 28f;
        float fh = 32f;
        vg.roundedRectangle(fx, fy, fw, fh, fh / 2f, Theme.surfaceContainerHighest());
        if (filterFocused) {
            vg.roundedRectangleBorder(fx, fy, fw, fh, fh / 2f, 2f, ACCENT, Border.INSIDE);
        }
        GuiKit.icon(vg, MaterialIcon.SEARCH, fx + 17f, fy + fh / 2f, 13f,
                filterFocused ? ACCENT : MUTED, 220, Alignment.CENTER_MIDDLE);
        String shownFilter = filter.isEmpty() ? "Search accounts" : filter + (filterFocused ? "_" : "");
        WsaTheme.text(vg, GuiKit.fit(vg, shownFilter, NVGFonts.INTER.getIdentifier(), 10.8f,
                        filter.isEmpty() ? fw - 46f : fw - 66f),
                fx + 34f, fy + fh / 2f, filter.isEmpty() ? MUTED : TEXT, 232, 10.8f, false,
                Alignment.LEFT_MIDDLE);
        if (!filter.isEmpty()) {
            float clearX = fx + fw - 17f;
            float clearY = fy + fh / 2f;
            boolean clearHover = contains(clearX - 9f, clearY - 9f, 18f, 18f, lastMouseX, lastMouseY);
            vg.roundedRectangle(clearX - 9f, clearY - 9f, 18f, 18f, 9f,
                    clearHover ? Theme.onSurface(28) : Theme.onSurface(0));
            GuiKit.icon(vg, MaterialIcon.CLOSE, clearX, clearY, 10f,
                    clearHover ? TEXT : MUTED, 225, Alignment.CENTER_MIDDLE);
            targets.add(new ClickTarget(clearX - 9f, fy + 2f, 18f, fh - 4f,
                    () -> { filter = ""; setFilterFocused(false); }, null));
        }
        targets.add(new ClickTarget(fx, fy, fw, fh,
                () -> { setInputFocused(false); setFilterFocused(true); }, null));

        // List geometry
        float bottom = y + h - 14f;
        float btn2Y = bottom - 30f;
        float btn1Y = btn2Y - 6f - 30f;
        float offlineH = 28f;
        float offlineY = btn1Y - 10f - offlineH;
        float listTop = y + 86f;
        float listBottom = offlineY - 8f;
        float viewH = Math.max(36f, listBottom - listTop);
        listX = x;
        listY = y;
        listW = w;
        listH = h;
        listViewTop = listTop;
        listViewH = viewH;

        float totalH = accounts.size() * ROW_STEP + 6f;
        listMaxScroll = Math.max(0f, totalH - viewH);
        listScroll = Math.clamp(listScroll, 0f, listMaxScroll);

        if (accounts.isEmpty()) {
            GuiKit.icon(vg, filter.isBlank() ? MaterialIcon.PERSON : MaterialIcon.SEARCH,
                    x + w / 2f, listTop + viewH * 0.38f, 24f, MUTED, 90, Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, filter.isBlank() ? "No accounts yet" : "No accounts found",
                    x + w / 2f, listTop + viewH * 0.38f + 28f, MUTED, 205, 11f, true,
                    Alignment.CENTER_MIDDLE);
        } else {
            final float[] ry = { listTop + 2f - listScroll };
            vg.scissor(x + 2f, listTop, w - 4f, viewH, () -> {
                for (LlwvmAccounts.Account account : accounts) {
                    float rowY = ry[0];
                    ry[0] += ROW_STEP;
                    if (rowY + ROW_H < listTop || rowY > listTop + viewH) continue;
                    boolean active = LlwvmAccounts.isActive(account);
                    boolean selected = selectedName != null && selectedName.equalsIgnoreCase(account.name);
                    float rx = x + 8f;
                    float rw = w - 16f;
                    boolean hover = contains(rx, rowY, rw, ROW_H, lastMouseX, lastMouseY)
                            && contains(x + 2f, listTop, w - 4f, viewH, lastMouseX, lastMouseY);
                    if (selected) {
                        vg.roundedRectangle(rx, rowY, rw, ROW_H, 16f, Theme.secondaryContainer());
                    } else if (active) {
                        vg.roundedRectangle(rx, rowY, rw, ROW_H, 16f, Theme.primaryContainer(150));
                    } else if (hover) {
                        vg.roundedRectangle(rx, rowY, rw, ROW_H, 16f, Theme.onSurface(16));
                    }
                    GuiKit.avatar(vg, rx + 24f, rowY + ROW_H / 2f, 15f, account.name, active);

                    String proxyId = LlwvmAccounts.proxyIdOf(account);
                    ProxyEntry boundProxy = proxyId == null ? null : LlwvmProxies.find(proxyId);
                    float chipW = 74f;
                    float chipH = 20f;
                    float chipX = rx + rw - 8f - chipW;
                    float chipY = rowY + (ROW_H - chipH) / 2f;
                    boolean chipHover = contains(chipX, chipY, chipW, chipH, lastMouseX, lastMouseY)
                            && contains(x + 2f, listTop, w - 4f, viewH, lastMouseX, lastMouseY);
                    String chipLabel;
                    if (boundProxy != null) {
                        chipLabel = GuiKit.fit(vg, boundProxy.type, NVGFonts.INTER_SEMIBOLD.getIdentifier(),
                                8.2f, chipW - 14f);
                    } else {
                        chipLabel = proxyId == null ? "DIRECT" : "MISSING";
                    }
                    vg.roundedRectangle(chipX, chipY, chipW, chipH, chipH / 2f,
                            boundProxy != null ? (chipHover ? Theme.primaryContainer()
                                    : Theme.primaryContainer(185))
                                    : (chipHover ? Theme.surfaceContainerHighest() : Theme.surfaceContainerHigh()));
                    GuiKit.icon(vg, MaterialIcon.PUBLIC, chipX + 12f, chipY + chipH / 2f, 9f,
                            boundProxy != null ? Theme.onPrimaryContainer() : (proxyId != null ? DANGER : MUTED),
                            215, Alignment.CENTER_MIDDLE);
                    WsaTheme.text(vg, chipLabel, chipX + 21f, chipY + chipH / 2f,
                            boundProxy != null ? Theme.onPrimaryContainer()
                                    : (proxyId == null ? MUTED : DANGER),
                            235, 8.2f, true, Alignment.LEFT_MIDDLE);

                    String shownName = GuiKit.fit(vg, account.name, NVGFonts.INTER_SEMIBOLD.getIdentifier(),
                            11.3f, Math.max(36f, chipX - (rx + 46f) - 8f));
                    WsaTheme.text(vg, shownName, rx + 46f, rowY + 20f,
                            selected ? Theme.onSecondaryContainer() : TEXT, selected ? 250 : 230,
                            11.3f, active || selected, Alignment.LEFT_MIDDLE);
                    String status;
                    Color statusColor;
                    if (active) {
                        status = "Active";
                        statusColor = OK;
                    } else if (account.expired()) {
                        status = account.renewable() ? "Expired · renewable" : "Expired";
                        statusColor = DANGER;
                    } else {
                        status = account.microsoft ? "Microsoft" : "Offline";
                        statusColor = MUTED;
                    }
                    WsaTheme.text(vg, GuiKit.fit(vg, status, NVGFonts.INTER.getIdentifier(), 9.2f,
                                    Math.max(36f, chipX - (rx + 46f) - 8f)),
                            rx + 46f, rowY + 35f, statusColor, 210, 9.2f, false, Alignment.LEFT_MIDDLE);

                    LlwvmAccounts.Account a = account;
                    float clipTop = Math.max(rowY, listTop);
                    float clipBottom = Math.min(rowY + ROW_H, listTop + viewH);
                    if (clipBottom > clipTop) {
                        targets.add(new ClickTarget(rx, clipTop, rw, clipBottom - clipTop,
                                () -> selectRow(a),
                                () -> {
                                    LlwvmAccounts.remove(a);
                                    if (selectedName != null && selectedName.equalsIgnoreCase(a.name)) {
                                        selectedName = null;
                                        feedback("Removed " + a.name);
                                    }
                                }));
                        float chipTop = Math.max(chipY, clipTop);
                        float chipBottom = Math.min(chipY + chipH, clipBottom);
                        if (chipBottom > chipTop) {
                            targets.add(new ClickTarget(chipX, chipTop, chipW, chipBottom - chipTop,
                                    () -> cycleAccountProxy(a), null));
                        }
                    }
                }
            });
            if (listMaxScroll > 0f) {
                float trackY = listTop + 2f;
                float trackH = viewH - 4f;
                float thumbH = Math.max(22f, trackH * viewH / (viewH + listMaxScroll));
                float thumbY = trackY + (trackH - thumbH) * (listScroll / listMaxScroll);
                vg.roundedRectangle(x + w - 7f, trackY, 4f, trackH, 2f, Theme.outlineVariant(80));
                vg.roundedRectangle(x + w - 7f, thumbY, 4f, thumbH, 2f, Theme.muted(185));
            }
        }

        float offlineX = x + 14f;
        float offlineW = w - 28f;
        vg.roundedRectangle(offlineX, offlineY, offlineW, offlineH, 14f, Theme.surfaceContainerHighest());
        vg.roundedRectangleBorder(offlineX, offlineY, offlineW, offlineH, 14f,
                offlineFocused ? 2f : 1f, offlineFocused ? ACCENT : Theme.outline(), Border.INSIDE);
        GuiKit.icon(vg, MaterialIcon.PERSON, offlineX + 15f, offlineY + offlineH / 2f, 12f,
                offlineFocused ? ACCENT : MUTED, 215, Alignment.CENTER_MIDDLE);
        String offlineShown = offlineName.isEmpty()
                ? "Cracked username (or random)"
                : offlineName + (offlineFocused ? "_" : "");
        WsaTheme.text(vg, GuiKit.fit(vg, offlineShown, NVGFonts.INTER.getIdentifier(), 10.2f, offlineW - 42f),
                offlineX + 31f, offlineY + offlineH / 2f,
                offlineName.isEmpty() ? MUTED : TEXT, 232, 10.2f, false, Alignment.LEFT_MIDDLE);
        targets.add(new ClickTarget(offlineX, offlineY, offlineW, offlineH,
                () -> { setInputFocused(false); setFilterFocused(false); setOfflineFocused(true); }, null));

        float half = (w - 36f) / 2f;
        button(vg, x + 14f, btn1Y, half, 30f, "Add Cracked", true, null, null,
                this::addCrackedAndClose);
        button(vg, x + 22f + half, btn1Y, half, 30f, "Add Microsoft", false, null, null,
                () -> LlwvmAccounts.addMicrosoft(this::closeToGame));
        button(vg, x + 14f, btn2Y, half, 30f, "Random Name", false, null, null,
                () -> {
                    offlineName = LlwvmAccounts.randomName();
                    setOfflineFocused(true);
                });
        button(vg, x + 22f + half, btn2Y, half, 30f, "Refresh Expired", false, null, null,
                () -> {
                    int refreshCount = 0;
                    for (LlwvmAccounts.Account account : LlwvmAccounts.all()) {
                        if (account.expired() && account.renewable()) {
                            refreshCount++;
                            LlwvmAccounts.refresh(account, null, this::feedback);
                        }
                    }
                    feedback(refreshCount == 0 ? "No expired Microsoft tokens to refresh"
                            : "Refreshing " + refreshCount + " expired token" + (refreshCount == 1 ? "..." : "s..."));
                });
    }

    private void selectRow(LlwvmAccounts.Account account) {
        long now = System.currentTimeMillis();
        if (account.name.equalsIgnoreCase(lastRowName) && now - lastRowAt < 350L) {
            lastRowName = null;
            lastRowAt = 0L;
            selectedName = account.name;
            feedback("Signing in as " + account.name);
            LlwvmAccounts.use(account, this::closeToGame, this::feedback);
            return;
        }
        lastRowName = account.name;
        lastRowAt = now;
        selectedName = account.name;
        detailFeedback = "";
    }

    private void renderDetailSection(NVGU vg, float x, float top, float w,
                                     LlwvmAccounts.Account account) {
        WsaTheme.label(vg, "ACCOUNT DETAIL", x + 16f, top + 11f, ACCENT, 225);
        if (account != null) {
            String statusLabel;
            Color statusColor;
            if (LlwvmAccounts.isActive(account)) {
                statusLabel = "ACTIVE";
                statusColor = OK;
            } else if (account.expired()) {
                statusLabel = "EXPIRED";
                statusColor = DANGER;
            } else {
                statusLabel = account.microsoft ? "MICROSOFT" : "OFFLINE";
                statusColor = MUTED;
            }
            float pillW = Math.max(58f, vg.textWidth(statusLabel, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 8.5f) + 22f);
            float pillX = x + w - 14f - pillW;
            float pillY = top + 5f;
            vg.roundedRectangle(pillX, pillY, pillW, 20f, 10f, GuiKit.a(statusColor, 36));
            WsaTheme.text(vg, statusLabel, pillX + pillW / 2f, pillY + 10f, statusColor, 235, 8.5f,
                    true, Alignment.CENTER_MIDDLE);
        }
        GuiKit.hairline(vg, x + 14f, x + w - 14f, top + 34f, 155);

        if (account == null) {
            GuiKit.icon(vg, MaterialIcon.PERSON, x + w / 2f, top + 96f, 26f, MUTED, 85,
                    Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, "No account selected", x + w / 2f, top + 124f, MUTED, 205,
                    11.5f, true, Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, "Add an account on the left or pick one.", x + w / 2f, top + 140f,
                    MUTED, 165, 9.5f, false, Alignment.CENTER_MIDDLE);
            return;
        }

        boolean active = LlwvmAccounts.isActive(account);
        boolean expired = account.expired();
        GuiKit.avatar(vg, x + 42f, top + 68f, 21f, account.name, active);
        float textX = x + 74f;
        float textMax = Math.max(48f, x + w - 18f - textX);
        WsaTheme.text(vg, GuiKit.fit(vg, account.name, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 16f, textMax),
                textX, top + 52f, TEXT, 245, 16f, true, Alignment.LEFT_TOP);
        String kind = account.microsoft ? "Microsoft account" : "Offline profile";
        String uuidShort = account.uuid == null || account.uuid.length() < 8 ? ""
                : account.uuid.substring(0, 8).toUpperCase(Locale.ROOT);
        String sub = uuidShort.isEmpty() ? kind : kind + "  ·  " + uuidShort;
        WsaTheme.text(vg, GuiKit.fit(vg, sub, NVGFonts.INTER.getIdentifier(), 9.2f, textMax),
                textX, top + 72f, MUTED, 200, 9.2f, false, Alignment.LEFT_TOP);

        // Proxy binding capsule
        String proxyId = LlwvmAccounts.proxyIdOf(account);
        ProxyEntry boundProxy = proxyId == null ? null : LlwvmProxies.find(proxyId);
        String proxyText;
        if (boundProxy != null) proxyText = "Proxy  ·  " + boundProxy.type + "  " + boundProxy.label();
        else if (proxyId != null) proxyText = "Proxy  ·  missing binding (click to cycle)";
        else proxyText = "Proxy  ·  Direct connection";
        float proxW = w - 36f;
        float proxH = 27f;
        float proxX = x + 18f;
        float proxY = top + 94f;
        boolean proxHover = contains(proxX, proxY, proxW, proxH, lastMouseX, lastMouseY);
        vg.roundedRectangle(proxX, proxY, proxW, proxH, proxH / 2f,
                boundProxy != null ? (proxHover ? Theme.primaryContainer() : Theme.primaryContainer(185))
                        : (proxyId != null ? GuiKit.a(DANGER, proxHover ? 42 : 24)
                        : (proxHover ? Theme.surfaceContainerHighest() : Theme.surfaceContainerHigh())));
        GuiKit.icon(vg, MaterialIcon.PUBLIC, proxX + 16f, proxY + proxH / 2f, 11f,
                boundProxy != null ? Theme.onPrimaryContainer() : (proxyId != null ? DANGER : MUTED), 225,
                Alignment.CENTER_MIDDLE);
        WsaTheme.text(vg, GuiKit.fit(vg, proxyText, NVGFonts.INTER_MEDIUM.getIdentifier(), 9.6f, proxW - 44f),
                proxX + 28f, proxY + proxH / 2f,
                boundProxy != null ? Theme.onPrimaryContainer() : (proxyId != null ? DANGER : MUTED),
                235, 9.6f, boundProxy != null, Alignment.LEFT_MIDDLE);
        GuiKit.icon(vg, MaterialIcon.RELOAD, proxX + proxW - 14f, proxY + proxH / 2f, 10f,
                proxHover ? TEXT : MUTED, 185, Alignment.CENTER_MIDDLE);
        addContentTarget(proxX, proxY, proxW, proxH, () -> cycleAccountProxy(account), null);

        String expiry = expiryLabel(account);
        if (!expiry.isEmpty()) {
            WsaTheme.text(vg, GuiKit.fit(vg, expiry, NVGFonts.INTER.getIdentifier(), 9.2f, w - 36f),
                    x + 20f, top + 128f, expired ? DANGER : MUTED, 205, 9.2f, false,
                    Alignment.LEFT_MIDDLE);
        }

        float btnY = top + 158f;
        float btnH = 30f;
        if (!detailFeedback.isEmpty() && System.currentTimeMillis() - detailFeedbackAt < 5000L) {
            WsaTheme.text(vg, GuiKit.fit(vg, detailFeedback, NVGFonts.INTER.getIdentifier(), 9f, w - 36f),
                    x + 20f, top + 144f, ACCENT, 210, 9f, false, Alignment.LEFT_MIDDLE);
        } else {
            WsaTheme.text(vg, GuiKit.fit(vg, "Click the proxy pill to cycle bindings", NVGFonts.INTER.getIdentifier(),
                            9f, w - 36f),
                    x + 20f, top + 144f, MUTED, 160, 9f, false, Alignment.LEFT_MIDDLE);
        }
        float btnAvail = Math.max(150f, w - 36f);
        float deleteW = account.microsoft ? Math.clamp(btnAvail * 0.24f, 52f, 74f)
                : Math.clamp(btnAvail * 0.28f, 58f, 78f);
        float refreshW = account.microsoft ? Math.clamp(btnAvail * 0.26f, 56f, 84f) : 0f;
        float gaps = account.microsoft ? 16f : 8f;
        float signW = Math.max(66f, btnAvail - deleteW - refreshW - gaps);
        float bx = x + 18f;
        button(vg, bx, btnY, signW, btnH, active ? "Re-sign in" : "Sign in", true, null, null,
                () -> {
                    feedback(account.expired() && account.renewable()
                            ? "Refreshing session for " + account.name + "..."
                            : "Signing in as " + account.name);
                    LlwvmAccounts.use(account, this::closeToGame, this::feedback);
                });
        bx += signW + 8f;
        if (account.microsoft) {
            button(vg, bx, btnY, refreshW, btnH, "Refresh", false, null, null,
                    () -> {
                        if (account.renewable()) {
                            feedback("Refreshing token...");
                            LlwvmAccounts.refresh(account,
                                    () -> feedback("Token refreshed for " + account.name),
                                    this::feedback);
                        } else {
                            Hud.notify("Refresh", "No refresh token saved for " + account.name, false);
                            feedback("No refresh token saved");
                        }
                    });
            bx += refreshW + 8f;
        }
        button(vg, bx, btnY, deleteW, btnH, "Delete", false, DANGER, null,
                () -> {
                    LlwvmAccounts.remove(account);
                    if (selectedName != null && selectedName.equalsIgnoreCase(account.name)) selectedName = null;
                    feedback("Removed " + account.name);
                });
    }

    private void renderSessionSection(NVGU vg, float x, float top, float w) {
        WsaTheme.label(vg, "SESSION / LOGIN", x + 16f, top + 11f, ACCENT, 225);
        String pending = LlwvmAccounts.pending();
        boolean hasPending = pending != null;
        if (hasPending) {
            float cancelW = 62f;
            float cancelH = 22f;
            float cancelX = x + w - 14f - cancelW;
            float cancelY = top + 4f;
            boolean ch = contains(cancelX, cancelY, cancelW, cancelH, lastMouseX, lastMouseY);
            vg.roundedRectangle(cancelX, cancelY, cancelW, cancelH, cancelH / 2f,
                    ch ? GuiKit.a(DANGER, 46) : Theme.surfaceContainerHigh());
            WsaTheme.text(vg, "Cancel", cancelX + cancelW / 2f, cancelY + cancelH / 2f,
                    ch ? DANGER : TEXT, 225, 8.8f, true, Alignment.CENTER_MIDDLE);
            addContentTarget(cancelX, cancelY, cancelW, cancelH, LlwvmAccounts::cancel, null);
        } else {
            WsaTheme.text(vg, "Ctrl+V paste · Enter signs in", x + w - 16f, top + 11f, MUTED, 180,
                    8.6f, false, Alignment.RIGHT_TOP);
        }
        GuiKit.hairline(vg, x + 14f, x + w - 14f, top + 34f, 155);

        float fieldX = x + 16f;
        float fieldY = top + 42f;
        float fieldW = w - 32f;
        float fieldH = 32f;
        vg.roundedRectangle(fieldX, fieldY, fieldW, fieldH, 12f, Theme.surfaceContainerHighest());
        vg.roundedRectangleBorder(fieldX, fieldY, fieldW, fieldH, 12f, inputFocused ? 2f : 1f,
                inputFocused ? ACCENT : Theme.outline(), Border.INSIDE);
        GuiKit.icon(vg, MaterialIcon.KEY, fieldX + 16f, fieldY + fieldH / 2f, 12f,
                inputFocused ? ACCENT : MUTED, 210, Alignment.CENTER_MIDDLE);
        String shown;
        if (input.isEmpty()) shown = "username:token, M.C..., eyJ... or cookie file";
        else if (!inputFocused && input.length() > 24)
            shown = input.substring(0, 10) + "••••••" + input.substring(input.length() - 6);
        else shown = input + (inputFocused ? "_" : "");
        WsaTheme.text(vg, GuiKit.fit(vg, shown, NVGFonts.INTER.getIdentifier(), 10.6f, fieldW - 44f),
                fieldX + 30f, fieldY + fieldH / 2f, input.isEmpty() ? MUTED : TEXT, 230, 10.6f, false,
                Alignment.LEFT_MIDDLE);
        addContentTarget(fieldX, fieldY, fieldW, fieldH,
                () -> { setFilterFocused(false); setInputFocused(true); }, null);

        WsaTheme.text(vg, "Supports session strings, cookie files and offline names",
                fieldX + 2f, top + 79f, MUTED, 165, 8.5f, false, Alignment.LEFT_TOP);

        float by = top + 93f;
        float btnH = 30f;
        float half = (fieldW - 8f) / 2f;
        button(vg, fieldX, by, half, btnH, "Use Session", true, null, null,
                () -> LlwvmAccounts.addSession(input));
        button(vg, fieldX + half + 8f, by, half, btnH, "Cookie File", false, null, null,
                this::chooseCookieFile);

        float cancelY = top + 129f;
        float cancelH = 26f;
        boolean cancelHover = contains(fieldX, cancelY, fieldW, cancelH, lastMouseX, lastMouseY);
        vg.roundedRectangle(fieldX, cancelY, fieldW, cancelH, cancelH / 2f,
                hasPending ? (cancelHover ? GuiKit.a(DANGER, 46) : Theme.surfaceContainerHigh())
                        : Theme.surfaceContainerHigh(140));
        if (hasPending) {
            vg.roundedRectangleBorder(fieldX, cancelY, fieldW, cancelH, cancelH / 2f, 1f,
                    cancelHover ? DANGER : Theme.outline(), Border.INSIDE);
        }
        WsaTheme.text(vg, "Cancel pending login", fieldX + fieldW / 2f, cancelY + cancelH / 2f,
                hasPending ? (cancelHover ? DANGER : TEXT) : MUTED, hasPending ? 225 : 145,
                9f, true, Alignment.CENTER_MIDDLE);
        addContentTarget(fieldX, cancelY, fieldW, cancelH, LlwvmAccounts::cancel, null);

        float statusY = top + 161f;
        float statusH = 58f;
        vg.roundedRectangle(fieldX, statusY, fieldW, statusH, 16f,
                hasPending ? Theme.primaryContainer(150) : Theme.surfaceContainerHigh());
        String statusLabel = hasPending
                ? "IN PROGRESS" + " .".repeat(1 + (int) (System.currentTimeMillis() / 400) % 3)
                : "STATUS";
        GuiKit.icon(vg, hasPending ? MaterialIcon.SYNC_PROBLEM : MaterialIcon.INFO,
                fieldX + 16f, statusY + 15f, 10f, hasPending ? ACCENT : MUTED, 210,
                Alignment.CENTER_MIDDLE);
        WsaTheme.label(vg, statusLabel, fieldX + 27f, statusY + 10f, hasPending ? ACCENT : MUTED, 220);
        String notice = LlwvmAccounts.lastNotice();
        String line = hasPending ? pending : (notice != null && !notice.isBlank() ? notice : "Ready");
        List<String> lines = GuiKit.wrap(vg, line, NVGFonts.INTER.getIdentifier(), 9.8f, fieldW - 24f, 2);
        float ly = statusY + 25f;
        for (int i = 0; i < lines.size(); i++) {
            WsaTheme.text(vg, lines.get(i), fieldX + 12f, ly, i == 0 ? TEXT : MUTED, i == 0 ? 230 : 205,
                    9.8f, false, Alignment.LEFT_TOP);
            ly += 14f;
        }
    }

    private void addContentTarget(float x, float y, float w, float h, Runnable action, Runnable secondary) {
        if (!clipActive) {
            targets.add(new ClickTarget(x, y, w, h, action, secondary));
            return;
        }
        float nx = Math.max(x, clipX);
        float ny = Math.max(y, clipY);
        float nx2 = Math.min(x + w, clipX + clipW);
        float ny2 = Math.min(y + h, clipY + clipH);
        if (nx2 <= nx || ny2 <= ny) return;
        targets.add(new ClickTarget(nx, ny, nx2 - nx, ny2 - ny, action, secondary));
    }

    private static String expiryLabel(LlwvmAccounts.Account account) {
        StringBuilder sb = new StringBuilder();
        if (!account.microsoft) {
            sb.append("Offline session · no token expiry");
        } else if (account.expires <= 0L) {
            sb.append("Session token");
        } else {
            long left = account.expires - System.currentTimeMillis();
            if (left <= 0L) {
                sb.append(account.renewable() ? "Access token expired · refresh token saved" : "Access token expired");
            } else {
                sb.append("Token valid for ").append(duration(left));
            }
        }
        if (account.lastUsed > 0L) {
            sb.append("  ·  used ").append(ago(System.currentTimeMillis() - account.lastUsed));
        }
        return sb.toString();
    }

    private static String duration(long millis) {
        long minutes = Math.max(1L, millis / 60000L);
        if (minutes < 60L) return minutes + "m";
        long hours = minutes / 60L;
        if (hours < 48L) return hours + "h " + (minutes % 60L) + "m";
        return (hours / 24L) + "d " + (hours % 24L) + "h";
    }

    private static String ago(long millis) {
        if (millis < 60000L) return "just now";
        long minutes = millis / 60000L;
        if (minutes < 60L) return minutes + "m ago";
        long hours = minutes / 60L;
        if (hours < 48L) return hours + "h ago";
        return (hours / 24L) + "d ago";
    }

    private void cycleAccountProxy(LlwvmAccounts.Account account) {
        List<ProxyEntry> proxies = LlwvmProxies.all();
        String current = LlwvmAccounts.proxyIdOf(account);
        if (current == null) {
            if (proxies.isEmpty()) {
                Hud.notify("Proxy", "No proxies configured", false);
                feedback("No proxies configured");
                return;
            }
            LlwvmAccounts.setProxy(account, proxies.get(0).id);
            Hud.notify("Proxy binding", account.name + " → " + proxies.get(0).type + " " + proxies.get(0).label(), true);
            feedback(account.name + " → " + proxies.get(0).type + " " + proxies.get(0).label());
            return;
        }
        int idx = -1;
        for (int i = 0; i < proxies.size(); i++) {
            if (proxies.get(i).id.equals(current)) { idx = i; break; }
        }
        if (idx >= 0 && idx + 1 < proxies.size()) {
            LlwvmAccounts.setProxy(account, proxies.get(idx + 1).id);
            Hud.notify("Proxy binding", account.name + " → " + proxies.get(idx + 1).type + " " + proxies.get(idx + 1).label(), true);
            feedback(account.name + " → " + proxies.get(idx + 1).type + " " + proxies.get(idx + 1).label());
        } else {
            LlwvmAccounts.setProxy(account, null);
            Hud.notify("Proxy binding", account.name + " → direct", true);
            feedback(account.name + " → direct");
        }
    }

    private Path typedCookiePath() {
        String raw = input.trim();
        if (raw.isEmpty()) return null;
        if (raw.length() >= 2 && ((raw.startsWith("\"") && raw.endsWith("\""))
                || (raw.startsWith("'") && raw.endsWith("'")))) {
            raw = raw.substring(1, raw.length() - 1);
        }
        if (raw.startsWith("~")) {
            raw = System.getProperty("user.home", ".") + raw.substring(1);
        }
        try {
            return raw.isEmpty() ? null : Path.of(raw).toAbsolutePath().normalize();
        } catch (Exception ignored) {
            return null;
        }
    }

    private void chooseCookieFile() {
        Path typed = typedCookiePath();
        if (typed != null && Files.isRegularFile(typed)) {
            cookieDir = typed.getParent();
            LlwvmAccounts.addCookie(typed.toFile());
            return;
        }
        openCookieBrowser(typed != null && Files.isDirectory(typed) ? typed : null);
    }

    private void openCookieBrowser(Path preferredStart) {
        setInputFocused(false);
        setOfflineFocused(false);
        setFilterFocused(false);
        Path start = preferredStart;
        if (start == null || !Files.isDirectory(start)) start = cookieDir;
        if (start == null || !Files.isDirectory(start)) {
            start = Path.of(System.getProperty("user.home", ".")).toAbsolutePath();
            if (!Files.isDirectory(start)) start = Path.of(".").toAbsolutePath();
        }
        cookieBrowserOpen = true;
        cookieBrowserOpenedAt = System.currentTimeMillis();
        cookieBrowserNotice = "";
        cookieScroll = 0f;
        cookieMaxScroll = 0f;
        loadCookieDir(start);
    }

    private void closeCookieBrowser() {
        cookieBrowserOpen = false;
        cookieTargetStart = -1;
    }

    private void loadCookieDir(Path dir) {
        if (dir == null) return;
        try {
            Path real = dir.toAbsolutePath().normalize();
            if (!Files.isDirectory(real)) {
                cookieBrowserNotice = "Not a folder · " + real.getFileName();
                return;
            }
            List<Path> items = new ArrayList<>();
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(real)) {
                for (Path entry : stream) {
                    String name = entry.getFileName() == null ? "" : entry.getFileName().toString();
                    if (name.isEmpty() || name.startsWith(".")) continue;
                    if (Files.isDirectory(entry)) {
                        items.add(entry);
                    } else if (Files.isRegularFile(entry)) {
                        try {
                            if (Files.isReadable(entry) && Files.size(entry) <= 16L * 1024L * 1024L) {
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
            cookieDir = real;
            cookieEntries = items;
            cookieScroll = 0f;
            cookieMaxScroll = 0f;
            cookieBrowserNotice = "";
        } catch (Exception error) {
            cookieBrowserNotice = "Cannot open folder";
        }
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
        if (text == null || text.isEmpty() || maxWidth <= 0f) return "";
        if (vg.textWidth(text, font, size) <= maxWidth) return text;
        int start = 0;
        while (start < text.length() - 1 && vg.textWidth("…" + text.substring(start + 1), font, size) > maxWidth) {
            start++;
        }
        return "…" + text.substring(start + 1);
    }

    private void browserPill(NVGU vg, float x, float y, float w, float h, String label, Runnable action) {
        boolean hover = contains(x, y, w, h, lastMouseX, lastMouseY);
        vg.roundedRectangle(x, y, w, h, h / 2f,
                hover ? Theme.surfaceContainerHighest() : Theme.surfaceContainerHigh());
        if (hover) {
            vg.roundedRectangleBorder(x, y, w, h, h / 2f, 1f, Theme.outline(), Border.INSIDE);
        }
        WsaTheme.text(vg, GuiKit.fit(vg, label, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 8.8f, w - 14f),
                x + w / 2f, y + h / 2f, hover ? TEXT : MUTED, 230, 8.8f, true, Alignment.CENTER_MIDDLE);
        targets.add(new ClickTarget(x, y, w, h, action, null));
    }

    private void renderCookieBrowser(NVGU vg) {
        float t = Math.clamp(WsaTheme.easeEmphasizedDecelerate(
                (System.currentTimeMillis() - cookieBrowserOpenedAt) / 240f), 0f, 1f);
        WsaTheme.backdrop(vg, guiW, guiH, 12f, Math.round(170f * t));
        float mw = Math.min(guiW - 40f, 720f);
        float mh = Math.min(guiH - 48f, 520f);
        float mx = (guiW - mw) * 0.5f;
        float my = (guiH - mh) * 0.5f + (1f - t) * 14f;
        final float bx = mx;
        final float by = my;
        final float bw = mw;
        final float bh = mh;
        vg.globalAlpha(t, () -> renderCookieBrowserBody(vg, bx, by, bw, bh));
    }

    private void renderCookieBrowserBody(NVGU vg, float mx, float my, float mw, float mh) {
        GuiKit.glassPanel(vg, mx, my, mw, mh, 20f, 248);
        WsaTheme.label(vg, "SELECT COOKIE FILE", mx + 18f, my + 14f, ACCENT, 235);
        float closeCx = mx + mw - 26f;
        float closeCy = my + 20f;
        boolean closeHover = contains(closeCx - 14f, closeCy - 14f, 28f, 28f, lastMouseX, lastMouseY);
        GuiKit.iconButton(vg, closeCx, closeCy, 28f, MaterialIcon.CLOSE, false, closeHover, false);
        targets.add(new ClickTarget(closeCx - 14f, closeCy - 14f, 28f, 28f, this::closeCookieBrowser, null));

        String pathText = cookieDir == null ? "" : cookieDir.toString();
        WsaTheme.text(vg, fitTail(vg, pathText, NVGFonts.INTER.getIdentifier(), 10f, mw - 36f),
                mx + 18f, my + 40f, MUTED, 220, 10f, false, Alignment.LEFT_MIDDLE);

        float quickY = my + 54f;
        float qx = mx + 16f;
        Path home = Path.of(System.getProperty("user.home", ".")).toAbsolutePath();
        List<String> quickLabels = new ArrayList<>();
        List<Path> quickPaths = new ArrayList<>();
        addQuickDir(quickLabels, quickPaths, "HOME", home);
        addQuickDir(quickLabels, quickPaths, "DOCUMENTS",
                firstExistingDir(home.resolve("Documents"), home.resolve("Belgeler")));
        addQuickDir(quickLabels, quickPaths, "DOWNLOADS",
                firstExistingDir(home.resolve("Downloads"), home.resolve("İndirilenler")));
        addQuickDir(quickLabels, quickPaths, "DESKTOP",
                firstExistingDir(home.resolve("Desktop"), home.resolve("Masaüstü")));
        addQuickDir(quickLabels, quickPaths, "ROOT", Path.of("/"));
        for (int i = 0; i < quickPaths.size(); i++) {
            float qw = 88f;
            if (qx + qw > mx + mw - 16f) break;
            final Path quickPath = quickPaths.get(i);
            browserPill(vg, qx, quickY, qw, 24f, quickLabels.get(i), () -> {
                cookieScroll = 0f;
                loadCookieDir(quickPath);
            });
            qx += qw + 6f;
        }
        vg.line(mx + 1f, my + 88f, mx + mw - 1f, my + 88f, 1f, GuiKit.a(LINE, 180));

        float listX = mx + 12f;
        float listY = my + 96f;
        float listW = mw - 24f;
        float listH = Math.max(40f, mh - 96f - 50f);
        float rowH = 28f;
        int rowCount = cookieEntries.size() + (cookieDir != null && cookieDir.getParent() != null ? 1 : 0);
        float contentH = rowCount * rowH;
        cookieMaxScroll = Math.max(0f, contentH - listH);
        cookieScroll = Math.clamp(cookieScroll, 0f, cookieMaxScroll);
        final float lx = listX;
        final float ly = listY;
        final float lw = listW;
        final float lh = listH;
        final float scrollOffset = cookieScroll;
        vg.scissor(listX, listY, listW, listH, () -> {
            float y = listY - scrollOffset;
            if (cookieDir != null && cookieDir.getParent() != null) {
                if (y + rowH > listY - 1f && y < listY + listH + 1f) {
                    renderCookieRow(vg, lx, y, lw, rowH, ly, lh, null, true, "..");
                }
                y += rowH;
            }
            for (Path entry : cookieEntries) {
                if (y + rowH > listY - 1f && y < listY + listH + 1f) {
                    boolean directory = Files.isDirectory(entry);
                    String name = entry.getFileName() == null ? "" : entry.getFileName().toString();
                    renderCookieRow(vg, lx, y, lw, rowH, ly, lh, entry, directory, name);
                }
                y += rowH;
            }
            if (cookieEntries.isEmpty()) {
                WsaTheme.text(vg, "No files in this folder", lx + lw * 0.5f, ly + lh * 0.5f + 14f,
                        MUTED, 180, 10f, false, Alignment.CENTER_MIDDLE);
            }
        });

        if (cookieMaxScroll > 1f) {
            float trackX = lx + lw - 5f;
            float trackY = ly + 2f;
            float trackH = lh - 4f;
            float thumbH = Math.max(26f, trackH * (lh / Math.max(lh, lh + cookieMaxScroll)));
            float thumbY = trackY + (cookieScroll / cookieMaxScroll) * (trackH - thumbH);
            vg.roundedRectangle(trackX, trackY, 4f, trackH, 2f, Theme.outlineVariant(80));
            vg.roundedRectangle(trackX, thumbY, 4f, thumbH, 2f, Theme.muted(185));
        }

        browserPill(vg, mx + mw - 108f, my + mh - 40f, 94f, 28f, "CANCEL", this::closeCookieBrowser);
        String footer = cookieBrowserNotice.isBlank()
                ? "Netscape cookies.txt · folders open on click, files sign in"
                : cookieBrowserNotice;
        WsaTheme.text(vg, GuiKit.fit(vg, footer, NVGFonts.INTER.getIdentifier(), 9f, mw - 140f),
                mx + 18f, my + mh - 26f,
                cookieBrowserNotice.isBlank() ? MUTED : DANGER, 190, 9f, false, Alignment.LEFT_MIDDLE);
    }

    private void renderCookieRow(NVGU vg, float x, float y, float w, float h, float viewY, float viewH,
                                 Path path, boolean directory, String name) {
        boolean parentRow = path == null;
        boolean hover = contains(x, viewY, w, viewH, lastMouseX, lastMouseY)
                && contains(x, y, w, h, lastMouseX, lastMouseY);
        vg.roundedRectangle(x + 2f, y + 2f, w - 4f, h - 4f, 8f,
                hover ? GuiKit.a(Theme.primaryContainer(), 180) : GuiKit.a(Theme.surfaceContainerHigh(), 110));
        if (hover) {
            vg.roundedRectangleBorder(x + 2f, y + 2f, w - 4f, h - 4f, 8f, 1f,
                    GuiKit.a(ACCENT, 140), Border.INSIDE);
        }
        float ix = x + 16f;
        float iy = y + h / 2f;
        if (directory) {
            float fw = 14f;
            float fh = 10f;
            float fy = iy - fh * 0.5f + 1f;
            vg.roundedRectangle(ix - fw * 0.5f, fy, fw, fh, 2f, GuiKit.a(ACCENT, hover ? 220 : 170));
            vg.roundedRectangle(ix - fw * 0.5f, fy - 3f, 6.5f, 4f, 1.5f, GuiKit.a(ACCENT, hover ? 220 : 170));
        } else {
            GuiKit.icon(vg, MaterialIcon.FILE_OPEN, ix, iy, 12f, hover ? ACCENT : MUTED, 215,
                    Alignment.CENTER_MIDDLE);
        }
        String label = directory && !parentRow && !name.endsWith("/") ? name + "/" : name;
        WsaTheme.text(vg, GuiKit.fit(vg, label, NVGFonts.INTER.getIdentifier(), 10.3f, w - 84f),
                x + 32f, iy, hover ? TEXT : MUTED, 235, 10.3f, false, Alignment.LEFT_MIDDLE);
        if (!directory && !parentRow && path != null) {
            WsaTheme.text(vg, humanSize(path), x + w - 16f, iy, MUTED, 160, 9f, false,
                    Alignment.RIGHT_MIDDLE);
        }
        if (parentRow && (cookieDir == null || cookieDir.getParent() == null)) return;
        float targetTop = Math.max(y, viewY);
        float targetBottom = Math.min(y + h, viewY + viewH);
        if (targetBottom <= targetTop) return;
        final Path targetPath = path;
        final boolean isDir = directory;
        targets.add(new ClickTarget(x, targetTop, w, targetBottom - targetTop, () -> {
            if (parentRow) {
                loadCookieDir(cookieDir.getParent());
            } else if (isDir) {
                cookieScroll = 0f;
                loadCookieDir(targetPath);
            } else if (targetPath != null) {
                cookieDir = targetPath.getParent();
                closeCookieBrowser();
                LlwvmAccounts.addCookie(targetPath.toFile());
            }
        }, null));
    }

    private void button(NVGU vg, float x, float y, float w, float h, String label, boolean primary,
                        Color dangerTone, Runnable secondary, Runnable action) {
        boolean hover = contains(x, y, w, h, lastMouseX, lastMouseY);
        if (primary) {
            vg.roundedRectangle(x, y, w, h, h / 2f,
                    hover ? Theme.mix(Theme.primary(), Theme.onPrimary(), 0.10f) : ACCENT);
        } else if (dangerTone != null) {
            if (hover) vg.roundedRectangle(x, y, w, h, h / 2f, GuiKit.a(DANGER, 36));
            vg.roundedRectangleBorder(x, y, w, h, h / 2f, 1f, GuiKit.a(DANGER, 170), Border.INSIDE);
        } else {
            if (hover) vg.roundedRectangle(x, y, w, h, h / 2f, Theme.primary(20));
            vg.roundedRectangleBorder(x, y, w, h, h / 2f, 1f, Theme.outline(), Border.INSIDE);
        }
        Color labelColor = primary ? Theme.onPrimary()
                : (dangerTone != null ? DANGER : (hover ? Theme.primary() : Theme.primary()));
        WsaTheme.text(vg, GuiKit.fit(vg, label, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 9.8f, w - 16f),
                x + w / 2f, y + h / 2f, labelColor, 240, 9.8f, true, Alignment.CENTER_MIDDLE);
        addContentTarget(x, y, w, h, action, secondary);
    }

    private static boolean contains(float x, float y, float w, float h, float mx, float my) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private boolean hit(float mx, float my, ClickTarget t) {
        return mx >= t.x() && mx <= t.x() + t.w() && my >= t.y() && my <= t.y() + t.h();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
        lastMouseX = mx;
        lastMouseY = my;
        boolean right = event.isRightMouse();
        int first = cookieBrowserOpen ? Math.max(0, cookieTargetStart) : 0;
        for (int i = targets.size() - 1; i >= first; i--) {
            ClickTarget t = targets.get(i);
            if (hit(mx, my, t)) {
                Runnable run = right && t.secondary() != null ? t.secondary() : t.action();
                if (run != null) run.run();
                return true;
            }
        }
        if (cookieBrowserOpen) return true;
        setInputFocused(false);
        setOfflineFocused(false);
        setFilterFocused(false);
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (cookieBrowserOpen) {
            cookieScroll = Math.clamp(cookieScroll - (float) verticalAmount * 30f, 0f, cookieMaxScroll);
            return true;
        }
        float mx = NanoVGManager.toScaledMouseX(mouseX);
        float my = NanoVGManager.toScaledMouseY(mouseY);
        if (mx >= listX && mx <= listX + listW && my >= listViewTop && my <= listViewTop + listViewH) {
            listScroll = Math.clamp(listScroll - (float) verticalAmount * ROW_STEP, 0f, listMaxScroll);
            return true;
        }
        if (mx >= rightX && mx <= rightX + rightW && my >= rightY && my <= rightY + rightH) {
            detailScroll = Math.clamp(detailScroll - (float) verticalAmount * 42f, 0f, detailMaxScroll);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (cookieBrowserOpen) {
            if (event.key() == InputConstants.KEY_ESCAPE) closeCookieBrowser();
            return true;
        }
        if (event.key() == InputConstants.KEY_ESCAPE) {
            if (offlineFocused) {
                setOfflineFocused(false);
                return true;
            }
            if (inputFocused) {
                setInputFocused(false);
                return true;
            }
            if (filterFocused) {
                setFilterFocused(false);
                return true;
            }
            closeToGame();
            return true;
        }
        if (offlineFocused) {
            if (event.key() == InputConstants.KEY_RETURN) {
                addCrackedAndClose();
                return true;
            }
            if (event.key() == InputConstants.KEY_BACKSPACE && !offlineName.isEmpty()) {
                offlineName = offlineName.substring(0, offlineName.length() - 1);
                return true;
            }
            if (event.key() == InputConstants.KEY_V
                    && (event.modifiers() & InputConstants.MOD_CONTROL) != 0) {
                String clip = minecraft != null ? minecraft.keyboardHandler.getClipboard() : null;
                if (clip != null) offlineName = clip.replaceAll("[\\r\\n\\s]+", "").trim();
                return true;
            }
            return false;
        }
        if (filterFocused) {
            if (event.key() == InputConstants.KEY_BACKSPACE && !filter.isEmpty()) {
                filter = filter.substring(0, filter.length() - 1);
                listScroll = 0f;
                return true;
            }
            if (event.key() == InputConstants.KEY_V
                    && (event.modifiers() & InputConstants.MOD_CONTROL) != 0) {
                String clip = minecraft != null ? minecraft.keyboardHandler.getClipboard() : null;
                if (clip != null) filter += clip.replaceAll("[\\s]+", "");
                return true;
            }
            if (event.key() == InputConstants.KEY_RETURN) {
                setFilterFocused(false);
                return true;
            }
            return false;
        }
        if (inputFocused && event.key() == InputConstants.KEY_RETURN) {
            LlwvmAccounts.addSession(input);
            return true;
        }
        if (inputFocused && event.key() == InputConstants.KEY_BACKSPACE && !input.isEmpty()) {
            input = input.substring(0, input.length() - 1);
            return true;
        }
        if (inputFocused && event.key() == InputConstants.KEY_V
                && (event.modifiers() & InputConstants.MOD_CONTROL) != 0) {
            String clip = minecraft != null ? minecraft.keyboardHandler.getClipboard() : null;
            if (clip != null) input += clip.replaceAll("[\\r\\n]+", " ").trim();
            return true;
        }
        return false;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (cookieBrowserOpen) return true;
        if (filterFocused) {
            int fc = event.codepoint();
            if (fc >= 32 && fc != 127 && filter.length() < 32) {
                filter += (char) fc;
                listScroll = 0f;
                return true;
            }
            return false;
        }
        if (offlineFocused) {
            int c = event.codepoint();
            if (c >= 32 && c != 127 && offlineName.length() < 16) {
                String candidate = offlineName + (char) c;
                if (candidate.matches("[A-Za-z0-9_]{0,16}")) {
                    offlineName = candidate;
                    return true;
                }
            }
            return false;
        }
        if (!inputFocused) return false;
        int c = event.codepoint();
        if (c >= 32 && c != 127 && input.length() < 256) {
            input += (char) c;
            return true;
        }
        return false;
    }

    private static final class MinecraftName {
        static String of() {
            var user = net.minecraft.client.Minecraft.getInstance().getUser();
            return user == null ? "Offline" : user.getName();
        }
    }
}
