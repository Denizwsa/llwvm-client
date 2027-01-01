package gg.llwvm.gui;

import com.mojang.blaze3d.platform.NativeImage;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.resources.Identifier;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;
import org.nvgu.util.Border;
import wsa.llwvm.util.account.AccountSkin;
import wsa.llwvm.utils.nanovg.MaterialIcon;
import wsa.llwvm.utils.nanovg.NVGFonts;
import wsa.llwvm.utils.render.TexturePixels;
import wsa.llwvm.utils.render.WsaTheme;

/** Shared Material 3 drawing primitives for the NanoVG screens. */
final class GuiKit {
    private GuiKit() {}

    static Color a(Color color, int alpha) {
        if (color == null) return new Color(255, 255, 255, Math.clamp(alpha, 0, 255));
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), Math.clamp(alpha, 0, 255));
    }

    static void icon(NVGU vg, String glyph, float x, float y, float size, Color color, int alpha, Alignment align) {
        vg.text(glyph, x, y, a(color, alpha), NVGFonts.ICON.getIdentifier(), size, align);
    }

    static void hairline(NVGU vg, float x1, float x2, float y, int alpha) {
        vg.line(x1, y, x2, y, 1f, a(Theme.outlineVariant(), alpha));
    }

    static boolean glass() {
        return WsaTheme.effectsEnabled();
    }

    /** Translucent tonal surface in glass mode, fully opaque when Performance is enabled. */
    static Color surface(Color color, int glassAlpha) {
        Color base = color == null ? Theme.surfaceContainerHigh() : color;
        if (!glass()) return a(base, 255);
        int readable = Math.clamp(Math.round(112f + glassAlpha * 0.60f), 180, 240);
        return a(base, readable);
    }

    static void glow(NVGU vg, float x, float y, float w, float h, float radius, Color color, int alpha) {
        // Material 3 uses tonal elevation instead of colored glows.
    }

    /** M3 filled card: frosted tonal surface in glass mode, opaque in Performance mode. */
    static void card(NVGU vg, float x, float y, float w, float h, float radius,
                     Color fill, int fillAlpha, int borderAlpha) {
        if (w <= 0f || h <= 0f) return;
        if (glass()) {
            Color base = Theme.mix(Theme.surfaceContainerHigh(), Theme.primaryContainer(), 0.07f);
            int alpha = Math.clamp(Math.round(150f + fillAlpha * 0.38f), 200, 232);
            vg.roundedRectangle(x, y, w, h, radius, a(base, alpha));
            if (borderAlpha > 0) {
                vg.roundedRectangleBorder(x, y, w, h, radius, 1f,
                        a(Theme.outlineVariant(), Math.clamp(Math.round(borderAlpha * 0.75f), 0, 168)),
                        Border.INSIDE);
            }
        } else {
            vg.roundedRectangle(x, y, w, h, radius, a(Theme.surfaceContainerHigh(), 255));
            if (borderAlpha > 0) {
                vg.roundedRectangleBorder(x, y, w, h, radius, 1f,
                        a(Theme.outlineVariant(), 145), Border.INSIDE);
            }
        }
    }

    static void card(NVGU vg, float x, float y, float w, float h, float radius) {
        card(vg, x, y, w, h, radius, Theme.input(), 255, 0);
    }
    /** Strong frosted-glass panel for screens outside the ClickGui. */
    static void glassPanel(NVGU vg, float x, float y, float w, float h, float radius, int alpha) {
        if (w <= 0f || h <= 0f) return;
        if (glass()) {
            vg.beginEffectBatch();
            WsaTheme.renderPanelEffects(vg, x, y, w, h, radius, 1f);
            vg.flushEffectBatch();
            Color base = Theme.mix(Theme.surfaceContainerHigh(), Theme.primaryContainer(), 0.07f);
            int fill = Math.clamp(Math.round(alpha * 0.40f), 40, 112);
            vg.roundedRectangle(x, y, w, h, radius, a(base, fill));
            vg.roundedRectangleBorder(x, y, w, h, radius, 1f, Theme.outlineVariant(96), Border.INSIDE);
        } else {
            int solid = alpha >= 205 ? 255 : Math.clamp(alpha, 0, 255);
            vg.roundedRectangle(x, y, w, h, radius, Theme.surfaceContainerHigh(solid));
        }
    }
    /** Strong frosted-glass card for screens outside the ClickGui. */
    static void glassCard(NVGU vg, float x, float y, float w, float h, float radius,
                          Color fill, int fillAlpha, int borderAlpha) {
        if (w <= 0f || h <= 0f) return;
        if (glass()) {
            vg.beginEffectBatch();
            WsaTheme.renderPanelEffects(vg, x, y, w, h, radius, 1f);
            vg.flushEffectBatch();
            Color base = Theme.mix(Theme.surfaceContainerHigh(), Theme.primaryContainer(), 0.07f);
            int alpha = Math.clamp(Math.round(48f + fillAlpha * 0.22f), 80, 106);
            vg.roundedRectangle(x, y, w, h, radius, a(base, alpha));
            if (borderAlpha > 0) {
                vg.roundedRectangleBorder(x, y, w, h, radius, 1f,
                        a(Theme.outlineVariant(), Math.clamp(Math.round(borderAlpha * 0.6f), 0, 150)),
                        Border.INSIDE);
            }
        } else {
            vg.roundedRectangle(x, y, w, h, radius, a(Theme.surfaceContainerHigh(), 255));
            if (borderAlpha > 0) {
                vg.roundedRectangleBorder(x, y, w, h, radius, 1f,
                        a(Theme.outlineVariant(), 145), Border.INSIDE);
            }
        }
    }

    /** Material 3 switch: pill track, outline off-state, check icon in the on-thumb. */
    static void pillTrack(NVGU vg, float x, float y, float w, float h, float t, int alpha) {
        pillTrack(vg, x, y, w, h, t, alpha, Theme.primary());
    }

    static void pillTrack(NVGU vg, float x, float y, float w, float h, float t, int alpha, Color accent) {
        float k = Math.clamp(t, 0f, 1f);
        Color on = accent == null ? Theme.primary() : accent;
        Color offTrack = Theme.surfaceContainerHighest();
        Color offOutline = Theme.outline();
        Color track = Theme.mix(offTrack, on, k);
        int trackAlpha = glass() ? Math.min(alpha, 205) : alpha;
        vg.roundedRectangle(x, y, w, h, h / 2f, a(track, trackAlpha));
        if (k < 0.5f) {
            vg.roundedRectangleBorder(x, y, w, h, h / 2f, 1.2f,
                    a(offOutline, Math.round(alpha * (1f - k * 2f))), Border.INSIDE);
        }
        float offD = h * 0.72f;
        float onD = h * 0.86f;
        float knobD = offD + (onD - offD) * k;
        float knobR = knobD / 2f;
        float margin = h * 0.14f;
        float minX = x + margin + knobR;
        float maxX = x + w - margin - knobR;
        float knobX = minX + (maxX - minX) * k;
        float knobY = y + h / 2f;
        Color knob = Theme.mix(offOutline, Theme.onPrimary(), k);
        if (glass()) {
            vg.circle(knobX, knobY + 0.8f, knobR, new Color(0, 0, 0, Math.round(35 * k)));
        }
        int knobAlpha = glass() ? Math.min(alpha, 240) : alpha;
        vg.circle(knobX, knobY, knobR, a(knob, knobAlpha));
        if (k > 0.55f && h >= 16f) {
            icon(vg, MaterialIcon.CHECK, knobX, knobY, h * 0.52f, Theme.primary(),
                    Math.round(Math.clamp((k - 0.55f) / 0.45f, 0f, 1f) * alpha), Alignment.CENTER_MIDDLE);
        }
    }

    /** Material 3 slider: thick pill track + circular primary handle. */
    static void slider(NVGU vg, float x, float y, float w, float h, float ratio,
                       boolean hovered, boolean dragging) {
        slider(vg, x, y, w, h, ratio, hovered, dragging, Theme.primary());
    }

    static void slider(NVGU vg, float x, float y, float w, float h, float ratio,
                       boolean hovered, boolean dragging, Color accent) {
        slider(vg, x, y, w, h, ratio, hovered ? 1f : 0f, dragging ? 1f : 0f, accent);
    }

    static void slider(NVGU vg, float x, float y, float w, float h, float ratio,
                       float hoverT, float dragT, Color accent) {
        float k = Math.clamp(ratio, 0f, 1f);
        float hv = Math.clamp(hoverT, 0f, 1f);
        float dv = Math.clamp(dragT, 0f, 1f);
        float cy = y + h / 2f;
        float trackH = Math.min(8f, Math.max(4f, h * 0.30f));
        float ty = cy - trackH / 2f;
        Color on = accent == null ? Theme.primary() : accent;
        vg.roundedRectangle(x, ty, w, trackH, trackH / 2f, surface(Theme.surfaceContainerHighest(), 185));
        float activeW = Math.max(trackH, w * k);
        if (k > 0.001f) {
            vg.roundedRectangle(x, ty, Math.min(w, activeW), trackH, trackH / 2f, on);
        }
        float knobR = 7f + hv * 1.1f + dv * 1.7f;
        float kx = Math.clamp(x + w * k, x, x + w);
        if (hv > 0.01f || dv > 0.01f) {
            // M3 state layer halo around the handle.
            vg.circle(kx, cy, knobR + 5f + dv * 3f, a(on, Math.round(20f * hv + 18f * dv)));
        }
        vg.circle(kx, cy, knobR, on);
    }

    // ---- Material 3 buttons -------------------------------------------------

    static void filledButton(NVGU vg, float x, float y, float w, float h, String label,
                             boolean hovered, boolean enabled) {
        Color fill = enabled ? (hovered ? Theme.mix(Theme.primary(), Theme.onPrimary(), 0.10f) : Theme.primary())
                : Theme.outlineVariant();
        vg.roundedRectangle(x, y, w, h, h / 2f, fill);
        Color fg = enabled ? Theme.onPrimary() : Theme.onSurfaceVariant();
        textFit(vg, label, x + w / 2f, y + h / 2f, fg, enabled ? 255 : 180, 10.5f, true,
                Alignment.CENTER_MIDDLE, w - 20f);
    }

    static void tonalButton(NVGU vg, float x, float y, float w, float h, String label,
                            boolean hovered, boolean enabled) {
        Color fill = enabled ? (hovered ? Theme.mix(Theme.secondaryContainer(), Theme.onSecondaryContainer(), 0.10f)
                : Theme.secondaryContainer()) : Theme.surfaceContainerHighest();
        vg.roundedRectangle(x, y, w, h, h / 2f, fill);
        textFit(vg, label, x + w / 2f, y + h / 2f,
                enabled ? Theme.onSecondaryContainer() : Theme.onSurfaceVariant(), enabled ? 245 : 170,
                10.5f, true, Alignment.CENTER_MIDDLE, w - 20f);
    }

    static void outlinedButton(NVGU vg, float x, float y, float w, float h, String label,
                               boolean hovered, boolean enabled) {
        if (hovered && enabled) {
            vg.roundedRectangle(x, y, w, h, h / 2f, Theme.primary(24));
        }
        vg.roundedRectangleBorder(x, y, w, h, h / 2f, 1f,
                enabled ? Theme.outline() : Theme.outlineVariant(140), Border.INSIDE);
        textFit(vg, label, x + w / 2f, y + h / 2f,
                enabled ? Theme.primary() : Theme.onSurfaceVariant(), enabled ? 245 : 140,
                10.5f, true, Alignment.CENTER_MIDDLE, w - 20f);
    }

    static void textButton(NVGU vg, float x, float y, float w, float h, String label, boolean hovered) {
        if (hovered) vg.roundedRectangle(x, y, w, h, h / 2f, Theme.primary(20));
        textFit(vg, label, x + w / 2f, y + h / 2f,
                Theme.primary(), hovered ? 255 : 230, 10.5f, true, Alignment.CENTER_MIDDLE, w - 12f);
    }

    /** Material 3 filter chip. */
    static void chip(NVGU vg, float x, float y, float w, float h, String label,
                     boolean selected, boolean hovered) {
        chip(vg, x, y, w, h, label, selected ? 1f : 0f, hovered ? 1f : 0f);
    }

    /** Material 3 filter chip with eased selection and hover state layers. */
    static void chip(NVGU vg, float x, float y, float w, float h, String label,
                     float selectT, float hoverT) {
        float s = Math.clamp(selectT, 0f, 1f);
        float hv = Math.clamp(hoverT, 0f, 1f);
        if (s < 0.999f && hv > 0.005f) {
            vg.roundedRectangle(x, y, w, h, h / 2f, Theme.onSurface(Math.round(20f * hv * (1f - s))));
        }
        if (s > 0.005f) {
            Color fill = Theme.mix(Theme.secondaryContainer(), Theme.onSecondaryContainer(), 0.08f * hv);
            int fillAlpha = glass() ? 220 : 255;
            vg.roundedRectangle(x, y, w, h, h / 2f, a(fill, Math.round(fillAlpha * s)));
        }
        if (s < 0.999f) {
            vg.roundedRectangleBorder(x, y, w, h, h / 2f, 1f,
                    a(Theme.outline(), Math.round(255f * (1f - s))), Border.INSIDE);
        }
        Color fg = Theme.mix(Theme.mix(Theme.onSurfaceVariant(), Theme.onSurface(), hv),
                Theme.onSecondaryContainer(), s);
        textFit(vg, label, x + w / 2f, y + h / 2f,
                fg, 240, 9.8f, s > 0.5f, Alignment.CENTER_MIDDLE, w - 20f);
    }

    static void iconButton(NVGU vg, float cx, float cy, float size, String glyph,
                           boolean tonal, boolean hovered, boolean selected) {
        float r = size / 2f;
        if (selected) {
            vg.circle(cx, cy, r, surface(Theme.secondaryContainer(), 215));
        } else if (tonal) {
            Color base = hovered ? Theme.mix(Theme.surfaceContainerHighest(), Theme.onSurface(), 0.08f)
                    : Theme.surfaceContainerHighest();
            vg.circle(cx, cy, r, surface(base, 170));
        } else if (hovered) {
            vg.circle(cx, cy, r, Theme.onSurface(24));
        }
        Color fg = selected ? Theme.onSecondaryContainer()
                : (tonal ? Theme.onSurfaceVariant() : (hovered ? Theme.onSurface() : Theme.onSurfaceVariant()));
        icon(vg, glyph, cx, cy, size * 0.52f, fg, 235, Alignment.CENTER_MIDDLE);
    }

    static void divider(NVGU vg, float x1, float x2, float y, int alpha) {
        vg.line(x1, y, x2, y, 1f, Theme.outlineVariant(Math.min(255, alpha)));
    }

    /** Draws one line without ellipsis: shrinks by up to 28%, then compresses horizontally to fit. */
    static void textFit(NVGU vg, String text, float x, float y, Color color, int alpha, float size,
                        boolean semibold, Alignment alignment, float maxWidth) {
        textFitFont(vg, text, x, y, color, alpha,
                semibold ? NVGFonts.INTER_MEDIUM.getIdentifier() : NVGFonts.INTER.getIdentifier(),
                size, alignment, maxWidth);
    }
    static void textFitFont(NVGU vg, String text, float x, float y, Color color, int alpha,
                            String font, float size, Alignment alignment, float maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0f) return;
        Color fg = WsaTheme.withAlpha(color, alpha);
        float width = vg.textWidth(text, font, size);
        if (width <= maxWidth + 0.05f) {
            vg.text(text, x, y, fg, font, size, alignment);
            return;
        }
        float minSize = Math.max(6f, size * 0.72f);
        float fitted = size * (maxWidth / width);
        if (fitted >= minSize) {
            vg.text(text, x, y, fg, font, fitted, alignment);
            return;
        }
        float minWidth = vg.textWidth(text, font, minSize);
        float sx = minWidth <= maxWidth ? 1f : Math.max(0.05f, maxWidth / minWidth);
        vg.save();
        try {
            vg.scale(x, y, sx, 1f);
            vg.text(text, x, y, fg, font, minSize, alignment);
        } finally {
            vg.restore();
        }
    }
    static String fit(NVGU vg, String text, float size, float maxWidth) {
        return fit(vg, text, NVGFonts.INTER.getIdentifier(), size, maxWidth);
    }

    static String fit(NVGU vg, String text, String font, float size, float maxWidth) {
        if (text == null || text.isEmpty()) return "";
        if (maxWidth <= 0f) return "";
        if (vg.textWidth(text, font, size) <= maxWidth) return text;
        String value = text;
        while (value.length() > 1 && vg.textWidth(value + "…", font, size) > maxWidth)
            value = value.substring(0, value.length() - 1);
        return value + "…";
    }

    /** Material 3 dialog / bottom-sheet surface: frosted tonal glass or opaque. */
    static void panel(NVGU vg, float x, float y, float w, float h, float radius, int alpha) {
        if (w <= 0f || h <= 0f) return;
        if (glass()) {
            int fill = Math.clamp(Math.round(alpha * 0.85f), 208, 236);
            Color base = Theme.mix(Theme.surfaceContainerHigh(), Theme.primaryContainer(), 0.07f);
            vg.roundedRectangle(x, y, w, h, radius, a(base, fill));
            vg.roundedRectangleBorder(x, y, w, h, radius, 1f, Theme.outlineVariant(120), Border.INSIDE);
        } else {
            int solid = alpha >= 205 ? 255 : Math.clamp(alpha, 0, 255);
            vg.roundedRectangle(x, y, w, h, radius, Theme.surfaceContainerHigh(solid));
        }
    }

    /** Tonal wash used for selected controls; flat in Material 3. */
    static void wash(NVGU vg, float x, float y, float w, float h, float tl, float tr, float br, float bl,
                     Color color, int fromAlpha, int toAlpha) {
        if (w <= 0f || h <= 0f) return;
        vg.roundedRectangle(x, y, w, h, tl, tr, br, bl, a(color, fromAlpha));
    }

    static java.util.List<String> wrap(NVGU vg, String text, String font, float size,
                                       float maxWidth, int maxLines) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        if (text == null || text.isBlank() || maxLines <= 0) return lines;
        String[] words = text.trim().replaceAll("\\s+", " ").split(" ");
        StringBuilder line = new StringBuilder();
        for (String word : words) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (vg.textWidth(candidate, font, size) <= maxWidth) {
                line.setLength(0);
                line.append(candidate);
                continue;
            }
            if (!line.isEmpty()) {
                lines.add(line.toString());
                line.setLength(0);
                if (lines.size() == maxLines) return lines;
            }
            if (vg.textWidth(word, font, size) > maxWidth) {
                String rest = word;
                while (!rest.isEmpty() && lines.size() < maxLines) {
                    int take = rest.length();
                    while (take > 1 && vg.textWidth(rest.substring(0, take), font, size) > maxWidth) take--;
                    lines.add(rest.substring(0, take));
                    rest = rest.substring(take);
                }
                if (lines.size() == maxLines) return lines;
                line.append(rest);
            } else {
                line.append(word);
            }
        }
        if (!line.isEmpty() && lines.size() < maxLines) lines.add(line.toString());
        return lines;
    }

    static String initial(String name) {
        if (name == null || name.isBlank()) return "?";
        return name.substring(0, 1).toUpperCase(Locale.ROOT);
    }

    static Color avatarColor(String key) {
        if (key == null) return Theme.categorical(0);
        int hash = 0;
        for (int i = 0; i < key.length(); i++) hash = hash * 31 + key.charAt(i);
        return Theme.categorical(hash & 0x7fffffff);
    }

    private static final Map<String, byte[]> FACE_PNG = new HashMap<>();
    private static final Map<String, String> FACE_SKIN = new HashMap<>();
    private static final Set<String> FACE_FAILED = new HashSet<>();

    static void avatar(NVGU vg, float cx, float cy, float radius, String name, boolean active) {
        String key = name == null ? "" : name.toLowerCase(Locale.ROOT);
        String id = "llwvm-head-" + key;
        boolean skin = !key.isEmpty() && ensureFace(vg, key, name, id);
        if (skin) {
            float size = radius * 2f;
            vg.texturedRoundedRectangle(cx - radius, cy - radius, size, size, radius, id);
            vg.circleBorder(cx, cy, radius, 1f, active ? a(Theme.success(), 210) : a(Theme.outlineVariant(), 190));
        } else {
            Color tint = avatarColor(name);
            vg.circle(cx, cy, radius, a(Theme.primaryContainer(), 255));
            vg.circleBorder(cx, cy, radius, 1f, a(Theme.primary(), 170));
            vg.text(initial(name), cx, cy, a(Theme.onPrimaryContainer(), 255),
                    NVGFonts.INTER_MEDIUM.getIdentifier(),
                    radius * 0.92f, Alignment.CENTER_MIDDLE);
        }
        if (active) {
            float dx = cx + radius * 0.72f;
            float dy = cy + radius * 0.72f;
            vg.circle(dx, dy, radius * 0.34f + 2.2f, a(Theme.surface(), 255));
            vg.circle(dx, dy, radius * 0.34f, a(Theme.success(), 255));
        }
    }

    private static boolean ensureFace(NVGU vg, String key, String name, String id) {
        if (FACE_FAILED.contains(key)) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return false;
        UUID stored = gg.llwvm.feature.account.LlwvmAccounts.uuidOf(name);
        UUID uuid = stored != null ? stored
                : UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
        Identifier resolved = stored != null ? AccountSkin.resolve(uuid, name) : null;
        Identifier skinId = resolved != null ? resolved : AccountSkin.fallback(uuid);
        if (skinId == null) return false;
        String skinKey = skinId.toString();
        if (vg.hasTexture(id) && skinKey.equals(FACE_SKIN.get(key))) return true;
        byte[] cached = FACE_PNG.get(key);
        if (cached != null && skinKey.equals(FACE_SKIN.get(key))) {
            try {
                vg.createTexture(id, new ByteArrayInputStream(cached));
                return true;
            } catch (RuntimeException ignored) {
                FACE_PNG.remove(key);
                FACE_SKIN.remove(key);
            }
        }
        try {
            NativeImage image = TexturePixels.get(skinId);
            TextureContents contents = null;
            if (image == null) {
                contents = TextureContents.load(mc.getResourceManager(), skinId);
                image = contents.image();
            }
            if (image == null || image.getWidth() < 48 || image.getHeight() < 16) {
                if (contents != null) contents.close();
                FACE_FAILED.add(key);
                return false;
            }
            BufferedImage face = faceRegion(image, 8, 8, 8, 8);
            BufferedImage overlay = faceRegion(image, 40, 8, 8, 8);
            if (contents != null) contents.close();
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
            g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                    java.awt.RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g2.drawImage(face, 0, 0, 48, 48, null);
            g2.dispose();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(scaled, "png", out);
            byte[] png = out.toByteArray();
            FACE_PNG.put(key, png);
            FACE_SKIN.put(key, skinKey);
            vg.createTexture(id, new ByteArrayInputStream(png));
            return true;
        } catch (Exception ignored) {
            FACE_FAILED.add(key);
            return false;
        }
    }

    private static BufferedImage faceRegion(NativeImage image, int sx, int sy, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                out.setRGB(x, y, image.getPixel(sx + x, sy + y));
            }
        }
        return out;
    }
}
