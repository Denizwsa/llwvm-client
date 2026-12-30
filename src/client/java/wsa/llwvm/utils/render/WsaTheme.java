package wsa.llwvm.utils.render;

import gg.llwvm.gui.Theme;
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
 * Shared Material 3 visual language for the Wsa/Interface layer.
 *
 * <p>Colors now come from the same dynamic tonal palettes as {@link Theme}. Surfaces are
 * flat tonal containers instead of glossy gradients, corners follow the Material shape scale
 * and colored neon glows are gone.</p>
 */
public final class WsaTheme {

   // Material 3 shape scale (extra-small 4, small 8, medium 12, large 16, extra-large 28)
   public static final float R_SMALL = 12f;
   public static final float R_HUD_SAFE = 12f;
   public static final float R_PANEL = 16f;

   public static final float RADIUS_LABEL = 8f;
   public static final float RADIUS_HUD = 12f;
   public static final float RADIUS_PANEL = R_PANEL;
   public static final float RADIUS_MENU = 24f;
   public static final float RADIUS_CONTROL = 16f;

   private static final Shader2DRenderer.GlassRequest PANEL_GLASS = Shader2DRenderer.GlassRequest.surface();
   private static final Shader2DRenderer.GlassRequest COMPACT_GLASS = Shader2DRenderer.GlassRequest.surfaceCompact();
   private static final float[] CONNECTED_BOXES = new float[512];
   private static final float[] CONNECTED_RADII = new float[512];
   private static final float[] CONNECTED_GEOMETRY = new float[1024];
   private static final float[] CORNERS = new float[4];

   private WsaTheme() {
   }

   public static boolean effectsEnabled() {
      return !ModuleManager.getModuleState(Performance.class);
   }

   /** Blur-only surface effect. The old liquid-glass refraction/tint pass is intentionally gone. */
   private static void blurSurface(NVGU vg, float x, float y, float width, float height,
                                   float radius, float opacity, float blurRadius) {
      if (!effectsEnabled() || width <= 0f || height <= 0f || opacity <= 0.001f)
         return;
      float blurAlpha = Math.clamp(0.58f + opacity * 0.34f, 0f, 0.92f);
      vg.blurRoundedRectangle(x, y, width, height, radius, blurRadius, blurAlpha);
   }

   public static Color withAlpha(Color color, int alpha) {
      if (color == null) return new Color(255, 255, 255, Math.clamp(alpha, 0, 255));
      return new Color(color.getRed(), color.getGreen(), color.getBlue(), Math.clamp(alpha, 0, 255));
   }

   // Material 3 roles -------------------------------------------------------
   public static Color bg() { return Theme.surface(); }
   public static Color panel() { return Theme.surfaceContainerHigh(); }
   public static Color raised() { return Theme.surfaceContainerHighest(); }
   public static Color line() { return Theme.outlineVariant(); }
   public static Color text() { return Theme.onSurface(); }
   public static Color muted() { return Theme.onSurfaceVariant(); }
   public static Color accent() { return Theme.primary(); }
   public static Color accentWarm() { return Theme.tertiary(); }
   public static Color danger() { return Theme.error(); }
   public static Color ok() { return Theme.success(); }
   public static Color warn() { return Theme.warning(); }

   public static Color panel(int alpha) { return Theme.surfaceContainerHigh(alpha); }
   public static Color raised(int alpha) { return Theme.surfaceContainerHighest(alpha); }
   public static Color line(int alpha) { return Theme.outlineVariant(alpha); }
   public static Color text(int alpha) { return Theme.onSurface(alpha); }
   public static Color muted(int alpha) { return Theme.onSurfaceVariant(alpha); }
   public static Color violet(int alpha) { return Theme.primary(alpha); }
   public static Color cyan(int alpha) { return Theme.tertiary(alpha); }
   public static Color danger(int alpha) { return Theme.error(alpha); }
   public static Color ok(int alpha) { return Theme.success(alpha); }
   public static Color warn(int alpha) { return Theme.warning(alpha); }
   public static Color warning(int alpha) { return Theme.warning(alpha); }
   public static Color scrollbarThumb(int alpha) { return Theme.onSurfaceVariant(alpha); }
   public static Color iconIdle(int alpha) { return Theme.onSurfaceVariant(alpha); }
   public static Color base(int alpha) { return Theme.surfaceContainerHigh(alpha); }
   public static Color accent(int alpha) { return Theme.primary(alpha); }
   public static Color accentWarm(int alpha) { return Theme.tertiary(alpha); }
   public static Color inputFocus(int alpha) { return Theme.primary(alpha); }
   public static Color sliderFill(int alpha) { return Theme.primary(alpha); }
   public static Color switchOn(int alpha) { return Theme.primary(alpha); }

   public static Color controlTrack() { return Theme.surfaceContainerHighest(); }
   public static Color knobFill() { return Theme.outline(); }
   public static Color knobOnFill() { return Theme.onPrimary(); }
   public static Color compactBackground() { return Theme.surfaceContainerHigh(); }

   /** Blur + Material scrim behind full-screen menus; opaque surface in performance mode. */
   public static void backdrop(NVGU vg, float width, float height, float blur, int veilAlpha) {
      if (!effectsEnabled() || width <= 0f || height <= 0f) {
         Theme.backdrop(vg, width, height, blur, veilAlpha);
         return;
      }
      vg.beginEffectBatch();
      vg.blurRoundedRectangle(0f, 0f, width, height, 0f,
            Math.clamp(Math.max(blur * 1.55f, blur + 6f), 0f, 24f), 0.92f);
      vg.flushEffectBatch();
      int scrim = Math.round(Math.clamp(veilAlpha, 0, 200) * 0.26f);
      vg.rectangle(0f, 0f, width, height, new Color(0, 0, 0, scrim));
   }

   /** Material surfaces use tonal elevation instead of colored glows. */
   public static void glow(NVGU vg, float x, float y, float width, float height,
         float radius, Color color, int alpha) {
      // Intentionally empty: Material 3 does not use neon halos.
   }

   /** Tonal Material surface with optional frosted glass when effects are enabled. */
   public static void panel(NVGU vg, float x, float y, float width, float height,
         float radius, int alpha, int glowAlpha) {
      if (width <= 0f || height <= 0f)
         return;
      float opacity = Math.clamp(alpha / 255f, 0f, 1f);
      boolean blur = effectsEnabled();
      if (blur)
         blurSurface(vg, x, y, width, height, radius, opacity, 18f);
      int fillAlpha = blur ? Math.round(104f * opacity) : Math.round(255f * opacity);
      vg.roundedRectangle(x, y, width, height, radius, Theme.surfaceContainerHigh(fillAlpha));
   }

   /** Material 3 has no glossy top highlights; kept as a no-op for compatibility. */
   public static void topHighlight(NVGU vg, float x, float y, float width, Color color, int alpha) {
   }

   public static void label(NVGU vg, String value, float x, float y, Color color, int alpha) {
      vg.text(value, x, y, withAlpha(color, alpha),
            NVGFonts.INTER_MEDIUM.getIdentifier(), 10f, Alignment.LEFT_TOP);
   }

   public static void text(NVGU vg, String value, float x, float y, Color color,
         int alpha, float size, boolean semibold, Alignment alignment) {
      vg.text(value, x, y, withAlpha(color, alpha),
            semibold ? NVGFonts.INTER_MEDIUM.getIdentifier() : NVGFonts.INTER.getIdentifier(),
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

   /** Material 3 standard / emphasized easing: cubic-bezier(0.2, 0, 0, 1). */
   public static float easeEmphasized(float t) {
      return cubicBezier(0.2f, 0f, 0f, 1f, t);
   }

   /** Material 3 emphasized decelerate: cubic-bezier(0.05, 0.7, 0.1, 1). */
   public static float easeEmphasizedDecelerate(float t) {
      return cubicBezier(0.05f, 0.7f, 0.1f, 1f, t);
   }

   /** Material 3 emphasized accelerate: cubic-bezier(0.3, 0, 0.8, 0.15). */
   public static float easeEmphasizedAccelerate(float t) {
      return cubicBezier(0.3f, 0f, 0.8f, 0.15f, t);
   }

   private static float cubicBezier(float x1, float y1, float x2, float y2, float t) {
      float x = Math.clamp(t, 0f, 1f);
      if (x <= 0f) return 0f;
      if (x >= 1f) return 1f;
      float lo = 0f;
      float hi = 1f;
      for (int i = 0; i < 12; i++) {
         float mid = (lo + hi) * 0.5f;
         if (bezierAxis(mid, x1, x2) < x) lo = mid;
         else hi = mid;
      }
      return bezierAxis((lo + hi) * 0.5f, y1, y2);
   }

   private static float bezierAxis(float u, float p1, float p2) {
      float inv = 1f - u;
      return 3f * inv * inv * u * p1 + 3f * inv * u * u * p2 + u * u * u;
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
      blurSurface(vg, x, y, width, height, radius, opacity, 18f);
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
      if (opacity <= 0.001f)
         return;
      Color fill = Theme.surfaceContainerHigh();
      int a = effectsEnabled()
            ? Math.clamp(Math.round((102f + offset * 0.5f) * opacity), 0, 255)
            : Math.clamp(Math.round(255f * opacity) + offset, 0, 255);
      vg.roundedRectangle(x, y, width, height, radius, withAlpha(fill, a));
   }

   public static void renderCompactEffects(NVGU vg, float x, float y, float width, float height,
         float radius, float alpha) {
      if (!effectsEnabled() || width <= 0f || height <= 0f)
         return;
      float opacity = Math.clamp(alpha, 0f, 1f);
      blurSurface(vg, x, y, width, height, radius, opacity, 14f);
   }

   public static void renderCompact(NVGU vg, float x, float y, float width, float height,
         float radius, float alpha) {
      renderCompact(vg, x, y, width, height, radius, alpha, 0);
   }

   public static void renderCompact(NVGU vg, float x, float y, float width, float height,
         float radius, float alpha, int offset) {
      float opacity = Math.clamp(alpha, 0f, 1f);
      if (opacity <= 0.001f)
         return;
      int a = effectsEnabled()
            ? Math.clamp(Math.round((94f + offset * 0.5f) * opacity), 0, 255)
            : Math.clamp(Math.round(255f * opacity) + offset, 0, 255);
      vg.roundedRectangle(x, y, width, height, radius, Theme.surfaceContainerHigh(a));
   }

   public static void renderCompact(NVGU vg, float x, float y, float width, float height,
         float tl, float tr, float br, float bl, float alpha) {
      renderCompact(vg, x, y, width, height, tl, tr, br, bl, alpha, 0);
   }

   public static void renderCompact(NVGU vg, float x, float y, float width, float height,
         float tl, float tr, float br, float bl, float alpha, int offset) {
      float opacity = Math.clamp(alpha, 0f, 1f);
      if (opacity <= 0.001f)
         return;
      int a = effectsEnabled()
            ? Math.clamp(Math.round((94f + offset * 0.5f) * opacity), 0, 255)
            : Math.clamp(Math.round(255f * opacity) + offset, 0, 255);
      vg.roundedRectangle(x, y, width, height, tl, tr, br, bl, Theme.surfaceContainerHigh(a));
   }

   /** Connected glass for a stepped column of variable-width rows. */
   public static void renderConnectedEffects(NVGU vg, List<? extends ConnectedGlassRect> entries,
         float radius, float alpha) {
      if (!effectsEnabled() || entries == null || entries.isEmpty())
         return;
      float opacity = Math.clamp(alpha, 0f, 1f);
      if (opacity <= 0.001f)
         return;
      for (ConnectedGlassRect entry : entries) {
         if (entry == null || entry.width() <= 0f || entry.height() <= 0f)
            continue;
         blurSurface(vg, entry.x(), entry.y(), entry.width(), entry.height(), radius, opacity, 14f);
      }
   }

   /** Tonal connected surface for a stepped column of variable-width rows. */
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
         vg.roundedRectangles(CONNECTED_GEOMETRY, written,
               Theme.surfaceContainerHigh(effectsEnabled() ? Math.round(100f * opacity) : Math.round(255f * opacity)));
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
