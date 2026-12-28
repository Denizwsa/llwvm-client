package gg.llwvm.gui;

import gg.llwvm.LlwvmClient;
import gg.llwvm.feature.account.LlwvmAccounts;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.WsaTheme;
import java.awt.Color;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;
import org.nvgu.util.Border;

/** NanoVG Alt Manager styled like the ClickGUI; backed by LlwvmAccounts. */
public final class AltManagerScreen extends Screen {
    private static java.awt.Color ACCENT = Theme.accent();
    private static java.awt.Color TEXT = Theme.text();
    private static java.awt.Color MUTED = Theme.muted();
    private static java.awt.Color LINE = Theme.line();
    private static java.awt.Color OK = Theme.ok();
    private static java.awt.Color DANGER = Theme.danger();
    private boolean sortByName;

    private static void syncTheme() {
        ACCENT = Theme.accent();
        TEXT = Theme.text();
        MUTED = Theme.muted();
        LINE = Theme.line();
        OK = Theme.ok();
        DANGER = Theme.danger();
    }

    private final List<ClickTarget> targets = new ArrayList<>();
    private record ClickTarget(float x, float y, float w, float h, Runnable action, Runnable secondary) {}

    private String input = "";
    private boolean inputFocused;
    private String filter = "";
    private boolean filterFocused;
    private final long openedAt = System.currentTimeMillis();
    private float openAlpha = 1f;
    private float lastMouseX = -1000f;
    private float lastMouseY = -1000f;
    private float guiW;
    private float guiH;

    public AltManagerScreen() {
        super(Component.literal("Llwvm Alt Manager"));
    }

    private void setInputFocused(boolean focused) {
        if (inputFocused == focused) return;
        inputFocused = focused;
        if (focused) filterFocused = false;
        if (minecraft != null) minecraft.onTextInputFocusChange(this, focused || filterFocused);
    }

    private void setFilterFocused(boolean focused) {
        if (filterFocused == focused) return;
        filterFocused = focused;
        if (focused) inputFocused = false;
        if (minecraft != null) minecraft.onTextInputFocusChange(this, focused || inputFocused);
    }

    @Override
    public boolean shouldCloseOnEsc() { return false; }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        guiW = NanoVGManager.getScaledScreenWidth();
        guiH = NanoVGManager.getScaledScreenHeight();
        if (wsa.llwvm.Client.nanoVgManager != null) {
            wsa.llwvm.Client.nanoVgManager.load(this::render);
        }
    }

    private void render(NVGU vg) {
        targets.clear();
        if (minecraft != null && minecraft.mouseHandler != null && minecraft.getWindow() != null) {
            lastMouseX = NanoVGManager.toScaledMouseX(minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()));
            lastMouseY = NanoVGManager.toScaledMouseY(minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()));
        }
        syncTheme();
        openAlpha = WsaTheme.easeOutCubic((float) (System.currentTimeMillis() - openedAt) / 180f);
        float offY = (1f - openAlpha) * 10f;
        Theme.backdrop(vg, guiW, guiH, 14f, 110);

        float pad = 24f;
        float headerH = 44f;
        flatPanel(vg, pad, 20f + offY, guiW - pad * 2f, headerH, 180);
        LlwvmLogo.wordmark(vg, pad + 16f, 35f + offY, 14f, LlwvmLogo.TEXT);
        WsaTheme.text(vg, "/  ALT MANAGER", pad + 16f + LlwvmLogo.wordmarkWidth(vg, 14f) + 10f, 35f + offY, MUTED, 220, 11f,
                false, Alignment.LEFT_TOP);
        String current = MinecraftName.of();
        WsaTheme.text(vg, current, guiW - pad - 36f, 35f + offY, OK, 230, 12f,
                true, Alignment.RIGHT_TOP);
        addButton(vg, guiW - pad - 28f, 28f + offY, 20f, 28f, "×", () -> LlwvmClient.clientGuiClose(this), null, true);

        float colY = 76f + offY;
        float colH = Math.max(120f, guiH - colY - 24f);
        float leftW = 280f;
        float rightX = pad + leftW + 16f;
        float rightW = Math.max(220f, guiW - rightX - pad);

        renderAccountList(vg, pad, colY, leftW, colH);
        renderLoginPanel(vg, rightX, colY, rightW, colH);
    }

    private void renderAccountList(NVGU vg, float x, float y, float w, float h) {
        flatPanel(vg, x, y, w, h, 185);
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
        int total = accounts.size();
        if (!filter.isBlank()) {
            String q = filter.trim().toLowerCase(java.util.Locale.ROOT);
            accounts.removeIf(a -> !a.name.toLowerCase(java.util.Locale.ROOT).contains(q));
        }
        String count = accounts.size() == total ? String.valueOf(total) : accounts.size() + "/" + total;
        WsaTheme.label(vg, "ACCOUNTS (" + count + ")", x + 14f, y + 12f, ACCENT, 220);
        boolean sortHover = lastMouseX >= x + w - 72f && lastMouseX <= x + w - 12f
                && lastMouseY >= y + 4f && lastMouseY <= y + 26f;
        WsaTheme.text(vg, sortByName ? "SORT: A-Z" : "SORT: RECENT", x + w - 14f, y + 15f,
                sortHover ? TEXT : MUTED, 215, 8.5f, true, Alignment.RIGHT_MIDDLE);
        targets.add(new ClickTarget(x + w - 84f, y + 4f, 76f, 24f,
                () -> sortByName = !sortByName, null));
        vg.line(x + 1f, y + 34f, x + w - 1f, y + 34f, 1f, Theme.line(180));

        float filterY = y + 42f;
        flatPanel(vg, x + 12f, filterY, w - 24f, 28f, 175);
        if (filterFocused) {
            vg.roundedRectangleBorder(x + 12f, filterY, w - 24f, 28f, 12f, 1f, ACCENT, Border.INSIDE);
        }
        String shownFilter = filter.isEmpty()
                ? "Search accounts..." : filter + (filterFocused ? "_" : "");
        WsaTheme.text(vg, shownFilter, x + 22f, filterY + 14f,
                filter.isEmpty() ? MUTED : TEXT, 225, 11.5f, false, Alignment.LEFT_MIDDLE);
        targets.add(new ClickTarget(x + 12f, filterY, w - 24f, 28f,
                () -> { setInputFocused(false); setFilterFocused(true); }, null));

        float rowY = y + 80f;
        float listBottom = y + h - 108f;
        if (accounts.isEmpty()) {
            WsaTheme.text(vg, filter.isBlank() ? "No accounts yet" : "No accounts found",
                    x + w / 2f, rowY + 30f, MUTED, 200, 12f, false, Alignment.CENTER_MIDDLE);
        }
        for (LlwvmAccounts.Account account : accounts) {
            if (rowY + 32f > listBottom) break;
            boolean active = LlwvmAccounts.isActive(account);
            boolean hover = lastMouseX >= x + 6f && lastMouseX <= x + w - 6f
                    && lastMouseY >= rowY && lastMouseY <= rowY + 30f;
            if (active) vg.roundedRectangle(x + 6f, rowY, w - 12f, 30f, 9f, Theme.rowHover(235));
            else if (hover) vg.roundedRectangle(x + 6f, rowY, w - 12f, 30f, 9f, Theme.row(230));
            java.awt.Color dot = active ? OK : account.expired() ? DANGER : Theme.dim();
            vg.roundedRectangle(x + 13f, rowY + 12f, 6f, 6f, 3f, dot);
            LlwvmAccounts.Account a = account;
            String proxyId = LlwvmAccounts.proxyIdOf(account);
            gg.llwvm.feature.proxy.ProxyEntry boundProxy = proxyId == null ? null : gg.llwvm.feature.proxy.LlwvmProxies.find(proxyId);
            String chipLabel = boundProxy == null ? "DIRECT" : boundProxy.type + " " + boundProxy.label();
            if (chipLabel.length() > 17) chipLabel = chipLabel.substring(0, 16) + "…";
            float chipW = 86f;
            float chipX = x + w - 10f - chipW;
            float chipY = rowY + 5f;
            boolean chipHover = lastMouseX >= chipX && lastMouseX <= chipX + chipW
                    && lastMouseY >= chipY && lastMouseY <= chipY + 20f;
            vg.roundedRectangle(chipX, chipY, chipW, 20f, 10f,
                    boundProxy != null ? Theme.accent(chipHover ? 60 : 34) : Theme.input(chipHover ? 230 : 190));
            vg.roundedRectangleBorder(chipX, chipY, chipW, 20f, 10f, 1f,
                    boundProxy != null ? Theme.accent(170) : Theme.line(190), Border.INSIDE);
            WsaTheme.text(vg, chipLabel, chipX + chipW / 2f, chipY + 10f,
                    boundProxy != null ? ACCENT : MUTED, 220, 8f, true, Alignment.CENTER_MIDDLE);

            String tag = account.expired() ? "EXPIRED" : account.microsoft ? "MS" : "OFFLINE";
            String shownName = account.name;
            if (shownName.length() > 14) shownName = shownName.substring(0, 13) + "…";
            WsaTheme.text(vg, shownName, x + 26f, rowY + 15f,
                    active ? TEXT : MUTED, 235, 12f,
                    false, Alignment.LEFT_MIDDLE);
            WsaTheme.text(vg, tag, chipX - 6f, rowY + 15f,
                    account.expired() ? DANGER : account.microsoft ? ACCENT : MUTED, 200, 8f,
                    true, Alignment.RIGHT_MIDDLE);
            targets.add(new ClickTarget(x + 6f, rowY, w - 12f, 30f,
                    () -> LlwvmAccounts.use(a), () -> LlwvmAccounts.remove(a)));
            targets.add(new ClickTarget(chipX, chipY, chipW, 20f, () -> cycleAccountProxy(a), null));
            rowY += 32f;
        }

        WsaTheme.text(vg, "Click to sign in · Right-click to remove",
                x + w / 2f, y + h - 108f, MUTED, 170, 9.5f, false, Alignment.CENTER_MIDDLE);
        float btnY = y + h - 98f;
        addButton(vg, x + 12f, btnY, (w - 30f) / 2f, 26f, "Add Offline",
                () -> LlwvmAccounts.addOffline(input.isEmpty() ? LlwvmAccounts.randomName() : input), null, false);
        addButton(vg, x + 18f + (w - 30f) / 2f, btnY, (w - 30f) / 2f, 26f, "Add Microsoft",
                LlwvmAccounts::addMicrosoft, null, false);
        addButton(vg, x + 12f, btnY + 32f, w - 24f, 26f, "Random Name",
                () -> input = LlwvmAccounts.randomName(), null, false);
        addButton(vg, x + 12f, btnY + 64f, w - 24f, 26f, "Refresh expired tokens",
                LlwvmAccounts::refreshExpired, null, false);
    }

    private void renderLoginPanel(NVGU vg, float x, float y, float w, float h) {
        flatPanel(vg, x, y, w, h, 185);
        WsaTheme.label(vg, "SESSION / LOGIN", x + 16f, y + 12f, ACCENT, 220);
        vg.line(x + 1f, y + 34f, x + w - 1f, y + 34f, 1f, Theme.line(180));

        float fieldY = y + 48f;
        flatPanel(vg, x + 14f, fieldY, w - 28f, 34f, 175);
        if (inputFocused) {
            vg.roundedRectangleBorder(x + 14f, fieldY, w - 28f, 34f, 12f, 1f,
                    ACCENT, Border.INSIDE);
        }
        String shown;
        if (input.isEmpty()) shown = "username:token / M.C... / eyJ... / cookie path";
        else if (!inputFocused && input.length() > 24)
            shown = input.substring(0, 10) + "••••••" + input.substring(input.length() - 6);
        else shown = input + (inputFocused ? "_" : "");
        WsaTheme.text(vg, shown, x + 24f, fieldY + 17f,
                input.isEmpty() ? MUTED : TEXT, 230, 12.5f,
                false, Alignment.LEFT_MIDDLE);
        targets.add(new ClickTarget(x + 14f, fieldY, w - 28f, 34f,
                () -> { setFilterFocused(false); setInputFocused(true); }, null));
        WsaTheme.text(vg, "Ctrl+V to paste · Enter to sign in",
                x + 24f, fieldY + 46f, MUTED, 170, 9.5f, false, Alignment.LEFT_TOP);

        float by = fieldY + 58f;
        float half = (w - 40f) / 2f;
        addButton(vg, x + 14f, by, half, 28f, "Use Session",
                () -> LlwvmAccounts.addSession(input), null, false);
        addButton(vg, x + 26f + half, by, half, 28f, "Cookie File",
                () -> LlwvmAccounts.addCookie(input.isEmpty() ? null : new File(input)), null, false);
        addButton(vg, x + 14f, by + 36f, w - 28f, 28f, "Cancel pending login",
                LlwvmAccounts::cancel, null, false);

        float statusY = y + h - 74f;
        flatPanel(vg, x + 14f, statusY, w - 28f, 58f, 165);
        String pending = LlwvmAccounts.pending();
        String statusLabel = pending != null
                ? "IN PROGRESS" + " .".repeat(1 + (int) (System.currentTimeMillis() / 400) % 3)
                : "STATUS";
        WsaTheme.label(vg, statusLabel,
                x + 24f, statusY + 10f, pending != null ? ACCENT : MUTED, 220);
        String notice = LlwvmAccounts.lastNotice();
        String line = pending != null ? pending : (notice != null ? notice : "Ready");
        // Simple wrap for long status lines.
        String first = line.length() > 62 ? line.substring(0, 62) : line;
        String second = line.length() > 62 ? line.substring(62, Math.min(line.length(), 124)) : "";
        WsaTheme.text(vg, first, x + 24f, statusY + 27f, TEXT, 225, 12f,
                false, Alignment.LEFT_TOP);
        if (!second.isEmpty()) {
            WsaTheme.text(vg, second, x + 24f, statusY + 42f, MUTED, 210, 11f,
                    false, Alignment.LEFT_TOP);
        }
    }

    private void cycleAccountProxy(LlwvmAccounts.Account account) {
        List<gg.llwvm.feature.proxy.ProxyEntry> proxies = gg.llwvm.feature.proxy.LlwvmProxies.all();
        String current = LlwvmAccounts.proxyIdOf(account);
        if (current == null) {
            if (proxies.isEmpty()) {
                Hud.notify("Proxy", "No proxies configured", false);
                return;
            }
            LlwvmAccounts.setProxy(account, proxies.get(0).id);
            Hud.notify("Proxy binding", account.name + " → " + proxies.get(0).type + " " + proxies.get(0).label(), true);
            return;
        }
        int idx = -1;
        for (int i = 0; i < proxies.size(); i++) {
            if (proxies.get(i).id.equals(current)) { idx = i; break; }
        }
        if (idx >= 0 && idx + 1 < proxies.size()) {
            LlwvmAccounts.setProxy(account, proxies.get(idx + 1).id);
            Hud.notify("Proxy binding", account.name + " → " + proxies.get(idx + 1).type + " " + proxies.get(idx + 1).label(), true);
        } else {
            LlwvmAccounts.setProxy(account, null);
            Hud.notify("Proxy binding", account.name + " → direct", true);
        }
    }

    private void addButton(NVGU vg, float x, float y, float w, float h, String label,
                           Runnable action, Runnable secondary, boolean centered) {
        boolean hover = lastMouseX >= x && lastMouseX <= x + w && lastMouseY >= y && lastMouseY <= y + h;
        Color bg = hover ? Theme.rowHover(235) : Theme.row(215);
        vg.roundedRectangle(x, y, w, h, h / 2f, bg);
        vg.roundedRectangleBorder(x, y, w, h, h / 2f, 1f, Theme.line(210), Border.INSIDE);
        WsaTheme.text(vg, label, centered ? x + w / 2f : x + 12f, y + h / 2f,
                TEXT, 235, 12f, true,
                centered ? Alignment.CENTER_MIDDLE : Alignment.LEFT_MIDDLE);
        targets.add(new ClickTarget(x, y, w, h, action, secondary));
    }


    private void flatPanel(NVGU vg, float x, float y, float w, float h, int alpha) {
        int a = (int) (alpha * openAlpha);
        vg.roundedRectangle(x, y, w, h, 12f, Theme.panel(a));
        vg.roundedRectangleBorder(x, y, w, h, 12f, 1f,
                Theme.line(Math.min(255, a + 15)),
                org.nvgu.util.Border.INSIDE);
    }

    private boolean hit(float mx, float my, ClickTarget t) {
        return mx >= t.x && mx <= t.x + t.w && my >= t.y && my <= t.y + t.h;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
        boolean right = event.isRightMouse();
        for (int i = targets.size() - 1; i >= 0; i--) {
            ClickTarget t = targets.get(i);
            if (hit(mx, my, t)) {
                Runnable run = right && t.secondary() != null ? t.secondary() : t.action();
                if (run != null) run.run();
                return true;
            }
        }
        setInputFocused(false);
        setFilterFocused(false);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE) {
            if (inputFocused) {
                setInputFocused(false);
                return true;
            }
            if (filterFocused) {
                setFilterFocused(false);
                return true;
            }
            LlwvmClient.clientGuiClose(this);
            return true;
        }
        if (filterFocused) {
            if (event.key() == InputConstants.KEY_BACKSPACE && !filter.isEmpty()) {
                filter = filter.substring(0, filter.length() - 1);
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
        if (filterFocused) {
            int fc = event.codepoint();
            if (fc >= 32 && fc != 127 && filter.length() < 32) {
                filter += (char) fc;
                return true;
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
