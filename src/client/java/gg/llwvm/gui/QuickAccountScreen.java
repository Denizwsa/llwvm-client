package gg.llwvm.gui;

import com.mojang.blaze3d.platform.InputConstants;
import gg.llwvm.LlwvmClient;
import gg.llwvm.feature.account.LlwvmAccounts;
import gg.llwvm.feature.proxy.LlwvmProxies;
import gg.llwvm.feature.proxy.ProxyEntry;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;
import org.nvgu.util.Border;
import wsa.llwvm.utils.nanovg.NVGFonts;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.WsaTheme;

/** Fast account switcher overlay; bound to the account switcher key. */
public final class QuickAccountScreen extends Screen {
    private List<LlwvmAccounts.Account> accounts = List.of();
    private int selected;
    private float guiW;
    private float guiH;
    private final long openedAt = System.currentTimeMillis();

    public QuickAccountScreen() {
        super(Component.literal("Quick Accounts"));
    }

    public static void open() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        mc.gui.setScreen(new QuickAccountScreen());
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        guiW = NanoVGManager.getScaledScreenWidth();
        guiH = NanoVGManager.getScaledScreenHeight();
        if (wsa.llwvm.Client.nanoVgManager != null)
            wsa.llwvm.Client.nanoVgManager.load(this::render);
    }

    private void refresh() {
        List<LlwvmAccounts.Account> list = new ArrayList<>(LlwvmAccounts.all());
        list.sort(Comparator
                .comparing((LlwvmAccounts.Account a) -> !LlwvmAccounts.isActive(a))
                .thenComparing((LlwvmAccounts.Account a) -> -a.lastUsed)
                .thenComparing(a -> a.name, String.CASE_INSENSITIVE_ORDER));
        accounts = list;
        selected = 0;
        for (int i = 0; i < list.size(); i++) {
            if (LlwvmAccounts.isActive(list.get(i))) { selected = i; break; }
        }
    }

    private void render(NVGU vg) {
        if (accounts.isEmpty()) refresh();
        Theme.backdrop(vg, guiW, guiH, 12f, 120);
        float appear = WsaTheme.easeOutCubic((System.currentTimeMillis() - openedAt) / 140f);

        float width = 380f;
        float rowH = 34f;
        float headerH = 36f;
        float maxRows = 9f;
        float listH = Math.min(accounts.size(), maxRows) * rowH + 8f;
        float height = headerH + Math.max(rowH, listH) + 10f;
        float x = (guiW - width) / 2f;
        float y = Math.max(30f, guiH * 0.28f - height / 2f) + (1f - appear) * 8f;

        vg.roundedRectangle(x, y, width, height, 14f, Theme.panel(240));
        vg.roundedRectangleBorder(x, y, width, height, 14f, 1f, Theme.line(230), Border.INSIDE);
        WsaTheme.label(vg, "QUICK ACCOUNTS", x + 16f, y + 13f, Theme.accent(), 225);
        WsaTheme.text(vg, "Enter to switch · Esc to close", x + width - 16f, y + 18f,
                Theme.muted(), 190, 9f, false, Alignment.RIGHT_MIDDLE);
        vg.line(x + 1f, y + headerH, x + width - 1f, y + headerH, 1f, Theme.line(180));

        if (accounts.isEmpty()) {
            WsaTheme.text(vg, "No saved accounts", x + width / 2f, y + headerH + 22f,
                    Theme.muted(), 210, 12f, false, Alignment.CENTER_MIDDLE);
            return;
        }

        float rowY = y + headerH + 4f;
        int start = Math.max(0, selected - (int) maxRows + 1);
        int end = Math.min(accounts.size(), start + (int) maxRows);
        for (int i = start; i < end; i++) {
            LlwvmAccounts.Account account = accounts.get(i);
            boolean active = LlwvmAccounts.isActive(account);
            boolean hovered = i == selected;
            float ry = rowY + (i - start) * rowH;
            if (hovered) {
                vg.roundedRectangle(x + 6f, ry, width - 12f, rowH - 4f, 9f, Theme.rowHover());
                vg.roundedRectangleBorder(x + 6f, ry, width - 12f, rowH - 4f, 9f, 1f,
                        Theme.accent(140), Border.INSIDE);
            }
            Color dot = active ? Theme.ok() : account.expired() ? Theme.danger() : Theme.dim();
            vg.circle(x + 20f, ry + (rowH - 4f) / 2f, 3.2f, dot);
            WsaTheme.text(vg, account.name, x + 32f, ry + (rowH - 4f) / 2f,
                    active ? Theme.text() : hovered ? Theme.text(240) : Theme.muted(225),
                    235, 12f, active || hovered, Alignment.LEFT_MIDDLE);

            String badge = "";
            Color badgeColor = Theme.muted();
            String proxyId = LlwvmAccounts.proxyIdOf(account);
            if (proxyId != null) {
                ProxyEntry proxy = LlwvmProxies.find(proxyId);
                badge = proxy != null ? proxy.type + " " + proxy.label() : "proxy missing";
                badgeColor = proxy != null ? Theme.accent() : Theme.danger();
            } else if (account.expired()) {
                badge = "EXPIRED";
                badgeColor = Theme.danger();
            } else if (account.microsoft) {
                badge = "MICROSOFT";
                badgeColor = Theme.muted();
            } else {
                badge = "OFFLINE";
                badgeColor = Theme.muted();
            }
            String tag = active ? "ACTIVE" + (badge.isEmpty() ? "" : " · " + badge) : badge;
            if (!tag.isEmpty()) {
                WsaTheme.text(vg, tag, x + width - 16f, ry + (rowH - 4f) / 2f,
                        active ? Theme.ok() : badgeColor, 210, 8.5f, true, Alignment.RIGHT_MIDDLE);
            }
        }
    }

    private void switchTo(int index) {
        if (index < 0 || index >= accounts.size()) return;
        LlwvmAccounts.Account account = accounts.get(index);
        LlwvmAccounts.use(account);
        Hud.notify("Account", account.name, true);
        LlwvmClient.clientGuiClose(this);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE) {
            LlwvmClient.clientGuiClose(this);
            return true;
        }
        if (accounts.isEmpty()) return super.keyPressed(event);
        if (event.key() == InputConstants.KEY_DOWN) {
            selected = (selected + 1) % accounts.size();
            return true;
        }
        if (event.key() == InputConstants.KEY_UP) {
            selected = (selected - 1 + accounts.size()) % accounts.size();
            return true;
        }
        if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
            switchTo(selected);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
        float width = 380f;
        float rowH = 34f;
        float headerH = 36f;
        float maxRows = 9f;
        float listH = Math.min(accounts.size(), maxRows) * rowH + 8f;
        float height = headerH + Math.max(rowH, listH) + 10f;
        float x = (guiW - width) / 2f;
        float y = Math.max(30f, guiH * 0.28f - height / 2f);
        if (mx < x || mx > x + width || my < y || my > y + height) {
            LlwvmClient.clientGuiClose(this);
            return true;
        }
        int start = Math.max(0, selected - (int) maxRows + 1);
        int row = (int) ((my - (y + headerH + 4f)) / rowH);
        if (my >= y + headerH + 4f && row >= 0 && start + row < accounts.size()) {
            switchTo(start + row);
        }
        return true;
    }
}
