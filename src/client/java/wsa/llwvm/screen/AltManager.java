package wsa.llwvm.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import wsa.llwvm.Client;
import wsa.llwvm.feature.account.wsamiawAccounts;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.nanovg.NVGFonts;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.TexturePixels;
import wsa.llwvm.utils.render.WsaTheme;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;
import org.nvgu.util.Border;

/**
 * Account manager ("Alt Manager") in the Wsa visual language: dark charcoal
 * panel, hairline edges, violet/cyan glow, dense tabular account rows,
 * eased entrance / stagger / hover / scroll / footer animations. All account
 * behaviour (CRUD, text-field editing, face textures, scrolling) is unchanged
 * from the previous screen.
 */
public final class AltManager extends Screen {
   private static final float W = 560.0F;
   private static final float H = 470.0F;
   private static final float HEAD = 66.0F;
   private static final float ROW = 54.0F;
   private static final float FOOT = 138.0F;
   private static final float PAD = 24.0F;
   private static final float LIST_X = 18.0F;
   private static final float FIELD_FLOAT = 13.0F;
   private static final float FIELD_X = PAD;
   private static final float FIELD_W = W - 48.0F - 78.0F;
   private static final float FIELD_H = 26.0F;

   private static final int STYLE_GHOST = 0;
   private static final int STYLE_PRIMARY = 1;
   private static final int STYLE_DANGER = 2;

   private static final Map<String, InputStream> PENDING_FACES = new HashMap<>();
   private static final Set<String> FACE_FAILED = new HashSet<>();

   private final Screen previous;
   private final StringBuilder text = new StringBuilder();
   private final List<Hit> hits = new ArrayList<>();
   private final Map<String, Float> hoverAnim = new HashMap<>();

   private int caret;
   private int anchor = -1;
   private boolean focused;
   private float scroll;
   private float scrollTarget;
   private float hitDy;
   private float hitDx;
   private float footerOffset;
   private float focusGlow;
   private float mouseX;
   private float mouseY;
   private float panelX;
   private float panelY;
   private float panelScale = 1.0F;
   private long openedNanos;
   private long prevFrameNanos;
   private float deltaSeconds = 1.0F / 60.0F;

   public AltManager(Screen previous) {
      super(Component.literal("Accounts"));
      this.previous = previous;
   }

   @Override
   public void init() {
      wsamiawAccounts.refreshExpired();
      this.openedNanos = System.nanoTime();
      this.prevFrameNanos = this.openedNanos;
   }

   @Override
   public void extractBackground(GuiGraphicsExtractor context) {
      if (this.previous != null) {
         context.extractWithoutMouse(() -> this.previous.extractBackground(context));
      }
   }

   @Override
   public void extractRenderState(GuiGraphicsExtractor context) {
      if (Client.nanoVgManager == null) {
         return;
      }
      this.mouseX = NanoVGManager.toScaledMouseX(context.mouseX());
      this.mouseY = NanoVGManager.toScaledMouseY(context.mouseY());
      Consumer<NVGU> renderer = this::render;
      if (this.minecraft != null && this.minecraft.gui.screen() == this) {
         Client.nanoVgManager.load(renderer);
      } else {
         Client.nanoVgManager.loadBeforeGui(renderer);
      }
   }

   private long elapsedMs() {
      if (this.openedNanos == 0L) {
         this.openedNanos = System.nanoTime();
         this.prevFrameNanos = this.openedNanos;
      }
      return (System.nanoTime() - this.openedNanos) / 1_000_000L;
   }

   private float animToward(String key, boolean target) {
      float current = this.hoverAnim.getOrDefault(key, 0.0F);
      float next = WsaTheme.approach(current, target ? 1.0F : 0.0F, this.deltaSeconds, 14.0F);
      if (Math.abs(next - (target ? 1.0F : 0.0F)) < 0.004F) {
         next = target ? 1.0F : 0.0F;
      }
      this.hoverAnim.put(key, next);
      return next;
   }

   private void render(NVGU vg) {
      long now = System.nanoTime();
      if (this.openedNanos == 0L) {
         this.openedNanos = now;
      }
      if (this.prevFrameNanos != 0L) {
         this.deltaSeconds = Math.clamp((now - this.prevFrameNanos) / 1_000_000_000.0F, 0.0F, 0.05F);
      }
      this.prevFrameNanos = now;
      float elapsed = (now - this.openedNanos) / 1_000_000.0F;
      float entrance = WsaTheme.easeOutCubic(elapsed / 240.0F);

      float sw = NanoVGManager.getScaledScreenWidth();
      float sh = NanoVGManager.getScaledScreenHeight();
      float baseScale = Math.min(1.0F, Math.min((sw - 24.0F) / W, (sh - 24.0F) / H));
      this.panelScale = baseScale * WsaTheme.lerp(0.965F, 1.0F, entrance);
      float slideY = (1.0F - entrance) * 12.0F;
      float cx = sw / 2.0F;
      float cy = sh / 2.0F + slideY;
      this.panelX = cx - W * this.panelScale / 2.0F;
      this.panelY = cy - H * this.panelScale / 2.0F;
      this.hits.clear();

      WsaTheme.backdrop(vg, sw, sh, 14.0F, Math.round(95.0F * entrance));

      float pw = W * this.panelScale;
      float ph = H * this.panelScale;
      float pr = WsaTheme.R_PANEL * Math.max(this.panelScale, 0.4F);
      vg.beginEffectBatch();
      WsaTheme.glow(vg, this.panelX, this.panelY, pw, ph, pr, WsaTheme.accent(), Math.round(30.0F * entrance));
      vg.flushEffectBatch();
      WsaTheme.panel(vg, this.panelX, this.panelY, pw, ph, pr, 255, 0);

      vg.save();
      vg.translate(cx, cy);
      vg.scale(0.0F, 0.0F, this.panelScale);
      vg.translate(-W / 2.0F, -H / 2.0F);
      try {
         vg.globalAlpha(entrance, () -> this.renderContent(vg));
      } finally {
         vg.restore();
      }
   }

   private void renderContent(NVGU vg) {
      List<wsamiawAccounts.Account> accounts = wsamiawAccounts.all();
      int count = accounts.size();
      int microsoft = 0;
      String activeName = null;
      for (wsamiawAccounts.Account account : accounts) {
         if (account.microsoft) {
            microsoft++;
         }
         if (wsamiawAccounts.isActive(account)) {
            activeName = account.name;
         }
      }

      // Header
      WsaTheme.text(vg, "Accounts", PAD, 13.0F, WsaTheme.text(), 255, 19.0F, true, Alignment.LEFT_TOP);
      String subtitle = count + " saved account" + (count == 1 ? "" : "s") + "  ·  " + microsoft + " Microsoft  ·  "
            + (count - microsoft) + " offline" + (activeName != null ? "  ·  Active: " + activeName : "");
      subtitle = this.truncate(vg, subtitle, NVGFonts.INTER.getIdentifier(), 12.0F, W - PAD * 2.0F - 120.0F);
      WsaTheme.text(vg, subtitle, PAD, 39.0F, WsaTheme.muted(), 220, 12.0F, false, Alignment.LEFT_TOP);

      String badge = count + " SAVED";
      float badgeW = NVGFonts.INTER_SEMIBOLD.getWidth(badge, 10.0F) + 16.0F;
      float badgeX = W - PAD - 26.0F - 8.0F - badgeW;
      vg.roundedRectangle(badgeX, 16.0F, badgeW, 18.0F, 4.0F, WsaTheme.raised(190));
      vg.roundedRectangleBorder(badgeX, 16.0F, badgeW, 18.0F, 4.0F, 1.0F, WsaTheme.line(230), Border.INSIDE);
      WsaTheme.text(vg, badge, badgeX + badgeW / 2.0F, 25.5F, WsaTheme.accentWarm(), 235, 10.0F, true, Alignment.CENTER_MIDDLE);

      this.hitDy = 0.0F;
      this.hitDx = 0.0F;
      this.buttonStyled(vg, W - PAD - 26.0F, 14.0F, 26.0F, 26.0F, "×", STYLE_DANGER, this::close);

      vg.line(PAD, HEAD - 8.0F, W - PAD, HEAD - 8.0F, 1.0F, WsaTheme.line(200));

      // Account list
      float listY = HEAD + 2.0F;
      float listH = H - HEAD - FOOT - 6.0F;
      float listW = W - LIST_X * 2.0F;
      float total = accounts.size() * ROW;
      float maxScroll = Math.max(0.0F, total - listH);
      this.scrollTarget = Math.clamp(this.scrollTarget, 0.0F, maxScroll);
      this.scroll = WsaTheme.approach(this.scroll, this.scrollTarget, this.deltaSeconds, 12.0F);
      if (Math.abs(this.scroll - this.scrollTarget) < 0.1F) {
         this.scroll = this.scrollTarget;
      }
      this.scroll = Math.clamp(this.scroll, 0.0F, maxScroll);

      vg.pushScissor(LIST_X, listY, listW, listH);
      vg.save();
      vg.translate(0.0F, -this.scroll);
      this.hitDy = -this.scroll;
      for (int i = 0; i < accounts.size(); i++) {
         float ry = listY + i * ROW;
         if (ry + ROW < listY || ry > listY + listH) {
            continue;
         }
         int index = i;
         float staggerT = Math.clamp((this.elapsedMs() - 90L - (long) i * 40L) / 280.0F, 0.0F, 1.0F);
         float stagger = WsaTheme.easeOutCubic(staggerT);
         this.hitDx = (1.0F - stagger) * 16.0F;
         float drawY = ry + 3.0F;
         if (stagger < 1.0F) {
            vg.save();
            vg.translate(this.hitDx, 0.0F);
            try {
               vg.globalAlpha(stagger, () -> this.drawAccount(vg, accounts.get(index), LIST_X, drawY, listW, ROW - 6.0F));
            } finally {
               vg.restore();
            }
         } else {
            this.hitDx = 0.0F;
            this.drawAccount(vg, accounts.get(i), LIST_X, drawY, listW, ROW - 6.0F);
         }
      }
      this.hitDx = 0.0F;
      this.hitDy = 0.0F;
      vg.restore();
      vg.popScissor();

      if (accounts.isEmpty()) {
         float midY = listY + listH / 2.0F;
         WsaTheme.text(vg, "NO ACCOUNTS", W / 2.0F, midY - 16.0F, WsaTheme.muted(), 230, 11.0F, true, Alignment.CENTER_TOP);
         WsaTheme.text(vg, "Add an offline name or sign in with Microsoft below.", W / 2.0F, midY + 4.0F,
               WsaTheme.muted(), 190, 12.5F, false, Alignment.CENTER_TOP);
      }

      if (total > listH) {
         float trackX = W - 12.0F;
         float trackY = listY + 2.0F;
         float trackH = listH - 4.0F;
         float thumbH = Math.max(24.0F, trackH * listH / total);
         float thumbY = trackY + (maxScroll > 0.0F ? (this.scroll / maxScroll) * (trackH - thumbH) : 0.0F);
         vg.roundedRectangle(trackX, trackY, 3.0F, trackH, 1.5F, WsaTheme.line(140));
         vg.roundedRectangle(trackX, thumbY, 3.0F, thumbH, 1.5F, WsaTheme.violet(180));
      }

      this.renderFooter(vg);
   }

   private float fieldY() {
      return H - FOOT + 28.0F;
   }

   private void renderFooter(NVGU vg) {
      float elapsed = Math.clamp((this.elapsedMs() - 120L) / 280.0F, 0.0F, 1.0F);
      float ease = WsaTheme.easeOutCubic(elapsed);
      this.footerOffset = (1.0F - ease) * 16.0F;
      float top = H - FOOT;

      vg.save();
      vg.translate(0.0F, this.footerOffset);
      try {
         vg.globalAlpha(ease, () -> {
            // Footer surface
            vg.roundedRectangle(12.0F, top + 6.0F, W - 24.0F, FOOT - 18.0F, 4.0F, WsaTheme.withAlpha(WsaTheme.bg(), 150));
            vg.roundedRectangleBorder(12.0F, top + 6.0F, W - 24.0F, FOOT - 18.0F, 4.0F, 1.0F, WsaTheme.line(170), Border.INSIDE);

            WsaTheme.label(vg, "Add account", PAD, top + 16.0F, WsaTheme.muted(), 235);

            this.hitDy = this.footerOffset;
            this.hitDx = 0.0F;
            float fieldY = this.fieldY();
            this.drawField(vg, FIELD_X, fieldY, FIELD_W, FIELD_H);
            boolean canAdd = !this.text.isEmpty();
            this.buttonStyled(vg, FIELD_X + FIELD_W + 8.0F, fieldY, 70.0F, FIELD_H, "Add", STYLE_PRIMARY, () -> {
               if (!this.text.isEmpty()) {
                  wsamiawAccounts.addOffline(this.text.toString());
                  this.text.setLength(0);
                  this.caret = 0;
                  this.anchor = -1;
               }
            });
            if (!canAdd) {
               // Dim the label of the primary button while there is nothing to add.
               WsaTheme.text(vg, "Add", FIELD_X + FIELD_W + 8.0F + 35.0F, fieldY + FIELD_H / 2.0F,
                     WsaTheme.text(), 150, 12.5F, true, Alignment.CENTER_MIDDLE);
            }

            float by = fieldY + FIELD_H + 10.0F;
            float bx = PAD;
            bx = this.actionButton(vg, bx, by, "Random", () -> this.setText(wsamiawAccounts.randomName())) + 8.0F;
            bx = this.actionButton(vg, bx, by, "Microsoft", wsamiawAccounts::addMicrosoft) + 8.0F;
            bx = this.actionButton(vg, bx, by, "Session", () -> {
               if (!this.text.isEmpty()) {
                  wsamiawAccounts.addSession(this.text.toString());
                  this.text.setLength(0);
                  this.caret = 0;
                  this.anchor = -1;
               }
            }) + 8.0F;
            this.actionButton(vg, bx, by, "Cancel", wsamiawAccounts::cancel);
            this.hitDy = 0.0F;

            String pending = wsamiawAccounts.pending();
            float hintY = by + 34.0F;
            if (pending != null) {
               float pulse = 0.6F + 0.4F * (float) Math.sin(System.nanoTime() / 220_000_000.0);
               vg.roundedRectangle(PAD, hintY + 2.0F, 5.0F, 5.0F, 2.5F,
                     WsaTheme.withAlpha(WsaTheme.accentWarm(), Math.round(160.0F + 80.0F * pulse)));
               String shown = this.truncate(vg, pending, NVGFonts.INTER.getIdentifier(), 11.5F, W - PAD * 2.0F - 14.0F);
               WsaTheme.text(vg, shown, PAD + 11.0F, hintY, WsaTheme.accentWarm(), 235, 11.5F, false, Alignment.LEFT_TOP);
            } else {
               WsaTheme.text(vg, "ENTER add  ·  CTRL+V paste  ·  ESC close", PAD, hintY,
                     WsaTheme.muted(), 170, 10.5F, false, Alignment.LEFT_TOP);
            }
         });
      } finally {
         vg.restore();
      }
      this.hitDy = 0.0F;
   }

   private String truncate(NVGU vg, String value, String font, float size, float maxWidth) {
      if (value == null || maxWidth <= 0.0F || vg.textWidth(value, font, size) <= maxWidth) {
         return value == null ? "" : value;
      }
      String ellipsis = "…";
      float ellipsisW = vg.textWidth(ellipsis, font, size);
      int end = value.length();
      while (end > 0 && vg.textWidth(value.substring(0, end), font, size) + ellipsisW > maxWidth) {
         end--;
      }
      return value.substring(0, end) + ellipsis;
   }

   private void drawAccount(NVGU vg, wsamiawAccounts.Account account, float x, float y, float w, float h) {
      boolean active = wsamiawAccounts.isActive(account);
      float lx = this.localX() - this.hitDx;
      float ly = this.localY() - this.hitDy;
      boolean hovered = lx >= x && lx <= x + w && ly >= y && ly <= y + h;
      float hover = this.animToward("row:" + account.name.toLowerCase(Locale.ROOT), hovered);

      float pulse = active ? 0.5F + 0.5F * (float) Math.sin(System.nanoTime() / 420_000_000.0) : 0.0F;

      if (active) {
         // Expanding layered borders read as a soft pulsing glow without an effect batch.
         for (int i = 2; i >= 1; i--) {
            float grow = i * 2.0F;
            vg.roundedRectangleBorder(x - grow, y - grow, w + grow * 2.0F, h + grow * 2.0F, 4.0F + grow, 1.0F,
                  WsaTheme.withAlpha(WsaTheme.accent(), Math.round((26.0F - i * 8.0F) * (0.55F + 0.45F * pulse))), Border.INSIDE);
         }
      }

      Color fill = active
            ? new Color(WsaTheme.accent().getRed(), WsaTheme.accent().getGreen(), WsaTheme.accent().getBlue(),
                  Math.round(20.0F + 12.0F * pulse + 10.0F * hover))
            : WsaTheme.raised(Math.round(120.0F + 70.0F * hover));
      vg.roundedRectangle(x, y, w, h, 4.0F, fill);
      Color border = active
            ? WsaTheme.withAlpha(WsaTheme.accent(), Math.round(130.0F + 80.0F * pulse))
            : WsaTheme.line(Math.round(90.0F + 90.0F * hover));
      vg.roundedRectangleBorder(x, y, w, h, 4.0F, 1.0F, border, Border.INSIDE);

      if (active) {
         vg.roundedRectangle(x + 3.0F, y + 8.0F, 2.0F, h - 16.0F, 1.0F, WsaTheme.violet(230));
         vg.roundedRectangle(x + 3.0F, y + 8.0F, 2.0F, (h - 16.0F) / 2.0F, 1.0F, WsaTheme.cyan(200));
      }

      float faceSize = h - 16.0F;
      float faceX = x + 10.0F;
      float faceY = y + (h - faceSize) / 2.0F;
      this.drawFace(vg, account, faceX, faceY, faceSize);

      float by = y + (h - 20.0F) / 2.0F;
      float rightEdge = x + w - 10.0F;
      boolean showRefresh = account.microsoft && account.renewable();
      float buttonsLeft = rightEdge;
      if (active) {
         buttonsLeft -= 64.0F;
      } else {
         buttonsLeft -= 56.0F;
         if (showRefresh) {
            buttonsLeft -= 62.0F + 6.0F;
         }
         buttonsLeft -= 64.0F + 6.0F;
      }

      float textX = faceX + faceSize + 10.0F;
      float textMaxW = Math.max(40.0F, buttonsLeft - textX - 12.0F);
      String name = this.truncate(vg, account.name, NVGFonts.INTER_SEMIBOLD.getIdentifier(), 15.0F, textMaxW);
      WsaTheme.text(vg, name, textX, y + 9.0F, WsaTheme.text(), 255, 15.0F, true, Alignment.LEFT_TOP);

      String status;
      Color statusColor;
      if (active) {
         status = "Active";
         statusColor = WsaTheme.ok();
      } else if (!account.microsoft) {
         status = "Offline";
         statusColor = WsaTheme.muted();
      } else if (!account.expired()) {
         status = "Microsoft";
         statusColor = WsaTheme.accentWarm();
      } else if (account.renewable()) {
         status = "Microsoft - renews on use";
         statusColor = WsaTheme.warn();
      } else {
         status = "Microsoft - expired";
         statusColor = WsaTheme.danger();
      }
      String expiry = this.expiryLabel(account);
      String statusLine = expiry.isEmpty() ? status : status + "  ·  " + expiry;
      statusLine = this.truncate(vg, statusLine, NVGFonts.INTER.getIdentifier(), 11.5F, textMaxW);
      vg.roundedRectangle(textX, y + h - 17.0F, 5.0F, 5.0F, 2.5F, WsaTheme.withAlpha(statusColor, 240));
      WsaTheme.text(vg, statusLine, textX + 9.0F, y + h - 20.0F, statusColor, active ? 240 : 205, 11.5F, false, Alignment.LEFT_TOP);

      if (active) {
         float pillX = rightEdge - 58.0F;
         vg.roundedRectangle(pillX, by, 58.0F, 20.0F, 4.0F, WsaTheme.withAlpha(WsaTheme.ok(), 30));
         vg.roundedRectangleBorder(pillX, by, 58.0F, 20.0F, 4.0F, 1.0F, WsaTheme.withAlpha(WsaTheme.ok(), 110), Border.INSIDE);
         WsaTheme.text(vg, "ACTIVE", pillX + 29.0F, by + 10.5F, WsaTheme.ok(), 245, 10.0F, true, Alignment.CENTER_MIDDLE);
      } else {
         float bx = rightEdge;
         bx -= 64.0F;
         this.buttonStyled(vg, bx, by, 64.0F, 20.0F, "Remove", STYLE_DANGER, () -> wsamiawAccounts.remove(account));
         if (showRefresh) {
            bx -= 6.0F + 62.0F;
            this.buttonStyled(vg, bx, by, 62.0F, 20.0F, "Refresh", STYLE_GHOST, () -> wsamiawAccounts.refresh(account, null));
         }
         bx -= 6.0F + 56.0F;
         this.buttonStyled(vg, bx, by, 56.0F, 20.0F, "Use", STYLE_PRIMARY, () -> wsamiawAccounts.use(account));
      }
   }

   private String expiryLabel(wsamiawAccounts.Account account) {
      if (!account.microsoft || account.expires <= 0L) {
         return "";
      }
      long remainingMs = account.expires - System.currentTimeMillis();
      if (remainingMs <= 0L) {
         return account.renewable() ? "expired" : "expired";
      }
      long minutes = remainingMs / 60_000L;
      if (minutes < 60L) {
         return Math.max(1L, minutes) + "m left";
      }
      if (minutes < 48L * 60L) {
         return (minutes / 60L) + "h left";
      }
      return (minutes / (24L * 60L)) + "d left";
   }

   private void drawFace(NVGU vg, wsamiawAccounts.Account account, float x, float y, float size) {
      String id = "alt-" + account.name.toLowerCase(Locale.ROOT);
      this.ensureFaceTexture(vg, account, id);
      if (vg.hasTexture(id)) {
         vg.texturedRoundedRectangle(x, y, size, size, 4.0F, id);
         vg.roundedRectangleBorder(x, y, size, size, 4.0F, 1.0F, WsaTheme.line(180), Border.INSIDE);
         return;
      }
      vg.roundedRectangle(x, y, size, size, 4.0F, WsaTheme.raised(220));
      vg.roundedRectangleBorder(x, y, size, size, 4.0F, 1.0F, WsaTheme.line(200), Border.INSIDE);
      String initial = account.name.isEmpty() ? "?" : account.name.substring(0, 1).toUpperCase(Locale.ROOT);
      WsaTheme.text(vg, initial, x + size / 2.0F, y + size / 2.0F + 0.5F, WsaTheme.accentWarm(), 230, 15.0F, true, Alignment.CENTER_MIDDLE);
   }

   private void ensureFaceTexture(NVGU vg, wsamiawAccounts.Account account, String id) {
      if (vg.hasTexture(id)) {
         return;
      }
      InputStream pending = PENDING_FACES.remove(account.name);
      if (pending != null) {
         try {
            vg.createTexture(id, pending);
         } catch (RuntimeException ignored) {
            FACE_FAILED.add(account.name);
         }
         return;
      }
      if (FACE_FAILED.contains(account.name) || this.minecraft == null) {
         return;
      }
      UUID uuid = wsamiawAccounts.uuidOf(account.name);
      if (uuid == null) {
         FACE_FAILED.add(account.name);
         return;
      }
      Identifier skinId = wsa.llwvm.util.account.AccountSkin.resolve(uuid, account.name);
      if (skinId == null) {
         skinId = wsa.llwvm.util.account.AccountSkin.fallback(uuid);
      }
      if (skinId == null) {
         return;
      }
      try {
         NativeImage image = TexturePixels.get(skinId);
         TextureContents contents = null;
         if (image == null) {
            contents = TextureContents.load(this.minecraft.getResourceManager(), skinId);
            image = contents.image();
         }
         if (image == null || image.getWidth() < 48 || image.getHeight() < 16) {
            FACE_FAILED.add(account.name);
            if (contents != null) {
               contents.close();
            }
            return;
         }
         BufferedImage face = region(image, 8, 8, 8, 8);
         BufferedImage overlay = region(image, 40, 8, 8, 8);
         if (contents != null) {
            contents.close();
         }
         boolean overlayEmpty = true;
         for (int oy = 0; oy < 8 && overlayEmpty; oy++) {
            for (int ox = 0; ox < 8; ox++) {
               if ((overlay.getRGB(ox, oy) >>> 24) != 0) {
                  overlayEmpty = false;
                  break;
               }
            }
         }
         if (!overlayEmpty) {
            BufferedImage combined = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = combined.createGraphics();
            g.drawImage(face, 0, 0, null);
            g.drawImage(overlay, 0, 0, null);
            g.dispose();
            face = combined;
         }
         BufferedImage scaled = new BufferedImage(48, 48, BufferedImage.TYPE_INT_ARGB);
         Graphics2D g2 = scaled.createGraphics();
         g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
         g2.drawImage(face, 0, 0, 48, 48, null);
         g2.dispose();
         ByteArrayOutputStream out = new ByteArrayOutputStream();
         ImageIO.write(scaled, "png", out);
         PENDING_FACES.put(account.name, new ByteArrayInputStream(out.toByteArray()));
      } catch (Exception ignored) {
         FACE_FAILED.add(account.name);
      }
   }

   private static BufferedImage region(NativeImage image, int sx, int sy, int w, int h) {
      BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
      for (int y = 0; y < h; y++) {
         for (int x = 0; x < w; x++) {
            out.setRGB(x, y, image.getPixel(sx + x, sy + y));
         }
      }
      return out;
   }

   private void drawField(NVGU vg, float x, float y, float w, float h) {
      this.focusGlow = WsaTheme.approach(this.focusGlow, this.focused ? 1.0F : 0.0F, this.deltaSeconds, 10.0F);
      if (this.focusGlow > 0.04F) {
         vg.roundedRectangleBorder(x - 1.5F, y - 1.5F, w + 3.0F, h + 3.0F, 5.5F, 1.0F,
               WsaTheme.withAlpha(WsaTheme.accentWarm(), Math.round(70.0F * this.focusGlow)), Border.INSIDE);
      }
      vg.roundedRectangle(x, y, w, h, WsaTheme.R_SMALL,
            WsaTheme.raised(Math.round(150.0F + 50.0F * this.focusGlow)));
      Color border = mix(WsaTheme.line(), WsaTheme.accentWarm(), this.focusGlow);
      vg.roundedRectangleBorder(x, y, w, h, WsaTheme.R_SMALL, 1.0F,
            WsaTheme.withAlpha(border, Math.round(170.0F + 80.0F * this.focusGlow)), Border.INSIDE);

      float textX = x + 9.0F;
      float maxW = w - 18.0F;
      String shown = this.text.toString();
      int start = 0;
      while (start < shown.length() && NVGFonts.INTER.getWidth(shown.substring(start), FIELD_FLOAT) > maxW) {
         start++;
      }
      String visible = shown.substring(start);
      String font = NVGFonts.INTER.getIdentifier();
      if (this.text.isEmpty()) {
         vg.text("Offline name or session", textX, y + h / 2.0F,
               WsaTheme.withAlpha(WsaTheme.muted(), 200), font, FIELD_FLOAT, Alignment.LEFT_MIDDLE);
         return;
      }
      if (this.anchor >= 0 && this.anchor != this.caret) {
         int a = Math.min(this.anchor, this.caret);
         int b = Math.max(this.anchor, this.caret);
         if (b > start) {
            int from = Math.max(a, start);
            float sx = textX + NVGFonts.INTER.getWidth(shown.substring(start, from), FIELD_FLOAT);
            float sw = NVGFonts.INTER.getWidth(shown.substring(from, b), FIELD_FLOAT);
            vg.rectangle(sx, y + 3.0F, sw, h - 6.0F, WsaTheme.withAlpha(WsaTheme.accent(), 70));
         }
      }
      vg.text(visible, textX, y + h / 2.0F, WsaTheme.text(), font, FIELD_FLOAT, Alignment.LEFT_MIDDLE);
      if (this.focused && System.currentTimeMillis() % 1060L < 530L) {
         float cx = textX + NVGFonts.INTER.getWidth(shown.substring(start, Math.min(this.caret, shown.length())), FIELD_FLOAT);
         vg.rectangle(cx, y + 5.0F, 1.5F, h - 10.0F, WsaTheme.accentWarm());
      }
   }

   private static Color mix(Color from, Color to, float t) {
      float k = Math.clamp(t, 0.0F, 1.0F);
      return new Color(
            Math.round(WsaTheme.lerp(from.getRed(), to.getRed(), k)),
            Math.round(WsaTheme.lerp(from.getGreen(), to.getGreen(), k)),
            Math.round(WsaTheme.lerp(from.getBlue(), to.getBlue(), k)));
   }

   private void buttonStyled(NVGU vg, float x, float y, float w, float h, String label, int style, Runnable action) {
      float lx = this.localX() - this.hitDx;
      float ly = this.localY() - this.hitDy;
      boolean hovered = lx >= x && lx <= x + w && ly >= y && ly <= y + h;
      String key = label + "|" + Math.round(x) + "|" + Math.round(y + this.hitDy) + "|" + Math.round(w);
      float hover = this.animToward(key, hovered);

      if (style == STYLE_PRIMARY) {
         if (hover > 0.03F) {
            vg.roundedRectangleBorder(x - 1.5F, y - 1.5F, w + 3.0F, h + 3.0F, 5.5F, 1.0F,
                  WsaTheme.withAlpha(WsaTheme.accentWarm(), Math.round(90.0F * hover)), Border.INSIDE);
         }
         vg.roundedRectangle(x, y, w, h, WsaTheme.R_SMALL, WsaTheme.violet(Math.round(205.0F + 45.0F * hover)));
         WsaTheme.text(vg, label, x + w / 2.0F, y + h / 2.0F + 0.5F, WsaTheme.text(), 255, 12.5F, true, Alignment.CENTER_MIDDLE);
      } else if (style == STYLE_DANGER) {
         if (hover > 0.03F) {
            vg.roundedRectangle(x, y, w, h, WsaTheme.R_SMALL,
                  WsaTheme.withAlpha(WsaTheme.danger(), Math.round(34.0F * hover)));
         }
         vg.roundedRectangleBorder(x, y, w, h, WsaTheme.R_SMALL, 1.0F,
               WsaTheme.line(Math.round(110.0F + 90.0F * hover)), Border.INSIDE);
         WsaTheme.text(vg, label, x + w / 2.0F, y + h / 2.0F + 0.5F, WsaTheme.danger(),
               Math.round(165.0F + 85.0F * hover), 12.5F, true, Alignment.CENTER_MIDDLE);
      } else {
         vg.roundedRectangle(x, y, w, h, WsaTheme.R_SMALL, WsaTheme.raised(Math.round(110.0F + 80.0F * hover)));
         vg.roundedRectangleBorder(x, y, w, h, WsaTheme.R_SMALL, 1.0F,
               WsaTheme.line(Math.round(110.0F + 100.0F * hover)), Border.INSIDE);
         WsaTheme.text(vg, label, x + w / 2.0F, y + h / 2.0F + 0.5F, WsaTheme.text(),
               Math.round(185.0F + 65.0F * hover), 12.5F, true, Alignment.CENTER_MIDDLE);
      }
      this.hits.add(new Hit(x + this.hitDx, y + this.hitDy, w, h, action));
   }

   private void button(NVGU vg, float x, float y, float w, float h, String label, boolean danger, Runnable action) {
      this.buttonStyled(vg, x, y, w, h, label, danger ? STYLE_DANGER : STYLE_GHOST, action);
   }

   private float actionButton(NVGU vg, float x, float y, String label, Runnable action) {
      float w = NVGFonts.INTER_SEMIBOLD.getWidth(label, 12.5F) + 22.0F;
      this.buttonStyled(vg, x, y, w, 22.0F, label, STYLE_GHOST, action);
      return x + w;
   }

   private float localX() {
      return (this.mouseX - this.panelX) / this.panelScale;
   }

   private float localY() {
      return (this.mouseY - this.panelY) / this.panelScale;
   }

   private void close() {
      this.setFieldFocus(false);
      if (this.minecraft != null) {
         this.minecraft.gui.setScreen(this.previous);
      }
   }

   private void setFieldFocus(boolean focused) {
      this.focused = focused;
      if (this.minecraft != null) {
         this.minecraft.onTextInputFocusChange(this, focused);
      }
   }

   private void setText(String value) {
      this.text.setLength(0);
      this.text.append(value);
      this.caret = this.text.length();
      this.anchor = -1;
   }

   private void deleteSelection() {
      if (this.anchor < 0 || this.anchor == this.caret) {
         return;
      }
      int a = Math.min(this.anchor, this.caret);
      int b = Math.max(this.anchor, this.caret);
      this.text.delete(a, b);
      this.caret = a;
      this.anchor = -1;
   }

   private void insert(String value) {
      this.deleteSelection();
      this.text.insert(this.caret, value);
      this.caret += value.length();
      this.anchor = -1;
   }

   @Override
   public void onClose() {
      this.setFieldFocus(false);
   }

   @Override
   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      if (event.button() != Keys.MOUSE_BUTTON_LEFT) {
         return true;
      }
      float lx = (NanoVGManager.toScaledMouseX(event.x()) - this.panelX) / this.panelScale;
      float ly = (NanoVGManager.toScaledMouseY(event.y()) - this.panelY) / this.panelScale;
      for (Hit hit : this.hits) {
         if (lx >= hit.x() && lx <= hit.x() + hit.w() && ly >= hit.y() && ly <= hit.y() + hit.h()) {
            hit.action().run();
            return true;
         }
      }
      float fieldY = this.fieldY() + this.footerOffset;
      boolean inField = lx >= FIELD_X && lx <= FIELD_X + FIELD_W && ly >= fieldY && ly <= fieldY + FIELD_H;
      if (inField) {
         this.setFieldFocus(true);
         this.caret = this.indexAt(lx);
         if (!doubleClick) {
            this.anchor = -1;
         }
      } else {
         this.setFieldFocus(false);
      }
      return true;
   }

   private int indexAt(float lx) {
      float x = FIELD_X + 9.0F;
      String s = this.text.toString();
      int start = 0;
      float maxW = FIELD_W - 18.0F;
      while (start < s.length() && NVGFonts.INTER.getWidth(s.substring(start), FIELD_FLOAT) > maxW) {
         start++;
      }
      for (int i = start; i <= s.length(); i++) {
         float w = NVGFonts.INTER.getWidth(s.substring(start, i), FIELD_FLOAT);
         if (lx < x + w + NVGFonts.INTER.getWidth(s.substring(i, Math.min(i + 1, s.length())), FIELD_FLOAT) / 2.0F) {
            return i;
         }
      }
      return s.length();
   }

   @Override
   public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
      this.scrollTarget -= (float) verticalAmount * ROW / 2.0F;
      float listH = H - HEAD - FOOT - 6.0F;
      float maxScroll = Math.max(0.0F, wsamiawAccounts.all().size() * ROW - listH);
      this.scrollTarget = Math.clamp(this.scrollTarget, 0.0F, maxScroll);
      return true;
   }

   @Override
   public boolean keyPressed(KeyEvent event) {
      int code = event.key();
      int mods = event.modifiers();
      boolean ctrl = (mods & (Keys.MOD_CONTROL | Keys.MOD_SUPER)) != 0;
      if (this.focused) {
         if (code == InputConstants.KEY_RETURN || code == InputConstants.KEY_NUMPADENTER) {
            if (!this.text.isEmpty()) {
               wsamiawAccounts.addOffline(this.text.toString());
               this.setText("");
            }
         } else if (code == InputConstants.KEY_ESCAPE) {
            this.setFieldFocus(false);
         } else if (ctrl && code == Keys.KEY_V) {
            String clip = this.minecraft.keyboardHandler.getClipboard();
            if (clip != null) {
               this.insert(clip.replaceAll("\\s+", ""));
            }
         } else if (ctrl && code == Keys.KEY_A) {
            this.anchor = 0;
            this.caret = this.text.length();
         } else if (code == InputConstants.KEY_BACKSPACE) {
            if (this.anchor >= 0 && this.anchor != this.caret) {
               this.deleteSelection();
            } else if (this.caret > 0) {
               this.text.deleteCharAt(this.caret - 1);
               this.caret--;
            }
         } else if (code == InputConstants.KEY_DELETE) {
            if (this.anchor >= 0 && this.anchor != this.caret) {
               this.deleteSelection();
            } else if (this.caret < this.text.length()) {
               this.text.deleteCharAt(this.caret);
            }
         } else if (code == InputConstants.KEY_LEFT) {
            this.caret = Math.max(0, this.caret - 1);
            if (!this.shiftDown(mods)) {
               this.anchor = -1;
            }
         } else if (code == InputConstants.KEY_RIGHT) {
            this.caret = Math.min(this.text.length(), this.caret + 1);
            if (!this.shiftDown(mods)) {
               this.anchor = -1;
            }
         } else if (code == InputConstants.KEY_HOME) {
            this.caret = 0;
            if (!this.shiftDown(mods)) {
               this.anchor = -1;
            }
         } else if (code == InputConstants.KEY_END) {
            this.caret = this.text.length();
            if (!this.shiftDown(mods)) {
               this.anchor = -1;
            }
         }
         return true;
      }
      if (code == InputConstants.KEY_ESCAPE) {
         this.close();
         return true;
      }
      return super.keyPressed(event);
   }

   private boolean shiftDown(int mods) {
      return (mods & Keys.MOD_SHIFT) != 0;
   }

   @Override
   public boolean charTyped(CharacterEvent event) {
      if (this.focused) {
         int cp = event.codepoint();
         if (cp >= 32 && cp != 127) {
            this.insert(new String(Character.toChars(cp)));
         }
         return true;
      }
      return super.charTyped(event);
   }

   private record Hit(float x, float y, float w, float h, Runnable action) {
   }
}
