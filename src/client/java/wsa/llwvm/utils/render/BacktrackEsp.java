package wsa.llwvm.utils.render;

import wsa.llwvm.Client;
import wsa.llwvm.events.EventListener;
import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.RenderHudEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;
import org.nvgu.NVGU;

import java.awt.Color;
import java.util.List;
import java.util.function.Consumer;

import static org.lwjgl.nanovg.NanoVG.*;

/**
 * Glowing, layered world-space box renderer used by Backtrack to mark the
 * server-side target position while entity packets are delayed.
 */
public final class BacktrackEsp implements EventListener {
    private static final BacktrackEsp INSTANCE = new BacktrackEsp();

    private static final int MAX_ENTRIES = 4;
    private static final int MAX_ECHOES = 8;
    private static final int MAX_BOXES = MAX_ECHOES + 1;
    private static final int MAX_FACE_VERTICES = 6;
    private static final float NEAR_W = 0.05f;
    private static final float FADE_IN_SECONDS = 0.14f;
    private static final float FADE_OUT_SECONDS = 0.28f;
    private static final double BOX_EXPAND = 0.025D;
    private static final double BEAM_HEIGHT = 1.15D;

    private static final int[][] FACE_CORNERS = {
            {0, 2, 6, 4}, {1, 3, 7, 5},
            {0, 1, 5, 4}, {2, 3, 7, 6},
            {0, 1, 3, 2}, {4, 5, 7, 6}
    };
    private static final int[] EDGE_FROM = new int[12];
    private static final int[] EDGE_TO = new int[12];
    private static final int[] EDGE_FACE_A = new int[12];
    private static final int[] EDGE_FACE_B = new int[12];

    static {
        int edge = 0;
        for (int corner = 0; corner < 8; corner++) {
            for (int axis = 0; axis < 3; axis++) {
                if ((corner >> axis & 1) != 0)
                    continue;

                int first = (axis + 1) % 3;
                int second = (axis + 2) % 3;
                EDGE_FROM[edge] = corner;
                EDGE_TO[edge] = corner | 1 << axis;
                EDGE_FACE_A[edge] = first * 2 + (corner >> first & 1);
                EDGE_FACE_B[edge] = second * 2 + (corner >> second & 1);
                edge++;
            }
        }
    }

    private final Minecraft mc = Minecraft.getInstance();
    private final Entry[] entries = new Entry[MAX_ENTRIES];
    private final Vector4f clip = new Vector4f();
    private final float[] clipCorners = new float[24];
    private final float[] polygonIn = new float[MAX_FACE_VERTICES * 3];
    private final float[] polygonOut = new float[MAX_FACE_VERTICES * 3];
    private final boolean[] frontFaces = new boolean[6];
    private final Consumer<NVGU> drawer = this::draw;
    private int entryCount;
    private boolean registered;
    private boolean hasProjected;
    private long lastFrameNanos;
    private long lastProjectedNanos;

    private BacktrackEsp() {
        for (int i = 0; i < MAX_ENTRIES; i++)
            entries[i] = new Entry();
    }

    public static void show(Object owner, AABB box, Vec3 origin, List<Vec3> trail) {
        if (owner == null || box == null)
            return;
        INSTANCE.put(owner, box, origin, trail);
    }

    public static void hide(Object owner) {
        if (owner == null)
            return;
        for (int i = 0; i < INSTANCE.entryCount; i++) {
            Entry entry = INSTANCE.entries[i];
            if (entry.owner == owner)
                entry.target = false;
        }
    }

    private void put(Object owner, AABB box, Vec3 origin, List<Vec3> trail) {
        Entry entry = null;
        for (int i = 0; i < entryCount; i++) {
            if (entries[i].owner == owner) {
                entry = entries[i];
                break;
            }
        }

        if (entry == null) {
            if (entryCount < MAX_ENTRIES) {
                entry = entries[entryCount++];
            } else {
                for (int i = 0; i < entryCount; i++) {
                    Entry candidate = entries[i];
                    if (!candidate.target && (entry == null || candidate.alpha < entry.alpha))
                        entry = candidate;
                }
                if (entry == null)
                    return;
            }
            entry.owner = owner;
            entry.alpha = 0f;
            entry.fresh = true;
        }

        entry.target = true;
        entry.box = box;
        entry.origin = origin;
        entry.trailCount = 0;
        if (trail != null) {
            int limit = Math.min(trail.size(), MAX_ECHOES);
            int start = Math.max(0, trail.size() - limit);
            for (int i = start; i < trail.size(); i++) {
                Vec3 point = trail.get(i);
                if (point == null || !Double.isFinite(point.x) || !Double.isFinite(point.y) || !Double.isFinite(point.z))
                    continue;
                entry.trail[entry.trailCount++] = point;
            }
        }
        setRegistered(true);
    }

    private void setRegistered(boolean state) {
        if (registered == state || Client.eventManager == null)
            return;

        registered = state;
        if (state)
            Client.eventManager.register(this);
        else
            Client.eventManager.unregister(this);
    }

    private void clear() {
        for (int i = 0; i < entryCount; i++) {
            Entry entry = entries[i];
            entry.owner = null;
            entry.target = false;
            entry.box = null;
            entry.origin = null;
            entry.trailCount = 0;
            entry.boxCount = 0;
        }
        entryCount = 0;
        hasProjected = false;
        lastFrameNanos = 0L;
        lastProjectedNanos = 0L;
        setRegistered(false);
    }

    @Override
    public void onWorld(WorldEvent event) {
        clear();
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        long now = System.nanoTime();
        float deltaSeconds = lastFrameNanos == 0L ? 0f : Math.min(0.1f, (now - lastFrameNanos) / 1_000_000_000f);
        lastFrameNanos = now;
        hasProjected = false;

        for (int i = entryCount - 1; i >= 0; i--) {
            Entry entry = entries[i];
            if (entry.target)
                entry.alpha = Math.min(1f, entry.alpha + deltaSeconds / FADE_IN_SECONDS);
            else
                entry.alpha = Math.max(0f, entry.alpha - deltaSeconds / FADE_OUT_SECONDS);

            if (!entry.target && entry.alpha <= 0f) {
                removeAt(i);
                continue;
            }
        }

        if (entryCount == 0) {
            clear();
            return;
        }

        if (mc.player == null || mc.level == null || !RenderUtil.shouldRenderWorldHudOverlays())
            return;

        Vec3 camera = mc.gameRenderer.mainCamera().position();
        float screenWidth = NanoVGManager.getScaledScreenWidth();
        float screenHeight = NanoVGManager.getScaledScreenHeight();
        lastProjectedNanos = now;
        for (int i = 0; i < entryCount; i++) {
            Entry entry = entries[i];
            projectEntry(entry, camera, screenWidth, screenHeight);
            hasProjected |= entry.boxCount > 0;
        }
    }

    private void removeAt(int index) {
        int last = --entryCount;
        Entry removed = entries[index];
        entries[index] = entries[last];
        entries[last] = removed;
        removed.owner = null;
        removed.target = false;
        removed.box = null;
        removed.origin = null;
        removed.trailCount = 0;
        removed.boxCount = 0;
    }

    @Override
    public void onRenderHud(RenderHudEvent event) {
        if (hasProjected && entryCount > 0 && RenderUtil.shouldRenderWorldHudOverlays())
            Client.nanoVgManager.loadWorldAnchored(drawer);
    }

    private void projectEntry(Entry entry, Vec3 camera, float screenWidth, float screenHeight) {
        entry.boxCount = 0;
        if (entry.alpha <= 0f || entry.box == null)
            return;

        float pulse = 0.5f + 0.5f * (float) Math.sin(lastProjectedNanos * 1.0e-9 * 4.6);
        int echoes = Math.min(entry.trailCount, MAX_ECHOES);
        for (int i = 0; i < echoes; i++) {
            Vec3 point = entry.trail[i];
            double age = (echoes - i) / (double) (echoes + 1);
            float alpha = entry.alpha * (float) (0.36D * (1D - age) + 0.05D);
            AABB echoBox = offsetBox(entry.box, entry.origin, point);
            ProjectedBox box = entry.boxes[entry.boxCount];
            if (projectBox(box, echoBox, camera, screenWidth, screenHeight, alpha, false))
                entry.boxCount++;
        }

        ProjectedBox main = entry.boxes[entry.boxCount];
        if (projectBox(main, entry.box, camera, screenWidth, screenHeight, entry.alpha, true)) {
            main.pulse = pulse;
            entry.boxCount++;
        }
    }

    private static AABB offsetBox(AABB baseBox, Vec3 origin, Vec3 position) {
        double halfWidth = (baseBox.maxX - baseBox.minX) * 0.5D;
        double height = baseBox.maxY - baseBox.minY;
        double dy = origin != null ? position.y - origin.y : 0.0D;
        return new AABB(
                position.x - halfWidth, baseBox.minY + dy, position.z - halfWidth,
                position.x + halfWidth, baseBox.minY + dy + height, position.z + halfWidth
        );
    }

    private boolean projectBox(ProjectedBox out, AABB box, Vec3 camera, float screenWidth, float screenHeight,
                               float alpha, boolean main) {
        out.reset();
        if (alpha <= 0.002f)
            return false;

        double minX = box.minX - BOX_EXPAND, minY = box.minY - BOX_EXPAND, minZ = box.minZ - BOX_EXPAND;
        double maxX = box.maxX + BOX_EXPAND, maxY = box.maxY + BOX_EXPAND, maxZ = box.maxZ + BOX_EXPAND;
        if (!RenderUtil.INSTANCE.isAabInRenderedWorldFrustum(minX, minY, minZ, maxX, maxY, maxZ))
            return false;

        frontFaces[0] = camera.x < minX;
        frontFaces[1] = camera.x > maxX;
        frontFaces[2] = camera.y < minY;
        frontFaces[3] = camera.y > maxY;
        frontFaces[4] = camera.z < minZ;
        frontFaces[5] = camera.z > maxZ;
        if (!frontFaces[0] && !frontFaces[1] && !frontFaces[2] && !frontFaces[3] && !frontFaces[4] && !frontFaces[5])
            return false;

        for (int corner = 0; corner < 8; corner++) {
            if (!RenderUtil.INSTANCE.renderedWorldToClip(
                    (corner & 1) != 0 ? maxX : minX,
                    (corner & 2) != 0 ? maxY : minY,
                    (corner & 4) != 0 ? maxZ : minZ,
                    clip
            ))
                return false;

            int offset = corner * 3;
            clipCorners[offset] = clip.x;
            clipCorners[offset + 1] = clip.y;
            clipCorners[offset + 2] = clip.w;
        }

        out.alpha = alpha;
        out.main = main;

        for (int face = 0; face < 6; face++) {
            if (!frontFaces[face])
                continue;
            projectFace(out, face, screenWidth, screenHeight);
        }

        for (int edge = 0; edge < 12; edge++) {
            if (!frontFaces[EDGE_FACE_A[edge]] && !frontFaces[EDGE_FACE_B[edge]])
                continue;
            projectEdge(out, EDGE_FROM[edge] * 3, EDGE_TO[edge] * 3, screenWidth, screenHeight);
        }

        for (int corner = 0; corner < 8; corner++) {
            int offset = corner * 3;
            float w = clipCorners[offset + 2];
            if (w < NEAR_W)
                continue;
            if (out.cornerCount < 8) {
                int target = out.cornerCount++ * 2;
                out.corners[target] = toScreenX(clipCorners[offset], w, screenWidth);
                out.corners[target + 1] = toScreenY(clipCorners[offset + 1], w, screenHeight);
            }
        }

        if (main && RenderUtil.INSTANCE.renderedWorldToClip(
                (minX + maxX) * 0.5D, maxY + BEAM_HEIGHT, (minZ + maxZ) * 0.5D, clip) && clip.w >= NEAR_W) {
            float endX = toScreenX(clip.x, clip.w, screenWidth);
            float endY = toScreenY(clip.y, clip.w, screenHeight);
            if (RenderUtil.INSTANCE.renderedWorldToClip(
                    (minX + maxX) * 0.5D, maxY, (minZ + maxZ) * 0.5D, clip) && clip.w >= NEAR_W) {
                out.beamStartX = toScreenX(clip.x, clip.w, screenWidth);
                out.beamStartY = toScreenY(clip.y, clip.w, screenHeight);
                out.beamEndX = endX;
                out.beamEndY = endY;
                out.hasBeam = true;
            }
        }

        return out.edgeCount > 0 || out.faceCount > 0;
    }

    private void projectFace(ProjectedBox out, int face, float screenWidth, float screenHeight) {
        int[] corners = FACE_CORNERS[face];
        for (int i = 0; i < 4; i++)
            System.arraycopy(clipCorners, corners[i] * 3, polygonIn, i * 3, 3);

        int count = 0;
        for (int i = 0; i < 4; i++) {
            int current = i * 3;
            int next = (i + 1) % 4 * 3;
            float currentW = polygonIn[current + 2];
            float nextW = polygonIn[next + 2];
            boolean currentInside = currentW >= NEAR_W;
            if (currentInside) {
                System.arraycopy(polygonIn, current, polygonOut, count * 3, 3);
                count++;
            }
            if (currentInside != nextW >= NEAR_W) {
                float t = (NEAR_W - currentW) / (nextW - currentW);
                int target = count * 3;
                polygonOut[target] = polygonIn[current] + (polygonIn[next] - polygonIn[current]) * t;
                polygonOut[target + 1] = polygonIn[current + 1] + (polygonIn[next + 1] - polygonIn[current + 1]) * t;
                polygonOut[target + 2] = NEAR_W;
                count++;
            }
        }
        if (count < 3)
            return;

        if (out.faceCount >= out.faceVertices.length / (MAX_FACE_VERTICES * 2))
            return;
        int slot = out.faceCount++;
        out.faceTop[slot] = face == 3;
        out.faceVertexCounts[slot] = count;
        int base = slot * MAX_FACE_VERTICES * 2;
        for (int i = 0; i < count; i++) {
            int offset = i * 3;
            float w = polygonOut[offset + 2];
            out.faceVertices[base + i * 2] = toScreenX(polygonOut[offset], w, screenWidth);
            out.faceVertices[base + i * 2 + 1] = toScreenY(polygonOut[offset + 1], w, screenHeight);
        }
    }

    private void projectEdge(ProjectedBox out, int from, int to, float screenWidth, float screenHeight) {
        float fromX = clipCorners[from], fromY = clipCorners[from + 1], fromW = clipCorners[from + 2];
        float toX = clipCorners[to], toY = clipCorners[to + 1], toW = clipCorners[to + 2];
        if (fromW < NEAR_W && toW < NEAR_W)
            return;

        if (fromW < NEAR_W) {
            float t = (NEAR_W - fromW) / (toW - fromW);
            fromX += (toX - fromX) * t;
            fromY += (toY - fromY) * t;
            fromW = NEAR_W;
        } else if (toW < NEAR_W) {
            float t = (NEAR_W - toW) / (fromW - toW);
            toX += (fromX - toX) * t;
            toY += (fromY - toY) * t;
            toW = NEAR_W;
        }

        if (out.edgeCount >= out.edgeVertices.length / 4)
            return;
        int offset = out.edgeCount++ * 4;
        out.edgeVertices[offset] = toScreenX(fromX, fromW, screenWidth);
        out.edgeVertices[offset + 1] = toScreenY(fromY, fromW, screenHeight);
        out.edgeVertices[offset + 2] = toScreenX(toX, toW, screenWidth);
        out.edgeVertices[offset + 3] = toScreenY(toY, toW, screenHeight);
    }

    private static float toScreenX(float clipX, float clipW, float screenWidth) {
        return (clipX / clipW * 0.5f + 0.5f) * screenWidth;
    }

    private static float toScreenY(float clipY, float clipW, float screenHeight) {
        return (0.5f - clipY / clipW * 0.5f) * screenHeight;
    }

    private void draw(NVGU vg) {
        if (entryCount == 0 || !hasProjected)
            return;

        long handle = vg.getHandle();
        nvgSave(handle);
        nvgLineJoin(handle, NVG_ROUND);
        nvgLineCap(handle, NVG_ROUND);

        Color color = RenderColors.BACKTRACK_TARGET;
        for (int i = 0; i < entryCount; i++)
            drawEntry(vg, handle, entries[i], color);

        nvgRestore(handle);
    }

    private void drawEntry(NVGU vg, long handle, Entry entry, Color color) {
        for (int i = 0; i < entry.boxCount; i++) {
            ProjectedBox box = entry.boxes[i];
            if (i == entry.boxCount - 1 && box.main)
                drawMainBox(vg, handle, box, color);
            else
                drawEchoBox(vg, handle, box, color);
        }
    }

    private void drawEchoBox(NVGU vg, long handle, ProjectedBox box, Color color) {
        if (box.edgeCount == 0)
            return;

        float opacity = box.alpha;
        nvgBeginPath(handle);
        emitEdges(handle, box);
        nvgStrokeWidth(handle, 5.5f);
        nvgStrokeColor(handle, alpha(vg, color, 0.12f * opacity));
        nvgStroke(handle);
        nvgStrokeWidth(handle, 1.35f);
        nvgStrokeColor(handle, alpha(vg, color, 0.55f * opacity));
        nvgStroke(handle);
    }

    private void drawMainBox(NVGU vg, long handle, ProjectedBox box, Color color) {
        float opacity = box.alpha;
        float pulse = 0.78f + 0.22f * box.pulse;

        if (box.faceCount > 0) {
            nvgBeginPath(handle);
            boolean anySide = false;
            for (int face = 0; face < box.faceCount; face++) {
                if (!box.faceTop[face])
                    anySide |= emitFace(handle, box, face);
            }
            if (anySide) {
                nvgFillColor(handle, alpha(vg, color, 0.075f * opacity * pulse));
                nvgFill(handle);
            }

            nvgBeginPath(handle);
            boolean anyTop = false;
            for (int face = 0; face < box.faceCount; face++) {
                if (box.faceTop[face])
                    anyTop |= emitFace(handle, box, face);
            }
            if (anyTop) {
                nvgFillColor(handle, alpha(vg, color, 0.16f * opacity * pulse));
                nvgFill(handle);
            }
        }

        if (box.edgeCount > 0) {
            nvgBeginPath(handle);
            emitEdges(handle, box);

            nvgStrokeWidth(handle, 13f);
            nvgStrokeColor(handle, alpha(vg, color, 0.075f * opacity * pulse));
            nvgStroke(handle);

            nvgStrokeWidth(handle, 6.2f);
            nvgStrokeColor(handle, alpha(vg, color, 0.19f * opacity * pulse));
            nvgStroke(handle);

            nvgStrokeWidth(handle, 2.0f);
            nvgStrokeColor(handle, alpha(vg, color, 0.98f * opacity));
            nvgStroke(handle);

            nvgStrokeWidth(handle, 0.75f);
            nvgStrokeColor(handle, alpha(vg, mixWithWhite(color), 0.55f * opacity));
            nvgStroke(handle);
        }

        if (box.hasBeam) {
            float beamPulse = 0.72f + 0.28f * box.pulse;
            nvgBeginPath(handle);
            nvgMoveTo(handle, box.beamStartX, box.beamStartY);
            nvgLineTo(handle, box.beamEndX, box.beamEndY);
            nvgStrokeWidth(handle, 9f);
            nvgStrokeColor(handle, alpha(vg, color, 0.07f * opacity * beamPulse));
            nvgStroke(handle);
            nvgStrokeWidth(handle, 2.2f);
            nvgStrokeColor(handle, alpha(vg, color, 0.45f * opacity * beamPulse));
            nvgStroke(handle);

            float radius = 6.5f + box.pulse * 2.5f;
            nvgBeginPath(handle);
            nvgCircle(handle, box.beamEndX, box.beamEndY, radius * 2.4f);
            nvgFillColor(handle, alpha(vg, color, 0.10f * opacity * beamPulse));
            nvgFill(handle);

            nvgBeginPath(handle);
            nvgCircle(handle, box.beamEndX, box.beamEndY, radius);
            nvgFillColor(handle, alpha(vg, color, 0.26f * opacity));
            nvgFill(handle);

            nvgBeginPath(handle);
            nvgCircle(handle, box.beamEndX, box.beamEndY, 2.6f);
            nvgFillColor(handle, alpha(vg, mixWithWhite(color), 0.95f * opacity));
            nvgFill(handle);

            nvgBeginPath(handle);
            nvgCircle(handle, box.beamEndX, box.beamEndY, radius + 2.5f);
            nvgStrokeWidth(handle, 1.2f);
            nvgStrokeColor(handle, alpha(vg, color, 0.5f * opacity * (1f - box.pulse * 0.4f)));
            nvgStroke(handle);
        }

        if (box.cornerCount > 0) {
            for (int i = 0; i < box.cornerCount; i++) {
                float x = box.corners[i * 2];
                float y = box.corners[i * 2 + 1];
                nvgBeginPath(handle);
                nvgCircle(handle, x, y, 5.5f);
                nvgFillColor(handle, alpha(vg, color, 0.14f * opacity * pulse));
                nvgFill(handle);
                nvgBeginPath(handle);
                nvgCircle(handle, x, y, 1.75f);
                nvgFillColor(handle, alpha(vg, mixWithWhite(color), 0.9f * opacity));
                nvgFill(handle);
            }
        }
    }

    private static boolean emitFace(long handle, ProjectedBox box, int face) {
        int base = face * MAX_FACE_VERTICES * 2;
        int count = box.faceVertexCounts[face];
        if (count < 3)
            return false;
        nvgMoveTo(handle, box.faceVertices[base], box.faceVertices[base + 1]);
        for (int i = 1; i < count; i++)
            nvgLineTo(handle, box.faceVertices[base + i * 2], box.faceVertices[base + i * 2 + 1]);
        nvgClosePath(handle);
        return true;
    }

    private static void emitEdges(long handle, ProjectedBox box) {
        for (int i = 0; i < box.edgeCount; i++) {
            int offset = i * 4;
            nvgMoveTo(handle, box.edgeVertices[offset], box.edgeVertices[offset + 1]);
            nvgLineTo(handle, box.edgeVertices[offset + 2], box.edgeVertices[offset + 3]);
        }
    }

    private static org.lwjgl.nanovg.NVGColor alpha(NVGU vg, Color color, float alpha) {
        return vg.createAndStoreColour(color).a(Math.clamp(alpha, 0f, 1f));
    }

    private static Color mixWithWhite(Color color) {
        return new Color(
                (int) (color.getRed() + (255 - color.getRed()) * 0.55f),
                (int) (color.getGreen() + (255 - color.getGreen()) * 0.55f),
                (int) (color.getBlue() + (255 - color.getBlue()) * 0.55f)
        );
    }

    private static final class Entry {
        private Object owner;
        private boolean target;
        private boolean fresh;
        private float alpha;
        private AABB box;
        private Vec3 origin;
        private final Vec3[] trail = new Vec3[MAX_ECHOES];
        private int trailCount;
        private final ProjectedBox[] boxes = new ProjectedBox[MAX_BOXES];
        private int boxCount;

        private Entry() {
            for (int i = 0; i < MAX_BOXES; i++)
                boxes[i] = new ProjectedBox();
        }
    }

    private static final class ProjectedBox {
        private float alpha;
        private boolean main;
        private float pulse;
        private int edgeCount;
        private final float[] edgeVertices = new float[12 * 4];
        private int faceCount;
        private final int[] faceVertexCounts = new int[6];
        private final boolean[] faceTop = new boolean[6];
        private final float[] faceVertices = new float[6 * MAX_FACE_VERTICES * 2];
        private int cornerCount;
        private final float[] corners = new float[8 * 2];
        private boolean hasBeam;
        private float beamStartX, beamStartY, beamEndX, beamEndY;

        private void reset() {
            alpha = 0f;
            main = false;
            pulse = 0f;
            edgeCount = 0;
            faceCount = 0;
            cornerCount = 0;
            hasBeam = false;
        }
    }
}
