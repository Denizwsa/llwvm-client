package wsa.llwvm.utils.render.shader;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;
import wsa.llwvm.utils.render.vulkan.VulkanUiTarget;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * RenderPearl world-space textured effect renderer.
 */
public final class WorldShaderRenderer {
    public enum Blend {
        ADDITIVE,
        ALPHA,
        GLOW
    }

    private static final int FLOATS_PER_VERTEX = 9;
    private static final int VERTICES_PER_QUAD = 6;
    private static final int VERTEX_BYTES = FLOATS_PER_VERTEX * 4;
    private static final int WORLD_UBO_BYTES = 80;

    private static final BlendFunction ADDITIVE_BLEND = new BlendFunction(
            BlendFactor.SRC_ALPHA, BlendFactor.ONE, BlendFactor.ONE, BlendFactor.ONE
    );
    private static final BlendFunction ALPHA_BLEND = new BlendFunction(
            BlendFactor.SRC_ALPHA, BlendFactor.ONE_MINUS_SRC_ALPHA, BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA
    );

    private static final BindGroupLayout WORLD_GROUP = BindGroupLayout.builder()
            .withUniform("KrsWorld", UniformType.UNIFORM_BUFFER)
            .withUniform("Sampler0", UniformType.COMBINED_IMAGE_SAMPLER)
            .build();

    private static final VertexFormat VERTEX_FORMAT = VertexFormat.builder(0)
            .addAttribute("Position", GpuFormat.RGB32_FLOAT)
            .addAttribute("UV0", GpuFormat.RG32_FLOAT)
            .addAttribute("Color", GpuFormat.RGBA32_FLOAT)
            .build();

    private static final DepthStencilState DEPTH_STATE = new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, false);

    private static final RenderPipeline ADDITIVE_PIPELINE = pipeline("pipeline/world_fx_additive", ADDITIVE_BLEND, false);
    private static final RenderPipeline ALPHA_PIPELINE = pipeline("pipeline/world_fx_alpha", ALPHA_BLEND, false);
    private static final RenderPipeline GLOW_PIPELINE = pipeline("pipeline/world_fx_glow", ADDITIVE_BLEND, false, "core/krs_world_glow");
    private static final RenderPipeline ADDITIVE_DEPTH_PIPELINE = pipeline("pipeline/world_fx_additive_depth", ADDITIVE_BLEND, true);
    private static final RenderPipeline ALPHA_DEPTH_PIPELINE = pipeline("pipeline/world_fx_alpha_depth", ALPHA_BLEND, true);
    private static final RenderPipeline GLOW_DEPTH_PIPELINE = pipeline("pipeline/world_fx_glow_depth", ADDITIVE_BLEND, true, "core/krs_world_glow");

    private static final Map<BatchKey, Batch> BATCHES = new LinkedHashMap<>();
    private static final Map<Identifier, TextureEntry> TEXTURES = new HashMap<>();

    private static long lastDeviceId = -1L;
    private static final Matrix4f VIEW_PROJECTION = new Matrix4f();
    private static final Vector3f CAMERA_RIGHT = new Vector3f();
    private static final Vector3f CAMERA_UP = new Vector3f();
    private static final Vector3f CAMERA_FORWARD = new Vector3f();
    private static double cameraX;
    private static double cameraY;
    private static double cameraZ;
    private static boolean cameraCaptured;

    private WorldShaderRenderer() {
    }

    private static Identifier llwvm(String path) {
        return Identifier.fromNamespaceAndPath("llwvm", path);
    }

    public static Identifier texture(String path) {
        return llwvm("textures/" + path);
    }

    private static RenderPipeline pipeline(String path, BlendFunction blend, boolean depthTested) {
        return pipeline(path, blend, depthTested, "core/krs_world_sprite");
    }

    private static RenderPipeline pipeline(String path, BlendFunction blend, boolean depthTested, String fragmentShader) {
        RenderPipeline.Builder builder = RenderPipeline.builder()
                .withLocation(llwvm(path))
                .withVertexShader(llwvm("core/krs_world_sprite"))
                .withFragmentShader(llwvm(fragmentShader))
                .withBindGroupLayout(WORLD_GROUP)
                .withVertexBinding(0, VERTEX_FORMAT)
                .withColorTargetState(new ColorTargetState(blend))
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withCull(false);
        if (depthTested)
            builder.withDepthStencilState(DEPTH_STATE);
        return builder.build();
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
        cameraX = pos.x;
        cameraY = pos.y;
        cameraZ = pos.z;
        Quaternionf rotation = camera.rotation();
        if (rotation == null)
            return false;
        CAMERA_RIGHT.set(1.0f, 0.0f, 0.0f);
        CAMERA_UP.set(0.0f, 1.0f, 0.0f);
        CAMERA_FORWARD.set(0.0f, 0.0f, 1.0f);
        rotation.transform(CAMERA_RIGHT);
        rotation.transform(CAMERA_UP);
        rotation.transform(CAMERA_FORWARD);
        return true;
    }

    public static boolean ready() {
        return ensureCamera();
    }

    private static boolean ensureCamera() {
        if (cameraCaptured)
            return true;
        cameraCaptured = captureCamera();
        return cameraCaptured;
    }

    public static void clear() {
        BATCHES.clear();
        cameraCaptured = false;
    }

    public static boolean hasQueued() {
        for (Batch batch : BATCHES.values()) {
            if (batch.size > 0)
                return true;
        }
        return false;
    }

    private static Batch batch(Identifier texture, Blend blend, boolean depthTested) {
        return BATCHES.computeIfAbsent(new BatchKey(texture, blend, depthTested), key -> new Batch());
    }

    private static void quad(Batch batch,
                             float x0, float y0, float z0, float u0, float v0,
                             float x1, float y1, float z1, float u1, float v1,
                             float x2, float y2, float z2, float u2, float v2,
                             float x3, float y3, float z3, float u3, float v3,
                             int argb) {
        float r = ((argb >> 16) & 0xFF) / 255.0f;
        float g = ((argb >> 8) & 0xFF) / 255.0f;
        float b = (argb & 0xFF) / 255.0f;
        float a = ((argb >>> 24) & 0xFF) / 255.0f;
        vertex(batch, x0, y0, z0, u0, v0, r, g, b, a);
        vertex(batch, x1, y1, z1, u1, v1, r, g, b, a);
        vertex(batch, x2, y2, z2, u2, v2, r, g, b, a);
        vertex(batch, x0, y0, z0, u0, v0, r, g, b, a);
        vertex(batch, x2, y2, z2, u2, v2, r, g, b, a);
        vertex(batch, x3, y3, z3, u3, v3, r, g, b, a);
    }

    private static void vertex(Batch batch, float x, float y, float z, float u, float v, float r, float g, float b, float a) {
        batch.ensure(FLOATS_PER_VERTEX);
        int o = batch.size;
        batch.data[o] = x;
        batch.data[o + 1] = y;
        batch.data[o + 2] = z;
        batch.data[o + 3] = u;
        batch.data[o + 4] = v;
        batch.data[o + 5] = r;
        batch.data[o + 6] = g;
        batch.data[o + 7] = b;
        batch.data[o + 8] = a;
        batch.size = o + FLOATS_PER_VERTEX;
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
        Batch batch = batch(texture, blend, depthTested);
        quad(batch,
                cx - rx - ux, cy - ry - uy, cz - rz - uz, 0f, 1f,
                cx + rx - ux, cy + ry - uy, cz + rz - uz, 1f, 1f,
                cx + rx + ux, cy + ry + uy, cz + rz + uz, 1f, 0f,
                cx - rx + ux, cy - ry + uy, cz - rz + uz, 0f, 0f,
                argb);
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
        Batch batch = batch(texture, blend, depthTested);
        quad(batch,
                cx - halfW - halfL, cy, cz - halfWZ - halfLZ, 0f, 1f,
                cx + halfW - halfL, cy, cz + halfWZ - halfLZ, 1f, 1f,
                cx + halfW + halfL, cy, cz + halfWZ + halfLZ, 1f, 0f,
                cx - halfW + halfL, cy, cz - halfWZ + halfLZ, 0f, 0f,
                argb);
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
        Batch batch = batch(texture, blend, depthTested);
        quad(batch,
                (float) (x0 - cameraX), (float) (y0 - cameraY), (float) (z0 - cameraZ), 0f, 1f,
                (float) (x1 - cameraX), (float) (y1 - cameraY), (float) (z1 - cameraZ), 1f, 1f,
                (float) (x2 - cameraX), (float) (y2 - cameraY), (float) (z2 - cameraZ), 1f, 0f,
                (float) (x3 - cameraX), (float) (y3 - cameraY), (float) (z3 - cameraZ), 0f, 0f,
                argb);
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
        Batch batch = batch(texture, blend, depthTested);
        quad(batch,
                ax - sx, ay - sy, az - sz, 0f, 1f,
                ax + sx, ay + sy, az + sz, 1f, 1f,
                bx + sx, by + sy, bz + sz, 1f, 0f,
                bx - sx, by - sy, bz - sz, 0f, 0f,
                argb);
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
        Batch batch = batch(texture, blend, depthTested);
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
        for (int i = 0; i < points.size() - 1; i++) {
            Vec3 a = points.get(i);
            Vec3 b = points.get(i + 1);
            float t0 = (float) i / (points.size() - 1);
            float t1 = (float) (i + 1) / (points.size() - 1);
            int c0 = lerpColor(colorStart, colorEnd, t0);
            int c1 = lerpColor(colorStart, colorEnd, t1);
            int s0 = i * 3;
            int s1 = (i + 1) * 3;
            float ax = (float) (a.x - cameraX), ay = (float) (a.y - cameraY), az = (float) (a.z - cameraZ);
            float bx = (float) (b.x - cameraX), by = (float) (b.y - cameraY), bz = (float) (b.z - cameraZ);
            float asx = sides[s0], asy = sides[s0 + 1], asz = sides[s0 + 2];
            float bsx = sides[s1], bsy = sides[s1 + 1], bsz = sides[s1 + 2];
            putColoredVertex(batch, ax - asx, ay - asy, az - asz, 0f, t0, c0);
            putColoredVertex(batch, ax + asx, ay + asy, az + asz, 1f, t0, c0);
            putColoredVertex(batch, bx + bsx, by + bsy, bz + bsz, 1f, t1, c1);
            putColoredVertex(batch, ax - asx, ay - asy, az - asz, 0f, t0, c0);
            putColoredVertex(batch, bx + bsx, by + bsy, bz + bsz, 1f, t1, c1);
            putColoredVertex(batch, bx - bsx, by - bsy, bz - bsz, 0f, t1, c1);
        }
    }

    private static void putColoredVertex(Batch batch, float x, float y, float z, float u, float v, int argb) {
        vertex(batch, x, y, z, u, v,
                ((argb >> 16) & 0xFF) / 255.0f,
                ((argb >> 8) & 0xFF) / 255.0f,
                (argb & 0xFF) / 255.0f,
                ((argb >>> 24) & 0xFF) / 255.0f);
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

    private static GpuSampler sampler(FilterMode mode) {
        return RenderSystem.getSamplerCache().getRepeat(mode);
    }

    private static TextureEntry textureEntry(Identifier identifier, GpuDevice device) {
        TextureEntry cached = TEXTURES.get(identifier);
        if (cached != null)
            return cached;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null)
            return null;
        try {
            Optional<Resource> resource = minecraft.getResourceManager().getResource(identifier);
            if (resource.isEmpty())
                return null;
            BufferedImage image;
            try (InputStream stream = resource.get().open()) {
                image = ImageIO.read(stream);
            }
            if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0)
                return null;
            int width = image.getWidth();
            int height = image.getHeight();
            ByteBuffer pixels = MemoryUtil.memAlloc(width * height * 4);
            try {
                for (int y = 0; y < height; y++) {
                    for (int x = 0; x < width; x++) {
                        int argb = image.getRGB(x, y);
                        pixels.put((byte) ((argb >> 16) & 0xFF));
                        pixels.put((byte) ((argb >> 8) & 0xFF));
                        pixels.put((byte) (argb & 0xFF));
                        pixels.put((byte) ((argb >>> 24) & 0xFF));
                    }
                }
                pixels.flip();
                GpuTexture texture = device.createTexture(
                        "Krs world shader texture " + identifier,
                        GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                        GpuFormat.RGBA8_UNORM,
                        width,
                        height,
                        1,
                        1
                );
                GpuTextureView view = device.createTextureView(texture);
                device.createCommandEncoder().writeToTexture(texture, pixels, 0, 0, 0, 0, width, height);
                TextureEntry entry = new TextureEntry(texture, view);
                TEXTURES.put(identifier, entry);
                return entry;
            } finally {
                MemoryUtil.memFree(pixels);
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Draws all queued geometry and clears the queue. */
    public static void flush() {
        try {
            if (BATCHES.isEmpty())
                return;
            VulkanUiTarget.Target target = VulkanUiTarget.current();
            Camera camera = camera();
            if (target == null || camera == null)
                return;
            GpuDevice device = RenderSystem.getDevice();
            long deviceId = System.identityHashCode(device);
            if (deviceId != lastDeviceId) {
                TEXTURES.clear();
                lastDeviceId = deviceId;
            }
            // Upload textures before opening a render pass: RenderPearl rejects
            // writeToTexture while a pass is active, and the previous lazy load
            // inside drawPass threw every frame, leaving batches invisible.
            for (BatchKey key : BATCHES.keySet())
                textureEntry(key.texture(), device);
            camera.getViewRotationProjectionMatrix(VIEW_PROJECTION);
            CommandEncoder encoder = device.createCommandEncoder();
            ByteBuffer uniform = MemoryUtil.memAlloc(WORLD_UBO_BYTES).order(ByteOrder.nativeOrder());
            try {
                float[] matrix = new float[16];
                VIEW_PROJECTION.get(matrix);
                for (int i = 0; i < 16; i++)
                    uniform.putFloat(matrix[i]);
                uniform.putFloat((float) ((System.nanoTime() * 1.0E-9D) % 10000.0D));
                uniform.putFloat(0.0f);
                uniform.putFloat(0.0f);
                uniform.putFloat(0.0f);
                uniform.flip();
                int alignment = Math.max(16, device.getDeviceInfo().limits().minUniformOffsetAlignment());
                GpuBufferSlice uniformSlice = encoder.transientMemory().uploadGpu(uniform, alignment, GpuBuffer.USAGE_UNIFORM);
                GpuSampler linear = sampler(FilterMode.LINEAR);
                drawPass(encoder, device, target, uniformSlice, linear, false);
                GpuTextureView depthView = null;
                Minecraft minecraft = Minecraft.getInstance();
                if (minecraft != null && minecraft.gameRenderer != null
                        && minecraft.gameRenderer.mainRenderTarget() != null)
                    depthView = minecraft.gameRenderer.mainRenderTarget().getDepthTextureView();
                if (depthView != null)
                    drawPass(encoder, device, target, uniformSlice, linear, true, depthView);
            } finally {
                MemoryUtil.memFree(uniform);
            }
        } finally {
            BATCHES.clear();
        }
    }

    private static void drawPass(CommandEncoder encoder, GpuDevice device, VulkanUiTarget.Target target,
                                 GpuBufferSlice uniformSlice, GpuSampler linear, boolean depthTested) {
        drawPass(encoder, device, target, uniformSlice, linear, depthTested, null);
    }

    private static void drawPass(CommandEncoder encoder, GpuDevice device, VulkanUiTarget.Target target,
                                 GpuBufferSlice uniformSlice, GpuSampler linear, boolean depthTested,
                                 GpuTextureView depthView) {
        boolean hasBatches = false;
        for (BatchKey key : BATCHES.keySet()) {
            if (key.depthTested() == depthTested) {
                hasBatches = true;
                break;
            }
        }
        if (!hasBatches)
            return;
        RenderPassDescriptor.Builder builder = RenderPassDescriptor.builder(
                () -> depthTested ? "Krs world shader depth fx" : "Krs world shader fx",
                depthTested ? RenderPassLayouts.COLOR_DEPTH : RenderPassLayouts.COLOR_ONLY);
        builder.withAttachment(target.colorView());
        if (depthTested)
            builder.withAttachment(depthView);
        try (RenderPass pass = encoder.createRenderPass(builder.build())) {
            for (Map.Entry<BatchKey, Batch> entry : BATCHES.entrySet()) {
                BatchKey key = entry.getKey();
                if (key.depthTested() != depthTested)
                    continue;
                Batch batch = entry.getValue();
                if (batch.size <= 0)
                    continue;
                TextureEntry texture = TEXTURES.get(key.texture());
                if (texture == null)
                    continue;
                RenderPipeline pipeline;
                if (depthTested) {
                    pipeline = switch (key.blend()) {
                        case ADDITIVE -> ADDITIVE_DEPTH_PIPELINE;
                        case ALPHA -> ALPHA_DEPTH_PIPELINE;
                        case GLOW -> GLOW_DEPTH_PIPELINE;
                    };
                } else {
                    pipeline = switch (key.blend()) {
                        case ADDITIVE -> ADDITIVE_PIPELINE;
                        case ALPHA -> ALPHA_PIPELINE;
                        case GLOW -> GLOW_PIPELINE;
                    };
                }
                pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline, pass.activeSubpass()));
                pass.setUniform("KrsWorld", uniformSlice);
                pass.setUniform("Sampler0", texture.view(), linear);
                int floats = batch.size;
                ByteBuffer vertexData = MemoryUtil.memAlloc(floats * 4).order(ByteOrder.nativeOrder());
                GpuBufferSlice vertexSlice;
                try {
                    for (int i = 0; i < floats; i++)
                        vertexData.putFloat(batch.data[i]);
                    vertexData.flip();
                    vertexSlice = encoder.transientMemory().uploadGpu(vertexData, 16, GpuBuffer.USAGE_VERTEX);
                } finally {
                    MemoryUtil.memFree(vertexData);
                }
                pass.setVertexBuffer(0, vertexSlice);
                pass.draw(floats / FLOATS_PER_VERTEX, 1, 0, 0);
            }
        }
    }

    private record BatchKey(Identifier texture, Blend blend, boolean depthTested) {
    }

    private record TextureEntry(GpuTexture texture, GpuTextureView view) {
    }

    private static final class Batch {
        float[] data = new float[FLOATS_PER_VERTEX * VERTICES_PER_QUAD * 32];
        int size;

        void ensure(int add) {
            if (size + add <= data.length)
                return;
            int next = Math.max(data.length * 2, size + add);
            data = java.util.Arrays.copyOf(data, next);
        }
    }

    /** Preloads the common effect textures so first use does not hitch. */
    public static void preload() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null)
            return;
        GpuDevice device = RenderSystem.getDevice();
        if (device == null)
            return;
        String[] textures = {
                "effects/bubble_1.png", "effects/bubble_2.png", "effects/hit_marker_x.png",
                "effects/ghost_bloom.png", "effects/bk_bloom.png", "effects/star.png",
                "particles/glow.png", "particles/circle.png", "particles/star.png",
                "particles/heart.png", "particles/snowflake.png", "particles/sparkle.png",
                "visuals/sword.png", "visuals/sword_glow.png", "visuals/pentagram_circle1.png",
                "visuals/pentagram_circle2.png", "visuals/jump_new.png",
                "visuals/jumpcircle/bubble.png", "visuals/jumpcircle/bubble2.png",
                "visuals/jumpcircle/bk_portal.png", "visuals/jumpcircle/bk_scifi.png",
                "visuals/jumpcircle/circle_bold.png", "visuals/targetesps/glow.png", "visuals/marker.png",
                "visuals/pentagram_circle1.png", "visuals/pentagram_circle2.png"
        };
        for (String path : textures)
            textureEntry(texture(path), device);
    }
}
