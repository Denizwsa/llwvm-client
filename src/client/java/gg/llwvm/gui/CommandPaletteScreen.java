package gg.llwvm.gui;

import com.mojang.blaze3d.platform.InputConstants;
import gg.llwvm.LlwvmClient;
import gg.llwvm.bridge.WsaBridge;
import gg.llwvm.feature.account.LlwvmAccounts;
import gg.llwvm.feature.proxy.LlwvmProxies;
import gg.llwvm.feature.proxy.ProxyEntry;
import java.awt.Color;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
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
import wsa.llwvm.hacks.Module;
import wsa.llwvm.utils.nanovg.MaterialIcon;
import wsa.llwvm.utils.nanovg.NVGFonts;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.WsaTheme;

/** Ctrl+K command palette: modules, configs, accounts, proxies, theme and screens. */
public final class CommandPaletteScreen extends Screen {
    private record Item(String label, String hint, String category, Runnable action) {}

    private final List<Item> items = new ArrayList<>();
    private final List<Item> filtered = new ArrayList<>();
    private final long openedAt = System.currentTimeMillis();
    private String query = "";
    private int selected;
    private float guiW;
    private float guiH;
    private float scroll;
    private float lastMouseX = -1000f;
    private float lastMouseY = -1000f;
    private int panelX, panelY, panelW, panelH;

    public CommandPaletteScreen() {
        super(Component.literal("Command Palette"));
    }

    public static void open() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        if (mc.gui.screen() instanceof CommandPaletteScreen) return;
        mc.gui.setScreen(new CommandPaletteScreen());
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
    protected void init() {
        super.init();
        buildItems();
        applyFilter();
    }

    private void buildItems() {
        items.clear();
        items.add(new Item("Open ClickGUI", "Module list and settings", "Screens", () -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && LlwvmClient.clickGui() != null) mc.gui.setScreen(LlwvmClient.clickGui());
        }));
        items.add(new Item("HUD Editor", "Drag and resize HUD widgets", "Screens", () -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && LlwvmClient.clickGui() != null) {
                LlwvmClient.clickGui().openHudTab();
                mc.gui.setScreen(LlwvmClient.clickGui());
            }
        }));
        items.add(new Item("Open Alt Manager", "Accounts, sessions and proxy binding", "Screens", () -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) mc.gui.setScreen(new AltManagerScreen());
        }));
        items.add(new Item("Open Proxy Manager", "Proxies, rules and import", "Screens", () -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) mc.gui.setScreen(new ProxyManagerScreen());
        }));
        items.add(new Item("Notification History", "Every notification this session", "Screens",
                NotificationHistoryScreen::open));
        items.add(new Item("Open Tools: Profiles & Bypass Lab", "Server profiles, Grim feedback, lab", "Screens", () -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && LlwvmClient.clickGui() != null) {
                LlwvmClient.clickGui().openToolsTab();
                mc.gui.setScreen(LlwvmClient.clickGui());
            }
        }));
        items.add(new Item("Open Theme Settings", "Accent presets, light mode, import/export", "Screens", () -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && LlwvmClient.clickGui() != null) {
                LlwvmClient.clickGui().openThemeTab();
                mc.gui.setScreen(LlwvmClient.clickGui());
            }
        }));
        items.add(new Item("Switch Account", "Quick account switcher", "Actions", QuickAccountScreen::open));
        items.add(new Item((Theme.isLight() ? "Use dark theme" : "Use light theme"), "Toggle surface mode", "Theme",
                () -> Theme.setLight(!Theme.isLight())));
        for (Theme.Preset preset : Theme.PRESETS) {
            items.add(new Item("Theme: " + preset.name(), String.format("#%06X", preset.rgb()), "Theme",
                    () -> Theme.applyPreset(preset)));
        }

        for (Module m : WsaBridge.allModules()) {
            boolean on = m.tempEnabled;
            String hint = (on ? "Enabled" : "Disabled") + " · " + m.moduleCategory.name();
            items.add(new Item((on ? "Disable " : "Enable ") + m.moduleName, hint, "Modules", () -> {
                m.toggle();
                if (Client.configManager != null) Client.configManager.saveCurrentIfFilesExist();
            }));
        }

        if (Client.configManager != null) {
            File dir = new File(Client.configManager.BASE_DIR, "module_configs");
            File[] files = dir.listFiles((d, name) -> name.endsWith(".json"));
            if (files != null) {
                for (File f : files) {
                    String name = f.getName().substring(0, f.getName().length() - 5);
                    items.add(new Item("Load config: " + name, "Module config", "Configs", () -> {
                        if (Client.configManager != null) {
                            Client.configManager.loadConfig(name, false);
                            wsa.llwvm.hacks.features.render.Interface.reloadSortedModules();
                            Hud.notify("Config", "Loaded " + name, true);
                        }
                    }));
                }
            }
        }

        for (LlwvmAccounts.Account account : new ArrayList<>(LlwvmAccounts.all())) {
            items.add(new Item("Switch account: " + account.name,
                    (LlwvmAccounts.isActive(account) ? "Active" : account.microsoft ? "Microsoft" : "Offline")
                            + (account.proxyId != null ? " · proxy bound" : ""),
                    "Accounts", () -> {
                        LlwvmAccounts.use(account);
                        Hud.notify("Account", account.name, true);
                    }));
        }

        for (ProxyEntry proxy : LlwvmProxies.all()) {
            boolean active = LlwvmProxies.isActive(proxy.id);
            items.add(new Item((active ? "Pause proxy: " : "Use proxy: ") + proxy.label(),
                    proxy.type + (proxy.hasAuth() ? " · auth" : ""), "Proxies",
                    () -> LlwvmProxies.toggleActive(proxy.id)));
        }
    }

    private void applyFilter() {
        filtered.clear();
        String[] tokens = query.trim().toLowerCase(Locale.ROOT).split("\\s+");
        for (Item item : items) {
            String haystack = (item.label() + " " + item.hint() + " " + item.category()).toLowerCase(Locale.ROOT);
            boolean ok = true;
            for (String token : tokens) {
                if (!token.isEmpty() && !haystack.contains(token)) { ok = false; break; }
            }
            if (ok) filtered.add(item);
        }
        selected = Math.clamp(selected, 0, Math.max(0, filtered.size() - 1));
        scroll = 0f;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        guiW = NanoVGManager.getScaledScreenWidth();
        guiH = NanoVGManager.getScaledScreenHeight();
        if (Client.nanoVgManager != null)
            Client.nanoVgManager.load(this::render);
    }

    private void render(NVGU vg) {
        if (minecraft != null && minecraft.mouseHandler != null && minecraft.getWindow() != null) {
            lastMouseX = NanoVGManager.toScaledMouseX(minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()));
            lastMouseY = NanoVGManager.toScaledMouseY(minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()));
        }
        Theme.backdrop(vg, guiW, guiH, 14f, 110);
        float appear = WsaTheme.easeOutCubic((System.currentTimeMillis() - openedAt) / 140f);

        panelW = (int) Math.min(560f, guiW - 32f);
        panelH = (int) Math.min(430f, guiH - 60f);
        panelX = (int) ((guiW - panelW) / 2f);
        panelY = (int) Math.max(24f, guiH * 0.22f - panelH / 2f + (1f - appear) * 10f);

        vg.roundedRectangle(panelX, panelY, panelW, panelH, 14f, Theme.panel(245));
        vg.roundedRectangleBorder(panelX, panelY, panelW, panelH, 14f, 1f, Theme.line(240), Border.INSIDE);

        float searchH = 44f;
        float sx = panelX + 12f;
        float sy = panelY + 10f;
        float sw = panelW - 24f;
        vg.roundedRectangle(sx, sy, sw, searchH - 8f, 11f, Theme.input(230));
        vg.roundedRectangleBorder(sx, sy, sw, searchH - 8f, 11f, 1f, Theme.accent(150), Border.INSIDE);
        vg.text(MaterialIcon.SEARCH, sx + 14f, sy + (searchH - 8f) / 2f, Theme.muted(),
                NVGFonts.ICON.getIdentifier(), 13f, Alignment.LEFT_MIDDLE);
        String shown = query.isEmpty() ? "Search modules, configs, accounts, proxies..." : query;
        WsaTheme.text(vg, shown, sx + 34f, sy + (searchH - 8f) / 2f,
                query.isEmpty() ? Theme.muted() : Theme.text(), 235, 12f, false, Alignment.LEFT_MIDDLE);
        WsaTheme.text(vg, filtered.size() + " results", sx + sw - 12f, sy + (searchH - 8f) / 2f,
                Theme.dim(), 190, 9f, false, Alignment.RIGHT_MIDDLE);
        vg.line(panelX + 1f, panelY + searchH + 8f, panelX + panelW - 1f, panelY + searchH + 8f, 1f,
                Theme.line(170));

        float listTop = panelY + searchH + 14f;
        float listH = panelH - searchH - 44f;
        float rowH = 42f;
        if (filtered.isEmpty()) {
            WsaTheme.text(vg, "No matches", panelX + panelW / 2f, listTop + listH / 2f,
                    Theme.muted(), 200, 12f, false, Alignment.CENTER_MIDDLE);
        } else {
            float contentH = filtered.size() * rowH;
            float maxScroll = Math.max(0f, contentH - listH);
            float visibleIndex = selected;
            float itemTop = visibleIndex * rowH;
            if (itemTop < scroll) scroll = itemTop;
            if (itemTop + rowH > scroll + listH) scroll = itemTop + rowH - listH;
            scroll = Math.clamp(scroll, 0f, maxScroll);

            final float baseScroll = scroll;
            vg.scissor(panelX + 6f, listTop, panelW - 12f, listH, () -> {
                float ry = listTop - baseScroll;
                for (int i = 0; i < filtered.size(); i++) {
                    if (ry + rowH > listTop && ry < listTop + listH) {
                        Item item = filtered.get(i);
                        boolean hot = i == selected;
                        boolean hover = inRect(lastMouseX, lastMouseY, panelX + 8f, ry, panelW - 16f, rowH - 3f);
                        if (hot || hover) {
                            vg.roundedRectangle(panelX + 8f, ry, panelW - 16f, rowH - 3f, 9f,
                                    hot ? Theme.rowHover() : Theme.row());
                            if (hot) {
                                vg.roundedRectangleBorder(panelX + 8f, ry, panelW - 16f, rowH - 3f, 9f, 1f,
                                        Theme.accent(130), Border.INSIDE);
                                vg.roundedRectangle(panelX + 12f, ry + 9f, 3f, rowH - 21f, 1.5f, Theme.accent());
                            }
                        }
                        WsaTheme.text(vg, item.label(), panelX + 26f, ry + 13f,
                                hot ? Theme.text() : Theme.text(225), 230, 11.5f, hot, Alignment.LEFT_MIDDLE);
                        WsaTheme.text(vg, item.hint(), panelX + 26f, ry + 27f, Theme.muted(), 190, 9.5f,
                                false, Alignment.LEFT_MIDDLE);
                        String cat = item.category().toUpperCase(Locale.ROOT);
                        WsaTheme.text(vg, cat, panelX + panelW - 22f, ry + 19f,
                                hot ? Theme.accent() : Theme.dim(), 215, 8.5f, true, Alignment.RIGHT_MIDDLE);
                    }
                    ry += rowH;
                }
            });
            if (maxScroll > 1f) {
                float trackX = panelX + panelW - 7f;
                float trackY = listTop + 2f;
                float trackH = listH - 4f;
                float thumbH = Math.max(24f, trackH * (listH / Math.max(listH, contentH)));
                float thumbY = trackY + (scroll / maxScroll) * (trackH - thumbH);
                vg.roundedRectangle(trackX, trackY, 3f, trackH, 1.5f, Theme.line(150));
                vg.roundedRectangle(trackX, thumbY, 3f, thumbH, 1.5f, Theme.accent(200));
            }
        }

        WsaTheme.text(vg, "↑↓ navigate   Enter run   Esc close   Ctrl+K toggle",
                panelX + panelW / 2f, panelY + panelH - 14f, Theme.dim(), 180, 9f, false,
                Alignment.CENTER_MIDDLE);
    }

    private static boolean inRect(float mx, float my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private void runSelected() {
        if (filtered.isEmpty()) return;
        int index = Math.clamp(selected, 0, filtered.size() - 1);
        Item item = filtered.get(index);
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) mc.gui.setScreen(null);
        item.action().run();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE) {
            LlwvmClient.clientGuiClose(this);
            return true;
        }
        boolean ctrl = (event.modifiers() & InputConstants.MOD_CONTROL) != 0;
        if (ctrl && key == InputConstants.KEY_K) {
            LlwvmClient.clientGuiClose(this);
            return true;
        }
        if (key == InputConstants.KEY_DOWN) {
            if (!filtered.isEmpty()) selected = (selected + 1) % filtered.size();
            return true;
        }
        if (key == InputConstants.KEY_UP) {
            if (!filtered.isEmpty()) selected = (selected - 1 + filtered.size()) % filtered.size();
            return true;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            runSelected();
            return true;
        }
        if (key == InputConstants.KEY_BACKSPACE) {
            if (!query.isEmpty()) {
                query = query.substring(0, query.length() - 1);
                selected = 0;
                applyFilter();
            }
            return true;
        }
        if (ctrl && key == InputConstants.KEY_V) {
            String clip = minecraft != null ? minecraft.keyboardHandler.getClipboard() : null;
            if (clip != null) {
                query = (query + clip.replaceAll("[\\r\\n]+", " ")).trim();
                if (query.length() > 64) query = query.substring(0, 64);
                selected = 0;
                applyFilter();
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        int cp = event.codepoint();
        if (cp >= 32 && cp != 127 && query.length() < 64) {
            query += new String(Character.toChars(cp));
            selected = 0;
            applyFilter();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        float mx = NanoVGManager.toScaledMouseX(event.x());
        float my = NanoVGManager.toScaledMouseY(event.y());
        if (!inRect(mx, my, panelX, panelY, panelW, panelH)) {
            LlwvmClient.clientGuiClose(this);
            return true;
        }
        float listTop = panelY + 52f + 14f;
        float listH = panelH - 52f - 44f;
        float rowH = 42f;
        if (my >= listTop && my <= listTop + listH) {
            int idx = (int) ((my - listTop + scroll) / rowH);
            if (idx >= 0 && idx < filtered.size()) {
                selected = idx;
                runSelected();
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        float listH = panelH - 52f - 44f;
        float maxScroll = Math.max(0f, filtered.size() * 42f - listH);
        scroll = Math.clamp(scroll - (float) verticalAmount * 44f, 0f, maxScroll);
        return true;
    }
}
