package wsa.llwvm.utils.render.shader;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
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
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;
import wsa.llwvm.utils.render.vulkan.VulkanUiTarget;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Scene-difference glow/bloom post-process for world-space shader effects.
 * Captures the scene before and after world FX, extracts the bright delta,
 * runs a dual-Kawase downsample/upsample pyramid and blends it back additively.
 */
public final class WorldPostEffects {
    private static final int LEVELS = 5;
    private static final int UB0_BYTES = 16;
    private static final int BLUR_UBO_BYTES = 32;

    private static final BindGroupLayout MASK_GROUP = BindGroupLayout.builder()
            .withUniform("KrsWorldPost", UniformType.UNIFORM_BUFFER)
            .withUniform("SceneBefore", UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform("SceneAfter", UniformType.COMBINED_IMAGE_SAMPLER)
            .build();
    private static final BindGroupLayout BLUR_GROUP = BindGroupLayout.builder()
            .withUniform("KrsWorldPostBlur", UniformType.UNIFORM_BUFFER)
            .withUniform("BlurSource", UniformType.COMBINED_IMAGE_SAMPLER)
            .build();
    private static final BindGroupLayout COMPOSITE_GROUP = BindGroupLayout.builder()
            .withUniform("KrsWorldPost", UniformType.UNIFORM_BUFFER)
            .withUniform("BloomSource", UniformType.COMBINED_IMAGE_SAMPLER)
            .build();

    private static final BlendFunction ADDITIVE_BLEND = new BlendFunction(
            BlendFactor.ONE, BlendFactor.ONE, BlendFactor.ONE, BlendFactor.ONE
    );

    private static final RenderPipeline MASK_PIPELINE = RenderPipeline.builder()
            .withLocation(location("pipeline/world_bloom_mask"))
            .withVertexShader("core/screentriangle")
            .withFragmentShader(location("core/krs_world_bloom_mask"))
            .withBindGroupLayout(MASK_GROUP)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .build();
    private static final RenderPipeline DOWN_PIPELINE = RenderPipeline.builder()
            .withLocation(location("pipeline/world_bloom_down"))
            .withVertexShader("core/screentriangle")
            .withFragmentShader(location("core/krs_world_down"))
            .withBindGroupLayout(BLUR_GROUP)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .build();
    private static final RenderPipeline UP_PIPELINE = RenderPipeline.builder()
            .withLocation(location("pipeline/world_bloom_up"))
            .withVertexShader("core/screentriangle")
            .withFragmentShader(location("core/krs_world_up"))
            .withBindGroupLayout(BLUR_GROUP)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .build();
    private static final RenderPipeline COMPOSITE_PIPELINE = RenderPipeline.builder()
            .withLocation(location("pipeline/world_bloom_composite"))
            .withVertexShader("core/screentriangle")
            .withFragmentShader(location("core/krs_world_bloom_composite"))
            .withBindGroupLayout(COMPOSITE_GROUP)
            .withColorTargetState(new ColorTargetState(ADDITIVE_BLEND))
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .build();

    private static GpuTexture sceneBeforeTexture;
    private static GpuTextureView sceneBeforeView;
    private static GpuTexture sceneAfterTexture;
    private static GpuTextureView sceneAfterView;
    private static final GpuTexture[] mipTextures = new GpuTexture[LEVELS];
    private static final GpuTextureView[] mipViews = new GpuTextureView[LEVELS];
    private static final GpuTexture[] upTextures = new GpuTexture[LEVELS];
    private static final GpuTextureView[] upViews = new GpuTextureView[LEVELS];
    private static final int[] mipWidths = new int[LEVELS];
    private static final int[] mipHeights = new int[LEVELS];
    private static int cachedWidth = -1;
    private static int cachedHeight = -1;
    private static boolean captured;
    private static VulkanUiTarget.Target capturedTarget;

    private WorldPostEffects() {
    }

    private static Identifier location(String path) {
        return Identifier.fromNamespaceAndPath("llwvm", path);
    }

    public static boolean beginFrame() {
        captured = false;
        capturedTarget = null;
        if (!WorldShaderRenderer.hasQueued())
            return false;
        VulkanUiTarget.Target target = VulkanUiTarget.current();
        if (target == null)
            return false;
        GpuDevice device = RenderSystem.getDevice();
        if (device == null)
            return false;
        int width = target.width();
        int height = target.height();
        if (width <= 0 || height <= 0)
            return false;
        ensureTextures(device, width, height);
        CommandEncoder encoder = device.createCommandEncoder();
        encoder.copyTextureToTexture(target.colorTexture(), sceneBeforeTexture, 0, 0, 0, 0, 0, width, height);
        captured = true;
        capturedTarget = target;
        return true;
    }

    public static void finish() {
        if (!captured)
            return;
        captured = false;
        VulkanUiTarget.Target target = VulkanUiTarget.current();
        if (target == null)
            target = capturedTarget;
        capturedTarget = null;
        if (target == null)
            return;
        if (!hasTextures())
            return;
        GpuDevice device = RenderSystem.getDevice();
        if (device == null)
            return;
        int width = target.width();
        int height = target.height();
        if (width <= 0 || height <= 0)
            return;
        CommandEncoder encoder = device.createCommandEncoder();
        encoder.copyTextureToTexture(target.colorTexture(), sceneAfterTexture, 0, 0, 0, 0, 0, width, height);
        GpuSampler linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);

        GpuBufferSlice maskUbo = uploadUbo(encoder, device, 1.0f, 0.02f, 0.6f, 0f);
        RenderPassDescriptor.Builder maskBuilder = RenderPassDescriptor.builder(
                () -> "Krs world bloom mask", RenderPassLayouts.COLOR_ONLY);
        maskBuilder.withAttachment(mipViews[0]);
        try (RenderPass pass = encoder.createRenderPass(maskBuilder.build())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(MASK_PIPELINE, pass.activeSubpass()));
            pass.setUniform("KrsWorldPost", maskUbo);
            pass.setUniform("SceneBefore", sceneBeforeView, linear);
            pass.setUniform("SceneAfter", sceneAfterView, linear);
            pass.draw(3, 1, 0, 0);
        }

        for (int i = 1; i < LEVELS; i++) {
            GpuTextureView source = mipViews[i - 1];
            float halfX = 0.5f / Math.max(1, mipWidths[i - 1]);
            float halfY = 0.5f / Math.max(1, mipHeights[i - 1]);
            downPass(encoder, device, source, mipViews[i], halfX, halfY, 1.0f, linear);
        }
        GpuTextureView current = mipViews[LEVELS - 1];
        int currentWidth = mipWidths[LEVELS - 1];
        int currentHeight = mipHeights[LEVELS - 1];
        for (int i = LEVELS - 2; i >= 0; i--) {
            float halfX = 0.5f / Math.max(1, currentWidth);
            float halfY = 0.5f / Math.max(1, currentHeight);
            float offset = 1.0f + (LEVELS - 1 - i) * 0.35f;
            upPass(encoder, device, current, upViews[i], halfX, halfY, offset, linear);
            current = upViews[i];
            currentWidth = mipWidths[i];
            currentHeight = mipHeights[i];
        }

        GpuBufferSlice compositeUbo = uploadUbo(encoder, device, 1.35f, 0f, 0f, 1f);
        RenderPassDescriptor.Builder compositeBuilder = RenderPassDescriptor.builder(
                () -> "Krs world bloom composite", RenderPassLayouts.COLOR_ONLY);
        compositeBuilder.withAttachment(target.colorView());
        try (RenderPass pass = encoder.createRenderPass(compositeBuilder.build())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(COMPOSITE_PIPELINE, pass.activeSubpass()));
            pass.setUniform("KrsWorldPost", compositeUbo);
            pass.setUniform("BloomSource", current, linear);
            pass.draw(3, 1, 0, 0);
        }
    }

    private static void downPass(CommandEncoder encoder, GpuDevice device, GpuTextureView source,
                                 GpuTextureView destination, float halfX, float halfY, float gain,
                                 GpuSampler sampler) {
        GpuBufferSlice slice = uploadBlurUbo(encoder, device, halfX, halfY, 0f, gain);
        RenderPassDescriptor.Builder builder = RenderPassDescriptor.builder(
                () -> "Krs world bloom down", RenderPassLayouts.COLOR_ONLY);
        builder.withAttachment(destination);
        try (RenderPass pass = encoder.createRenderPass(builder.build())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(DOWN_PIPELINE, pass.activeSubpass()));
            pass.setUniform("KrsWorldPostBlur", slice);
            pass.setUniform("BlurSource", source, sampler);
            pass.draw(3, 1, 0, 0);
        }
    }

    private static void upPass(CommandEncoder encoder, GpuDevice device, GpuTextureView source,
                               GpuTextureView destination, float halfX, float halfY, float offset,
                               GpuSampler sampler) {
        GpuBufferSlice slice = uploadBlurUbo(encoder, device, halfX, halfY, offset, 1f);
        RenderPassDescriptor.Builder builder = RenderPassDescriptor.builder(
                () -> "Krs world bloom up", RenderPassLayouts.COLOR_ONLY);
        builder.withAttachment(destination);
        try (RenderPass pass = encoder.createRenderPass(builder.build())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(UP_PIPELINE, pass.activeSubpass()));
            pass.setUniform("KrsWorldPostBlur", slice);
            pass.setUniform("BlurSource", source, sampler);
            pass.draw(3, 1, 0, 0);
        }
    }

    private static GpuBufferSlice uploadUbo(CommandEncoder encoder, GpuDevice device,
                                            float x, float y, float z, float w) {
        ByteBuffer ubo = MemoryUtil.memAlloc(UB0_BYTES).order(ByteOrder.nativeOrder());
        try {
            ubo.putFloat(x);
            ubo.putFloat(y);
            ubo.putFloat(z);
            ubo.putFloat(w);
            ubo.flip();
            int alignment = Math.max(16, device.getDeviceInfo().limits().minUniformOffsetAlignment());
            return encoder.transientMemory().uploadGpu(ubo, alignment, GpuBuffer.USAGE_UNIFORM);
        } finally {
            MemoryUtil.memFree(ubo);
        }
    }

    private static GpuBufferSlice uploadBlurUbo(CommandEncoder encoder, GpuDevice device,
                                                float halfX, float halfY, float offset, float gain) {
        ByteBuffer ubo = MemoryUtil.memAlloc(BLUR_UBO_BYTES).order(ByteOrder.nativeOrder());
        try {
            ubo.putFloat(halfX);
            ubo.putFloat(halfY);
            ubo.putFloat(0f);
            ubo.putFloat(0f);
            ubo.putFloat(offset);
            ubo.putFloat(gain);
            ubo.putFloat(0f);
            ubo.putFloat(0f);
            ubo.flip();
            int alignment = Math.max(16, device.getDeviceInfo().limits().minUniformOffsetAlignment());
            return encoder.transientMemory().uploadGpu(ubo, alignment, GpuBuffer.USAGE_UNIFORM);
        } finally {
            MemoryUtil.memFree(ubo);
        }
    }

    private static boolean hasTextures() {
        if (sceneBeforeTexture == null || sceneBeforeTexture.isClosed()
                || sceneAfterTexture == null || sceneAfterTexture.isClosed())
            return false;
        for (int i = 0; i < LEVELS; i++) {
            if (mipTextures[i] == null || mipTextures[i].isClosed())
                return false;
            if (i < LEVELS - 1 && (upTextures[i] == null || upTextures[i].isClosed()))
                return false;
        }
        return true;
    }

    private static void ensureTextures(GpuDevice device, int width, int height) {
        if (cachedWidth == width && cachedHeight == height && hasTextures())
            return;
        closeTextures();
        sceneBeforeTexture = device.createTexture("Krs world scene before",
                GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT,
                GpuFormat.RGBA8_UNORM, width, height, 1, 1);
        sceneBeforeView = device.createTextureView(sceneBeforeTexture);
        sceneAfterTexture = device.createTexture("Krs world scene after",
                GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT,
                GpuFormat.RGBA8_UNORM, width, height, 1, 1);
        sceneAfterView = device.createTextureView(sceneAfterTexture);
        int w = Math.max(1, width / 2);
        int h = Math.max(1, height / 2);
        for (int i = 0; i < LEVELS; i++) {
            mipWidths[i] = w;
            mipHeights[i] = h;
            mipTextures[i] = device.createTexture("Krs world bloom mip " + i,
                    GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT,
                    GpuFormat.RGBA8_UNORM, w, h, 1, 1);
            mipViews[i] = device.createTextureView(mipTextures[i]);
            if (i < LEVELS - 1) {
                int upW = Math.max(1, w / 2);
                int upH = Math.max(1, h / 2);
                upTextures[i] = device.createTexture("Krs world bloom up " + i,
                        GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT,
                        GpuFormat.RGBA8_UNORM, upW, upH, 1, 1);
                upViews[i] = device.createTextureView(upTextures[i]);
            }
            w = Math.max(1, w / 2);
            h = Math.max(1, h / 2);
        }
        cachedWidth = width;
        cachedHeight = height;
    }

    private static void closeTextures() {
        if (sceneBeforeView != null) {
            sceneBeforeView.close();
            sceneBeforeView = null;
        }
        if (sceneBeforeTexture != null) {
            sceneBeforeTexture.close();
            sceneBeforeTexture = null;
        }
        if (sceneAfterView != null) {
            sceneAfterView.close();
            sceneAfterView = null;
        }
        if (sceneAfterTexture != null) {
            sceneAfterTexture.close();
            sceneAfterTexture = null;
        }
        for (int i = 0; i < LEVELS; i++) {
            if (mipViews[i] != null) {
                mipViews[i].close();
                mipViews[i] = null;
            }
            if (mipTextures[i] != null) {
                mipTextures[i].close();
                mipTextures[i] = null;
            }
            if (upViews[i] != null) {
                upViews[i].close();
                upViews[i] = null;
            }
            if (upTextures[i] != null) {
                upTextures[i].close();
                upTextures[i] = null;
            }
            mipWidths[i] = 0;
            mipHeights[i] = 0;
        }
        cachedWidth = -1;
        cachedHeight = -1;
    }
}
