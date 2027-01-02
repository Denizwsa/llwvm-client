package gg.llwvm.gui;

import com.mojang.blaze3d.platform.InputConstants;
import gg.llwvm.LlwvmClient;
import gg.llwvm.feature.proxy.LlwvmProxies;
import gg.llwvm.feature.proxy.ProxyChecker;
import gg.llwvm.feature.proxy.ProxyDetector;
import gg.llwvm.feature.proxy.ProxyEntry;
import java.awt.Color;
import java.io.File;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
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

/** NanoVG Proxy Manager: SOCKS5 / SOCKS4 / HTTP proxies, routing toggle and live checks. */
public final class ProxyManagerScreen extends Screen {
   private static Color ACCENT = Theme.accent();
   private static Color ACCENT_BRIGHT = Theme.accentBright();
   private static Color TEXT = Theme.text();
   private static Color MUTED = Theme.muted();
   private static Color DIM = Theme.dim();
   private static Color LINE = Theme.line();
   private static Color PANEL = Theme.panel();
   private static Color INPUT = Theme.input();
   private static Color ROW = Theme.row();
   private static Color ROW_HOVER = Theme.rowHover();
   private static Color OK = Theme.ok();
   private static Color DANGER = Theme.danger();
   private static Color DARK_TEXT = Theme.onAccent();

   private static void syncTheme() {
      ACCENT = Theme.accent();
      ACCENT_BRIGHT = Theme.accentBright();
      TEXT = Theme.text();
      MUTED = Theme.muted();
      DIM = Theme.dim();
      LINE = Theme.line();
      PANEL = Theme.panel();
      INPUT = Theme.input();
      ROW = Theme.row();
      ROW_HOVER = Theme.rowHover();
      OK = Theme.ok();
      DANGER = Theme.danger();
      DARK_TEXT = Theme.onAccent();
   }

   private static final String[] TYPES = {ProxyEntry.SOCKS5, ProxyEntry.SOCKS4, ProxyEntry.HTTP};
   private static final Color Colors_TRANSPARENT = new Color(0, 0, 0, 0);
   private static final int AUTO_DETECT_SAMPLE = 32;
   private static final ExecutorService DETECT_POOL = Executors.newFixedThreadPool(12, runnable -> {
      Thread thread = new Thread(runnable, "llwvm-proxy-detect");
      thread.setDaemon(true);
      return thread;
   });

   private record ClickTarget(float x, float y, float w, float h, Runnable action) {
   }

   private enum Field {
      HOST, USER, PASS, TARGET, RULE_PATTERN, IMPORT_TEXT, IMPORT_URL, SEARCH
   }

   private enum View {
      LIST, RULES, IMPORT
   }

   private View view = View.LIST;
   private String rulePattern = "";
   private String ruleTarget = LlwvmProxies.DIRECT;
   private volatile String importText = "";
   private String importUrl = "";
   private volatile String importNotice = "";
   private volatile boolean fetching;
   private final AtomicInteger importGeneration = new AtomicInteger();
   private boolean fileBrowserOpen;
   private long fileBrowserOpenedAt;
   private Path browserDir;
   private List<Path> browserEntries = new ArrayList<>();
   private float browserScroll;
   private float browserMaxScroll;
   private int browserTargetStart = -1;
   private boolean importFocused;
   private float importScroll;

   private record ParsedProxy(String type, String host, int port, String username, String password,
                              boolean explicitType, String error) {
      static ParsedProxy fail(String message) {
         return new ParsedProxy(ProxyEntry.SOCKS5, "", 0, "", "", false, message);
      }
   }

   private final List<ClickTarget> targets = new ArrayList<>();
   private final Map<String, Float> anims = new HashMap<>();

   private final long openedAt = System.currentTimeMillis();
   private long lastFrameNanos = System.nanoTime();
   private float dt = 1f / 60f;

   private float guiW;
   private float guiH;
   private float lastMouseX = -1000f;
   private float lastMouseY = -1000f;

   private String formType = ProxyEntry.SOCKS5;
   private String hostInput = "";
   private String userInput = "";
   private String passInput = "";
   private String targetInput;
   private Field focusedField;
   private String editingId;
   private String formError = "";
   private String proxySearch = "";
   private int proxySortMode;


   private float scroll;
   private float scrollTarget;
   private float maxScroll;
   private float listAreaX;
   private float listAreaY;
   private float listAreaW;
   private float listAreaH;

   public ProxyManagerScreen() {
      super(Component.literal("Llwvm Proxy Manager"));
      targetInput = LlwvmProxies.testTarget();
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

   @Override
   public void removed() {
      closeFileBrowser();
      saveTarget();
      if (focusedField != null) {
         focusedField = null;
         if (minecraft != null)
            minecraft.onTextInputFocusChange(this, false);
      }
      super.removed();
   }

   // ------------------------------------------------------------------ render

   private void render(NVGU vg) {
      syncTheme();
      targets.clear();
      long nowNanos = System.nanoTime();
      dt = Math.min(0.05f, Math.max(0.001f, (nowNanos - lastFrameNanos) / 1_000_000_000f));
      lastFrameNanos = nowNanos;

      if (minecraft != null && minecraft.mouseHandler != null && minecraft.getWindow() != null) {
         lastMouseX = NanoVGManager.toScaledMouseX(minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()));
         lastMouseY = NanoVGManager.toScaledMouseY(minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()));
      }

      long nowMs = System.currentTimeMillis();
      float elapsed = nowMs - openedAt;
      float rootT = Math.clamp(WsaTheme.easeEmphasizedDecelerate(elapsed / 260f), 0f, 1f);

      WsaTheme.backdrop(vg, guiW, guiH, 14f, Math.round(128f * rootT));

      float pad = 24f;
      float headerT = WsaTheme.easeEmphasizedDecelerate(elapsed / 280f);
      renderHeader(vg, pad, 20f - (1f - headerT) * 12f, guiW - pad * 2f, 44f, headerT, nowMs);
      renderTabs(vg, pad, 70f, guiW - pad * 2f, 30f, headerT);

      float colY = 108f;
      float colH = Math.max(180f, guiH - colY - 24f);
      float leftW = Math.clamp(guiW * 0.44f, 280f, 560f);
      float rightX = pad + leftW + 16f;
      float rightW = Math.max(220f, guiW - rightX - pad);

      float leftT = WsaTheme.easeEmphasizedDecelerate((elapsed - 40f) / 300f);
      float rightT = WsaTheme.easeEmphasizedDecelerate((elapsed - 85f) / 300f);
      switch (view) {
         case LIST -> {
            renderProxyList(vg, pad - (1f - leftT) * 18f, colY, leftW, colH, leftT, nowMs);
            renderEditor(vg, rightX + (1f - rightT) * 18f, colY, rightW, colH, rightT, nowMs);
         }
         case RULES -> {
            renderRulesList(vg, pad - (1f - leftT) * 18f, colY, leftW, colH, leftT);
            renderRuleEditor(vg, rightX + (1f - rightT) * 18f, colY, rightW, colH, rightT);
         }
         case IMPORT -> renderImport(vg, pad, colY, guiW - pad * 2f, colH, leftT);
      }
      if (fileBrowserOpen) {
         browserTargetStart = targets.size();
         renderFileBrowser(vg);
      } else {
         browserTargetStart = -1;
      }
   }

   private void renderTabs(NVGU vg, float x, float y, float w, float h, float alpha) {
      vg.save();
      vg.globalAlpha(alpha, () -> {
         float bw = 82f;
         float bh = 26f;
         float cx = x;
         View[] views = View.values();
         for (View v : views) {
            boolean active = v == view;
            boolean hover = inRect(lastMouseX, lastMouseY, cx, y + (h - bh) / 2f, bw, bh);
            Color bg = active ? Theme.secondaryContainer()
                  : (hover ? Theme.onSurface(18) : Colors_TRANSPARENT);
            if (bg.getAlpha() > 0)
               vg.roundedRectangle(cx, y + (h - bh) / 2f, bw, bh, bh / 2f, bg);
            Color fg = active ? Theme.onSecondaryContainer() : (hover ? TEXT : MUTED);
            WsaTheme.text(vg, v.name(), cx + bw / 2f, y + h / 2f, fg, active ? 250 : 225, 9.5f, active,
                  Alignment.CENTER_MIDDLE);
            targets.add(new ClickTarget(cx, y + (h - bh) / 2f, bw, bh, () -> {
               view = v;
               setFocusedField(null);
            }));
            cx += bw + 6f;
         }

         float right = x + w;
         float toggleW = 36f;
         float pillW = 112f;
         boolean room = right - cx > pillW * 2f + 20f;
         if (room) {
            float py = y + (h - 24f) / 2f;
            for (int i = 0; i < 2; i++) {
               boolean auto = i == 0 ? LlwvmProxies.isAutoSelect() : LlwvmProxies.isFallback();
               String label = i == 0 ? "AUTO" : "FALLBACK";
               float px = right - pillW * (2 - i) - (i == 0 ? 6f : 0f);
               boolean hover = inRect(lastMouseX, lastMouseY, px, py, pillW, 24f);
               vg.roundedRectangle(px, py, pillW, 26f, 13f,
                     hover ? Theme.surfaceContainerHighest() : Theme.surfaceContainerHigh());
               WsaTheme.text(vg, label, px + 12f, py + 13f, auto ? TEXT : MUTED, 235, 8.5f, true,
                     Alignment.LEFT_MIDDLE);
               float tx = px + pillW - 10f - toggleW;
               float autoT = animStable(i == 0 ? "tab:auto" : "tab:fallback", auto ? 1f : 0f, 18f);
               GuiKit.pillTrack(vg, tx, py + 4f, toggleW, 18f, autoT, 255);
               boolean isAuto = i == 0;
               targets.add(new ClickTarget(px, py, pillW, 24f, () -> {
                  if (isAuto) LlwvmProxies.setAutoSelect(!LlwvmProxies.isAutoSelect());
                  else LlwvmProxies.setFallback(!LlwvmProxies.isFallback());
               }));
            }
         }
      });
      vg.restore();
   }

   private void renderRulesList(NVGU vg, float x, float y, float w, float h, float alpha) {
      List<LlwvmProxies.Rule> rules = LlwvmProxies.rules();
      vg.save();
      vg.globalAlpha(alpha, () -> {
         panelBox(vg, x, y, w, h, 190);
         WsaTheme.label(vg, "ROUTING RULES (" + rules.size() + ")", x + 16f, y + 12f, ACCENT, 230);
         vg.line(x + 1f, y + 38f, x + w - 1f, y + 38f, 1f, a(LINE, 185f));
         float ry = y + 52f;
         if (rules.isEmpty()) {
            WsaTheme.text(vg, "No host rules yet", x + w / 2f, ry + 28f, MUTED, 200, 11f, false,
                  Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, "Rules override the global proxy for matching servers",
                  x + w / 2f, ry + 46f, MUTED, 170, 9f, false, Alignment.CENTER_MIDDLE);
            return;
         }
         for (LlwvmProxies.Rule rule : rules) {
            if (ry + 46f > y + h - 12f) break;
            boolean hover = inRect(lastMouseX, lastMouseY, x + 8f, ry, w - 16f, 40f);
            vg.roundedRectangle(x + 8f, ry, w - 16f, 40f, 10f, hover ? a(ROW_HOVER, 220f) : a(ROW, 190f));
            vg.roundedRectangleBorder(x + 8f, ry, w - 16f, 40f, 10f, 1f, a(LINE, 175f), Border.INSIDE);
            WsaTheme.text(vg, fitText(vg, rule.pattern, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 11.5f, w - 130f),
                  x + 20f, ry + 13f, TEXT, 240, 11.5f, true, Alignment.LEFT_MIDDLE);
            String targetLabel;
            Color targetColor;
            if (LlwvmProxies.DIRECT.equalsIgnoreCase(rule.proxyId)) {
               targetLabel = "DIRECT";
               targetColor = MUTED;
            } else {
               ProxyEntry proxy = LlwvmProxies.find(rule.proxyId);
               targetLabel = proxy == null ? "missing proxy" : proxy.type + " " + proxy.label();
               targetColor = proxy == null ? DANGER : ACCENT_BRIGHT;
            }
            WsaTheme.text(vg, fitText(vg, targetLabel, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 10f, w - 80f),
                  x + 20f, ry + 28f, targetColor, 225, 10f, true, Alignment.LEFT_MIDDLE);
            float dx = x + w - 34f;
            boolean dh = inRect(lastMouseX, lastMouseY, dx, ry + 8f, 24f, 24f);
            icon(vg, MaterialIcon.DELETE, dx + 12f, ry + 20f, 13f, dh ? DANGER : MUTED, Alignment.CENTER_MIDDLE);
            String pattern = rule.pattern;
            targets.add(new ClickTarget(dx, ry + 8f, 24f, 24f, () -> LlwvmProxies.removeRule(pattern)));
            ry += 48f;
         }
      });
      vg.restore();
   }

   private void renderRuleEditor(NVGU vg, float x, float y, float w, float h, float alpha) {
      vg.save();
      vg.globalAlpha(alpha, () -> {
         panelBox(vg, x, y, w, h, 190);
         WsaTheme.label(vg, "ADD RULE", x + 16f, y + 12f, ACCENT, 230);
         vg.line(x + 1f, y + 38f, x + w - 1f, y + 38f, 1f, a(LINE, 185f));
         float px = x + 16f;
         float pw = w - 32f;
         float cy = y + 50f;
         WsaTheme.label(vg, "HOST PATTERN", px, cy, MUTED, 220);
         cy += 14f;
         renderInputField(vg, Field.RULE_PATTERN, px, cy, pw, 30f, "*.hypixel.net or play.example.com",
               MaterialIcon.PUBLIC, false, System.currentTimeMillis());
         cy += 40f;
         WsaTheme.label(vg, "TARGET", px, cy, MUTED, 220);
         cy += 14f;
         String targetLabel;
         Color targetFg = TEXT;
         if (LlwvmProxies.DIRECT.equalsIgnoreCase(ruleTarget)) {
            targetLabel = "DIRECT  (bypass proxies)";
            targetFg = MUTED;
         } else {
            ProxyEntry proxy = LlwvmProxies.find(ruleTarget);
            targetLabel = proxy == null ? "Pick a target" : proxy.type + "  " + proxy.label();
            targetFg = ACCENT_BRIGHT;
         }
         boolean tHover = inRect(lastMouseX, lastMouseY, px, cy, pw, 30f);
         vg.roundedRectangle(px, cy, pw, 30f, 10f, tHover ? a(ROW_HOVER, 230f) : a(INPUT, 200f));
         vg.roundedRectangleBorder(px, cy, pw, 30f, 10f, 1f, a(LINE, 190f), Border.INSIDE);
         WsaTheme.text(vg, fitText(vg, targetLabel, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 10.5f, pw - 44f),
               px + 12f, cy + 15f, targetFg, 235, 10.5f, true, Alignment.LEFT_MIDDLE);
         icon(vg, MaterialIcon.RELOAD, px + pw - 18f, cy + 15f, 12f, MUTED, Alignment.CENTER_MIDDLE);
         targets.add(new ClickTarget(px, cy, pw, 30f, () -> {
            List<String> ids = new ArrayList<>();
            ids.add(LlwvmProxies.DIRECT);
            for (ProxyEntry proxy : LlwvmProxies.all()) ids.add(proxy.id);
            int idx = ids.indexOf(ruleTarget);
            ruleTarget = ids.get((idx + 1) % ids.size());
         }));
         cy += 42f;
         pillButton(vg, "btn:addRule", px, cy, pw, 30f, "ADD RULE", MaterialIcon.ADD, true, true, true, () -> {
            String pattern = rulePattern.trim();
            if (pattern.isEmpty()) {
               importNotice = "";
               return;
            }
            LlwvmProxies.addRule(pattern, ruleTarget);
            rulePattern = "";
         });
         cy += 44f;
         vg.line(px, cy, px + pw, cy, 1f, a(LINE, 160f));
         cy += 14f;
         WsaTheme.label(vg, "HOW ROUTING RESOLVES", px, cy, MUTED, 220);
         cy += 16f;
         String[] order = {
               "1. First matching host rule (DIRECT or proxy)",
               "2. Account-bound proxy from Alt Manager",
               "3. Auto-select: lowest latency online proxy",
               "4. Global active proxy"
         };
         for (String line : order) {
            WsaTheme.text(vg, fitText(vg, line, NVGFonts.INTER.getIdentifier(), 9.5f, pw),
                  px, cy, MUTED, 200, 9.5f, false, Alignment.LEFT_MIDDLE);
            cy += 16f;
         }
         cy += 8f;
         pillButton(vg, "btn:clearRules", px, Math.min(cy, y + h - 40f), pw, 28f, "CLEAR ALL RULES",
               MaterialIcon.DELETE, false, !LlwvmProxies.rules().isEmpty(), true,
               () -> LlwvmProxies.clearRules());
      });
      vg.restore();
   }

   private void renderImport(NVGU vg, float x, float y, float w, float h, float alpha) {
      vg.save();
      vg.globalAlpha(alpha, () -> {
         panelBox(vg, x, y, w, h, 190);
         WsaTheme.label(vg, "IMPORT PROXIES", x + 16f, y + 12f, ACCENT, 230);
         vg.line(x + 1f, y + 38f, x + w - 1f, y + 38f, 1f, a(LINE, 185f));
         float px = x + 16f;
         float pw = w - 32f;
         float cy = y + 50f;

         WsaTheme.label(vg, "FROM FILE  ·  auto-detects proxy type", px, cy, MUTED, 220);
         cy += 14f;
         float fileBtnW = Math.min(176f, pw);
         pillButton(vg, "btn:chooseFile", px, cy, fileBtnW, 30f, "CHOOSE FILE",
               MaterialIcon.FILE_OPEN, false, true, true, this::openFileBrowser);
         if (pw - fileBtnW - 12f > 60f) {
            WsaTheme.text(vg, fitText(vg, "or drag & drop a .txt file", NVGFonts.INTER.getIdentifier(), 9.5f,
                  pw - fileBtnW - 12f), px + fileBtnW + 12f, cy + 15f, MUTED, 185, 9.5f, false,
                  Alignment.LEFT_MIDDLE);
         }
         cy += 42f;

         vg.line(px, cy, px + pw, cy, 1f, a(LINE, 160f));
         cy += 12f;

         WsaTheme.label(vg, "PASTE LIST  ·  one per line", px, cy, MUTED, 220);
         cy += 14f;
         float boxH = Math.min(Math.max(64f, h - 348f), 210f);
         boolean focused = focusedField == Field.IMPORT_TEXT;
         vg.roundedRectangle(px, cy, pw, boxH, 12f, a(INPUT, 230f));
         vg.roundedRectangleBorder(px, cy, pw, boxH, 12f, 1f, focused ? ACCENT : a(LINE, 190f), Border.INSIDE);
         List<String> lines = wrapImportLines(vg, importText, pw - 24f);
         final float boxTop = cy;
         final float boxHeight = boxH;
         vg.scissor(px + 2f, boxTop + 6f, pw - 4f, boxHeight - 12f, () -> {
            if (lines.isEmpty()) {
               WsaTheme.text(vg, "socks5://user:pass@host:1080\nhost:port:user:pass\nhost,port,user,pass\nhost:port",
                     px + 12f, boxTop + 12f, MUTED, 150, 10f, false, Alignment.LEFT_TOP);
            } else {
               float ly = boxTop + 9f - importScroll;
               for (String line : lines) {
                  if (ly > boxTop - 12f && ly < boxTop + boxHeight + 4f) {
                     WsaTheme.text(vg, line, px + 12f, ly, TEXT, 225, 10f, false, Alignment.LEFT_TOP);
                  }
                  ly += 14f;
               }
            }
         });
         float maxImp = Math.max(0f, lines.size() * 14f - boxH + 18f);
         importScroll = Math.clamp(importScroll, 0f, maxImp);
         targets.add(new ClickTarget(px, cy, pw, boxH, () -> setFocusedField(Field.IMPORT_TEXT)));
         cy += boxH + 10f;

         float half = (pw - 10f) / 2f;
         pillButton(vg, "btn:doImport", px, cy, half, 30f, "IMPORT", MaterialIcon.ADD, true, true, true, this::submitImport);
         pillButton(vg, "btn:clearImport", px + half + 10f, cy, half, 30f, "CLEAR", MaterialIcon.DELETE, false,
               !importText.isEmpty(), true, () -> { importText = ""; importNotice = ""; });
         cy += 42f;

         vg.line(px, cy, px + pw, cy, 1f, a(LINE, 160f));
         cy += 14f;
         WsaTheme.label(vg, "SUBSCRIPTION URL", px, cy, MUTED, 220);
         cy += 14f;
         float urlW = Math.max(120f, pw - 112f);
         renderInputField(vg, Field.IMPORT_URL, px, cy, urlW, 30f, "https://example.com/proxies.txt",
               MaterialIcon.PUBLIC, false, System.currentTimeMillis());
         pillButton(vg, "btn:fetchImport", px + urlW + 8f, cy, pw - urlW - 8f, 30f,
               fetching ? "FETCHING" : "FETCH", MaterialIcon.RELOAD, false, !fetching, true, this::fetchImport);
         cy += 42f;

         if (!importNotice.isEmpty() && cy < y + h - 12f) {
            WsaTheme.text(vg, fitText(vg, importNotice, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 10f, pw),
                  px, cy, ACCENT_BRIGHT, 225, 10f, false, Alignment.LEFT_MIDDLE);
            cy += 18f;
         }
         if (cy < y + h - 12f) {
            WsaTheme.text(vg, "Accepts socks5://, socks4://, http://, user:pass@host:port, host:port:user:pass,",
                  px, cy, MUTED, 185, 9f, false, Alignment.LEFT_MIDDLE);
            cy += 13f;
         }
         if (cy < y + h - 12f) {
            WsaTheme.text(vg, "comma/tab lists and bare host:port. Protocol is auto-detected when omitted.",
                  px, cy, MUTED, 170, 9f, false, Alignment.LEFT_MIDDLE);
         }
      });
      vg.restore();
   }

   private List<String> wrapImportLines(NVGU vg, String text, float maxWidth) {
      List<String> out = new ArrayList<>();
      if (text == null || text.isEmpty()) return out;
      String font = NVGFonts.INTER.getIdentifier();
      for (String raw : text.split("\\r?\\n", -1)) {
         if (raw.isEmpty()) { out.add(""); continue; }
         String rest = raw;
         while (vg.textWidth(rest, font, 10f) > maxWidth && rest.length() > 1) {
            int cut = rest.length() - 1;
            while (cut > 1 && vg.textWidth(rest.substring(0, cut), font, 10f) > maxWidth) cut--;
            out.add(rest.substring(0, cut));
            rest = rest.substring(cut);
         }
         out.add(rest);
      }
      return out;
   }

   private void submitImport() {
      if (importText == null || importText.trim().isEmpty()) {
         importNotice = "Paste a proxy list or import a file first";
         return;
      }
      importContent(importText, "Pasted list");
   }

   private void importContent(String content, String sourceLabel) {
      int generation = importGeneration.incrementAndGet();
      List<ProxyEntry> created = new ArrayList<>();
      List<ProxyEntry> needsDetection = new ArrayList<>();
      int skipped = 0;
      if (content != null) {
         String normalized = content.replace("\r\n", "\n").replace('\r', '\n');
         for (String raw : normalized.split("\n")) {
            String line = raw.trim();
            if (!line.isEmpty() && line.charAt(0) == '\uFEFF')
               line = line.substring(1).trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//"))
               continue;
            ParsedProxy p = parseProxy(line, ProxyEntry.SOCKS5, "", "");
            if (p.error != null) {
               skipped++;
               continue;
            }
            ProxyEntry entry = new ProxyEntry(p.type, p.host, p.port, p.username, p.password);
            created.add(entry);
            if (!p.explicitType)
               needsDetection.add(entry);
         }
      }
      int added = LlwvmProxies.addAll(created);
      int total = LlwvmProxies.all().size();
      List<ProxyEntry> fresh = new ArrayList<>();
      for (ProxyEntry entry : needsDetection) {
         if (LlwvmProxies.find(entry.id) != null)
            fresh.add(entry);
      }
      String baseNotice = sourceLabel + ": added " + added + (skipped > 0 ? " · skipped " + skipped : "")
            + " · total " + total;
      if (fresh.isEmpty()) {
         if (generation == importGeneration.get())
            importNotice = baseNotice;
         return;
      }
      if (generation == importGeneration.get())
         importNotice = baseNotice + " · detecting types...";
      startAutoDetect(fresh, baseNotice, generation);
   }

   private void startAutoDetect(List<ProxyEntry> entries, String baseNotice, int generation) {
      Thread coordinator = new Thread(() -> {
         int sampleSize = Math.min(entries.size(), AUTO_DETECT_SAMPLE);
         String[] detected = new String[sampleSize];
         CountDownLatch latch = new CountDownLatch(sampleSize);
         AtomicInteger done = new AtomicInteger();
         for (int i = 0; i < sampleSize; i++) {
            final int index = i;
            final ProxyEntry entry = entries.get(i);
            DETECT_POOL.submit(() -> {
               try {
                  detected[index] = ProxyDetector.detectType(entry);
               } catch (Throwable ignored) {
                  detected[index] = null;
               } finally {
                  int completed = done.incrementAndGet();
                  if (generation == importGeneration.get())
                     importNotice = baseNotice + " · detecting " + completed + "/" + sampleSize;
                  latch.countDown();
               }
            });
         }
         try {
            latch.await();
         } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return;
         }
         Map<String, String> updates = new HashMap<>();
         Map<String, Integer> counts = new LinkedHashMap<>();
         int ok = 0;
         for (int i = 0; i < sampleSize; i++) {
            String type = detected[i];
            if (type == null)
               continue;
            ok++;
            counts.merge(type, 1, Integer::sum);
            if (!entries.get(i).type.equalsIgnoreCase(type))
               updates.put(entries.get(i).id, type);
         }
         String dominant = null;
         int best = 0;
         for (String type : TYPES) {
            int count = counts.getOrDefault(type, 0);
            if (count > best) {
               best = count;
               dominant = type;
            }
         }
         boolean applied = false;
         if (entries.size() > sampleSize && dominant != null && ok >= 3 && best * 10 >= ok * 7) {
            for (int i = sampleSize; i < entries.size(); i++) {
               ProxyEntry entry = entries.get(i);
               if (!entry.type.equalsIgnoreCase(dominant))
                  updates.put(entry.id, dominant);
            }
            applied = true;
         }
         if (!updates.isEmpty())
            LlwvmProxies.applyTypes(updates);
         if (generation == importGeneration.get()) {
            StringBuilder notice = new StringBuilder(baseNotice);
            if (ok > 0) {
               notice.append(" · types:");
               for (String type : TYPES) {
                  int count = counts.getOrDefault(type, 0);
                  if (count > 0)
                     notice.append(' ').append(type).append(' ').append(count);
               }
            }
            if (ok < sampleSize)
               notice.append(ok == 0 ? " · could not detect types" : " · unknown " + (sampleSize - ok));
            if (applied)
               notice.append(" · applied to rest");
            importNotice = notice.toString();
         }
      }, "llwvm-proxy-autodetect");
      coordinator.setDaemon(true);
      coordinator.start();
   }

   private void openFileBrowser() {
      setFocusedField(null);
      Path start = browserDir;
      if (start == null || !Files.isDirectory(start)) {
         start = Path.of(System.getProperty("user.home", ".")).toAbsolutePath();
         if (!Files.isDirectory(start))
            start = Path.of(".").toAbsolutePath();
      }
      fileBrowserOpen = true;
      fileBrowserOpenedAt = System.currentTimeMillis();
      browserScroll = 0f;
      browserMaxScroll = 0f;
      loadBrowserDir(start);
   }

   private void closeFileBrowser() {
      fileBrowserOpen = false;
      browserTargetStart = -1;
   }

   private void loadBrowserDir(Path dir) {
      if (dir == null)
         return;
      try {
         Path real = dir.toAbsolutePath().normalize();
         if (!Files.isDirectory(real)) {
            importNotice = "Not a folder · " + real.getFileName();
            return;
         }
         List<Path> items = new ArrayList<>();
         try (DirectoryStream<Path> stream = Files.newDirectoryStream(real)) {
            for (Path entry : stream) {
               String name = entry.getFileName() == null ? "" : entry.getFileName().toString();
               if (name.isEmpty() || name.startsWith("."))
                  continue;
               if (Files.isDirectory(entry)) {
                  items.add(entry);
               } else if (Files.isRegularFile(entry)) {
                  try {
                     if (Files.isReadable(entry) && Files.size(entry) <= 16L * 1024L * 1024L)
                        items.add(entry);
                  } catch (Exception ignored) {
                  }
               }
            }
         }
         items.sort((a, b) -> {
            boolean da = Files.isDirectory(a);
            boolean db = Files.isDirectory(b);
            if (da != db)
               return da ? -1 : 1;
            String na = a.getFileName() == null ? "" : a.getFileName().toString();
            String nb = b.getFileName() == null ? "" : b.getFileName().toString();
            return na.compareToIgnoreCase(nb);
         });
         browserDir = real;
         browserEntries = items;
         browserScroll = 0f;
         browserMaxScroll = 0f;
      } catch (Exception error) {
         importNotice = "Cannot open folder · " + shortError(error);
      }
   }

   private static Path firstExistingDir(Path... candidates) {
      for (Path candidate : candidates)
         if (candidate != null && Files.isDirectory(candidate))
            return candidate;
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
         if (size < 1024L)
            return size + " B";
         if (size < 1024L * 1024L)
            return String.format(Locale.ROOT, "%.1f KB", size / 1024.0);
         return String.format(Locale.ROOT, "%.1f MB", size / (1024.0 * 1024.0));
      } catch (Exception ignored) {
         return "";
      }
   }

   private void renderFileBrowser(NVGU vg) {
      float t = Math.clamp(WsaTheme.easeEmphasizedDecelerate(
            (System.currentTimeMillis() - fileBrowserOpenedAt) / 240f), 0f, 1f);
      WsaTheme.backdrop(vg, guiW, guiH, 12f, Math.round(170f * t));
      float mw = Math.min(guiW - 40f, 720f);
      float mh = Math.min(guiH - 48f, 520f);
      float mx = (guiW - mw) * 0.5f;
      float my = (guiH - mh) * 0.5f + (1f - t) * 14f;
      vg.globalAlpha(t, () -> renderFileBrowserBody(vg, mx, my, mw, mh));
   }

   private void renderFileBrowserBody(NVGU vg, float mx, float my, float mw, float mh) {
      panelBox(vg, mx, my, mw, mh, 248);
      WsaTheme.label(vg, "IMPORT FROM FILE", mx + 18f, my + 14f, ACCENT, 235);
      iconButton(vg, "browser:close", mx + mw - 34f, my + 8f, 24f, 24f, 9f, MaterialIcon.CLOSE,
            MUTED, TEXT, true, this::closeFileBrowser);
      String pathText = browserDir == null ? "" : browserDir.toString();
      WsaTheme.text(vg, fitTail(vg, pathText, NVGFonts.INTER.getIdentifier(), 10f, mw - 36f),
            mx + 18f, my + 40f, MUTED, 220, 10f, false, Alignment.LEFT_MIDDLE);

      float quickY = my + 54f;
      float qx = mx + 16f;
      Path home = Path.of(System.getProperty("user.home", ".")).toAbsolutePath();
      List<String> quickLabels = new ArrayList<>();
      List<Path> quickPaths = new ArrayList<>();
      addQuickDir(quickLabels, quickPaths, "HOME", home);
      addQuickDir(quickLabels, quickPaths, "DOWNLOADS",
            firstExistingDir(home.resolve("Downloads"), home.resolve("İndirilenler")));
      addQuickDir(quickLabels, quickPaths, "DESKTOP",
            firstExistingDir(home.resolve("Desktop"), home.resolve("Masaüstü")));
      addQuickDir(quickLabels, quickPaths, "ROOT", Path.of("/"));
      int quickShown = 0;
      for (int i = 0; i < quickPaths.size(); i++) {
         float qw = 88f;
         if (qx + qw > mx + mw - 16f)
            break;
         final int index = i;
         pillButton(vg, "browser:quick:" + quickShown, qx, quickY, qw, 24f, quickLabels.get(i), null,
               false, true, true, () -> {
                  browserScroll = 0f;
                  loadBrowserDir(quickPaths.get(index));
               });
         qx += qw + 6f;
         quickShown++;
      }
      vg.line(mx + 1f, my + 88f, mx + mw - 1f, my + 88f, 1f, a(LINE, 180f));

      float listX = mx + 12f;
      float listY = my + 96f;
      float listW = mw - 24f;
      float listH = Math.max(40f, mh - 96f - 50f);
      float rowH = 28f;
      int rowCount = browserEntries.size() + (browserDir != null && browserDir.getParent() != null ? 1 : 0);
      float contentH = rowCount * rowH;
      browserMaxScroll = Math.max(0f, contentH - listH);
      browserScroll = Math.clamp(browserScroll, 0f, browserMaxScroll);
      final float lx = listX;
      final float ly = listY;
      final float lw = listW;
      final float lh = listH;
      final float scrollOffset = browserScroll;
      vg.scissor(listX, listY, listW, listH, () -> {
         float y = listY - scrollOffset;
         if (browserDir != null && browserDir.getParent() != null) {
            if (y + rowH > listY - 1f && y < listY + listH + 1f)
               renderBrowserRow(vg, lx, y, lw, rowH, null, true, true, "..");
            y += rowH;
         }
         for (Path entry : browserEntries) {
            if (y + rowH > listY - 1f && y < listY + listH + 1f) {
               boolean directory = Files.isDirectory(entry);
               String name = entry.getFileName() == null ? "" : entry.getFileName().toString();
               renderBrowserRow(vg, lx, y, lw, rowH, entry, directory, false, name);
            }
            y += rowH;
         }
         if (browserEntries.isEmpty()) {
            WsaTheme.text(vg, "No files in this folder", lx + lw * 0.5f, ly + lh * 0.5f + 14f,
                  MUTED, 180, 10f, false, Alignment.CENTER_MIDDLE);
         }
      });

      if (browserMaxScroll > 1f) {
         float trackX = lx + lw - 5f;
         float trackY = ly + 2f;
         float trackH = lh - 4f;
         float thumbH = Math.max(26f, trackH * (lh / Math.max(lh, lh + browserMaxScroll)));
         float thumbY = trackY + (browserScroll / browserMaxScroll) * (trackH - thumbH);
         vg.roundedRectangle(trackX, trackY, 4f, trackH, 2f, Theme.outlineVariant(80));
         vg.roundedRectangle(trackX, thumbY, 4f, thumbH, 2f, Theme.muted(185));
      }

      pillButton(vg, "browser:cancel", mx + mw - 108f, my + mh - 40f, 94f, 28f, "CANCEL",
            MaterialIcon.CLOSE, false, true, true, this::closeFileBrowser);
      WsaTheme.text(vg, fitText(vg, "Folders open on click · files import with auto-detect",
                  NVGFonts.INTER.getIdentifier(), 9f, mw - 140f),
            mx + 18f, my + mh - 26f, MUTED, 185, 9f, false, Alignment.LEFT_MIDDLE);
   }

   private void renderBrowserRow(NVGU vg, float x, float y, float w, float h, Path path, boolean directory,
                                 boolean parentRow, String name) {
      boolean hover = inRect(lastMouseX, lastMouseY, x, y, w, h);
      vg.roundedRectangle(x + 2f, y + 2f, w - 4f, h - 4f, 8f, hover ? a(ROW_HOVER, 220f) : a(ROW, 90f));
      if (hover)
         vg.roundedRectangleBorder(x + 2f, y + 2f, w - 4f, h - 4f, 8f, 1f, a(ACCENT, 130f), Border.INSIDE);
      float ix = x + 16f;
      float iy = y + h / 2f;
      if (directory) {
         float fw = 14f;
         float fh = 10f;
         float fy = iy - fh * 0.5f + 1f;
         vg.roundedRectangle(ix - fw * 0.5f, fy, fw, fh, 2f, a(ACCENT, hover ? 220f : 170f));
         vg.roundedRectangle(ix - fw * 0.5f, fy - 3f, 6.5f, 4f, 1.5f, a(ACCENT, hover ? 220f : 170f));
      } else {
         icon(vg, MaterialIcon.FILE_OPEN, ix, iy, 12f, hover ? ACCENT_BRIGHT : MUTED, Alignment.CENTER_MIDDLE);
      }
      String label = directory && !parentRow && !name.endsWith("/") ? name + "/" : name;
      WsaTheme.text(vg, fitTail(vg, label, NVGFonts.INTER.getIdentifier(), 10.5f, w - 84f),
            x + 32f, iy, hover ? TEXT : MUTED, 235, 10.5f, false, Alignment.LEFT_MIDDLE);
      if (!directory && !parentRow && path != null) {
         WsaTheme.text(vg, humanSize(path), x + w - 16f, iy, MUTED, 160, 9f, false,
               Alignment.RIGHT_MIDDLE);
      }
      boolean clickable = parentRow ? (browserDir != null && browserDir.getParent() != null) : path != null;
      if (!clickable)
         return;
      targets.add(new ClickTarget(x, y, w, h, () -> {
         if (parentRow) {
            loadBrowserDir(browserDir.getParent());
         } else if (directory) {
            browserScroll = 0f;
            loadBrowserDir(path);
         } else {
            closeFileBrowser();
            importNotice = "Reading " + name + "...";
            Thread worker = new Thread(() -> importFromFile(path.toFile()), "llwvm-proxy-file-import");
            worker.setDaemon(true);
            worker.start();
         }
      }));
   }

   private void importFromFile(File file) {
      if (file == null)
         return;
      try {
         if (!file.isFile()) {
            importNotice = "File not found · " + file.getName();
            return;
         }
         if (file.length() > 16L * 1024L * 1024L) {
            importNotice = "File too large (max 16 MB)";
            return;
         }
         byte[] bytes = Files.readAllBytes(file.toPath());
         String content = new String(bytes, StandardCharsets.UTF_8);
         if (!content.isEmpty() && content.charAt(0) == '\uFEFF')
            content = content.substring(1);
         String preview = content.length() > 8192 ? content.substring(0, 8192) + "\n…" : content;
         importText = preview;
         importScroll = 0f;
         importNotice = "Reading " + file.getName() + "...";
         importContent(content, "File " + file.getName());
      } catch (Throwable error) {
         importNotice = "File import failed · " + shortError(error);
      }
   }

   private static String shortError(Throwable error) {
      if (error == null)
         return "unknown error";
      String message = error.getMessage();
      return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
   }

   @Override
   public void onFilesDrop(List<Path> paths) {
      if (paths == null || paths.isEmpty())
         return;
      Path path = paths.get(0);
      if (path == null)
         return;
      closeFileBrowser();
      view = View.IMPORT;
      setFocusedField(null);
      importNotice = "Reading " + path.getFileName() + "...";
      Thread worker = new Thread(() -> importFromFile(path.toFile()), "llwvm-proxy-file-import");
      worker.setDaemon(true);
      worker.start();
   }

   private void fetchImport() {
      String url = importUrl.trim();
      if (url.isEmpty()) {
         importNotice = "Enter a subscription URL first";
         return;
      }
      if (!url.startsWith("http://") && !url.startsWith("https://")) {
         importNotice = "URL must start with http:// or https://";
         return;
      }
      fetching = true;
      importNotice = "Fetching subscription...";
      Thread worker = new Thread(() -> {
         try {
            java.net.http.HttpClient client = java.net.http.HttpClient.newBuilder()
                  .followRedirects(java.net.http.HttpClient.Redirect.NORMAL)
                  .connectTimeout(java.time.Duration.ofSeconds(10)).build();
            java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder(java.net.URI.create(url))
                  .timeout(java.time.Duration.ofSeconds(15)).GET().build();
            java.net.http.HttpResponse<String> response = client.send(request,
                  java.net.http.HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
               importNotice = "Fetch failed · HTTP " + response.statusCode();
               return;
            }
            importContent(response.body(), "Subscription");
         } catch (Throwable error) {
            importNotice = "Fetch failed · " + shortError(error);
         } finally {
            fetching = false;
         }
      }, "llwvm-proxy-import");
      worker.setDaemon(true);
      worker.start();
   }

   private void renderHeader(NVGU vg, float x, float y, float w, float h, float alpha, long nowMs) {
      vg.save();
      vg.globalAlpha(alpha, () -> {
         panelBox(vg, x, y, w, h, 200);
         float cy = y + h / 2f;
         LlwvmLogo.wordmark(vg, x + 16f, cy, 14f, Theme.text());
         float titleX = x + 16f + LlwvmLogo.wordmarkWidth(vg, 14f) + 10f;
         WsaTheme.text(vg, "/  PROXY MANAGER", titleX, cy, MUTED, 225, 11f, false, Alignment.LEFT_MIDDLE);
         float titleEnd = titleX + vg.textWidth("/  PROXY MANAGER", NVGFonts.INTER.getIdentifier(), 11f);

         float closeSize = 38f;
         float closeX = x + w - 10f - closeSize;
         float closeY = y + (h - closeSize) / 2f;
         iconButton(vg, "hdr:close", closeX, closeY, closeSize, closeSize, closeSize / 2f,
               MaterialIcon.CLOSE, MUTED, TEXT, true, this::closeScreen);

         float rightEdge = closeX - 10f;
         ProxyEntry selected = LlwvmProxies.selected();
         boolean enabled = LlwvmProxies.isEnabled();
         boolean active = enabled && selected != null;
         String shortLabel = active ? "ACTIVE" : selected != null ? "PAUSED" : "DIRECT";
         String fullLabel = active
               ? shortLabel + "  " + selected.type + "  " + selected.label()
               : selected != null ? shortLabel + "  " + selected.label() : "DIRECT CONNECTION";
         float pillFont = 9.5f;
         float available = rightEdge - titleEnd - 14f;
         String pillText = fullLabel;
         float pillW = 22f + vg.textWidth(pillText, NVGFonts.INTER_SEMIBOLD.getIdentifier(), pillFont) + 12f;
         if (pillW > available) {
            pillText = shortLabel;
            pillW = 22f + vg.textWidth(pillText, NVGFonts.INTER_SEMIBOLD.getIdentifier(), pillFont) + 12f;
         }
         if (available >= pillW) {
            float pillH = 26f;
            float pillX = rightEdge - pillW;
            float pillY = y + (h - pillH) / 2f;
            vg.roundedRectangle(pillX, pillY, pillW, pillH, 13f,
                  active ? Theme.primaryContainer() : Theme.surfaceContainerHighest());
            float dotX = pillX + 14f;
            float dotY = pillY + pillH / 2f;
            if (active) {
               float pulse = (nowMs % 1400L) / 1400f;
               vg.circleBorder(dotX, dotY, 3.4f + pulse * 5f, 1f, a(OK, (1f - pulse) * 95f));
               vg.circle(dotX, dotY, 3.4f, OK);
            } else {
               vg.circle(dotX, dotY, 3.4f, DIM);
            }
            WsaTheme.text(vg, pillText, pillX + 24f, dotY,
                  active ? Theme.onPrimaryContainer() : MUTED, 240, pillFont, true,
                  Alignment.LEFT_MIDDLE);
         }
      });
      vg.restore();
   }

   private void renderProxyList(NVGU vg, float x, float y, float w, float h, float alpha, long nowMs) {
      List<ProxyEntry> entries = filteredProxies();
      boolean enabled = LlwvmProxies.isEnabled();
      String selectedId = LlwvmProxies.activeId();

      vg.save();
      vg.globalAlpha(alpha, () -> {
         panelBox(vg, x, y, w, h, 190);
         int proxyTotal = LlwvmProxies.all().size();
         WsaTheme.label(vg, "PROXIES (" + (entries.size() == proxyTotal ? entries.size()
               : entries.size() + "/" + proxyTotal) + ")", x + 16f, y + 12f, ACCENT, 230);

         float sw = 40f;
         float sh = 22f;
         float sx = x + w - 16f - sw;
         float sy = y + 9f;
         String stateLabel = enabled ? "PROXY ON" : "PROXY OFF";
         Color stateColor = enabled ? ACCENT : MUTED;
         WsaTheme.text(vg, stateLabel, sx - 10f, sy + sh / 2f, stateColor, 225, 9f, true, Alignment.RIGHT_MIDDLE);
         toggleSwitch(vg, "master", sx, sy, enabled, !entries.isEmpty(), () -> LlwvmProxies.setEnabled(!LlwvmProxies.isEnabled()));

         renderProxySearch(vg, x, y + 40f, w);

         float footerH = 48f;
         float listTop = y + 48f + 36f;
         float listHeight = Math.max(40f, h - 48f - 36f - footerH);
         float rowH = 64f;
         float gap = 8f;
         float step = rowH + gap;
         float contentH = entries.isEmpty() ? 0f : entries.size() * step - gap;
         maxScroll = Math.max(0f, contentH - listHeight + 4f);
         scrollTarget = Math.clamp(scrollTarget, 0f, maxScroll);
         scroll = WsaTheme.approach(scroll, scrollTarget, dt, 18f);
         listAreaX = x;
         listAreaY = listTop;
         listAreaW = w;
         listAreaH = listHeight;

         if (entries.isEmpty() && proxySearch.isBlank()) {
            renderEmptyState(vg, x, listTop, w, listHeight, nowMs);
         } else if (entries.isEmpty()) {
            WsaTheme.text(vg, "No matching proxies", x + w / 2f, listTop + listHeight * 0.35f,
                  MUTED, 205, 11f, true, Alignment.CENTER_MIDDLE);
            WsaTheme.text(vg, "Change your search or clear it with ×", x + w / 2f,
                  listTop + listHeight * 0.35f + 20f, MUTED, 190, 9.5f, false, Alignment.CENTER_MIDDLE);
         } else {
            float baseScroll = scroll;
            vg.scissor(x + 1f, listTop, w - 2f, listHeight, () -> {
               float rowY = listTop - baseScroll;
               for (ProxyEntry entry : entries) {
                  if (rowY + rowH > listTop && rowY < listTop + listHeight) {
                     boolean fullyVisible = rowY >= listTop - 0.5f && rowY + rowH <= listTop + listHeight + 0.5f;
                     renderRow(vg, x, rowY, w, rowH, entry, selectedId, enabled, nowMs, fullyVisible);
                  }
                  rowY += step;
               }
            });

            if (maxScroll > 1f) {
               float trackX = x + w - 8f;
               float trackY = listTop + 2f;
               float trackH = listHeight - 4f;
               float thumbH = Math.max(26f, trackH * (listHeight / Math.max(listHeight, contentH)));
               float thumbY = trackY + (scroll / maxScroll) * (trackH - thumbH);
               vg.roundedRectangle(trackX, trackY, 3f, trackH, 1.5f, a(LINE, 150f));
               vg.roundedRectangle(trackX, thumbY, 3f, thumbH, 1.5f, a(ACCENT, 190f));
            }
         }

         float footerY = y + h - footerH;
         vg.line(x + 1f, footerY, x + w - 1f, footerY, 1f, a(LINE, 160f));
         float bw = 78f;
         float bh = 26f;
         float bx = x + w - 16f - bw;
         float by = footerY + (footerH - bh) / 2f;
         float pingX = bx - 6f - bw;
         if (pingX > x + 30f) {
            pillButton(vg, "btn:pingAll", pingX, by, bw, bh, "PING ALL", MaterialIcon.SIGNAL, false,
                  !entries.isEmpty(), true, () -> {
                     saveTarget();
                     ProxyChecker.pingAll(LlwvmProxies.all(), currentTarget());
                  });
         } else {
            pingX = bx;
         }
         String hint = fitText(vg, "Click a row to edit", NVGFonts.INTER.getIdentifier(), 9.5f,
               Math.max(20f, pingX - (x + 16f) - 10f));
         WsaTheme.text(vg, hint, x + 16f, footerY + footerH / 2f, MUTED, 185, 9.5f, false, Alignment.LEFT_MIDDLE);
         pillButton(vg, "btn:testAll", bx, by, bw, bh, "TEST ALL", MaterialIcon.RELOAD, false,
               !entries.isEmpty(), true, () -> {
                  saveTarget();
                  String target = currentTarget();
                  ProxyChecker.checkAll(LlwvmProxies.all(), target);
               });
      });
      vg.restore();
   }

   private List<ProxyEntry> filteredProxies() {
      List<ProxyEntry> found = new ArrayList<>();
      String query = proxySearch.trim().toLowerCase(Locale.ROOT);
      for (ProxyEntry p : LlwvmProxies.all()) {
         if (!query.isEmpty()) {
            String haystack = (p.type + " " + p.host + ":" + p.port + " " + p.label() + " " + p.username
                  + " " + (p.hasAuth() ? "auth lock" : "noauth")).toLowerCase(Locale.ROOT);
            if (!haystack.contains(query))
               continue;
         }
         found.add(p);
      }
      if (proxySortMode == 1) {
         found.sort((a, b) -> Long.compare(latencyOf(a), latencyOf(b)));
      } else if (proxySortMode == 2) {
         found.sort((a, b) -> a.label().compareToIgnoreCase(b.label()));
      }
      return found;
   }

   private static long latencyOf(ProxyEntry p) {
      ProxyChecker.Result res = ProxyChecker.result(p.id);
      if (res == null || res.state != ProxyChecker.State.OK)
         return Long.MAX_VALUE;
      long latency = res.latencyMs;
      return latency < 0 ? Long.MAX_VALUE : latency;
   }

   private void renderProxySearch(NVGU vg, float x, float y, float w) {
      float sortW = 76f;
      float sortGap = 8f;
      float sw = w - 24f - sortW - sortGap;
      float sh = 28f;
      vg.roundedRectangle(x + 12f, y, sw, sh, 14f, Theme.surfaceContainerHighest());
      if (focusedField == Field.SEARCH) {
         vg.roundedRectangleBorder(x + 12f, y, sw, sh, 14f, 1.5f, ACCENT, Border.INSIDE);
      }
      icon(vg, MaterialIcon.SEARCH, x + 12f + 16f, y + sh / 2f, 11f, focusedField == Field.SEARCH ? ACCENT : MUTED,
            Alignment.CENTER_MIDDLE);
      String shown = proxySearch.isEmpty() ? "Search proxies / auth / type" : proxySearch + (focusedField == Field.SEARCH ? "_" : "");
      WsaTheme.text(vg, fitText(vg, shown, NVGFonts.INTER.getIdentifier(), 9.5f, sw - 56f),
            x + 12f + 29f, y + sh / 2f, proxySearch.isEmpty() ? MUTED : TEXT, 220, 9.5f, false,
            Alignment.LEFT_MIDDLE);
      if (!proxySearch.isEmpty()) {
         float cx = x + 12f + sw - 15f;
         WsaTheme.text(vg, "×", cx, y + sh / 2f, MUTED, 210, 14f, false, Alignment.CENTER_MIDDLE);
         targets.add(new ClickTarget(cx - 8f, y + 2f, 22f, sh - 4f, () -> {
            setFieldText(Field.SEARCH, "");
            setFocusedField(null);
         }));
      }
      targets.add(new ClickTarget(x + 12f, y, sw - 16f, sh, () -> setFocusedField(Field.SEARCH)));
      String[] sortLabels = {"List", "Latency", "Host"};
      pillButton(vg, "proxy:sort", x + w - 12f - sortW, y, sortW, sh,
            sortLabels[proxySortMode % sortLabels.length].toUpperCase(Locale.ROOT), null, false, true, true,
            () -> proxySortMode = (proxySortMode + 1) % 3);
   }

   private void renderEmptyState(NVGU vg, float x, float y, float w, float h, long nowMs) {
      float cx = x + w / 2f;
      float cy = y + h / 2f - 10f;
      float bob = (float) Math.sin(nowMs / 650.0) * 3f;
      float pulse = 0.85f + 0.15f * (float) Math.sin(nowMs / 500.0);
      vg.circle(cx, cy + bob, 26f, a(ACCENT, 22f * pulse));
      vg.circleBorder(cx, cy + bob, 26f, 1f, a(ACCENT, 90f));
      icon(vg, MaterialIcon.PUBLIC, cx, cy + bob, 24f, a(ACCENT_BRIGHT, 220f), Alignment.CENTER_MIDDLE);
      WsaTheme.text(vg, "No proxies yet", cx, cy + 46f, TEXT, 220, 12.5f, true, Alignment.CENTER_MIDDLE);
      WsaTheme.text(vg, "Add one on the right to get started", cx, cy + 62f, MUTED, 200, 10f, false,
            Alignment.CENTER_MIDDLE);
   }

   private void renderRow(NVGU vg, float panelX, float rowY, float panelW, float rowH, ProxyEntry p,
                          String selectedId, boolean enabled, long nowMs, boolean interactive) {
      float appear = animFromZero("rowappear:" + p.id, 1f, 12f);
      float rx = panelX + 6f + (1f - appear) * 8f;
      float rw = panelW - 12f;

      boolean active = enabled && p.id.equals(selectedId);
      boolean selected = p.id.equals(editingId);
      boolean hovered = interactive && inRect(lastMouseX, lastMouseY, rx, rowY, rw, rowH);
      float hoverT = animStable("rowhover:" + p.id, hovered ? 1f : 0f, 16f);
      float activeT = animStable("rowactive:" + p.id, active ? 1f : 0f, 14f);
      float selectT = animStable("rowselect:" + p.id, selected ? 1f : 0f, 14f);

      if (interactive) {
         targets.add(new ClickTarget(rx, rowY, rw, rowH, () -> beginEdit(p)));
      }

      vg.save();
      vg.globalAlpha(appear, () -> {
         Color base = mix(Theme.surfaceContainerHigh(), Theme.onSurface(24), hoverT);
         if (selectT > 0.001f)
            base = mix(base, Theme.primaryContainer(), selectT * 0.85f);
         if (activeT > 0.001f)
            base = mix(base, Theme.secondaryContainer(), activeT);
         vg.roundedRectangle(rx, rowY, rw, rowH, 20f, base);

         float leftX = rx + 20f;
         String typeLabel = p.type;
         float typeSize = 8.5f;
         float typeTW = vg.textWidth(typeLabel, NVGFonts.INTER_SEMIBOLD.getIdentifier(), typeSize);
         float pillW = typeTW + 16f;
         float pillH = 16f;
         float pillY = rowY + 10f;
         vg.roundedRectangle(leftX, pillY, pillW, pillH, pillH / 2f, Theme.primaryContainer());
         WsaTheme.text(vg, typeLabel, leftX + pillW / 2f, pillY + pillH / 2f, Theme.onPrimaryContainer(), 245,
               typeSize, true, Alignment.CENTER_MIDDLE);
         if (p.hasAuth()) {
            float lockX = leftX + pillW + 8f;
            icon(vg, MaterialIcon.LOCK, lockX, pillY + pillH / 2f, 10f, MUTED, Alignment.LEFT_MIDDLE);
            WsaTheme.text(vg, "AUTH", lockX + 13f, pillY + pillH / 2f, MUTED, 200, 8f, true,
                  Alignment.LEFT_MIDDLE);
         }

         float maxHostW = Math.max(60f, rx + rw - 14f - leftX);
         String hostText = fitText(vg, p.label(), NVGFonts.INTER_SEMIBOLD.getIdentifier(), 12.5f, maxHostW);
         WsaTheme.text(vg, hostText, leftX, rowY + 39f, TEXT, 245, 12.5f, true, Alignment.LEFT_MIDDLE);

         ProxyChecker.Result res = ProxyChecker.result(p.id);
         float statusY = rowY + 54f;
         Color statusColor;
         String statusText;
         boolean checking = res.state == ProxyChecker.State.CHECKING;
         if (checking) {
            spinner(vg, leftX + 5f, statusY, 4f, ACCENT_BRIGHT, nowMs);
            statusText = "Checking" + ".".repeat(1 + (int) ((nowMs / 300) % 3));
            statusColor = ACCENT_BRIGHT;
         } else if (res.state == ProxyChecker.State.OK) {
            vg.circle(leftX + 3f, statusY, 2.2f, OK);
            ProxyChecker.PingResult ping = ProxyChecker.pingResult(p.id);
            statusText = "Online · " + res.latencyMs + " ms";
            if (ping.state == ProxyChecker.State.OK) {
               statusText += " · " + ping.players + "/" + ping.maxPlayers
                     + (ping.version.isEmpty() ? "" : " · " + ping.version);
            } else if (ping.state == ProxyChecker.State.CHECKING) {
               statusText += " · pinging";
            }
            statusColor = OK;
         } else if (res.state == ProxyChecker.State.FAIL) {
            vg.circle(leftX + 3f, statusY, 2.2f, DANGER);
            statusText = "Failed · " + (res.message == null ? "error" : res.message);
            statusColor = DANGER;
         } else {
            vg.circle(leftX + 3f, statusY, 2.2f, DIM);
            statusText = "Not tested";
            statusColor = MUTED;
         }
         String statusFit = fitText(vg, statusText, NVGFonts.INTER.getIdentifier(), 9.8f,
               Math.max(60f, rx + rw - 14f - leftX - (checking ? 14f : 11f)));
         WsaTheme.text(vg, statusFit, leftX + (checking ? 14f : 11f), statusY, statusColor, 235, 9.8f, false,
               Alignment.LEFT_MIDDLE);

         float topCy = rowY + 19f;
         float toggleW = 36f;
         float toggleH = 18f;
         float toggleX = rx + rw - 14f - toggleW;
         float toggleY = topCy - toggleH / 2f;
         toggleSwitch(vg, "route:" + p.id, toggleX, toggleY, active, interactive, () -> LlwvmProxies.toggleActive(p.id));

         float delSize = 20f;
         float delX = toggleX - 8f - delSize;
         float delY = topCy - delSize / 2f;
         iconButton(vg, "del:" + p.id, delX, delY, delSize, delSize, 10f, MaterialIcon.DELETE,
               MUTED, DANGER, interactive, () -> {
                  if (editingId != null && editingId.equals(p.id))
                     clearForm();
                  LlwvmProxies.remove(p.id);
               });

         float testW = 48f;
         float testH = 20f;
         float testX = delX - 6f - testW;
         float testY = topCy - testH / 2f;
         pillButton(vg, "test:" + p.id, testX, testY, testW, testH, "TEST", MaterialIcon.RELOAD,
               false, !checking, interactive, () -> {
                  saveTarget();
                  ProxyChecker.check(p, currentTarget());
               });
      });
      vg.restore();
   }

   private void renderEditor(NVGU vg, float x, float y, float w, float h, float alpha, long nowMs) {
      boolean compact = h < 350f;
      boolean showInfo = h >= 392f;
      float px = x + 14f;
      float pw = w - 28f;
      float gap = compact ? 6f : 8f;
      float fieldH = compact ? 28f : 30f;

      vg.save();
      vg.globalAlpha(alpha, () -> {
         panelBox(vg, x, y, w, h, 190);
         boolean editing = editingId != null;
         WsaTheme.label(vg, editing ? "EDIT PROXY" : "ADD PROXY", x + 16f, y + 12f, ACCENT, 230);
         if (editing) {
            String editLabel = "editing " + editingLabel();
            editLabel = fitText(vg, editLabel, NVGFonts.INTER.getIdentifier(), 9f, Math.max(60f, w - 150f));
            WsaTheme.text(vg, editLabel, x + w - 16f, y + 21f, MUTED, 205, 9f, false, Alignment.RIGHT_MIDDLE);
         }
         vg.line(x + 1f, y + 38f, x + w - 1f, y + 38f, 1f, a(LINE, 185f));

         float cy = y + 46f;
         float segH = compact ? 26f : 28f;
         renderTypeSegments(vg, px, cy, pw, segH);
         cy += segH + gap + 2f;

         renderInputField(vg, Field.HOST, px, cy, pw, fieldH, "host:port:user:pass  ·  127.0.0.1:1080",
               MaterialIcon.PUBLIC, false, nowMs);
         cy += fieldH + gap;

         boolean sideBySide = pw >= 280f;
         if (sideBySide) {
            float half = (pw - gap) / 2f;
            renderInputField(vg, Field.USER, px, cy, half, fieldH, "Username", MaterialIcon.PERSON, false, nowMs);
            renderInputField(vg, Field.PASS, px + half + gap, cy, half, fieldH, "Password",
                  MaterialIcon.LOCK, true, nowMs);
            cy += fieldH + gap + 2f;
         } else {
            renderInputField(vg, Field.USER, px, cy, pw, fieldH, "Username", MaterialIcon.PERSON, false, nowMs);
            cy += fieldH + gap;
            renderInputField(vg, Field.PASS, px, cy, pw, fieldH, "Password", MaterialIcon.LOCK, true, nowMs);
            cy += fieldH + gap + 2f;
         }

         float btnH = compact ? 28f : 30f;
         if (!editing) {
            pillButton(vg, "btn:add", px, cy, pw, btnH, "ADD PROXY", MaterialIcon.ADD, true, true, true, this::submitForm);
         } else {
            float half = (pw - gap) / 2f;
            pillButton(vg, "btn:save", px, cy, half, btnH, "SAVE", MaterialIcon.DONE, true, true, true, this::submitForm);
            pillButton(vg, "btn:cancelEdit", px + half + gap, cy, half, btnH, "CANCEL", null, false, true, true,
                  this::clearForm);
         }

         float errorY = cy + btnH + (compact ? 9f : 11f);
         if (!formError.isEmpty()) {
            String trimmed = fitText(vg, formError, NVGFonts.INTER.getIdentifier(), 9.5f, pw);
            WsaTheme.text(vg, trimmed, px + 2f, errorY, DANGER, 240, 9.5f, false, Alignment.LEFT_MIDDLE);
         }
         cy += btnH + (compact ? 20f : 24f);

         vg.line(px, cy, px + pw, cy, 1f, a(LINE, 160f));
         cy += compact ? 10f : 12f;

         WsaTheme.label(vg, "TEST TARGET", px + 2f, cy, MUTED, 220);
         cy += 14f;
         renderInputField(vg, Field.TARGET, px, cy, pw, fieldH, LlwvmProxies.DEFAULT_TEST_TARGET,
               MaterialIcon.SIGNAL, false, nowMs);
         cy += fieldH + 5f;
         if (!compact) {
            WsaTheme.text(vg, "TCP tunnel check through the proxy to host:port", px + 2f, cy + 1f,
                  MUTED, 170, 9f, false, Alignment.LEFT_TOP);
            cy += 16f;
         }

         if (showInfo && cy < y + h - 86f) {
            float infoH = 68f;
            renderRouteInfo(vg, px, y + h - 14f - infoH, pw, infoH, nowMs);
         }
      });
      vg.restore();
   }

   private void renderTypeSegments(NVGU vg, float x, float y, float w, float h) {
      int targetIndex = 0;
      for (int i = 0; i < TYPES.length; i++)
         if (TYPES[i].equals(formType))
            targetIndex = i;

      float segW = w / TYPES.length;
      float pos = animStable("seg:idx", targetIndex, 14f);
      vg.roundedRectangle(x, y, w, h, h / 2f, Theme.surfaceContainerHighest());

      float inset = 3f;
      float hiW = segW - inset * 2f;
      float hiX = x + inset + segW * pos;
      float hiH = h - inset * 2f;
      vg.roundedRectangle(hiX, y + inset, hiW, hiH, hiH / 2f, Theme.secondaryContainer());

      for (int i = 0; i < TYPES.length; i++) {
         float sx = x + i * segW;
         float selT = Math.max(0f, 1f - Math.abs(pos - i));
         boolean hover = inRect(lastMouseX, lastMouseY, sx, y, segW, h);
         float hv = animStable("seg:hover:" + i, hover ? 1f : 0f, 16f);
         Color textColor = mix(MUTED, TEXT, Math.max(selT, hv * 0.55f));
         WsaTheme.text(vg, TYPES[i], sx + segW / 2f, y + h / 2f, textColor, 240, 9.5f, true,
               Alignment.CENTER_MIDDLE);
         final String type = TYPES[i];
         targets.add(new ClickTarget(sx, y, segW, h, () -> setFormType(type)));
      }
   }

   private void renderInputField(NVGU vg, Field field, float x, float y, float w, float h,
                                 String placeholder, String iconGlyph, boolean password, long nowMs) {
      boolean focused = focusedField == field;
      boolean hovered = inRect(lastMouseX, lastMouseY, x, y, w, h);
      float hoverT = animStable("field:hover:" + field.name(), hovered ? 1f : 0f, 16f);
      float focusT = animStable("field:focus:" + field.name(), focused ? 1f : 0f, 15f);

      vg.roundedRectangle(x, y, w, h, 12f, Theme.surfaceContainerHighest());
      Color border = mix(a(Theme.outlineVariant(), 220f), Theme.outline(), hoverT);
      border = mix(border, ACCENT, focusT);
      vg.roundedRectangleBorder(x, y, w, h, 12f, 1f + focusT, border, Border.INSIDE);

      float cy = y + h / 2f;
      float iconX = x + 11f;
      icon(vg, iconGlyph, iconX, cy, 11f, mix(MUTED, ACCENT_BRIGHT, focusT), Alignment.LEFT_MIDDLE);

      String raw = fieldText(field);
      String shown;
      Color textColor;
      boolean caret = focused && ((nowMs / 530L) % 2L == 0L);
      if (raw.isEmpty()) {
         shown = (focused && caret ? "|" : "") + placeholder;
         textColor = a(MUTED, 170f);
      } else if (password) {
         int len = Math.min(raw.length(), 32);
         StringBuilder builder = new StringBuilder(len);
         for (int i = 0; i < len; i++)
            builder.append('•');
         shown = builder.toString();
         if (focused)
            shown = shown + (caret ? "|" : " ");
         textColor = TEXT;
      } else {
         shown = raw + (focused ? (caret ? "|" : " ") : "");
         textColor = TEXT;
      }
      String fitted = fitTail(vg, shown, NVGFonts.INTER.getIdentifier(), 11.5f, Math.max(20f, w - 40f));
      WsaTheme.text(vg, fitted, x + 30f, cy, textColor, 240, 11.5f, false, Alignment.LEFT_MIDDLE);
      targets.add(new ClickTarget(x, y, w, h, () -> setFocusedField(field)));
   }

   private void renderRouteInfo(NVGU vg, float x, float y, float w, float h, long nowMs) {
      vg.roundedRectangle(x, y, w, h, 16f, Theme.surfaceContainerHighest());
      WsaTheme.label(vg, "ACTIVE ROUTE", x + 12f, y + 10f, MUTED, 210);

      ProxyEntry selected = LlwvmProxies.selected();
      boolean active = LlwvmProxies.isEnabled() && selected != null;
      float lineY = y + 31f;
      if (active) {
         float pulse = 0.75f + 0.25f * (float) Math.sin(nowMs / 380.0);
         vg.circle(x + 16f, lineY, 3.2f, a(OK, 255f * pulse));
         String line = selected.type + " · " + selected.label();
         line = fitText(vg, line, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 11.5f, w - 42f);
         WsaTheme.text(vg, line, x + 26f, lineY, TEXT, 240, 11.5f, true, Alignment.LEFT_MIDDLE);
         WsaTheme.text(vg, "Game traffic and server pings use this proxy", x + 12f, y + 50f, MUTED, 190, 9f,
               false, Alignment.LEFT_MIDDLE);
      } else if (selected != null) {
         vg.circle(x + 16f, lineY, 3.2f, DIM);
         WsaTheme.text(vg, fitText(vg, "Paused · " + selected.label(), NVGFonts.INTER_SEMIBOLD.getIdentifier(),
               11.5f, w - 42f), x + 26f, lineY, MUTED, 235, 11.5f, true, Alignment.LEFT_MIDDLE);
         WsaTheme.text(vg, "Switch the proxy on to route traffic", x + 12f, y + 50f, MUTED, 190, 9f, false,
               Alignment.LEFT_MIDDLE);
      } else {
         vg.circle(x + 16f, lineY, 3.2f, DIM);
         WsaTheme.text(vg, "Direct connection", x + 26f, lineY, MUTED, 235, 11.5f, true, Alignment.LEFT_MIDDLE);
         WsaTheme.text(vg, "Traffic leaves without a proxy", x + 12f, y + 50f, MUTED, 190, 9f, false,
               Alignment.LEFT_MIDDLE);
      }
   }

   // ------------------------------------------------------------------ controls

   private void pillButton(NVGU vg, String key, float x, float y, float w, float h,
                           String label, String iconGlyph, boolean primary,
                           boolean enabled, boolean interactive, Runnable action) {
      boolean hovered = enabled && interactive && inRect(lastMouseX, lastMouseY, x, y, w, h);
      float hv = animStable(key + ":h", hovered ? 1f : 0f, 16f);
      Color bg;
      Color fg;
      if (primary) {
         bg = !enabled ? Theme.surfaceContainerHighest()
               : mix(Theme.primary(), Theme.onPrimary(), 0.10f * hv);
         fg = enabled ? Theme.onPrimary() : Theme.onSurfaceVariant();
         vg.roundedRectangle(x, y, w, h, h / 2f, bg);
      } else {
         bg = mix(Theme.onSurface(0), Theme.primary(18), hv);
         fg = enabled ? mix(Theme.primary(), TEXT, hv * 0.4f) : Theme.onSurfaceVariant();
         if (bg.getAlpha() > 0)
            vg.roundedRectangle(x, y, w, h, h / 2f, bg);
         vg.roundedRectangleBorder(x, y, w, h, h / 2f, 1f,
               enabled ? Theme.outline() : Theme.outlineVariant(150), Border.INSIDE);
      }

      float fontSize = h <= 22f ? 8.5f : (h <= 26f ? 9.5f : 10.5f);
      String font = NVGFonts.INTER_SEMIBOLD.getIdentifier();
      float textW = vg.textWidth(label, font, fontSize);
      float iconSize = fontSize + 1.5f;
      float iconW = iconGlyph == null ? 0f : vg.textWidth(iconGlyph, NVGFonts.ICON.getIdentifier(), iconSize);
      float total = textW + (iconGlyph == null ? 0f : iconW + 4f);
      float startX = x + (w - total) / 2f;
      float cy = y + h / 2f;
      if (iconGlyph != null) {
         icon(vg, iconGlyph, startX, cy, iconSize, fg, Alignment.LEFT_MIDDLE);
         startX += iconW + 4f;
      }
      vg.text(label, startX, cy, fg, font, fontSize, Alignment.LEFT_MIDDLE);
      if (enabled && interactive)
         targets.add(new ClickTarget(x, y, w, h, action));
   }

   private void toggleSwitch(NVGU vg, String key, float x, float y, boolean on, boolean interactive, Runnable action) {
      float w = 40f;
      float h = 22f;
      float t = animStable(key + ":t", on ? 1f : 0f, 16f);
      GuiKit.pillTrack(vg, x, y, w, h, t, 255);
      if (interactive)
         targets.add(new ClickTarget(x - 3f, y - 3f, w + 6f, h + 6f, action));
   }

   private void iconButton(NVGU vg, String key, float x, float y, float w, float h, float radius, String glyph,
                           Color idleFg, Color hoverFg, boolean interactive, Runnable action) {
      boolean hovered = interactive && inRect(lastMouseX, lastMouseY, x, y, w, h);
      float hv = animStable(key + ":h", hovered ? 1f : 0f, 16f);
      if (hv > 0.001f)
         vg.roundedRectangle(x, y, w, h, radius, a(hoverFg, 28f * hv));
      icon(vg, glyph, x + w / 2f, y + h / 2f, Math.min(w, h) * 0.56f, mix(idleFg, hoverFg, hv),
            Alignment.CENTER_MIDDLE);
      if (interactive)
         targets.add(new ClickTarget(x, y, w, h, action));
   }

   private void spinner(NVGU vg, float cx, float cy, float radius, Color color, long nowMs) {
      int dots = 6;
      double phase = (nowMs % 900L) / 900.0 * Math.PI * 2.0;
      for (int i = 0; i < dots; i++) {
         double angle = phase + i * (Math.PI * 2.0 / dots);
         float px = cx + (float) Math.cos(angle) * radius;
         float py = cy + (float) Math.sin(angle) * radius;
         float fade = (i + 1) / (float) dots;
         vg.circle(px, py, 1.5f, a(color, 40f + 200f * fade));
      }
   }

   private void panelBox(NVGU vg, float x, float y, float w, float h, float alpha) {
      if (WsaTheme.effectsEnabled()) {
         vg.beginEffectBatch();
         WsaTheme.renderPanelEffects(vg, x, y, w, h, 24f, 1f);
         vg.flushEffectBatch();
         vg.roundedRectangle(x, y, w, h, 24f, a(PANEL, Math.round(Math.min(235f, alpha) * 0.42f)));
      } else {
         vg.roundedRectangle(x, y, w, h, 24f, a(PANEL, 255f));
      }
   }

   // ------------------------------------------------------------------ actions

   private void setFocusedField(Field field) {
      if (focusedField == field)
         return;
      if (focusedField == Field.TARGET)
         saveTarget();
      focusedField = field;
      if (minecraft != null)
         minecraft.onTextInputFocusChange(this, field != null);
   }

   private void closeScreen() {
      saveTarget();
      setFocusedField(null);
      LlwvmClient.clientGuiClose(this);
   }

   private void saveTarget() {
      if (targetInput == null)
         return;
      String value = targetInput.trim();
      if (!value.isEmpty())
         LlwvmProxies.setTestTarget(value);
   }

   private String currentTarget() {
      String value = targetInput == null ? "" : targetInput.trim();
      return value.isEmpty() ? LlwvmProxies.DEFAULT_TEST_TARGET : value;
   }

   private void setFormType(String type) {
      String normalized = ProxyEntry.normalizeType(type);
      if (!normalized.equals(formType)) {
         formType = normalized;
         formError = "";
      }
   }

   private void clearError() {
      if (!formError.isEmpty())
         formError = "";
   }

   private void beginEdit(ProxyEntry entry) {
      setFocusedField(null);
      editingId = entry.id;
      formType = entry.type;
      hostInput = entry.label();
      userInput = entry.username == null ? "" : entry.username;
      passInput = entry.password == null ? "" : entry.password;
      formError = "";
   }

   private void clearForm() {
      editingId = null;
      hostInput = "";
      userInput = "";
      passInput = "";
      formError = "";
      setFocusedField(null);
   }

   private String editingLabel() {
      if (editingId == null)
         return "";
      for (ProxyEntry entry : LlwvmProxies.all())
         if (entry.id.equals(editingId))
            return entry.label();
      return "";
   }

   private void submitForm() {
      if (focusedField == Field.TARGET)
         saveTarget();
      String raw = hostInput.trim();
      if (raw.isEmpty()) {
         formError = "Enter host:port (or paste a proxy URL)";
         return;
      }

      ParsedProxy parsed = parseProxy(raw, formType, userInput, passInput);
      if (parsed.error != null) {
         formError = parsed.error;
         return;
      }

      if (editingId == null) {
         LlwvmProxies.add(new ProxyEntry(parsed.type, parsed.host, parsed.port, parsed.username, parsed.password));
      } else {
         ProxyEntry updated = new ProxyEntry(parsed.type, parsed.host, parsed.port, parsed.username, parsed.password);
         updated.id = editingId;
         LlwvmProxies.update(updated);
         ProxyChecker.clear(editingId);
      }
      clearForm();
   }

   private static ParsedProxy parseProxy(String rawInput, String fallbackType, String fallbackUser,
                                         String fallbackPass) {
      String raw = rawInput == null ? "" : rawInput.trim();
      if (raw.startsWith("\uFEFF"))
         raw = raw.substring(1).trim();
      String type = ProxyEntry.normalizeType(fallbackType);
      boolean explicitType = false;
      String user = fallbackUser == null ? "" : fallbackUser;
      String pass = fallbackPass == null ? "" : fallbackPass;
      String hostPort = raw;
      if (raw.isEmpty())
         return ParsedProxy.fail("Enter host:port");

      if (raw.contains("://")) {
         String scheme = raw.substring(0, raw.indexOf("://"));
         if (isKnownType(scheme))
            explicitType = true;
         type = ProxyEntry.normalizeType(scheme);
         String rest = raw.substring(raw.indexOf("://") + 3);
         int slash = rest.indexOf('/');
         if (slash >= 0)
            rest = rest.substring(0, slash);
         int at = rest.lastIndexOf('@');
         if (at >= 0) {
            String info = rest.substring(0, at);
            hostPort = rest.substring(at + 1);
            int colon = info.indexOf(':');
            if (colon >= 0) {
               user = decode(info.substring(0, colon));
               pass = decode(info.substring(colon + 1));
            } else {
               user = decode(info);
               pass = "";
            }
         } else {
            hostPort = rest;
         }
      } else {
         String[] ws = raw.split("\\s+");
         if (ws.length >= 2 && isKnownType(ws[0])) {
            type = ProxyEntry.normalizeType(ws[0]);
            explicitType = true;
            raw = raw.substring(raw.indexOf(ws[0]) + ws[0].length()).trim();
         } else if (ws.length >= 2 && isKnownType(ws[ws.length - 1])) {
            type = ProxyEntry.normalizeType(ws[ws.length - 1]);
            explicitType = true;
            int idx = raw.lastIndexOf(ws[ws.length - 1]);
            raw = raw.substring(0, idx).trim();
         }

         if (raw.contains("@")) {
            int at = raw.lastIndexOf('@');
            String info = raw.substring(0, at);
            hostPort = raw.substring(at + 1);
            int colon = info.indexOf(':');
            if (colon >= 0) {
               user = info.substring(0, colon);
               pass = info.substring(colon + 1);
            } else {
               user = info;
            }
         } else {
            boolean altSep = raw.indexOf(';') >= 0 || raw.indexOf(',') >= 0
                  || raw.indexOf('|') >= 0 || raw.indexOf('\t') >= 0;
            String normalized = raw;
            if (altSep) {
               normalized = raw.replace(';', ':').replace(',', ':')
                     .replace('|', ':').replace('\t', ':');
            } else if (raw.indexOf(':') < 0 && raw.indexOf(' ') >= 0) {
               normalized = raw.replaceAll("\\s+", ":");
            }
            if (!normalized.startsWith("[") && !normalized.isEmpty()) {
               int first = normalized.indexOf(':');
               if (first > 0 && isKnownType(normalized.substring(0, first))) {
                  type = ProxyEntry.normalizeType(normalized.substring(0, first));
                  explicitType = true;
                  normalized = normalized.substring(first + 1);
               } else {
                  int last = normalized.lastIndexOf(':');
                  if (last > 0 && last < normalized.length() - 1
                        && isKnownType(normalized.substring(last + 1))) {
                     int sepCount = 0;
                     for (int i = 0; i < normalized.length(); i++)
                        if (normalized.charAt(i) == ':')
                           sepCount++;
                     if (sepCount >= 4) {
                        type = ProxyEntry.normalizeType(normalized.substring(last + 1));
                        explicitType = true;
                        normalized = normalized.substring(0, last);
                     }
                  }
               }
            }
            String[] parts = normalized.split(":", 4);
            if (parts.length == 4 && !parts[0].isBlank() && parsePort(parts[1]) > 0) {
               hostPort = parts[0].trim() + ":" + parts[1].trim();
               user = parts[2];
               pass = parts[3];
            } else if (parts.length == 3 && !parts[0].isBlank() && parsePort(parts[1]) > 0) {
               hostPort = parts[0].trim() + ":" + parts[1].trim();
               user = parts[2];
               pass = "";
            }
         }
      }

      hostPort = hostPort.trim();
      int query = hostPort.indexOf('?');
      if (query >= 0)
         hostPort = hostPort.substring(0, query);
      int slash = hostPort.indexOf('/');
      if (slash >= 0)
         hostPort = hostPort.substring(0, slash);
      if (hostPort.isEmpty())
         return ParsedProxy.fail("Enter host:port");

      String host;
      int port;
      if (hostPort.startsWith("[")) {
         int end = hostPort.indexOf(']');
         if (end < 0)
            return ParsedProxy.fail("Invalid IPv6 host");
         host = hostPort.substring(1, end).trim();
         String rest = hostPort.substring(end + 1).trim();
         if (!rest.startsWith(":"))
            return ParsedProxy.fail("Missing port");
         port = parsePort(rest.substring(1));
         if (port < 0)
            return ParsedProxy.fail("Port must be 1-65535");
      } else {
         int colon = hostPort.lastIndexOf(':');
         if (colon < 0)
            return ParsedProxy.fail("Missing port (host:port)");
         host = hostPort.substring(0, colon).trim();
         port = parsePort(hostPort.substring(colon + 1));
         if (port < 0)
            return ParsedProxy.fail("Port must be 1-65535");
      }

      if (host.isEmpty() || host.chars().anyMatch(Character::isWhitespace))
         return ParsedProxy.fail("Invalid host");
      if (port < 1 || port > 65535)
         return ParsedProxy.fail("Port must be 1-65535");
      return new ParsedProxy(type, host, port, user, pass, explicitType, null);
   }

   private static boolean looksStructuredProxy(String clip) {
      if (clip == null)
         return false;
      String value = clip.trim();
      if (value.contains("://") || value.contains("@"))
         return true;
      if (value.indexOf(',') >= 0 || value.indexOf(';') >= 0
            || value.indexOf('\t') >= 0 || value.indexOf('|') >= 0)
         return true;
      String[] ws = value.split("\\s+");
      if (ws.length >= 2 && isKnownType(ws[0]))
         return true;
      int colons = 0;
      for (int i = 0; i < value.length(); i++)
         if (value.charAt(i) == ':')
            colons++;
      return colons >= 2;
   }

   private static boolean isKnownType(String token) {
      if (token == null)
         return false;
      String value = token.trim().toLowerCase(Locale.ROOT);
      return switch (value) {
         case "socks", "socks5", "socks5h", "socks4", "socks4a", "http", "https", "connect" -> true;
         default -> false;
      };
   }

   private static int parsePort(String raw) {
      try {
         int value = Integer.parseInt(raw.trim());
         return value >= 1 && value <= 65535 ? value : -1;
      } catch (NumberFormatException error) {
         return -1;
      }
   }

   private static String decode(String value) {
      try {
         return URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8);
      } catch (Exception error) {
         return value;
      }
   }

   private static String formatHostPort(String host, int port) {
      String value = host == null ? "" : host;
      if (value.contains(":") && !value.startsWith("["))
         value = "[" + value + "]";
      return value + ":" + port;
   }

   // ------------------------------------------------------------------ input

   private String fieldText(Field field) {
      return switch (field) {
         case HOST -> hostInput;
         case USER -> userInput;
         case PASS -> passInput;
         case TARGET -> targetInput == null ? "" : targetInput;
         case RULE_PATTERN -> rulePattern;
         case IMPORT_TEXT -> importText;
         case IMPORT_URL -> importUrl;
         case SEARCH -> proxySearch;
      };
   }

   private void setFieldText(Field field, String value) {
      switch (field) {
         case HOST -> hostInput = value;
         case USER -> userInput = value;
         case PASS -> passInput = value;
         case TARGET -> targetInput = value;
         case RULE_PATTERN -> rulePattern = value;
         case IMPORT_TEXT -> importText = value;
         case IMPORT_URL -> importUrl = value;
         case SEARCH -> proxySearch = value;
      }
   }

   private void pasteIntoField() {
      if (focusedField == null || minecraft == null)
         return;
      String clip = minecraft.keyboardHandler.getClipboard();
      if (clip == null)
         return;
      clip = clip.replaceAll("[\\r\\n]+", " ").trim();
      if (clip.isEmpty())
         return;

      if (focusedField == Field.IMPORT_TEXT) {
         String raw = minecraft.keyboardHandler.getClipboard();
         if (raw == null) return;
         raw = raw.replace("\r\n", "\n").replace('\r', '\n');
         String merged = importText.isEmpty() ? raw : importText + "\n" + raw;
         if (merged.length() > 16384) merged = merged.substring(0, 16384);
         importText = merged.trim();
         importScroll = 0f;
         importNotice = "";
         return;
      }
      if (focusedField == Field.IMPORT_URL) {
         clip = clip.replaceAll("\\s+", "");
      }
      if (focusedField == Field.HOST && looksStructuredProxy(clip)) {
         ParsedProxy parsed = parseProxy(clip, formType, userInput, passInput);
         if (parsed.error == null) {
            formType = parsed.type;
            hostInput = formatHostPort(parsed.host, parsed.port);
            userInput = parsed.username;
            passInput = parsed.password;
            formError = "";
            return;
         }
      }

      String allowed = clip;
      if (focusedField == Field.HOST || focusedField == Field.TARGET || focusedField == Field.IMPORT_URL)
         allowed = allowed.replaceAll("\\s+", "");
      if (allowed.isEmpty())
         return;
      String current = fieldText(focusedField);
      int limit = focusedField == Field.HOST || focusedField == Field.IMPORT_URL ? 512 : 192;
      String merged = current + allowed;
      if (merged.length() > limit)
         merged = merged.substring(0, limit);
      setFieldText(focusedField, merged);
      clearError();
   }

   @Override
   public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
      float mx = NanoVGManager.toScaledMouseX(event.x());
      float my = NanoVGManager.toScaledMouseY(event.y());
      lastMouseX = mx;
      lastMouseY = my;
      if (!event.isLeftMouse()) {
         if (!fileBrowserOpen)
            setFocusedField(null);
         return true;
      }
      if (fileBrowserOpen) {
         int start = Math.max(0, browserTargetStart);
         for (int i = targets.size() - 1; i >= start; i--) {
            ClickTarget target = targets.get(i);
            if (inRect(mx, my, target.x(), target.y(), target.w(), target.h())) {
               if (target.action() != null)
                  target.action().run();
               return true;
            }
         }
         return true;
      }
      for (int i = targets.size() - 1; i >= 0; i--) {
         ClickTarget target = targets.get(i);
         if (inRect(mx, my, target.x(), target.y(), target.w(), target.h())) {
            if (target.action() != null)
               target.action().run();
            return true;
         }
      }
      setFocusedField(null);
      return true;
   }

   @Override
   public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
      float mx = NanoVGManager.toScaledMouseX(mouseX);
      float my = NanoVGManager.toScaledMouseY(mouseY);
      if (fileBrowserOpen) {
         browserScroll = Math.clamp(browserScroll - (float) verticalAmount * 30f, 0f, browserMaxScroll);
         return true;
      }
      if (view == View.IMPORT) {
         importScroll = Math.max(0f, importScroll - (float) verticalAmount * 24f);
         return true;
      }
      if (mx >= listAreaX && mx <= listAreaX + listAreaW && my >= listAreaY && my <= listAreaY + listAreaH) {
         scrollTarget = Math.clamp(scrollTarget - (float) verticalAmount * 52f, 0f, maxScroll);
         return true;
      }
      return false;
   }

   @Override
   public boolean keyPressed(KeyEvent event) {
      if (fileBrowserOpen) {
         if (event.key() == InputConstants.KEY_ESCAPE)
            closeFileBrowser();
         return true;
      }
      if (event.key() == InputConstants.KEY_ESCAPE) {
         if (focusedField != null) {
            setFocusedField(null);
            return true;
         }
         closeScreen();
         return true;
      }
      if (focusedField == null)
         return false;

      if (event.key() == InputConstants.KEY_BACKSPACE) {
         String text = fieldText(focusedField);
         if (!text.isEmpty()) {
            setFieldText(focusedField, text.substring(0, text.length() - 1));
            clearError();
         }
         return true;
      }
      if (event.key() == InputConstants.KEY_RETURN
            && (focusedField == Field.IMPORT_TEXT || focusedField == Field.RULE_PATTERN || focusedField == Field.IMPORT_URL)) {
         if (focusedField == Field.IMPORT_TEXT) {
            if (importText.length() < 16384) importText += "\n";
            return true;
         }
         setFocusedField(null);
         return true;
      }
      if (event.key() == InputConstants.KEY_TAB) {
         if (focusedField == Field.IMPORT_TEXT || focusedField == Field.IMPORT_URL || focusedField == Field.RULE_PATTERN) {
            setFocusedField(null);
            return true;
         }
         Field[] order = {Field.HOST, Field.USER, Field.PASS, Field.TARGET};
         int index = 0;
         for (int i = 0; i < order.length; i++)
            if (order[i] == focusedField)
               index = i;
         int direction = (event.modifiers() & InputConstants.MOD_SHIFT) != 0 ? -1 : 1;
         setFocusedField(order[(index + direction + order.length) % order.length]);
         return true;
      }
      if (event.key() == InputConstants.KEY_RETURN) {
         if (focusedField == Field.TARGET) {
            saveTarget();
            setFocusedField(null);
         } else {
            submitForm();
         }
         return true;
      }
      if (event.key() == InputConstants.KEY_V && (event.modifiers() & InputConstants.MOD_CONTROL) != 0) {
         pasteIntoField();
         return true;
      }
      return true;
   }

   @Override
   public boolean charTyped(CharacterEvent event) {
      if (focusedField == null)
         return false;
      int codepoint = event.codepoint();
      if (codepoint < 32 || codepoint == 127)
         return false;
      if ((focusedField == Field.HOST || focusedField == Field.TARGET || focusedField == Field.IMPORT_URL)
            && Character.isWhitespace(codepoint))
         return false;
      if (focusedField == Field.RULE_PATTERN && Character.isWhitespace(codepoint))
         return false;
      String text = fieldText(focusedField);
      int limit = switch (focusedField) {
         case HOST -> 192;
         case IMPORT_TEXT -> 16384;
         case IMPORT_URL -> 512;
         default -> 192;
      };
      if (text.length() >= limit)
         return false;
      setFieldText(focusedField, text + new String(Character.toChars(codepoint)));
      clearError();
      return true;
   }

   // ------------------------------------------------------------------ helpers

   private float animStable(String key, float target, float speed) {
      float previous = anims.getOrDefault(key, target);
      float value = WsaTheme.approach(previous, target, dt, speed);
      anims.put(key, value);
      return value;
   }

   private float animFromZero(String key, float target, float speed) {
      float previous = anims.getOrDefault(key, 0f);
      float value = WsaTheme.approach(previous, target, dt, speed);
      anims.put(key, value);
      return value;
   }

   private static boolean inRect(float mx, float my, float x, float y, float w, float h) {
      return mx >= x && mx <= x + w && my >= y && my <= y + h;
   }

   private static Color a(Color color, float alpha) {
      return new Color(color.getRed(), color.getGreen(), color.getBlue(),
            (int) Math.clamp(alpha, 0f, 255f));
   }

   private static Color mix(Color from, Color to, float t) {
      float clamped = Math.clamp(t, 0f, 1f);
      return new Color(
            Math.round(from.getRed() + (to.getRed() - from.getRed()) * clamped),
            Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) * clamped),
            Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) * clamped),
            Math.round(from.getAlpha() + (to.getAlpha() - from.getAlpha()) * clamped));
   }

   private static void icon(NVGU vg, String glyph, float x, float y, float size, Color color, Alignment align) {
      vg.text(glyph, x, y, color, NVGFonts.ICON.getIdentifier(), size, align);
   }

   private static String fitText(NVGU vg, String text, String font, float size, float maxWidth) {
      if (text == null || text.isEmpty())
         return "";
      if (maxWidth <= 0f)
         return "";
      if (vg.textWidth(text, font, size) <= maxWidth)
         return text;
      String value = text;
      while (value.length() > 1 && vg.textWidth(value + "…", font, size) > maxWidth)
         value = value.substring(0, value.length() - 1);
      return value + "…";
   }

   private static String fitTail(NVGU vg, String text, String font, float size, float maxWidth) {
      if (text == null || text.isEmpty())
         return "";
      if (maxWidth <= 0f)
         return "";
      if (vg.textWidth(text, font, size) <= maxWidth)
         return text;
      int start = 0;
      while (start < text.length() - 1 && vg.textWidth("…" + text.substring(start + 1), font, size) > maxWidth)
         start++;
      return "…" + text.substring(start + 1);
   }
}
