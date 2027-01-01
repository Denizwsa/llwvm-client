package wsa.llwvm.utils.render;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.nanovg.NVGColor;
import org.lwjgl.nanovg.NVGPaint;
import org.nvgu.NVGU;
import org.nvgu.util.NVGUColour;
import org.nvgu.util.TrackedNanoVG;
import wsa.llwvm.Client;
import wsa.llwvm.util.ResourceFallback;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import static org.lwjgl.nanovg.NanoVG.*;

/**
 * World-space textured effect buffer drawn through NanoVG. Geometry is queued
 * in world coordinates during the 3D pass and rasterized in the world-anchored
 * NanoVG layer, avoiding custom render pipelines.
 */
public final class WorldNanoRenderer {
    public enum Blend {
        ADDITIVE,
        ALPHA,
        GLOW
    }

    private static final int MAX_QUADS = 12288;
    private static final int FLOATS_PER_QUAD = 12;
    private static final float NEAR_W = 0.05f;
    private static final float SCREEN_MARGIN = 96f;
    private static final float GLOW_GAIN = 1.6f;

    private static final Vector3f CAMERA_RIGHT = new Vector3f();
    private static final Vector3f CAMERA_UP = new Vector3f();
    private static final Vector3f CAMERA_FORWARD = new Vector3f();
    private static final Vector4f CLIP = new Vector4f();
    private static final float[] PROJECTED = new float[8];
    private static final Set<Identifier> FAILED_TEXTURES = new HashSet<>();
    private static final FrameBuffer[] FRAMES = {new FrameBuffer(), new FrameBuffer()};
    private static FrameBuffer active = FRAMES[0];
    private static FrameBuffer queued = FRAMES[1];
    private static double cameraX;
    private static double cameraY;
    private static double cameraZ;
    private static boolean cameraCaptured;

    private WorldNanoRenderer() {
    }

    private static Identifier llwvm(String path) {
        return Identifier.fromNamespaceAndPath("llwvm", path);
    }

    public static Identifier texture(String path) {
        return llwvm("textures/" + path);
    }

    private static Camera camera() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.gameRenderer == null)
            return null;
        return minecraft.gameRenderer.mainCamera();
    }

    private static boolean captureCamera() {
        Camera camera = camera();
        if (camera == null)
            return false;
        Vec3 pos = camera.position();
        if (pos == null)
            return false;
        Quaternionf rotation = camera.rotation();
        if (rotation == null)
            return false;
        cameraX = pos.x;
        cameraY = pos.y;
        cameraZ = pos.z;
        CAMERA_RIGHT.set(1.0f, 0.0f, 0.0f);
        CAMERA_UP.set(0.0f, 1.0f, 0.0f);
        CAMERA_FORWARD.set(0.0f, 0.0f, 1.0f);
        rotation.transform(CAMERA_RIGHT);
        rotation.transform(CAMERA_UP);
        rotation.transform(CAMERA_FORWARD);
        cameraCaptured = true;
        return true;
    }

    public static boolean ready() {
        if (cameraCaptured)
            return true;
        return captureCamera();
    }

    private static boolean ensureCamera() {
        return cameraCaptured || captureCamera();
    }

    public static void clear() {
        active.count = 0;
        cameraCaptured = false;
    }

    public static boolean hasQueued() {
        return active.count > 0 || queued.count > 0;
    }

    private static boolean addQuad(Identifier texture, Blend blend, int argb,
                                   double tlX, double tlY, double tlZ,
                                   double trX, double trY, double trZ,
                                   double brX, double brY, double brZ,
                                   double blX, double blY, double blZ) {
        if (texture == null || ((argb >>> 24) & 0xFF) == 0)
            return false;
        if (active.count >= MAX_QUADS)
            return false;
        int index = active.count++;
        int offset = index * FLOATS_PER_QUAD;
        float[] corners = active.corners;
        corners[offset] = (float) (tlX + cameraX);
        corners[offset + 1] = (float) (tlY + cameraY);
        corners[offset + 2] = (float) (tlZ + cameraZ);
        corners[offset + 3] = (float) (trX + cameraX);
        corners[offset + 4] = (float) (trY + cameraY);
        corners[offset + 5] = (float) (trZ + cameraZ);
        corners[offset + 6] = (float) (brX + cameraX);
        corners[offset + 7] = (float) (brY + cameraY);
        corners[offset + 8] = (float) (brZ + cameraZ);
        corners[offset + 9] = (float) (blX + cameraX);
        corners[offset + 10] = (float) (blY + cameraY);
        corners[offset + 11] = (float) (blZ + cameraZ);
        active.textures[index] = texture;
        active.colors[index] = argb;
        active.blends[index] = (byte) blend.ordinal();
        active.vMin[index] = 0f;
        active.vMax[index] = 1f;
        return true;
    }

    private static void addQuadRange(Identifier texture, Blend blend, int argb,
                                     double tlX, double tlY, double tlZ,
                                     double trX, double trY, double trZ,
                                     double brX, double brY, double brZ,
                                     double blX, double blY, double blZ,
                                     float v0, float v1) {
        if (addQuad(texture, blend, argb, tlX, tlY, tlZ, trX, trY, trZ, brX, brY, brZ, blX, blY, blZ)) {
            int index = active.count - 1;
            active.vMin[index] = v0;
            active.vMax[index] = v1;
        }
    }

    /** Camera-facing textured quad centered at a world position. */
    public static void billboard(Identifier texture, double x, double y, double z, float size, float rotationDegrees, int argb, Blend blend) {
        billboard(texture, x, y, z, size, size, rotationDegrees, argb, blend, false);
    }

    public static void billboard(Identifier texture, double x, double y, double z, float size, float rotationDegrees, int argb, Blend blend, boolean depthTested) {
        billboard(texture, x, y, z, size, size, rotationDegrees, argb, blend, depthTested);
    }

    public static void billboard(Identifier texture, double x, double y, double z, float width, float height,
                                 float rotationDegrees, int argb, Blend blend) {
        billboard(texture, x, y, z, width, height, rotationDegrees, argb, blend, false);
    }

    public static void billboard(Identifier texture, double x, double y, double z, float width, float height,
                                 float rotationDegrees, int argb, Blend blend, boolean depthTested) {
        if (texture == null || ((argb >>> 24) & 0xFF) == 0)
            return;
        if (!ensureCamera())
            return;
        float rightX = CAMERA_RIGHT.x;
        float rightY = CAMERA_RIGHT.y;
        float rightZ = CAMERA_RIGHT.z;
        float upX = CAMERA_UP.x;
        float upY = CAMERA_UP.y;
        float upZ = CAMERA_UP.z;
        if (rotationDegrees != 0.0f) {
            float radians = (float) Math.toRadians(rotationDegrees);
            float cos = (float) Math.cos(radians);
            float sin = (float) Math.sin(radians);
            float nx = rightX * cos + upX * sin;
            float ny = rightY * cos + upY * sin;
            float nz = rightZ * cos + upZ * sin;
            float mx = upX * cos - rightX * sin;
            float my = upY * cos - rightY * sin;
            float mz = upZ * cos - rightZ * sin;
            rightX = nx;
            rightY = ny;
            rightZ = nz;
            upX = mx;
            upY = my;
            upZ = mz;
        }
        float hw = width * 0.5f;
        float hh = height * 0.5f;
        float cx = (float) (x - cameraX);
        float cy = (float) (y - cameraY);
        float cz = (float) (z - cameraZ);
        float rx = rightX * hw;
        float ry = rightY * hw;
        float rz = rightZ * hw;
        float ux = upX * hh;
        float uy = upY * hh;
        float uz = upZ * hh;
        addQuad(texture, blend, argb,
                cx - rx + ux, cy - ry + uy, cz - rz + uz,
                cx + rx + ux, cy + ry + uy, cz + rz + uz,
                cx + rx - ux, cy + ry - uy, cz + rz - uz,
                cx - rx - ux, cy - ry - uy, cz - rz - uz);
    }

    /** Ground-plane textured quad centered at a world position. */
    public static void ground(Identifier texture, double x, double y, double z, float size, float rotationRadians, int argb, Blend blend) {
        ground(texture, x, y, z, size, size, rotationRadians, argb, blend, false);
    }

    public static void ground(Identifier texture, double x, double y, double z, float size, float rotationRadians, int argb, Blend blend, boolean depthTested) {
        ground(texture, x, y, z, size, size, rotationRadians, argb, blend, depthTested);
    }

    public static void ground(Identifier texture, double x, double y, double z, float width, float length,
                              float rotationRadians, int argb, Blend blend) {
        ground(texture, x, y, z, width, length, rotationRadians, argb, blend, false);
    }

    public static void ground(Identifier texture, double x, double y, double z, float width, float length,
                              float rotationRadians, int argb, Blend blend, boolean depthTested) {
        if (texture == null || ((argb >>> 24) & 0xFF) == 0)
            return;
        if (!ensureCamera())
            return;
        float sin = (float) Math.sin(rotationRadians);
        float cos = (float) Math.cos(rotationRadians);
        float halfW = cos * width * 0.5f;
        float halfWZ = -sin * width * 0.5f;
        float halfL = sin * length * 0.5f;
        float halfLZ = cos * length * 0.5f;
        float cx = (float) (x - cameraX);
        float cy = (float) (y - cameraY);
        float cz = (float) (z - cameraZ);
        addQuad(texture, blend, argb,
                cx - halfW + halfL, cy, cz - halfWZ + halfLZ,
                cx + halfW + halfL, cy, cz + halfWZ + halfLZ,
                cx + halfW - halfL, cy, cz + halfWZ - halfLZ,
                cx - halfW - halfL, cy, cz - halfWZ - halfLZ);
    }

    /** Arbitrary world-space textured quad from four corners. */
    public static void worldQuad(Identifier texture, Blend blend, int argb,
                                 double x0, double y0, double z0,
                                 double x1, double y1, double z1,
                                 double x2, double y2, double z2,
                                 double x3, double y3, double z3) {
        worldQuad(texture, blend, argb, false, x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3);
    }

    public static void worldQuad(Identifier texture, Blend blend, int argb, boolean depthTested,
                                 double x0, double y0, double z0,
                                 double x1, double y1, double z1,
                                 double x2, double y2, double z2,
                                 double x3, double y3, double z3) {
        if (texture == null || ((argb >>> 24) & 0xFF) == 0)
            return;
        if (!ensureCamera())
            return;
        addQuad(texture, blend, argb,
                x3 - cameraX, y3 - cameraY, z3 - cameraZ,
                x2 - cameraX, y2 - cameraY, z2 - cameraZ,
                x1 - cameraX, y1 - cameraY, z1 - cameraZ,
                x0 - cameraX, y0 - cameraY, z0 - cameraZ);
    }

    /** Camera-facing glowing beam between two world points. */
    public static void beam(Identifier texture, double x0, double y0, double z0, double x1, double y1, double z1,
                            float width, int argb, Blend blend, boolean depthTested) {
        if (texture == null || width <= 0f || ((argb >>> 24) & 0xFF) == 0)
            return;
        if (!ensureCamera())
            return;
        float ax = (float) (x0 - cameraX), ay = (float) (y0 - cameraY), az = (float) (z0 - cameraZ);
        float bx = (float) (x1 - cameraX), by = (float) (y1 - cameraY), bz = (float) (z1 - cameraZ);
        float tx = bx - ax, ty = by - ay, tz = bz - az;
        float mx = (ax + bx) * 0.5f, my = (ay + by) * 0.5f, mz = (az + bz) * 0.5f;
        float vx = mx, vy = my, vz = mz;
        float sx = ty * vz - tz * vy;
        float sy = tz * vx - tx * vz;
        float sz = tx * vy - ty * vx;
        float length = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (length < 1.0E-5f) {
            sx = CAMERA_RIGHT.x;
            sy = CAMERA_RIGHT.y;
            sz = CAMERA_RIGHT.z;
            length = 1.0f;
        }
        float half = width * 0.5f / length;
        sx *= half;
        sy *= half;
        sz *= half;
        addQuad(texture, blend, argb,
                bx - sx, by - sy, bz - sz,
                bx + sx, by + sy, bz + sz,
                ax + sx, ay + sy, az + sz,
                ax - sx, ay - sy, az - sz);
    }

    /** Camera-facing ribbon along a polyline. */
    public static void ribbon(Identifier texture, List<Vec3> points, float width, int colorStart, int colorEnd, Blend blend) {
        ribbon(texture, points, width, colorStart, colorEnd, blend, false);
    }

    public static void ribbon(Identifier texture, List<Vec3> points, float width, int colorStart, int colorEnd, Blend blend, boolean depthTested) {
        if (texture == null || points == null || points.size() < 2 || width <= 0f)
            return;
        if (!ensureCamera())
            return;
        float[] sides = ribbonSides(points, width);
        int last = points.size() - 1;
        for (int i = 0; i < last; i++) {
            float t0 = (float) i / last;
            float t1 = (float) (i + 1) / last;
            addRibbonQuad(texture, points, sides, i, last,
                    lerpColor(colorStart, colorEnd, (t0 + t1) * 0.5f), blend);
        }
    }
    /** Camera-facing ribbon using a per-point colour list (fades and gradients stay smooth). */
    public static void ribbonGradient(Identifier texture, List<Vec3> points, float width,
                                      List<Integer> colors, Blend blend, boolean depthTested) {
        if (texture == null || points == null || colors == null
                || points.size() < 2 || colors.size() != points.size() || width <= 0f)
            return;
        if (!ensureCamera())
            return;
        float[] sides = ribbonSides(points, width);
        int last = points.size() - 1;
        for (int i = 0; i < last; i++) {
            int color = lerpColor(colors.get(i), colors.get(i + 1), 0.5f);
            addRibbonQuad(texture, points, sides, i, last, color, blend);
        }
    }
    private static float[] ribbonSides(List<Vec3> points, float width) {
        float[] sides = new float[points.size() * 3];
        for (int i = 0; i < points.size(); i++) {
            Vec3 current = points.get(i);
            Vec3 prev = points.get(Math.max(0, i - 1));
            Vec3 next = points.get(Math.min(points.size() - 1, i + 1));
            float tx = (float) (next.x - prev.x);
            float ty = (float) (next.y - prev.y);
            float tz = (float) (next.z - prev.z);
            float vx = (float) (current.x - cameraX);
            float vy = (float) (current.y - cameraY);
            float vz = (float) (current.z - cameraZ);
            float sx = ty * vz - tz * vy;
            float sy = tz * vx - tx * vz;
            float sz = tx * vy - ty * vx;
            float length = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
            if (length < 1.0E-5f) {
                sx = CAMERA_RIGHT.x;
                sy = CAMERA_RIGHT.y;
                sz = CAMERA_RIGHT.z;
                length = 1.0f;
            }
            float halfWidth = width * 0.5f / length;
            sides[i * 3] = sx * halfWidth;
            sides[i * 3 + 1] = sy * halfWidth;
            sides[i * 3 + 2] = sz * halfWidth;
        }
        return sides;
    }
    private static void addRibbonQuad(Identifier texture, List<Vec3> points, float[] sides,
                                      int i, int last, int color, Blend blend) {
        Vec3 a = points.get(i);
        Vec3 b = points.get(i + 1);
        float t0 = (float) i / last;
        float t1 = (float) (i + 1) / last;
        int s0 = i * 3;
        int s1 = (i + 1) * 3;
        float ax = (float) (a.x - cameraX), ay = (float) (a.y - cameraY), az = (float) (a.z - cameraZ);
        float bx = (float) (b.x - cameraX), by = (float) (b.y - cameraY), bz = (float) (b.z - cameraZ);
        float asx = sides[s0], asy = sides[s0 + 1], asz = sides[s0 + 2];
        float bsx = sides[s1], bsy = sides[s1 + 1], bsz = sides[s1 + 2];
        addQuadRange(texture, blend, color,
                ax - asx, ay - asy, az - asz,
                ax + asx, ay + asy, az + asz,
                bx + bsx, by + bsy, bz + bsz,
                bx - bsx, by - bsy, bz - bsz,
                t0, t1);
    }

    public static int lerpColor(int from, int to, float t) {
        t = Math.clamp(t, 0.0f, 1.0f);
        int a = lerpChannel((from >>> 24) & 0xFF, (to >>> 24) & 0xFF, t);
        int r = lerpChannel((from >> 16) & 0xFF, (to >> 16) & 0xFF, t);
        int g = lerpChannel((from >> 8) & 0xFF, (to >> 8) & 0xFF, t);
        int b = lerpChannel(from & 0xFF, to & 0xFF, t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int lerpChannel(int from, int to, float t) {
        return Math.clamp((int) (from + (to - from) * t), 0, 255);
    }

    public static int withAlpha(int argb, float alpha) {
        int a = Math.clamp((int) (((argb >>> 24) & 0xFF) * alpha), 0, 255);
        return (a << 24) | (argb & 0xFFFFFF);
    }

    /** Uploads needed textures and queues the buffered geometry for NanoVG. */
    public static void enqueue() {
        FrameBuffer frame = active;
        if (frame.count == 0) {
            cameraCaptured = false;
            return;
        }
        NVGU vg = NVGU.INSTANCE;
        if (vg == null || !vg.isCreated()) {
            frame.count = 0;
            cameraCaptured = false;
            return;
        }
        for (int i = 0; i < frame.count; i++)
            ensureTexture(vg, frame.textures[i]);
        FrameBuffer previous = queued;
        previous.count = 0;
        queued = frame;
        active = previous;
        cameraCaptured = false;
        if (Client.nanoVgManager != null)
            Client.nanoVgManager.loadWorldAnchored(WorldNanoRenderer::drawQueued);
    }

    private static void ensureTexture(NVGU vg, Identifier id) {
        if (id == null)
            return;
        String key = id.toString();
        if (vg.hasTexture(key) || FAILED_TEXTURES.contains(id))
            return;
        try (InputStream stream = ResourceFallback.open(id)) {
            vg.createTexture(key, stream, 0);
            if (!vg.hasTexture(key))
                FAILED_TEXTURES.add(id);
        } catch (Throwable ignored) {
            FAILED_TEXTURES.add(id);
        }
    }

    private static void drawQueued(NVGU vg) {
        FrameBuffer frame = queued;
        try {
            if (frame.count == 0 || vg == null || !vg.isCreated())
                return;
            float screenWidth = NanoVGManager.getScaledScreenWidth();
            float screenHeight = NanoVGManager.getScaledScreenHeight();
            long handle = vg.getHandle();
            nvgSave(handle);
            int currentBlend = -1;
            for (int i = 0; i < frame.count; i++) {
                String key = frame.textures[i].toString();
                if (!vg.hasTexture(key))
                    continue;
                int offset = i * FLOATS_PER_QUAD;
                float[] c = frame.corners;
                if (!projectQuad(c, offset, screenWidth, screenHeight))
                    continue;
                float tlX = PROJECTED[0], tlY = PROJECTED[1];
                float trX = PROJECTED[2], trY = PROJECTED[3];
                float brX = PROJECTED[4], brY = PROJECTED[5];
                float blX = PROJECTED[6], blY = PROJECTED[7];
                if (Math.max(tlX, Math.max(trX, Math.max(brX, blX))) < -SCREEN_MARGIN
                        || Math.min(tlX, Math.min(trX, Math.min(brX, blX))) > screenWidth + SCREEN_MARGIN
                        || Math.max(tlY, Math.max(trY, Math.max(brY, blY))) < -SCREEN_MARGIN
                        || Math.min(tlY, Math.min(trY, Math.min(brY, blY))) > screenHeight + SCREEN_MARGIN)
                    continue;
                float a = trX - tlX;
                float b = trY - tlY;
                float cx0 = blX - tlX;
                float d = blY - tlY;
                float det = a * d - b * cx0;
                if (Math.abs(det) < 1.0E-5f)
                    continue;
                int blendOrd = frame.blends[i];
                if (blendOrd != currentBlend) {
                    currentBlend = blendOrd;
                    nvgGlobalCompositeOperation(handle, blendOrd == Blend.ALPHA.ordinal() ? NVG_SOURCE_OVER : NVG_LIGHTER);
                }
                int argb = frame.colors[i];
                float alpha = ((argb >>> 24) & 0xFF) / 255f;
                if (blendOrd == Blend.GLOW.ordinal())
                    alpha = Math.min(1f, alpha * GLOW_GAIN);
                float r = ((argb >> 16) & 0xFF) / 255f;
                float g = ((argb >> 8) & 0xFF) / 255f;
                float blue = (argb & 0xFF) / 255f;
                float v0 = frame.vMin[i];
                float v1 = frame.vMax[i];
                float span = Math.max(1.0E-4f, v1 - v0);
                nvgSave(handle);
                nvgTransform(handle, a, b, cx0, d, tlX, tlY);
                TrackedNanoVG.nvgBeginPath(handle);
                TrackedNanoVG.nvgRect(handle, 0f, 0f, 1f, 1f);
                NVGUColour textureColour = vg.texture(key, 0f, -v0 / span, 1f, 1f / span);
                NVGPaint paint = textureColour.getPaint();
                setTint(paint.innerColor(), r, g, blue, alpha);
                setTint(paint.outerColor(), r, g, blue, alpha);
                nvgFillPaint(handle, paint);
                TrackedNanoVG.nvgFill(handle);
                nvgRestore(handle);
            }
            nvgRestore(handle);
        } finally {
            frame.count = 0;
        }
    }

    private static boolean projectQuad(float[] corners, int offset, float screenWidth, float screenHeight) {
        for (int corner = 0; corner < 4; corner++) {
            int base = offset + corner * 3;
            if (!RenderUtil.INSTANCE.renderedWorldToClip(corners[base], corners[base + 1], corners[base + 2], CLIP))
                return false;
            float w = CLIP.w;
            if (w < NEAR_W || Float.isNaN(w) || Float.isInfinite(w))
                return false;
            float sx = (CLIP.x / w * 0.5f + 0.5f) * screenWidth;
            float sy = (0.5f - CLIP.y / w * 0.5f) * screenHeight;
            if (Float.isNaN(sx) || Float.isNaN(sy) || Float.isInfinite(sx) || Float.isInfinite(sy))
                return false;
            PROJECTED[corner * 2] = sx;
            PROJECTED[corner * 2 + 1] = sy;
        }
        return true;
    }

    private static void setTint(NVGColor color, float r, float g, float b, float a) {
        color.r(r).g(g).b(b).a(a);
    }

    private static final class FrameBuffer {
        final float[] corners = new float[MAX_QUADS * FLOATS_PER_QUAD];
        final Identifier[] textures = new Identifier[MAX_QUADS];
        final int[] colors = new int[MAX_QUADS];
        final byte[] blends = new byte[MAX_QUADS];
        final float[] vMin = new float[MAX_QUADS];
        final float[] vMax = new float[MAX_QUADS];
        int count;
    }
}
