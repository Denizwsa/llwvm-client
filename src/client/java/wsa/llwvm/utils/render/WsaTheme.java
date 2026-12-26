package wsa.llwvm.utils.render;

import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.hacks.features.render.Performance;
import wsa.llwvm.utils.nanovg.NVGFonts;
import java.awt.Color;
import java.util.List;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;
import org.nvgu.util.Border;
import org.nvgu.util.LinearGradientDirection;

/**
 * Shared Wsa visual language: translucent glass/blur surfaces, hairline edges,
 * violet/cyan accents and eased animation helpers.
 */
public final class WsaTheme {

   public static final Color BG = new Color(0x0B, 0x0C, 0x11);
   public static final Color PANEL = new Color(0x14, 0x16, 0x1F);
   public static final Color RAISED = new Color(0x1B, 0x1E, 0x29);
   public static final Color LINE = new Color(0x27, 0x2B, 0x3A);
   public static final Color TEXT = new Color(0xF1, 0xF2, 0xF7);
   public static final Color MUTED = new Color(0x86, 0x8C, 0x9E);
   public static final Color VIOLET = new Color(0x9B, 0x7C, 0xFF);
   public static final Color CYAN = new Color(0x4D, 0xE2, 0xFF);
   public static final Color DANGER = new Color(0xF0, 0x5A, 0x67);
   public static final Color OK = new Color(0x55, 0xE0, 0x9A);
   public static final Color WARNING = new Color(0xF2, 0xC2, 0x5A);

   public static final float R_SMALL = 4f;
   public static final float R_HUD_SAFE = 4f;
   public static final float R_PANEL = 6f;

   private static final Shader2DRenderer.GlassRequest PANEL_GLASS = Shader2DRenderer.GlassRequest.panel();
   private static final Shader2DRenderer.GlassRequest COMPACT_GLASS = Shader2DRenderer.GlassRequest.compact();
   private static final float[] CONNECTED_BOXES = new float[512];
   private static final float[] CONNECTED_RADII = new float[512];
   private static final float[] CONNECTED_GEOMETRY = new float[1024];
   private static final float[] CORNERS = new float[4];

   private WsaTheme() {
   }

   public static boolean effectsEnabled() {
      return !ModuleManager.getModuleState(Performance.class);
   }

   public static Color withAlpha(Color color, int alpha) {
      return new Color(color.getRed(), color.getGreen(), color.getBlue(), Math.clamp(alpha, 0, 255));
   }

   public static Color panel(int alpha) { return withAlpha(PANEL, alpha); }
   public static Color raised(int alpha) { return withAlpha(RAISED, alpha); }
   public static Color line(int alpha) { return withAlpha(LINE, alpha); }
   public static Color text(int alpha) { return withAlpha(TEXT, alpha); }
   public static Color muted(int alpha) { return withAlpha(MUTED, alpha); }
   public static Color violet(int alpha) { return withAlpha(VIOLET, alpha); }
   public static Color cyan(int alpha) { return withAlpha(CYAN, alpha); }
   public static Color danger(int alpha) { return withAlpha(DANGER, alpha); }
   public static Color warn(int alpha) { return withAlpha(WARNING, alpha); }
   public static Color warning(int alpha) { return warn(alpha); }
   public static Color scrollbarThumb(int alpha) { return violet(alpha); }
   public static Color iconIdle(int alpha) { return muted(alpha); }
   public static Color base(int alpha) { return panel(alpha); }
   public static Color accent(int alpha) { return violet(alpha); }
   public static Color accentWarm(int alpha) { return cyan(alpha); }
   public static Color inputFocus(int alpha) { return cyan(alpha); }
   public static Color sliderFill(int alpha) { return violet(alpha); }
   public static Color switchOn(int alpha) { return violet(alpha); }
   public static final Color CONTROL_TRACK = withAlpha(LINE, 210);
   public static final Color KNOB_FILL = TEXT;
   public static final Color KNOB_ON_FILL = BG;

   public static final Color ACCENT = VIOLET;
   public static final Color ACCENT_WARM = CYAN;
   public static final Color COMPACT_BACKGROUND = withAlpha(RAISED, 74);
   public static final float RADIUS_LABEL = 3f;
   public static final float RADIUS_HUD = 4f;
   public static final float RADIUS_PANEL = R_PANEL;
   public static final float RADIUS_MENU = R_PANEL;
   public static final float RADIUS_CONTROL = R_SMALL;

   /** Blur + subtle dark veil behind full-screen menus. */
   public static void backdrop(NVGU vg, float width, float height, float blur, int veilAlpha) {
      if (effectsEnabled()) {
         vg.beginEffectBatch();
         vg.blurRoundedRectangle(0f, 0f, width, height, 0f, blur, 0.65f);
         vg.flushEffectBatch();
      }
      if (veilAlpha > 0)
         vg.rectangle(0f, 0f, width, height, withAlpha(BG, veilAlpha));
   }

   /** Soft outer glow behind a rounded box; call before drawing the box. */
   public static void glow(NVGU vg, float x, float y, float width, float height,
         float radius, Color color, int alpha) {
      if (alpha <= 0 || !effectsEnabled())
         return;
      vg.shadowRoundedRectangle(x, y, width, height, radius, 18f, 3f, 0f, 0f,
            withAlpha(color, Math.min(255, alpha)));
   }

   /** Translucent glass panel with hairline edge and optional violet glow. */
   public static void panel(NVGU vg, float x, float y, float width, float height,
         float radius, int alpha, int glowAlpha) {
      if (width <= 0f || height <= 0f)
         return;
      float opacity = Math.clamp(alpha / 255f, 0f, 1f);
      if (glowAlpha > 0)
         glow(vg, x, y, width, height, radius, VIOLET, glowAlpha);
      if (effectsEnabled())
         vg.liquidGlassRoundedRectangle(x, y, width, height, radius, opacity, PANEL_GLASS);
      vg.roundedRectangle(x, y, width, height, radius,
            vg.linearGradient(x, y, width, height, Math.max(1f, height),
                  withAlpha(BG, (int) (54 * opacity)), withAlpha(BG, (int) (86 * opacity)),
                  LinearGradientDirection.TOP_TO_BOTTOM));
      vg.roundedRectangleBorder(x, y, width, height, radius, 1f,
            line((int) (210 * opacity)), Border.INSIDE);
   }

   public static void topHighlight(NVGU vg, float x, float y, float width, Color color, int alpha) {
      vg.line(x + 1f, y + 0.5f, x + width - 1f, y + 0.5f, 1f, withAlpha(color, alpha));
   }

   public static void label(NVGU vg, String value, float x, float y, Color color, int alpha) {
      vg.text(value.toUpperCase(java.util.Locale.ROOT), x, y, withAlpha(color, alpha),
            NVGFonts.INTER_SEMIBOLD.getIdentifier(), 10f, Alignment.LEFT_TOP);
   }

   public static void text(NVGU vg, String value, float x, float y, Color color,
         int alpha, float size, boolean semibold, Alignment alignment) {
      vg.text(value, x, y, withAlpha(color, alpha),
            semibold ? NVGFonts.INTER_SEMIBOLD.getIdentifier() : NVGFonts.INTER.getIdentifier(),
            size, alignment);
   }

   public static float easeOutCubic(float t) {
      float c = Math.clamp(t, 0f, 1f);
      return 1f - (1f - c) * (1f - c) * (1f - c);
   }

   public static float easeOutQuart(float t) {
      float c = Math.clamp(t, 0f, 1f);
      return 1f - (1f - c) * (1f - c) * (1f - c) * (1f - c);
   }

   public static float lerp(float from, float to, float t) {
      return from + (to - from) * Math.clamp(t, 0f, 1f);
   }

   public static float approach(float current, float target, float deltaSeconds, float speed) {
      float t = 1f - (float) Math.exp(-speed * Math.max(0f, deltaSeconds));
      return lerp(current, target, t);
   }

   // ---- Compatibility surface for secondary panels ----

   public interface ConnectedGlassRect {
      float x();
      float y();
      float width();
      float height();
      default boolean hasExplicitCorners() { return false; }
      default float topLeftRadius() { return R_SMALL; }
      default float topRightRadius() { return R_SMALL; }
      default float bottomRightRadius() { return R_SMALL; }
      default float bottomLeftRadius() { return R_SMALL; }
   }

   public static void renderPanelEffects(NVGU vg, float x, float y, float width, float height,
         float radius, float alpha) {
      if (!effectsEnabled() || width <= 0f || height <= 0f)
         return;
      float opacity = Math.clamp(alpha, 0f, 1f);
      if (opacity > 0.001f)
         vg.liquidGlassRoundedRectangle(x, y, width, height, radius, opacity, PANEL_GLASS);
   }

   public static void renderPanel(NVGU vg, float x, float y, float width, float height,
         float radius, float alpha) {
      renderPanel(vg, x, y, width, height, radius, alpha, 0);
   }

   public static void renderPanel(NVGU vg, float x, float y, float width, float height,
         float radius, float alpha, int offset) {
      if (width <= 0f || height <= 0f)
         return;
      float opacity = Math.clamp(alpha, 0f, 1f);
      vg.roundedRectangle(x, y, width, height, radius,
            vg.linearGradient(x, y, width, height, Math.max(1f, height),
                  withAlpha(BG, Math.clamp((int) (54 * opacity) + offset, 0, 255)),
                  withAlpha(BG, Math.clamp((int) (86 * opacity) + offset, 0, 255)),
                  LinearGradientDirection.TOP_TO_BOTTOM));
      vg.roundedRectangleBorder(x, y, width, height, radius, 1f,
            line((int) (200 * opacity)), Border.INSIDE);
   }

   public static void renderCompactEffects(NVGU vg, float x, float y, float width, float height,
         float radius, float alpha) {
      if (!effectsEnabled() || width <= 0f || height <= 0f)
         return;
      float opacity = Math.clamp(alpha, 0f, 1f);
      if (opacity > 0.001f)
         vg.liquidGlassRoundedRectangle(x, y, width, height, radius, opacity, COMPACT_GLASS);
   }

   public static void renderCompact(NVGU vg, float x, float y, float width, float height,
         float radius, float alpha) {
      renderCompact(vg, x, y, width, height, radius, alpha, 0);
   }

   public static void renderCompact(NVGU vg, float x, float y, float width, float height,
         float radius, float alpha, int offset) {
      vg.roundedRectangle(x, y, width, height, radius,
            withAlpha(RAISED, Math.clamp((int) (74 * Math.clamp(alpha, 0f, 1f)) + offset, 0, 255)));
   }

   public static void renderCompact(NVGU vg, float x, float y, float width, float height,
         float tl, float tr, float br, float bl, float alpha) {
      renderCompact(vg, x, y, width, height, tl, tr, br, bl, alpha, 0);
   }

   public static void renderCompact(NVGU vg, float x, float y, float width, float height,
         float tl, float tr, float br, float bl, float alpha, int offset) {
      vg.roundedRectangle(x, y, width, height, tl, tr, br, bl,
            withAlpha(RAISED, Math.clamp((int) (74 * Math.clamp(alpha, 0f, 1f)) + offset, 0, 255)));
   }

   /** Connected glass for a stepped column of variable-width rows. */
   public static void renderConnectedEffects(NVGU vg, List<? extends ConnectedGlassRect> entries,
         float radius, float alpha) {
      if (!effectsEnabled() || entries == null || entries.isEmpty())
         return;
      int written = packConnected(entries, radius);
      float opacity = Math.clamp(alpha, 0f, 1f);
      if (written > 0 && opacity > 0.001f)
         vg.liquidGlassConnectedRoundedRectangles(CONNECTED_BOXES, CONNECTED_RADII, written, opacity, COMPACT_GLASS);
   }

   /** Translucent connected body for a stepped column of variable-width rows. */
   public static void renderConnected(NVGU vg, List<? extends ConnectedGlassRect> entries,
         float radius, float alpha) {
      if (entries == null || entries.isEmpty())
         return;
      float opacity = Math.clamp(alpha, 0f, 1f);
      if (opacity <= 0.001f)
         return;
      int written = 0;
      for (int i = 0; i < entries.size() && written < CONNECTED_GEOMETRY.length / 8; i++) {
         ConnectedGlassRect e = entries.get(i);
         if (e == null || e.width() <= 0f || e.height() <= 0f)
            continue;
         writeCorners(entries, i, radius, CORNERS);
         int o = written * 8;
         CONNECTED_GEOMETRY[o] = e.x();
         CONNECTED_GEOMETRY[o + 1] = e.y();
         CONNECTED_GEOMETRY[o + 2] = e.width();
         CONNECTED_GEOMETRY[o + 3] = e.height();
         CONNECTED_GEOMETRY[o + 4] = CORNERS[0];
         CONNECTED_GEOMETRY[o + 5] = CORNERS[1];
         CONNECTED_GEOMETRY[o + 6] = CORNERS[2];
         CONNECTED_GEOMETRY[o + 7] = CORNERS[3];
         written++;
      }
      if (written > 0)
         vg.roundedRectangles(CONNECTED_GEOMETRY, written, withAlpha(RAISED, (int) (68 * opacity)));
   }

   private static int packConnected(List<? extends ConnectedGlassRect> entries, float radius) {
      int written = 0;
      for (int i = 0; i < entries.size() && written < CONNECTED_BOXES.length / 4; i++) {
         ConnectedGlassRect e = entries.get(i);
         if (e == null || e.width() <= 0f || e.height() <= 0f)
            continue;
         int o = written * 4;
         CONNECTED_BOXES[o] = e.x();
         CONNECTED_BOXES[o + 1] = e.y();
         CONNECTED_BOXES[o + 2] = e.width();
         CONNECTED_BOXES[o + 3] = e.height();
         writeCorners(entries, i, radius, CORNERS);
         CONNECTED_RADII[o] = CORNERS[0];
         CONNECTED_RADII[o + 1] = CORNERS[1];
         CONNECTED_RADII[o + 2] = CORNERS[2];
         CONNECTED_RADII[o + 3] = CORNERS[3];
         written++;
      }
      return written;
   }

   private static void writeCorners(List<? extends ConnectedGlassRect> entries, int i, float radius, float[] out) {
      ConnectedGlassRect e = entries.get(i);
      if (e.hasExplicitCorners()) {
         out[0] = e.topLeftRadius();
         out[1] = e.topRightRadius();
         out[2] = e.bottomRightRadius();
         out[3] = e.bottomLeftRadius();
         return;
      }
      ConnectedGlassRect prev = i > 0 ? entries.get(i - 1) : null;
      ConnectedGlassRect next = i + 1 < entries.size() ? entries.get(i + 1) : null;
      out[0] = exposedCorner(prev, e.x(), radius);
      out[1] = exposedCorner(prev, e.x() + e.width(), radius);
      out[2] = exposedCorner(next, e.x() + e.width(), radius);
      out[3] = exposedCorner(next, e.x(), radius);
   }

   private static float exposedCorner(ConnectedGlassRect neighbour, float cornerX, float radius) {
      if (neighbour == null)
         return radius;
      float left = neighbour.x();
      float right = left + neighbour.width();
      if (cornerX >= left - 0.5f && cornerX <= right + 0.5f)
         return 0f;
      return Math.min(radius, cornerX < left ? left - cornerX : cornerX - right);
   }

   public static void renderControlEffects(NVGU vg, float x, float y, float width, float height,
         float radius, float alpha) {
      renderCompactEffects(vg, x, y, width, height, radius, alpha);
   }

   public static void renderControlEffects(NVGU vg, float x, float y, float width, float height,
         float radius, float alpha, float brightness) {
      renderCompactEffects(vg, x, y, width, height, radius, alpha);
   }

   public static void renderControlDarkEffects(NVGU vg, float x, float y, float width, float height,
         float radius, float alpha) {
      renderCompactEffects(vg, x, y, width, height, radius, alpha);
   }
}
