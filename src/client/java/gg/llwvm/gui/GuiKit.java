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
import org.nvgu.util.LinearGradientDirection;
import wsa.llwvm.util.account.AccountSkin;
import wsa.llwvm.utils.render.TexturePixels;
import wsa.llwvm.utils.render.WsaTheme;

/** Small shared drawing helpers for the NanoVG screens. */
final class GuiKit {
    private GuiKit() {}

    static Color a(Color color, int alpha) {
        if (color == null) return new Color(255, 255, 255, Math.clamp(alpha, 0, 255));
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), Math.clamp(alpha, 0, 255));
    }

    static void icon(NVGU vg, String glyph, float x, float y, float size, Color color, int alpha, Alignment align) {
        vg.text(glyph, x, y, a(color, alpha), wsa.llwvm.utils.nanovg.NVGFonts.ICON.getIdentifier(), size, align);
    }

    static void hairline(NVGU vg, float x1, float x2, float y, int alpha) {
        vg.line(x1, y, x2, y, 1f, a(Theme.line(), alpha));
    }

    static boolean glass() {
        return WsaTheme.effectsEnabled();
    }

    static void glow(NVGU vg, float x, float y, float w, float h, float radius, Color color, int alpha) {
        if (!glass() || alpha <= 0) return;
        vg.shadowRoundedRectangle(x, y, w, h, radius, 16f, 3f, 0f, 0f, a(color, alpha));
    }

    static void card(NVGU vg, float x, float y, float w, float h, float radius,
                     Color fill, int fillAlpha, int borderAlpha) {
        if (w <= 0f || h <= 0f) return;
        Color base = Theme.mix(fill, Theme.panel(), 0.2f);
        if (glass()) {
            vg.beginEffectBatch();
            WsaTheme.renderPanelEffects(vg, x, y, w, h, radius, 0.78f);
            vg.flushEffectBatch();
            int top = Math.round(Math.min(fillAlpha, 155) * 0.86f);
            int bottom = Math.max(top + 12, Math.min(fillAlpha, 182));
            vg.roundedRectangle(x, y, w, h, radius,
                    vg.linearGradient(x, y, w, h, Math.max(1f, h),
                            a(base, top), a(base, bottom), LinearGradientDirection.TOP_TO_BOTTOM));
            vg.roundedRectangleBorder(x, y, w, h, radius, 1f, a(Theme.line(), borderAlpha), Border.INSIDE);
            vg.line(x + radius, y + 0.5f, x + w - radius, y + 0.5f, 1f, a(Theme.text(), 40));
        } else {
            vg.roundedRectangle(x, y, w, h, radius, a(base, 255));
            vg.roundedRectangleBorder(x, y, w, h, radius, 1f, a(Theme.line(), Math.max(borderAlpha, 210)), Border.INSIDE);
        }
    }

    static void card(NVGU vg, float x, float y, float w, float h, float radius) {
        card(vg, x, y, w, h, radius, Theme.input(), 135, 185);
    }

    static void pillTrack(NVGU vg, float x, float y, float w, float h, float t, int alpha) {
        pillTrack(vg, x, y, w, h, t, alpha, Theme.accent());
    }

    static void pillTrack(NVGU vg, float x, float y, float w, float h, float t, int alpha, Color accent) {
        float k = Math.clamp(t, 0f, 1f);
        Color off = Theme.track();
        Color on = accent == null ? Theme.accent() : accent;
        Color track = Theme.mix(off, on, k);
        vg.roundedRectangle(x, y, w, h, h / 2f, a(track, alpha));
        vg.roundedRectangleBorder(x, y, w, h, h / 2f, 1f,
                k > 0.5f ? a(on, Math.min(255, alpha)) : a(Theme.line(), Math.min(255, alpha)),
                org.nvgu.util.Border.INSIDE);
        float knobR = h / 2f - 3f;
        float minX = x + knobR + 3f;
        float maxX = x + w - knobR - 3f;
        float knobX = minX + (maxX - minX) * k;
        Color knob = Theme.mix(Theme.muted(), Theme.onAccent(), k);
        if (glass() && k > 0.05f) {
            vg.shadowRoundedRectangle(knobX - knobR, y + h / 2f - knobR, knobR * 2f, knobR * 2f,
                    knobR, 6f, 2f, 0f, 0f, a(on, Math.round(120 * k)));
        }
        vg.circle(knobX, y + h / 2f, knobR, a(knob, 255));
    }

    static String fit(NVGU vg, String text, float size, float maxWidth) {
        return fit(vg, text, wsa.llwvm.utils.nanovg.NVGFonts.INTER.getIdentifier(), size, maxWidth);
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

    static void panel(NVGU vg, float x, float y, float w, float h, float radius, int alpha) {
        if (w <= 0f || h <= 0f) return;
        if (glass()) {
            float op = Math.clamp(alpha / 255f, 0f, 1f);
            vg.beginEffectBatch();
            WsaTheme.renderPanelEffects(vg, x, y, w, h, radius, Math.clamp(0.55f + op * 0.4f, 0f, 0.95f));
            vg.flushEffectBatch();
            vg.roundedRectangle(x, y, w, h, radius,
                    vg.linearGradient(x, y, w, h, Math.max(1f, h),
                            a(Theme.panel(), Math.round(op * 168)),
                            a(Theme.input(), Math.round(op * 204)),
                            LinearGradientDirection.TOP_TO_BOTTOM));
            vg.roundedRectangleBorder(x, y, w, h, radius, 1f,
                    Theme.line(Math.clamp(alpha + 12, 0, 235)), Border.INSIDE);
            vg.line(x + radius, y + 0.5f, x + w - radius, y + 0.5f, 1f, a(Theme.text(), 48));
        } else {
            int solid = alpha >= 205 ? 255 : Math.clamp(alpha, 0, 255);
            vg.roundedRectangle(x, y, w, h, radius, Theme.panel(solid));
            vg.roundedRectangleBorder(x, y, w, h, radius, 1f,
                    Theme.line(Math.max(225, Math.clamp(alpha + 12, 0, 255))), Border.INSIDE);
        }
    }

    /** Accent / category tinted wash for card headers and selected controls. */
    static void wash(NVGU vg, float x, float y, float w, float h, float tl, float tr, float br, float bl,
                     Color color, int fromAlpha, int toAlpha) {
        if (w <= 0f || h <= 0f) return;
        vg.roundedRectangle(x, y, w, h, tl, tr, br, bl,
                vg.linearGradient(x, y, w, h, Math.max(1f, h),
                        a(color, fromAlpha), a(color, toAlpha), LinearGradientDirection.TOP_TO_BOTTOM));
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
                String piece = fit(vg, word, font, size, maxWidth);
                lines.add(piece);
                if (lines.size() == maxLines) return lines;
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

    private static final Color[] AVATAR_COLORS = {
            new Color(0xA9, 0x8A, 0x56),
            new Color(0x7E, 0x9B, 0x76),
            new Color(0xB5, 0x6A, 0x5E),
            new Color(0x8E, 0x84, 0x74),
            new Color(0x77, 0x8E, 0x9B)
    };

    static Color avatarColor(String key) {
        if (key == null) return AVATAR_COLORS[0];
        int hash = 0;
        for (int i = 0; i < key.length(); i++) hash = hash * 31 + key.charAt(i);
        return AVATAR_COLORS[(hash & 0x7fffffff) % AVATAR_COLORS.length];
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
            vg.circleBorder(cx, cy, radius, 1f, active ? a(Theme.ok(), 210) : a(Theme.line(), 190));
        } else {
            Color tint = avatarColor(name);
            vg.circle(cx, cy, radius, a(tint, 52));
            vg.circleBorder(cx, cy, radius, 1f, a(tint, 170));
            vg.text(initial(name), cx, cy, a(Theme.text(), 240),
                    wsa.llwvm.utils.nanovg.NVGFonts.INTER_SEMIBOLD.getIdentifier(),
                    radius * 0.92f, Alignment.CENTER_MIDDLE);
        }
        if (active) {
            float dx = cx + radius * 0.72f;
            float dy = cy + radius * 0.72f;
            vg.circle(dx, dy, radius * 0.34f + 2.2f, a(Theme.panel(), 255));
            vg.circle(dx, dy, radius * 0.34f, a(Theme.ok(), 255));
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
