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
import wsa.llwvm.utils.nanovg.MaterialIcon;
import wsa.llwvm.utils.nanovg.NVGFonts;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.WsaTheme;

/** Fast account switcher overlay; bound to the account switcher key. */
public final class QuickAccountScreen extends Screen {
    private static final float WIDTH = 420f;
    private static final float ROW_H = 48f;
    private static final float ROW_STEP = 52f;
    private static final float HEADER_H = 56f;
    private static final float FOOTER_H = 34f;
    private static final float MAX_ROWS = 8f;

    private List<LlwvmAccounts.Account> accounts = List.of();
    private int selected;
    private float guiW;
    private float guiH;
    private final long openedAt = System.currentTimeMillis();

    private float panelX;
    private float panelY;
    private float panelW;
    private float panelH;
    private float listTop;
    private float listViewH;
    private int firstVisible;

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

    private void computeLayout() {
        panelW = Math.min(WIDTH, Math.max(280f, guiW - 32f));
        float rows = accounts.isEmpty() ? 1f : Math.min(accounts.size(), MAX_ROWS);
        listViewH = Math.min(accounts.size(), MAX_ROWS) * ROW_STEP;
        float listArea = accounts.isEmpty() ? 74f : listViewH + 6f;
        panelH = HEADER_H + listArea + FOOTER_H + 12f;
        float appear = WsaTheme.easeOutCubic((System.currentTimeMillis() - openedAt) / 140f);
        panelX = (guiW - panelW) / 2f;
        panelY = Math.max(20f, guiH * 0.28f - panelH / 2f) + (1f - appear) * 8f;
        panelY = Math.min(panelY, Math.max(12f, guiH - panelH - 12f));
        listTop = panelY + HEADER_H + 4f;
    }

    private void render(NVGU vg) {
        if (accounts.isEmpty()) refresh();
        computeLayout();
        Color accent = Theme.accent();
        Color text = Theme.text();
        Color muted = Theme.muted();
        Color ok = Theme.ok();
        Color danger = Theme.danger();
        Theme.backdrop(vg, guiW, guiH, 12f, 124);

        GuiKit.panel(vg, panelX, panelY, panelW, panelH, 16f, 246);

        // Header
        GuiKit.icon(vg, MaterialIcon.PERSON, panelX + 28f, panelY + 29f, 17f, accent, 235,
                Alignment.CENTER_MIDDLE);
        WsaTheme.text(vg, "Quick Accounts", panelX + 46f, panelY + 22f, text, 242, 13.5f, true,
                Alignment.LEFT_TOP);
        WsaTheme.text(vg, "Switch profile instantly", panelX + 46f, panelY + 37f, muted, 185, 9.2f,
                false, Alignment.LEFT_TOP);
        String countLabel = accounts.size() + (accounts.size() == 1 ? " account" : " accounts");
        float countW = Math.max(62f, vg.textWidth(countLabel, NVGFonts.INTER_MEDIUM.getIdentifier(), 8.8f) + 20f);
        float countX = panelX + panelW - 14f - countW;
        vg.roundedRectangle(countX, panelY + 19f, countW, 20f, 10f, Theme.input(170));
        vg.roundedRectangleBorder(countX, panelY + 19f, countW, 20f, 10f, 1f, Theme.line(160), Border.INSIDE);
        WsaTheme.text(vg, countLabel, countX + countW / 2f, panelY + 29f, muted, 215, 8.8f, true,
                Alignment.CENTER_MIDDLE);
        GuiKit.hairline(vg, panelX + 12f, panelX + panelW - 12f, panelY + HEADER_H - 4f, 145);

        if (accounts.isEmpty()) {
            GuiKit.icon(vg, MaterialIcon.PERSON, panelX + panelW / 2f, listTop + 24f, 22f, muted, 85,
                    Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, "No saved accounts", panelX + panelW / 2f, listTop + 48f, muted, 205,
                    11f, true, Alignment.CENTER_MIDDLE);
        } else {
            firstVisible = Math.max(0, selected - (int) MAX_ROWS + 1);
            firstVisible = Math.min(firstVisible, Math.max(0, accounts.size() - (int) MAX_ROWS));
            float trackW = 3f;
            boolean scrollable = accounts.size() > (int) MAX_ROWS;
            vg.scissor(panelX + 2f, listTop, panelW - 8f, listViewH, () -> {
                int lastVisible = Math.min(accounts.size(), firstVisible + (int) MAX_ROWS);
                for (int i = firstVisible; i < lastVisible; i++) {
                    float rowY = listTop + 2f + (i - firstVisible) * ROW_STEP;
                    LlwvmAccounts.Account account = accounts.get(i);
                    boolean active = LlwvmAccounts.isActive(account);
                    boolean isSelected = i == selected;
                    float rx = panelX + 8f;
                    float rw = panelW - 16f - (scrollable ? 4f : 0f);
                    if (isSelected) {
                        vg.roundedRectangle(rx, rowY, rw, ROW_H, 11f, Theme.rowHover(242));
                        vg.roundedRectangleBorder(rx, rowY, rw, ROW_H, 11f, 1f, Theme.accent(145),
                                Border.INSIDE);
                        vg.roundedRectangle(rx, rowY + 13f, 3f, ROW_H - 26f, 1.5f, accent);
                    } else if (active) {
                        vg.roundedRectangle(rx, rowY, rw, ROW_H, 11f, Theme.rowHover(190));
                    }
                    GuiKit.avatar(vg, rx + 26f, rowY + ROW_H / 2f, 14f, account.name, active);
                    String shownName = GuiKit.fit(vg, account.name,
                            NVGFonts.INTER_SEMIBOLD.getIdentifier(), 11.8f, rw - 164f);
                    WsaTheme.text(vg, shownName, rx + 48f, rowY + 18f,
                            active || isSelected ? text : Theme.text(228),
                            active || isSelected ? 242 : 218, 11.8f, active || isSelected,
                            Alignment.LEFT_MIDDLE);

                    String proxyId = LlwvmAccounts.proxyIdOf(account);
                    ProxyEntry proxy = proxyId == null ? null : LlwvmProxies.find(proxyId);
                    String sub;
                    Color subColor;
                    if (proxy != null) {
                        sub = proxy.type + "  ·  " + proxy.label();
                        subColor = Theme.accent();
                    } else if (proxyId != null) {
                        sub = "Proxy binding missing";
                        subColor = danger;
                    } else if (account.expired()) {
                        sub = account.renewable() ? "Expired token · renewable" : "Expired token";
                        subColor = danger;
                    } else if (account.microsoft) {
                        sub = "Microsoft account";
                        subColor = muted;
                    } else {
                        sub = "Offline account";
                        subColor = muted;
                    }
                    WsaTheme.text(vg, GuiKit.fit(vg, sub, NVGFonts.INTER.getIdentifier(), 9.2f, rw - 164f),
                            rx + 48f, rowY + 33f, subColor, 205, 9.2f, false, Alignment.LEFT_MIDDLE);

                    String tag;
                    Color tagColor;
                    if (active) {
                        tag = "ACTIVE";
                        tagColor = ok;
                    } else if (account.expired() && !account.renewable()) {
                        tag = "EXPIRED";
                        tagColor = danger;
                    } else if (account.microsoft) {
                        tag = "MICROSOFT";
                        tagColor = muted;
                    } else {
                        tag = "OFFLINE";
                        tagColor = muted;
                    }
                    float tagW = Math.max(52f, vg.textWidth(tag, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 8.2f) + 18f);
                    float tagX = rx + rw - 10f - tagW;
                    float tagY = rowY + (ROW_H - 20f) / 2f;
                    vg.roundedRectangle(tagX, tagY, tagW, 20f, 10f, GuiKit.a(tagColor, 30));
                    vg.roundedRectangleBorder(tagX, tagY, tagW, 20f, 10f, 1f, GuiKit.a(tagColor, 125), Border.INSIDE);
                    WsaTheme.text(vg, tag, tagX + tagW / 2f, tagY + 10f, tagColor, 230, 8.2f, true,
                            Alignment.CENTER_MIDDLE);
                }
            });
            if (scrollable) {
                float trackY = listTop + 4f;
                float trackH = Math.max(24f, listViewH - 12f);
                float thumbH = Math.max(22f, trackH * MAX_ROWS / accounts.size());
                float maxFirst = Math.max(1, accounts.size() - (int) MAX_ROWS);
                float thumbY = trackY + (trackH - thumbH) * (firstVisible / (float) maxFirst);
                vg.roundedRectangle(panelX + panelW - 9f, trackY, trackW, trackH, 1.5f, Theme.line(150));
                vg.roundedRectangle(panelX + panelW - 9f, thumbY, trackW, thumbH, 1.5f, Theme.muted(165));
            }
        }

        // Footer
        float fy = panelY + panelH - FOOTER_H + 6f;
        GuiKit.hairline(vg, panelX + 12f, panelX + panelW - 12f, fy, 130);
        float fmid = fy + 16f;
        float fx = panelX + 16f;
        WsaTheme.text(vg, "↑↓", fx, fmid, text, 215, 8.8f, true, Alignment.LEFT_MIDDLE);
        WsaTheme.text(vg, "Navigate", fx + 18f, fmid, muted, 190, 8.8f, false, Alignment.LEFT_MIDDLE);
        fx += 72f;
        WsaTheme.text(vg, "Enter", fx, fmid, text, 215, 8.8f, true, Alignment.LEFT_MIDDLE);
        WsaTheme.text(vg, "Switch", fx + 33f, fmid, muted, 190, 8.8f, false, Alignment.LEFT_MIDDLE);
        fx += 80f;
        WsaTheme.text(vg, "Esc", fx, fmid, text, 215, 8.8f, true, Alignment.LEFT_MIDDLE);
        WsaTheme.text(vg, "Close", fx + 25f, fmid, muted, 190, 8.8f, false, Alignment.LEFT_MIDDLE);
        WsaTheme.text(vg, "Alt Manager", panelX + panelW - 16f, fmid, muted, 150, 8.5f, false,
                Alignment.RIGHT_MIDDLE);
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
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (accounts.isEmpty() || verticalAmount == 0) return false;
        int step = verticalAmount > 0 ? -1 : 1;
        selected = Math.clamp(selected + step, 0, accounts.size() - 1);
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
        computeLayout();
        if (mx < panelX || mx > panelX + panelW || my < panelY || my > panelY + panelH) {
            LlwvmClient.clientGuiClose(this);
            return true;
        }
        if (my >= listTop && my <= listTop + listViewH && !accounts.isEmpty()) {
            int row = (int) ((my - (listTop + 2f)) / ROW_STEP);
            int idx = firstVisible + row;
            if (row >= 0 && row < (int) MAX_ROWS && idx >= 0 && idx < accounts.size()) {
                switchTo(idx);
            }
        }
        return true;
    }
}
