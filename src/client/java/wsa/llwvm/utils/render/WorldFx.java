package wsa.llwvm.utils.render;

import org.joml.Vector4f;
import org.nvgu.NVGU;

import java.awt.Color;

import static org.lwjgl.nanovg.NanoVG.*;

/**
 * Small projected-primitive buffer for world-space NanoVG effects. Geometry is
 * projected during the 3D pass and drawn later in the world-anchored HUD pass.
 */
public final class WorldFx {
    private static final int MAX_SEGMENTS = 4096;
    private static final int MAX_DOTS = 1024;
    private static final int MAX_TEXTS = 128;
    private static final float NEAR_W = 0.05f;
    private static final float SCREEN_MARGIN = 96f;

    private final float[] segData = new float[MAX_SEGMENTS * 6];
    private final Color[] segColor = new Color[MAX_SEGMENTS];
    private final float[] dotData = new float[MAX_DOTS * 4];
    private final Color[] dotColor = new Color[MAX_DOTS];
    private final float[] textData = new float[MAX_TEXTS * 2];
    private final String[] textValue = new String[MAX_TEXTS];
    private final float[] textSize = new float[MAX_TEXTS];
    private final float[] textAlpha = new float[MAX_TEXTS];
    private final Color[] textColor = new Color[MAX_TEXTS];
    private final Vector4f clip = new Vector4f();
    private final float[] projA = new float[2];
    private final float[] projB = new float[2];
    private int segCount;
    private int dotCount;
    private int textCount;

    public void reset() {
        segCount = 0;
        dotCount = 0;
        textCount = 0;
    }

    public boolean hasPrimitives() {
        return segCount > 0 || dotCount > 0 || textCount > 0;
    }

    public boolean project(double x, double y, double z, float screenWidth, float screenHeight, float[] out) {
        if (!RenderUtil.INSTANCE.renderedWorldToClip(x, y, z, clip))
            return false;
        float w = clip.w;
        if (w < NEAR_W || Float.isNaN(w) || Float.isInfinite(w))
            return false;
        float sx = (clip.x / w * 0.5f + 0.5f) * screenWidth;
        float sy = (0.5f - clip.y / w * 0.5f) * screenHeight;
        if (Float.isNaN(sx) || Float.isNaN(sy) || Float.isInfinite(sx) || Float.isInfinite(sy))
            return false;
        if (sx < -SCREEN_MARGIN || sx > screenWidth + SCREEN_MARGIN
                || sy < -SCREEN_MARGIN || sy > screenHeight + SCREEN_MARGIN)
            return false;
        out[0] = sx;
        out[1] = sy;
        return true;
    }

    public void segment(float x1, float y1, float x2, float y2, float width, Color color, float alpha) {
        if (segCount >= MAX_SEGMENTS || color == null || alpha <= 0.004f)
            return;
        int offset = segCount * 6;
        segData[offset] = x1;
        segData[offset + 1] = y1;
        segData[offset + 2] = x2;
        segData[offset + 3] = y2;
        segData[offset + 4] = Math.max(0.35f, width);
        segData[offset + 5] = Math.min(1f, alpha);
        segColor[segCount] = color;
        segCount++;
    }

    public void dot(float x, float y, float radius, Color color, float alpha) {
        if (dotCount >= MAX_DOTS || color == null || alpha <= 0.004f || radius <= 0f)
            return;
        int offset = dotCount * 4;
        dotData[offset] = x;
        dotData[offset + 1] = y;
        dotData[offset + 2] = radius;
        dotData[offset + 3] = Math.min(1f, alpha);
        dotColor[dotCount] = color;
        dotCount++;
    }

    public void text(float x, float y, String text, float size, Color color, float alpha) {
        if (textCount >= MAX_TEXTS || text == null || text.isEmpty() || color == null || alpha <= 0.004f)
            return;
        int offset = textCount * 2;
        textData[offset] = x;
        textData[offset + 1] = y;
        textValue[textCount] = text;
        textSize[textCount] = Math.max(4f, size);
        textColor[textCount] = color;
        textAlpha[textCount] = Math.min(1f, alpha);
        textCount++;
    }

    public void text3D(double x, double y, double z, String text, float size, Color color, float alpha,
                       float screenWidth, float screenHeight) {
        float[] out = new float[2];
        if (!project(x, y, z, screenWidth, screenHeight, out))
            return;
        text(out[0], out[1], text, size, color, alpha);
    }

    public void line3D(double ax, double ay, double az, double bx, double by, double bz,
                       float width, Color color, float alpha, float screenWidth, float screenHeight) {
        if (!project(ax, ay, az, screenWidth, screenHeight, projA))
            return;
        if (!project(bx, by, bz, screenWidth, screenHeight, projB))
            return;
        segment(projA[0], projA[1], projB[0], projB[1], width, color, alpha);
    }

    public void dot3D(double x, double y, double z, float radius, Color color, float alpha,
                      float screenWidth, float screenHeight) {
        if (!project(x, y, z, screenWidth, screenHeight, projA))
            return;
        dot(projA[0], projA[1], radius, color, alpha);
    }

    public void box3D(double minX, double minY, double minZ, double maxX, double maxY, double maxZ,
                      float width, Color color, float alpha, float screenWidth, float screenHeight) {
        line3D(minX, minY, minZ, maxX, minY, minZ, width, color, alpha, screenWidth, screenHeight);
        line3D(minX, minY, maxZ, maxX, minY, maxZ, width, color, alpha, screenWidth, screenHeight);
        line3D(minX, maxY, minZ, maxX, maxY, minZ, width, color, alpha, screenWidth, screenHeight);
        line3D(minX, maxY, maxZ, maxX, maxY, maxZ, width, color, alpha, screenWidth, screenHeight);
        line3D(minX, minY, minZ, minX, maxY, minZ, width, color, alpha, screenWidth, screenHeight);
        line3D(maxX, minY, minZ, maxX, maxY, minZ, width, color, alpha, screenWidth, screenHeight);
        line3D(minX, minY, maxZ, minX, maxY, maxZ, width, color, alpha, screenWidth, screenHeight);
        line3D(maxX, minY, maxZ, maxX, maxY, maxZ, width, color, alpha, screenWidth, screenHeight);
        line3D(minX, minY, minZ, minX, minY, maxZ, width, color, alpha, screenWidth, screenHeight);
        line3D(maxX, minY, minZ, maxX, minY, maxZ, width, color, alpha, screenWidth, screenHeight);
        line3D(minX, maxY, minZ, minX, maxY, maxZ, width, color, alpha, screenWidth, screenHeight);
        line3D(maxX, maxY, minZ, maxX, maxY, maxZ, width, color, alpha, screenWidth, screenHeight);
    }

    public void ring3D(double cx, double cy, double cz,
                       double ux, double uy, double uz,
                       double vx, double vy, double vz,
                       int segments, float width, Color color, float alpha,
                       float screenWidth, float screenHeight) {
        if (segments < 3)
            return;
        boolean havePrev = false;
        float prevX = 0f, prevY = 0f;
        double step = Math.PI * 2.0D / segments;
        for (int i = 0; i <= segments; i++) {
            double a = i * step;
            double ca = Math.cos(a), sa = Math.sin(a);
            double px = cx + ux * ca + vx * sa;
            double py = cy + uy * ca + vy * sa;
            double pz = cz + uz * ca + vz * sa;
            boolean ok = project(px, py, pz, screenWidth, screenHeight, projA);
            if (ok) {
                if (havePrev)
                    segment(prevX, prevY, projA[0], projA[1], width, color, alpha);
                prevX = projA[0];
                prevY = projA[1];
                havePrev = true;
            } else {
                havePrev = false;
            }
        }
    }

    public void draw(NVGU vg) {
        if (!hasPrimitives())
            return;
        long handle = vg.getHandle();
        nvgSave(handle);
        nvgLineJoin(handle, NVG_ROUND);
        nvgLineCap(handle, NVG_ROUND);
        for (int i = 0; i < segCount; i++) {
            int offset = i * 6;
            float x1 = segData[offset], y1 = segData[offset + 1];
            float x2 = segData[offset + 2], y2 = segData[offset + 3];
            float width = segData[offset + 4];
            float alpha = segData[offset + 5];
            Color color = segColor[i];
            nvgBeginPath(handle);
            nvgMoveTo(handle, x1, y1);
            nvgLineTo(handle, x2, y2);
            nvgStrokeWidth(handle, width + 4.5f);
            nvgStrokeColor(handle, colour(vg, color, alpha * 0.16f));
            nvgStroke(handle);
            nvgBeginPath(handle);
            nvgMoveTo(handle, x1, y1);
            nvgLineTo(handle, x2, y2);
            nvgStrokeWidth(handle, width);
            nvgStrokeColor(handle, colour(vg, color, alpha));
            nvgStroke(handle);
        }
        for (int i = 0; i < dotCount; i++) {
            int offset = i * 4;
            float x = dotData[offset], y = dotData[offset + 1];
            float radius = dotData[offset + 2], alpha = dotData[offset + 3];
            Color color = dotColor[i];
            nvgBeginPath(handle);
            nvgCircle(handle, x, y, radius * 2.6f);
            nvgFillColor(handle, colour(vg, color, alpha * 0.18f));
            nvgFill(handle);
            nvgBeginPath(handle);
            nvgCircle(handle, x, y, radius);
            nvgFillColor(handle, colour(vg, color, alpha));
            nvgFill(handle);
        }
        nvgRestore(handle);
        for (int i = 0; i < textCount; i++) {
            int offset = i * 2;
            Color color = textColor[i];
            int a = Math.clamp((int) (textAlpha[i] * 255f), 0, 255);
            Color shaded = new Color(color.getRed(), color.getGreen(), color.getBlue(), a);
            wsa.llwvm.utils.nanovg.NVGFonts.INTER.drawText(textValue[i], textData[offset], textData[offset + 1],
                    textSize[i], shaded, org.nvgu.util.Alignment.CENTER_MIDDLE, true);
        }
    }

    public static org.lwjgl.nanovg.NVGColor colour(NVGU vg, Color color, float alpha) {
        return vg.createAndStoreColour(color).a(Math.clamp(alpha, 0f, 1f));
    }

    public static Color mix(Color a, Color b, float t) {
        t = Math.clamp(t, 0f, 1f);
        return new Color(
                (int) (a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t),
                (int) (a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t)
        );
    }

    public static Color rainbow(double seconds, float saturation, float brightness, float alpha) {
        Color base = new Color(Color.HSBtoRGB((float) ((seconds * 0.16D) % 1.0D), saturation, brightness));
        return new Color(base.getRed(), base.getGreen(), base.getBlue(), Math.clamp((int) (alpha * 255f), 0, 255));
    }
}
