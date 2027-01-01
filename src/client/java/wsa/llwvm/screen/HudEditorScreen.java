package wsa.llwvm.screen;

import wsa.llwvm.Client;
import wsa.llwvm.feature.hud.HudLayout;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.nanovg.MaterialIcon;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import gg.llwvm.gui.Theme;
import wsa.llwvm.utils.render.WsaTheme;
import java.awt.Color;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;
import org.nvgu.util.Border;

/** Interactive HUD layout editor: drag elements, drag edges to resize. */
public final class HudEditorScreen extends Screen {

   private static final float HANDLE = 8f;
   private static final float LABEL_W = 96f;
   private static final float LABEL_H = 16f;

   private final Screen previous;
   private String selected;
   private String hovered;
   private int handle = -1;
   private boolean dragging;
   private float startX;
   private float startY;
   private float startPlacementX;
   private float startPlacementY;
   private float startScale;
   private float startW;
   private float startH;
   private float mouseX;
   private float mouseY;

   public HudEditorScreen(Screen previous) {
      super(Component.literal("HUD Editor"));
      this.previous = previous;
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }

   @Override
   public void onClose() {
      HudLayout.save();
   }

   @Override
   public void extractRenderState(GuiGraphicsExtractor context) {
      if (Client.nanoVgManager == null)
         return;
      this.mouseX = NanoVGManager.toScaledMouseX(context.mouseX());
      this.mouseY = NanoVGManager.toScaledMouseY(context.mouseY());
      this.hovered = this.hitElement(this.mouseX, this.mouseY);
      Client.nanoVgManager.loadOverlayLayer(this::render);
   }

   private void render(NVGU vg) {
      float sw = NanoVGManager.getScaledScreenWidth();
      float sh = NanoVGManager.getScaledScreenHeight();

      for (int i = 0; i < HudLayout.IDS.length; i++) {
         String id = HudLayout.IDS[i];
         float[] b = this.boundsOf(id, sw, sh);
         if (b == null)
            continue;
         boolean isSelected = id.equals(this.selected);
         boolean isHovered = id.equals(this.hovered);
         Color accent = isSelected ? Theme.accent() : Theme.muted();
         int alpha = isSelected ? 220 : isHovered ? 165 : 95;

         this.renderPreview(vg, id, b, isSelected || isHovered);
         vg.roundedRectangleBorder(b[0] - 2f, b[1] - 2f, b[2] + 4f, b[3] + 4f, 3f, 1f,
               WsaTheme.withAlpha(accent, alpha), Border.INSIDE);
         if (isSelected)
            WsaTheme.glow(vg, b[0] - 2f, b[1] - 2f, b[2] + 4f, b[3] + 4f, 3f, Theme.accent(), 35);

         float labelX = Math.max(2f, b[0]);
         float labelY = b[1] - LABEL_H - 3f < 0 ? b[1] + b[3] + 3f : b[1] - LABEL_H - 3f;
         vg.roundedRectangle(labelX, labelY, LABEL_W, LABEL_H, 2f, WsaTheme.withAlpha(Theme.panel(), 215));
         vg.roundedRectangleBorder(labelX, labelY, LABEL_W, LABEL_H, 2f, 1f,
               WsaTheme.withAlpha(accent, alpha), Border.INSIDE);
         WsaTheme.label(vg, HudLayout.LABELS[i], labelX + 5f, labelY + 4f, isSelected ? Theme.accent() : Theme.text(), 240);

         if (isSelected)
            this.renderHandles(vg, b);
      }

      float barY = sh - 30f;
      vg.roundedRectangle(8f, barY, Math.min(sw - 16f, 640f), 22f, 3f, WsaTheme.withAlpha(Theme.panel(), 225));
      vg.roundedRectangleBorder(8f, barY, Math.min(sw - 16f, 640f), 22f, 3f, 1f, Theme.line(220), Border.INSIDE);
      WsaTheme.label(vg, "HUD EDITOR   DRAG MOVE   EDGES RESIZE   RIGHT-CLICK RESET   ESC DONE",
            16f, barY + 6f, Theme.muted(), 235);
      float resetX = 8f + Math.min(sw - 16f, 640f) - 74f;
      vg.roundedRectangle(resetX, barY + 3f, 68f, 16f, 2f, WsaTheme.withAlpha(Theme.danger(), 55));
      WsaTheme.label(vg, "RESET ALL", resetX + 8f, barY + 7f, Theme.danger(), 235);
   }

   /** Live-looking preview inside each widget box so the editor never shows empty outlines. */
   private void renderPreview(NVGU vg, String id, float[] b, boolean emphasized) {
      if (b[2] < 8f || b[3] < 8f)
         return;
      float x = b[0];
      float y = b[1];
      float w = b[2];
      float h = b[3];
      float s = Math.max(0.45f, Math.min(2.2f, h / 86f));
      int a = emphasized ? 235 : 205;
      if (HudLayout.SCOREBOARD.equals(id)) {
         vg.roundedRectangle(x, y, w, h, 8f, WsaTheme.withAlpha(Theme.panel(), a));
         WsaTheme.text(vg, "SCOREBOARD", x + w * 0.5f, y + 7f * s, Theme.text(), 230,
               7.4f * s, true, Alignment.CENTER_MIDDLE);
         float rowH = Math.max(5f, (h - 18f * s) / 5f);
         for (int i = 0; i < 5; i++) {
            float ry = y + 14f * s + i * rowH;
            float lineW = Math.max(8f, (i % 3 == 0 ? 0.78f : 0.62f) * (w - 14f));
            vg.roundedRectangle(x + 7f, ry, lineW, Math.max(2f, rowH * 0.34f), 1.5f,
                  WsaTheme.withAlpha(i == 0 ? Theme.accent() : Theme.muted(), 200 - i * 18));
         }
      } else if (HudLayout.SPOTIFY.equals(id)) {
         vg.roundedRectangle(x, y, w, h, 14f, WsaTheme.withAlpha(Theme.panel(), a));
         float art = Math.max(8f, h - 14f);
         vg.roundedRectangle(x + 7f, y + 7f, art, art, 9f,
               WsaTheme.withAlpha(Theme.primaryContainer(), 230));
         WsaTheme.text(vg, MaterialIcon.MUSIC_NOTE, x + 7f + art * 0.5f, y + 7f + art * 0.5f,
               Theme.onPrimaryContainer(), 230, art * 0.4f, false, Alignment.CENTER_MIDDLE);
         float tx = x + 7f + art + 9f;
         float tw = Math.max(10f, x + w - 10f - tx);
         vg.roundedRectangle(tx, y + 17f * Math.max(0.7f, s * 0.5f), tw * 0.86f, Math.max(3f, 5f * s),
               2f, WsaTheme.withAlpha(Theme.text(), 220));
         vg.roundedRectangle(tx, y + 30f * Math.max(0.7f, s * 0.5f), tw * 0.58f, Math.max(2f, 3.4f * s),
               2f, WsaTheme.withAlpha(Theme.muted(), 200));
         vg.roundedRectangle(tx, y + h - 23f, tw, 3.2f, 1.6f,
               WsaTheme.withAlpha(Theme.track(), 230));
         vg.roundedRectangle(tx, y + h - 23f, tw * 0.42f, 3.2f, 1.6f, Theme.accent());
      } else if (HudLayout.WATERMARK.equals(id) || HudLayout.ARRAYLIST.equals(id)
            || HudLayout.INFO.equals(id) || HudLayout.TARGET_HUD.equals(id)) {
         vg.roundedRectangle(x, y, w, h, Math.min(10f, h * 0.35f),
               WsaTheme.withAlpha(Theme.panel(), a));
         float rows = Math.max(1f, Math.min(4f, h / 16f));
         for (int i = 0; i < rows; i++) {
            float ry = y + 7f + i * ((h - 12f) / Math.max(1f, rows));
            float rw = Math.max(8f, w * (i == 0 ? 0.62f : 0.4f + (i % 3) * 0.1f));
            vg.roundedRectangle(x + 7f, ry, rw, 3.4f, 1.7f,
                  WsaTheme.withAlpha(i == 0 ? Theme.accent() : Theme.muted(), 195 - i * 14));
         }
      } else {
         vg.roundedRectangle(x, y, w, h, Math.min(12f, h * 0.4f),
               WsaTheme.withAlpha(Theme.panel(), a));
      }
   }

   private void renderHandles(NVGU vg, float[] b) {
      float[] xs = {b[0] - 2f, b[0] + b[2] / 2f, b[0] + b[2] + 2f};
      float[] ys = {b[1] - 2f, b[1] + b[3] / 2f, b[1] + b[3] + 2f};
      for (int iy = 0; iy < 3; iy++) {
         for (int ix = 0; ix < 3; ix++) {
            if (ix == 1 && iy == 1)
               continue;
            vg.roundedRectangle(xs[ix] - HANDLE / 2f, ys[iy] - HANDLE / 2f, HANDLE, HANDLE, 1f,
                  WsaTheme.withAlpha(Theme.accent(), 210));
         }
      }
   }

   /** Returns 0..8 for the selected element's handles, or -1. */
   private float[] boundsOf(String id, float sw, float sh) {
      float[] natural = HudLayout.bounds(id);
      if (natural != null)
         return natural;
      float[] fb = switch (id) {
         case HudLayout.ARRAYLIST -> new float[]{sw - 154f, 12f, 142f, 64f};
         case HudLayout.SCOREBOARD -> new float[]{sw - 162f, 84f, 150f, 86f};
         case HudLayout.MINIMAP -> new float[]{sw - 128f, sh - 148f, 116f, 116f};
         case HudLayout.WATERMARK -> new float[]{12f, 12f, 150f, 26f};
         case HudLayout.TARGET_HUD -> new float[]{24f, 120f, 188f, 52f};
         case HudLayout.INFO -> new float[]{sw - 156f, 180f, 144f, 72f};
         case HudLayout.DYNAMIC_ISLAND -> new float[]{(sw - 108f) * 0.5f, 8f, 108f, 28f};
         case HudLayout.SPOTIFY -> new float[]{12f, Math.max(12f, sh - 120f), 268f, 78f};
         default -> new float[]{sw * 0.5f - 60f, sh * 0.5f - 20f, 120f, 40f};
      };
      HudLayout.Placement p = HudLayout.get(id);
      if (p == null)
         return fb;
      return new float[]{p.x, p.y, fb[2] * p.scale, fb[3] * p.scale};
   }

   private float[] boundsOf(String id) {
      return boundsOf(id, NanoVGManager.getScaledScreenWidth(), NanoVGManager.getScaledScreenHeight());
   }

   private int hitHandle(float mx, float my) {
      if (this.selected == null)
         return -1;
      float[] b = this.boundsOf(this.selected);
      if (b == null)
         return -1;
      float[] xs = {b[0] - 2f, b[0] + b[2] / 2f, b[0] + b[2] + 2f};
      float[] ys = {b[1] - 2f, b[1] + b[3] / 2f, b[1] + b[3] + 2f};
      for (int iy = 0; iy < 3; iy++) {
         for (int ix = 0; ix < 3; ix++) {
            if (ix == 1 && iy == 1)
               continue;
            if (Math.abs(mx - xs[ix]) <= HANDLE && Math.abs(my - ys[iy]) <= HANDLE)
               return iy * 3 + ix;
         }
      }
      return -1;
   }

   private String hitElement(float mx, float my) {
      for (int i = HudLayout.IDS.length - 1; i >= 0; i--) {
         String id = HudLayout.IDS[i];
         float[] b = this.boundsOf(id);
         if (b != null && mx >= b[0] - 2f && mx <= b[0] + b[2] + 2f
               && my >= b[1] - 2f && my <= b[1] + b[3] + 2f)
            return id;
      }
      return null;
   }

   private boolean inResetAll(float mx, float my) {
      float sw = NanoVGManager.getScaledScreenWidth();
      float sh = NanoVGManager.getScaledScreenHeight();
      float barW = Math.min(sw - 16f, 640f);
      return mx >= 8f + barW - 74f && mx <= 8f + barW - 6f && my >= sh - 27f && my <= sh - 11f;
   }

   @Override
   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      float mx = NanoVGManager.toScaledMouseX(event.x());
      float my = NanoVGManager.toScaledMouseY(event.y());
      if (event.button() == Keys.MOUSE_BUTTON_LEFT && this.inResetAll(mx, my)) {
         HudLayout.resetAll();
         return true;
      }

      int handle = this.hitHandle(mx, my);
      if (handle >= 0 && event.button() == Keys.MOUSE_BUTTON_LEFT) {
         this.startDrag(mx, my, handle);
         return true;
      }

      String hit = this.hitElement(mx, my);
      if (hit == null)
         return true;
      if (event.button() == Keys.MOUSE_BUTTON_RIGHT) {
         HudLayout.reset(hit);
         if (hit.equals(this.selected))
            this.selected = null;
         return true;
      }
      if (event.button() == Keys.MOUSE_BUTTON_LEFT) {
         this.selected = hit;
         this.startDrag(mx, my, -1);
      }
      return true;
   }

   private void startDrag(float mx, float my, int handle) {
      float[] b = this.boundsOf(this.selected);
      if (b == null)
         return;
      HudLayout.Placement p = HudLayout.get(this.selected);
      this.dragging = true;
      this.handle = handle;
      this.startX = mx;
      this.startY = my;
      this.startPlacementX = p != null ? p.x : b[0];
      this.startPlacementY = p != null ? p.y : b[1];
      this.startScale = p != null ? p.scale : 1f;
      this.startW = b[2];
      this.startH = b[3];
   }

   @Override
   public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
      if (!this.dragging || this.selected == null)
         return super.mouseDragged(event, deltaX, deltaY);
      float mx = NanoVGManager.toScaledMouseX(event.x());
      float my = NanoVGManager.toScaledMouseY(event.y());
      float dx = mx - this.startX;
      float dy = my - this.startY;

      if (this.handle < 0) {
         HudLayout.set(this.selected, this.startPlacementX + dx, this.startPlacementY + dy, this.startScale);
      } else {
         int ix = this.handle % 3;
         int iy = this.handle / 3;
         float scale = this.startScale;
         if (ix != 1 && this.startW > 1f) {
            float targetW = this.startW + (ix == 2 ? dx : -dx);
            scale = Math.max(0.4f, Math.min(2.5f, targetW / (this.startW / this.startScale)));
         } else if (iy != 1 && this.startH > 1f) {
            float targetH = this.startH + (iy == 2 ? dy : -dy);
            scale = Math.max(0.4f, Math.min(2.5f, targetH / (this.startH / this.startScale)));
         }
         float x = this.startPlacementX;
         float y = this.startPlacementY;
         if (ix == 0)
            x = this.startPlacementX + (this.startW - this.startW * scale / this.startScale);
         if (iy == 0)
            y = this.startPlacementY + (this.startH - this.startH * scale / this.startScale);
         HudLayout.set(this.selected, x, y, scale);
      }
      return true;
   }

   @Override
   public boolean mouseReleased(MouseButtonEvent event) {
      if (this.dragging) {
         this.dragging = false;
         this.handle = -1;
         HudLayout.save();
      }
      return super.mouseReleased(event);
   }

   @Override
   public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
      if (event.key() == Keys.KEY_ESCAPE) {
         HudLayout.save();
         if (this.minecraft != null)
            this.minecraft.gui.setScreen(this.previous);
         return true;
      }
      return super.keyPressed(event);
   }
}
