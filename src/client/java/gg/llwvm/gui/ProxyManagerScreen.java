package gg.llwvm.gui;

import com.mojang.blaze3d.platform.InputConstants;
import gg.llwvm.LlwvmClient;
import gg.llwvm.feature.proxy.LlwvmProxies;
import gg.llwvm.feature.proxy.ProxyChecker;
import gg.llwvm.feature.proxy.ProxyEntry;
import java.awt.Color;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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
import wsa.llwvm.utils.nanovg.MaterialIcon;
import wsa.llwvm.utils.nanovg.NVGFonts;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.WsaTheme;

/** NanoVG Proxy Manager: SOCKS5 / SOCKS4 / HTTP proxies, routing toggle and live checks. */
public final class ProxyManagerScreen extends Screen {
   private static final Color ACCENT = new Color(0xA9, 0x8A, 0x56);
   private static final Color ACCENT_BRIGHT = new Color(0xC4, 0xA4, 0x6D);
   private static final Color TEXT = new Color(0xEB, 0xEB, 0xE8);
   private static final Color MUTED = new Color(0x9A, 0x9A, 0x96);
   private static final Color DIM = new Color(0x6B, 0x6C, 0x6E);
   private static final Color LINE = new Color(0x2E, 0x2E, 0x30);
   private static final Color PANEL = new Color(0x19, 0x1A, 0x1C);
   private static final Color INPUT = new Color(0x14, 0x15, 0x17);
   private static final Color ROW = new Color(0x1E, 0x1F, 0x21);
   private static final Color ROW_HOVER = new Color(0x25, 0x26, 0x28);
   private static final Color OK = new Color(0x7E, 0x9B, 0x76);
   private static final Color DANGER = new Color(0xB5, 0x6A, 0x5E);
   private static final Color DARK_TEXT = new Color(0x15, 0x14, 0x12);

   private static final String[] TYPES = {ProxyEntry.SOCKS5, ProxyEntry.SOCKS4, ProxyEntry.HTTP};

   private record ClickTarget(float x, float y, float w, float h, Runnable action) {
   }

   private enum Field {
      HOST, USER, PASS, TARGET
   }

   private record ParsedProxy(String type, String host, int port, String username, String password, String error) {
      static ParsedProxy fail(String message) {
         return new ParsedProxy(ProxyEntry.SOCKS5, "", 0, "", "", message);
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

      WsaTheme.backdrop(vg, guiW, guiH, 14f, 110);
      vg.rectangle(0f, 0f, guiW, guiH, new Color(0x10, 0x11, 0x12, 70));

      float pad = 24f;
      float headerT = WsaTheme.easeOutCubic(elapsed / 190f);
      renderHeader(vg, pad, 20f - (1f - headerT) * 12f, guiW - pad * 2f, 44f, headerT, nowMs);

      float colY = 76f;
      float colH = Math.max(180f, guiH - colY - 24f);
      float leftW = Math.clamp(guiW * 0.44f, 280f, 560f);
      float rightX = pad + leftW + 16f;
      float rightW = Math.max(220f, guiW - rightX - pad);

      float leftT = WsaTheme.easeOutCubic((elapsed - 35f) / 230f);
      renderProxyList(vg, pad - (1f - leftT) * 18f, colY, leftW, colH, leftT, nowMs);

      float rightT = WsaTheme.easeOutCubic((elapsed - 70f) / 230f);
      renderEditor(vg, rightX + (1f - rightT) * 18f, colY, rightW, colH, rightT, nowMs);
   }

   private void renderHeader(NVGU vg, float x, float y, float w, float h, float alpha, long nowMs) {
      vg.save();
      vg.globalAlpha(alpha, () -> {
         panelBox(vg, x, y, w, h, 200);
         float cy = y + h / 2f;
         LlwvmLogo.wordmark(vg, x + 16f, cy, 14f, LlwvmLogo.TEXT);
         float titleX = x + 16f + LlwvmLogo.wordmarkWidth(vg, 14f) + 10f;
         WsaTheme.text(vg, "/  PROXY MANAGER", titleX, cy, MUTED, 225, 11f, false, Alignment.LEFT_MIDDLE);
         float titleEnd = titleX + vg.textWidth("/  PROXY MANAGER", NVGFonts.INTER.getIdentifier(), 11f);

         float closeSize = 28f;
         float closeX = x + w - 12f - closeSize;
         float closeY = y + (h - closeSize) / 2f;
         iconButton(vg, "hdr:close", closeX, closeY, closeSize, closeSize, 9f, MaterialIcon.CLOSE,
               MUTED, TEXT, true, this::closeScreen);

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
            vg.roundedRectangle(pillX, pillY, pillW, pillH, 13f, a(ROW, 170f));
            vg.roundedRectangleBorder(pillX, pillY, pillW, pillH, 13f, 1f,
                  active ? a(ACCENT, 120f) : a(LINE, 185f), Border.INSIDE);
            float dotX = pillX + 13f;
            float dotY = pillY + pillH / 2f;
            if (active) {
               float pulse = (nowMs % 1400L) / 1400f;
               vg.circleBorder(dotX, dotY, 3.4f + pulse * 5f, 1f, a(OK, (1f - pulse) * 95f));
               vg.circle(dotX, dotY, 3.2f, OK);
            } else {
               vg.circle(dotX, dotY, 3.2f, DIM);
            }
            WsaTheme.text(vg, pillText, pillX + 22f, dotY, active ? TEXT : MUTED, 235, pillFont, true,
                  Alignment.LEFT_MIDDLE);
         }
      });
      vg.restore();
   }

   private void renderProxyList(NVGU vg, float x, float y, float w, float h, float alpha, long nowMs) {
      List<ProxyEntry> entries = LlwvmProxies.all();
      boolean enabled = LlwvmProxies.isEnabled();
      String selectedId = LlwvmProxies.activeId();

      vg.save();
      vg.globalAlpha(alpha, () -> {
         panelBox(vg, x, y, w, h, 190);
         WsaTheme.label(vg, "PROXIES (" + entries.size() + ")", x + 16f, y + 12f, ACCENT, 230);

         float sw = 36f;
         float sh = 18f;
         float sx = x + w - 16f - sw;
         float sy = y + 11f;
         String stateLabel = enabled ? "PROXY ON" : "PROXY OFF";
         Color stateColor = enabled ? ACCENT_BRIGHT : MUTED;
         WsaTheme.text(vg, stateLabel, sx - 10f, sy + sh / 2f, stateColor, 225, 9f, true, Alignment.RIGHT_MIDDLE);
         toggleSwitch(vg, "master", sx, sy, enabled, !entries.isEmpty(), () -> LlwvmProxies.setEnabled(!LlwvmProxies.isEnabled()));
         vg.line(x + 1f, y + 38f, x + w - 1f, y + 38f, 1f, a(LINE, 185f));

         float footerH = 48f;
         float listTop = y + 46f;
         float listHeight = Math.max(40f, h - 46f - footerH);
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

         if (entries.isEmpty()) {
            renderEmptyState(vg, x, listTop, w, listHeight, nowMs);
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
         float bw = 92f;
         float bh = 26f;
         float bx = x + w - 16f - bw;
         float by = footerY + (footerH - bh) / 2f;
         String hint = fitText(vg, "Click a row to edit", NVGFonts.INTER.getIdentifier(), 9.5f,
               Math.max(40f, bx - (x + 16f) - 10f));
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
         Color base = mix(a(ROW, 175f), a(ROW_HOVER, 225f), hoverT);
         if (activeT > 0.001f)
            base = mix(base, a(new Color(0x36, 0x2F, 0x22), 230f), activeT * 0.75f);
         if (selectT > 0.001f)
            base = mix(base, a(new Color(0x2A, 0x2A, 0x2C), 235f), selectT * 0.6f);

         if (active && WsaTheme.effectsEnabled())
            WsaTheme.glow(vg, rx, rowY, rw, rowH, 14f, ACCENT,
                  (int) (26f + 8f * Math.sin(nowMs / 500.0)));

         vg.roundedRectangle(rx, rowY, rw, rowH, 14f, base);
         Color border = mix(a(LINE, 190f), a(new Color(0x4A, 0x4B, 0x4D), 230f), hoverT);
         border = mix(border, a(ACCENT, 190f), activeT);
         border = mix(border, a(TEXT, 110f), selectT * (1f - activeT));
         vg.roundedRectangleBorder(rx, rowY, rw, rowH, 14f, 1f, border, Border.INSIDE);

         float barAlpha = Math.max(activeT, selectT * 0.55f);
         if (barAlpha > 0.02f) {
            float bh = (rowH - 28f) * (0.5f + 0.5f * activeT);
            vg.roundedRectangle(rx + 9f, rowY + (rowH - bh) / 2f, 3f, bh, 1.5f,
                  a(mix(MUTED, ACCENT_BRIGHT, activeT), 220f * barAlpha));
         }

         float leftX = rx + 20f;
         String typeLabel = p.type;
         float typeSize = 8.5f;
         float typeTW = vg.textWidth(typeLabel, NVGFonts.INTER_SEMIBOLD.getIdentifier(), typeSize);
         float pillW = typeTW + 16f;
         float pillH = 16f;
         float pillY = rowY + 10f;
         vg.roundedRectangle(leftX, pillY, pillW, pillH, 8f, a(ACCENT, 34f));
         vg.roundedRectangleBorder(leftX, pillY, pillW, pillH, 8f, 1f, a(ACCENT, 125f), Border.INSIDE);
         WsaTheme.text(vg, typeLabel, leftX + pillW / 2f, pillY + pillH / 2f, ACCENT_BRIGHT, 245, typeSize, true,
               Alignment.CENTER_MIDDLE);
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
            statusText = "Online · " + res.latencyMs + " ms";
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

         renderInputField(vg, Field.HOST, px, cy, pw, fieldH, "host:port  ·  127.0.0.1:1080",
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
      vg.roundedRectangle(x, y, w, h, h / 2f, a(INPUT, 190f));
      vg.roundedRectangleBorder(x, y, w, h, h / 2f, 1f, a(LINE, 185f), Border.INSIDE);

      float inset = 3f;
      float hiW = segW - inset * 2f;
      float hiX = x + inset + segW * pos;
      float hiH = h - inset * 2f;
      vg.roundedRectangle(hiX, y + inset, hiW, hiH, hiH / 2f, a(ACCENT, 52f));
      vg.roundedRectangleBorder(hiX, y + inset, hiW, hiH, hiH / 2f, 1f, a(ACCENT, 160f), Border.INSIDE);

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

      Color bg = mix(a(INPUT, 180f), a(INPUT, 225f), hoverT);
      vg.roundedRectangle(x, y, w, h, 10f, bg);
      if (focusT > 0.02f && WsaTheme.effectsEnabled())
         WsaTheme.glow(vg, x, y, w, h, 10f, ACCENT, (int) (18f * focusT));
      Color border = mix(a(LINE, 190f), a(new Color(0x4A, 0x4B, 0x4D), 220f), hoverT);
      border = mix(border, a(ACCENT, 210f), focusT);
      vg.roundedRectangleBorder(x, y, w, h, 10f, 1f, border, Border.INSIDE);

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
      vg.roundedRectangle(x, y, w, h, 12f, a(INPUT, 170f));
      vg.roundedRectangleBorder(x, y, w, h, 12f, 1f, a(LINE, 170f), Border.INSIDE);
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
      if (primary && enabled && WsaTheme.effectsEnabled())
         WsaTheme.glow(vg, x, y, w, h, h / 2f, ACCENT, (int) (16f + 26f * hv));

      Color bg;
      Color fg;
      Color border;
      if (primary) {
         bg = mix(a(ACCENT, enabled ? 190f : 65f), a(ACCENT_BRIGHT, 250f), hv);
         fg = a(DARK_TEXT, enabled ? 255f : 140f);
         border = a(ACCENT_BRIGHT, enabled ? 130f + 60f * hv : 60f);
      } else {
         bg = mix(a(ROW, enabled ? 165f : 90f), a(ROW_HOVER, 230f), hv);
         fg = enabled ? mix(MUTED, TEXT, hv) : a(MUTED, 150f);
         border = mix(a(LINE, 195f), a(new Color(0x4A, 0x4B, 0x4D), 235f), hv);
      }
      vg.roundedRectangle(x, y, w, h, h / 2f, bg);
      vg.roundedRectangleBorder(x, y, w, h, h / 2f, 1f, border, Border.INSIDE);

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
      float w = 36f;
      float h = 18f;
      boolean hovered = interactive && inRect(lastMouseX, lastMouseY, x - 2f, y - 2f, w + 4f, h + 4f);
      float hv = animStable(key + ":h", hovered ? 1f : 0f, 16f);
      float t = animStable(key + ":t", on ? 1f : 0f, 16f);

      Color track = mix(a(new Color(0x30, 0x31, 0x33), 235f), a(ACCENT, 225f), t);
      track = mix(track, TEXT, 0.10f * hv);
      vg.roundedRectangle(x, y, w, h, h / 2f, track);
      vg.roundedRectangleBorder(x, y, w, h, h / 2f, 1f, mix(a(LINE, 200f), a(ACCENT_BRIGHT, 185f), t),
            Border.INSIDE);

      float knobX = x + 9f + (w - 18f) * t;
      float knobY = y + h / 2f;
      vg.circle(knobX, knobY + 0.7f, 6.4f, a(new Color(0x0D, 0x0E, 0x0F), 85f));
      vg.circle(knobX, knobY, 6.2f, mix(TEXT, DARK_TEXT, t));
      if (interactive)
         targets.add(new ClickTarget(x - 3f, y - 3f, w + 6f, h + 6f, action));
   }

   private void iconButton(NVGU vg, String key, float x, float y, float w, float h, float radius, String glyph,
                           Color idleFg, Color hoverFg, boolean interactive, Runnable action) {
      boolean hovered = interactive && inRect(lastMouseX, lastMouseY, x, y, w, h);
      float hv = animStable(key + ":h", hovered ? 1f : 0f, 16f);
      vg.roundedRectangle(x, y, w, h, radius, mix(a(ROW_HOVER, 0f), a(hoverFg, 45f), hv));
      vg.roundedRectangleBorder(x, y, w, h, radius, 1f, mix(a(LINE, 140f), a(hoverFg, 145f), hv),
            Border.INSIDE);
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
      vg.roundedRectangle(x, y, w, h, 14f, a(PANEL, alpha));
      vg.roundedRectangleBorder(x, y, w, h, 14f, 1f, a(LINE, Math.min(255f, alpha + 30f)), Border.INSIDE);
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
      String type = ProxyEntry.normalizeType(fallbackType);
      String user = fallbackUser == null ? "" : fallbackUser;
      String pass = fallbackPass == null ? "" : fallbackPass;
      String hostPort = raw;

      if (raw.contains("://")) {
         String scheme = raw.substring(0, raw.indexOf("://"));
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
      } else if (raw.contains("@")) {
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
      return new ParsedProxy(type, host, port, user, pass, null);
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
      };
   }

   private void setFieldText(Field field, String value) {
      switch (field) {
         case HOST -> hostInput = value;
         case USER -> userInput = value;
         case PASS -> passInput = value;
         case TARGET -> targetInput = value;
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

      if (focusedField == Field.HOST && (clip.contains("://") || clip.contains("@"))) {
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
      if (focusedField == Field.HOST || focusedField == Field.TARGET)
         allowed = allowed.replaceAll("\\s+", "");
      if (allowed.isEmpty())
         return;
      String current = fieldText(focusedField);
      int limit = focusedField == Field.HOST ? 192 : 128;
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
         setFocusedField(null);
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
      if (mx >= listAreaX && mx <= listAreaX + listAreaW && my >= listAreaY && my <= listAreaY + listAreaH) {
         scrollTarget = Math.clamp(scrollTarget - (float) verticalAmount * 52f, 0f, maxScroll);
         return true;
      }
      return false;
   }

   @Override
   public boolean keyPressed(KeyEvent event) {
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
      if (event.key() == InputConstants.KEY_TAB) {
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
      if ((focusedField == Field.HOST || focusedField == Field.TARGET) && Character.isWhitespace(codepoint))
         return false;
      String text = fieldText(focusedField);
      int limit = focusedField == Field.HOST ? 192 : 128;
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
