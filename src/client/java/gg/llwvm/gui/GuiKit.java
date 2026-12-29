package gg.llwvm.gui;

import java.awt.Color;
import java.util.Locale;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;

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

    static void card(NVGU vg, float x, float y, float w, float h, float radius,
                     Color fill, int fillAlpha, int borderAlpha) {
        if (w <= 0f || h <= 0f) return;
        vg.roundedRectangle(x, y, w, h, radius, a(fill, fillAlpha));
        vg.roundedRectangleBorder(x, y, w, h, radius, 1f, a(Theme.line(), borderAlpha), org.nvgu.util.Border.INSIDE);
    }

    static void card(NVGU vg, float x, float y, float w, float h, float radius) {
        card(vg, x, y, w, h, radius, Theme.input(), 135, 185);
    }

    static void pillTrack(NVGU vg, float x, float y, float w, float h, float t, int alpha) {
        float k = Math.clamp(t, 0f, 1f);
        Color off = Theme.track();
        Color on = Theme.accent();
        Color track = Theme.mix(off, on, k);
        vg.roundedRectangle(x, y, w, h, h / 2f, a(track, alpha));
        vg.roundedRectangleBorder(x, y, w, h, h / 2f, 1f,
                k > 0.5f ? a(Theme.accent(), Math.min(255, alpha)) : a(Theme.line(), Math.min(255, alpha)),
                org.nvgu.util.Border.INSIDE);
        float knobR = h / 2f - 3f;
        float minX = x + knobR + 3f;
        float maxX = x + w - knobR - 3f;
        float knobX = minX + (maxX - minX) * k;
        Color knob = Theme.mix(Theme.muted(), Theme.onAccent(), k);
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
        vg.roundedRectangle(x, y, w, h, radius, Theme.panel(Math.clamp(alpha, 0, 255)));
        vg.roundedRectangleBorder(x, y, w, h, radius, 1f,
                Theme.line(Math.clamp(alpha + 12, 0, 255)), org.nvgu.util.Border.INSIDE);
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

    static void avatar(NVGU vg, float cx, float cy, float radius, String name, boolean active) {
        Color tint = avatarColor(name);
        vg.circle(cx, cy, radius, a(tint, 52));
        vg.circleBorder(cx, cy, radius, 1f, a(tint, 170));
        vg.text(initial(name), cx, cy, a(Theme.text(), 240),
                wsa.llwvm.utils.nanovg.NVGFonts.INTER_SEMIBOLD.getIdentifier(),
                radius * 0.92f, Alignment.CENTER_MIDDLE);
        if (active) {
            float dx = cx + radius * 0.72f;
            float dy = cy + radius * 0.72f;
            vg.circle(dx, dy, radius * 0.34f + 2.2f, a(Theme.panel(), 255));
            vg.circle(dx, dy, radius * 0.34f, a(Theme.ok(), 255));
        }
    }
}
