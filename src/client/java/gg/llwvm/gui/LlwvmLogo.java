package gg.llwvm.gui;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import org.nvgu.NVGU;
import org.nvgu.util.Alignment;
import wsa.llwvm.utils.nanovg.NVGFonts;

/**
 * Static Llwvm Client logo matching assets/llwvm/logo.svg: a broken hexagon
 * ring with a diamond core. Original mark, no letters inside the symbol.
 */
public final class LlwvmLogo {
    public static final Color ACCENT = new Color(0xA9, 0x8A, 0x56);
    public static final Color TEXT = new Color(0xEB, 0xEB, 0xE8);

    private LlwvmLogo() {}

    public static float width(NVGU vg, String text, float size) {
        return vg.textWidth(text, NVGFonts.LLWVM_DISPLAY.getIdentifier(), size);
    }

    public static void draw(NVGU vg, String text, float x, float y, float size, Color color, Alignment align) {
        vg.text(text, x, y, color, NVGFonts.LLWVM_DISPLAY.getIdentifier(), size, align);
    }

    /** Broken hexagon ring (gap at the right vertex) plus a diamond core. */
    public static void mark(NVGU vg, float x, float y, float size) {
        float cx = x + size * 0.5f;
        float cy = y + size * 0.5f;
        float outerR = size * 0.44f;
        float innerR = size * 0.30f;
        float[][] outer = new float[6][2];
        float[][] inner = new float[6][2];
        for (int k = 0; k < 6; k++) {
            double angle = Math.toRadians(60.0 * k);
            outer[k][0] = cx + (float) (Math.cos(angle) * outerR);
            outer[k][1] = cy + (float) (Math.sin(angle) * outerR);
            inner[k][0] = cx + (float) (Math.cos(angle) * innerR);
            inner[k][1] = cy + (float) (Math.sin(angle) * innerR);
        }
        float[] a = lerp(outer[5], outer[0], 0.45f);
        float[] b = lerp(outer[0], outer[1], 0.45f);
        List<float[]> points = new ArrayList<>();
        points.add(b);
        for (int k = 1; k < 6; k++) points.add(outer[k]);
        points.add(a);
        points.add(radial(a, cx, cy, innerR / outerR));
        for (int k = 5; k >= 1; k--) points.add(inner[k]);
        points.add(radial(b, cx, cy, innerR / outerR));
        float[][] ring = points.toArray(new float[0][]);
        java.awt.Color accent = Theme.accent();
        java.awt.Color fill = new java.awt.Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 255);
        vg.polygon(ring, fill);

        float core = size * 0.1875f;
        float[][] diamond = {
                {cx, cy - core}, {cx + core, cy}, {cx, cy + core}, {cx - core, cy}
        };
        vg.polygon(diamond, fill);
    }

    private static float[] lerp(float[] a, float[] b, float t) {
        return new float[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t};
    }

    private static float[] radial(float[] p, float cx, float cy, float scale) {
        return new float[]{cx + (p[0] - cx) * scale, cy + (p[1] - cy) * scale};
    }

    /** Hexagon mark + LLWVM wordmark; x/y is the mark's vertical center line. */
    public static void wordmark(NVGU vg, float x, float y, float size, Color color) {
        float tile = size * 1.5f;
        mark(vg, x, y - tile / 2f, tile);
        draw(vg, "LLWVM", x + tile + size * 0.55f, y, size, color, Alignment.LEFT_MIDDLE);
    }

    public static float wordmarkWidth(NVGU vg, float size) {
        float tile = size * 1.5f;
        return tile + size * 0.55f + width(vg, "LLWVM", size);
    }
}
