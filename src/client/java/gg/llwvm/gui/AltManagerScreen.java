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
    private final List<ClickTarget> targets = new ArrayList<>();
    private record ClickTarget(float x, float y, float w, float h, Runnable action, Runnable secondary) {}

    private String input = "";
    private boolean inputFocused;
    private float guiW;
    private float guiH;

    public AltManagerScreen() {
        super(Component.literal("Llwvm Alt Manager"));
    }

    private void setInputFocused(boolean focused) {
        if (inputFocused == focused) return;
        inputFocused = focused;
        if (minecraft != null) minecraft.onTextInputFocusChange(this, focused);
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
        WsaTheme.backdrop(vg, guiW, guiH, 14f, 120);

        float pad = 24f;
        float headerH = 44f;
        WsaTheme.panel(vg, pad, 20f, guiW - pad * 2f, headerH, WsaTheme.R_PANEL, 235, 20);
        WsaTheme.topHighlight(vg, pad, 20f, guiW - pad * 2f, WsaTheme.VIOLET, 180);
        WsaTheme.text(vg, "LLWVM", pad + 16f, 33f, WsaTheme.VIOLET, 255, 15f, true, Alignment.LEFT_TOP);
        WsaTheme.text(vg, "/  ALT MANAGER", pad + 76f, 36f, WsaTheme.MUTED, 220, 12f,
                false, Alignment.LEFT_TOP);
        String current = MinecraftName.of();
        WsaTheme.text(vg, current, guiW - pad - 36f, 35f, WsaTheme.OK, 230, 12f,
                true, Alignment.RIGHT_TOP);
        addButton(vg, guiW - pad - 28f, 28f, 20f, 28f, "×", () -> LlwvmClient.clientGuiClose(this), null, true);

        float colY = 76f;
        float colH = Math.max(120f, guiH - colY - 24f);
        float leftW = 280f;
        float rightX = pad + leftW + 16f;
        float rightW = Math.max(220f, guiW - rightX - pad);

        renderAccountList(vg, pad, colY, leftW, colH);
        renderLoginPanel(vg, rightX, colY, rightW, colH);
    }

    private void renderAccountList(NVGU vg, float x, float y, float w, float h) {
        WsaTheme.panel(vg, x, y, w, h, WsaTheme.R_PANEL, 240, 14);
        WsaTheme.topHighlight(vg, x, y, w, WsaTheme.VIOLET, 170);
        List<LlwvmAccounts.Account> accounts = LlwvmAccounts.all();
        WsaTheme.label(vg, "ACCOUNTS (" + accounts.size() + ")", x + 14f, y + 12f, WsaTheme.MUTED, 220);
        vg.line(x + 1f, y + 34f, x + w - 1f, y + 34f, 1f, WsaTheme.line(180));

        float rowY = y + 40f;
        float listBottom = y + h - 108f;
        for (LlwvmAccounts.Account account : accounts) {
            if (rowY + 28f > listBottom) break;
            boolean active = LlwvmAccounts.isActive(account);
            if (active) vg.roundedRectangle(x + 6f, rowY, w - 12f, 26f, 4f, WsaTheme.raised(190));
            if (active) vg.roundedRectangle(x + 8f, rowY + 5f, 2f, 16f, 1f, WsaTheme.VIOLET);
            WsaTheme.text(vg, account.name, x + 18f, rowY + 13f,
                    active ? WsaTheme.TEXT : WsaTheme.MUTED, 235, 12.5f,
                    false, Alignment.LEFT_MIDDLE);
            String tag = account.microsoft ? "MS" : "OFFLINE";
            if (account.expired()) tag += " !";
            WsaTheme.text(vg, tag, x + w - 14f, rowY + 13f,
                    account.microsoft ? WsaTheme.CYAN : WsaTheme.MUTED, 210, 10f,
                    true, Alignment.RIGHT_MIDDLE);
            LlwvmAccounts.Account a = account;
            targets.add(new ClickTarget(x + 6f, rowY, w - 12f, 26f,
                    () -> LlwvmAccounts.use(a), () -> LlwvmAccounts.remove(a)));
            rowY += 28f;
        }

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
        WsaTheme.panel(vg, x, y, w, h, WsaTheme.R_PANEL, 240, 20);
        WsaTheme.topHighlight(vg, x, y, w, WsaTheme.CYAN, 170);
        WsaTheme.label(vg, "SESSION / LOGIN", x + 16f, y + 12f, WsaTheme.CYAN, 220);
        vg.line(x + 1f, y + 34f, x + w - 1f, y + 34f, 1f, WsaTheme.line(180));

        float fieldY = y + 48f;
        WsaTheme.panel(vg, x + 14f, fieldY, w - 28f, 34f, 6f, 235, 0);
        if (inputFocused) {
            vg.roundedRectangleBorder(x + 14f, fieldY, w - 28f, 34f, 6f, 1f,
                    WsaTheme.cyan(200), Border.INSIDE);
        }
        String shown = input.isEmpty() ? "username:token / M.C... / eyJ... / cookie path" : input;
        WsaTheme.text(vg, shown, x + 24f, fieldY + 17f,
                input.isEmpty() ? WsaTheme.MUTED : WsaTheme.TEXT, 230, 12.5f,
                false, Alignment.LEFT_MIDDLE);
        targets.add(new ClickTarget(x + 14f, fieldY, w - 28f, 34f,
                () -> setInputFocused(true), null));

        float by = fieldY + 46f;
        float half = (w - 40f) / 2f;
        addButton(vg, x + 14f, by, half, 28f, "Use Session",
                () -> LlwvmAccounts.addSession(input), null, false);
        addButton(vg, x + 26f + half, by, half, 28f, "Cookie File",
                () -> LlwvmAccounts.addCookie(input.isEmpty() ? null : new File(input)), null, false);
        addButton(vg, x + 14f, by + 36f, w - 28f, 28f, "Cancel pending login",
                LlwvmAccounts::cancel, null, false);

        float statusY = y + h - 74f;
        WsaTheme.panel(vg, x + 14f, statusY, w - 28f, 58f, 6f, 200, 0);
        String pending = LlwvmAccounts.pending();
        WsaTheme.label(vg, pending != null ? "IN PROGRESS" : "STATUS",
                x + 24f, statusY + 10f, pending != null ? WsaTheme.CYAN : WsaTheme.MUTED, 220);
        String notice = LlwvmAccounts.lastNotice();
        String line = pending != null ? pending : (notice != null ? notice : "Ready");
        // Simple wrap for long status lines.
        String first = line.length() > 62 ? line.substring(0, 62) : line;
        String second = line.length() > 62 ? line.substring(62, Math.min(line.length(), 124)) : "";
        WsaTheme.text(vg, first, x + 24f, statusY + 27f, WsaTheme.TEXT, 225, 12f,
                false, Alignment.LEFT_TOP);
        if (!second.isEmpty()) {
            WsaTheme.text(vg, second, x + 24f, statusY + 42f, WsaTheme.MUTED, 210, 11f,
                    false, Alignment.LEFT_TOP);
        }
    }

    private void addButton(NVGU vg, float x, float y, float w, float h, String label,
                           Runnable action, Runnable secondary, boolean centered) {
        Color bg = WsaTheme.raised(210);
        vg.roundedRectangle(x, y, w, h, 5f, bg);
        vg.roundedRectangleBorder(x, y, w, h, 5f, 1f, WsaTheme.line(210), Border.INSIDE);
        WsaTheme.text(vg, label, centered ? x + w / 2f : x + 12f, y + h / 2f,
                WsaTheme.TEXT, 235, 12f, true,
                centered ? Alignment.CENTER_MIDDLE : Alignment.LEFT_MIDDLE);
        targets.add(new ClickTarget(x, y, w, h, action, secondary));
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
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE) {
            if (inputFocused) {
                setInputFocused(false);
                return true;
            }
            LlwvmClient.clientGuiClose(this);
            return true;
        }
        if (inputFocused && event.key() == InputConstants.KEY_BACKSPACE && !input.isEmpty()) {
            input = input.substring(0, input.length() - 1);
            return true;
        }
        return false;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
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
