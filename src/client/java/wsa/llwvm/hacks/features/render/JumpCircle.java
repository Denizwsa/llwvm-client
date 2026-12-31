package wsa.llwvm.hacks.features.render;

import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.TickEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.render.RenderColors;
import wsa.llwvm.utils.render.WorldFx;
import wsa.llwvm.utils.render.shader.WorldShaderRenderer;
import wsa.llwvm.utils.render.shader.WorldShaderRenderer.Blend;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.ColorValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.IntValue;
import wsa.llwvm.utils.value.ListValue;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class JumpCircle extends Module {
    @Setting
    private final ListValue colorMode = new ListValue("Color", new String[]{"Theme", "Rainbow", "Custom"}, "Theme");
    @Setting
    private final ColorValue customColor = new ColorValue("Custom color",
            new Color(110, 190, 255), () -> colorMode.get().equals("Custom"));
    @Setting
    private final FloatValue size = new FloatValue("Size", 1.0f, 0.5f, 2.0f).step(0.05f);
    @Setting
    private final IntValue rings = new IntValue("Rings", 2, 1, 4);
    @Setting
    private final BooleanValue particles = new BooleanValue("Particles", true);

    private static final Identifier JUMP_NEW = WorldShaderRenderer.texture("visuals/jump_new.png");
    private static final Identifier RING_BOLD = WorldShaderRenderer.texture("visuals/jumpcircle/circle_bold.png");
    private static final Identifier RING_CIRCLE = WorldShaderRenderer.texture("visuals/jumpcircle/circle.png");
    private static final Identifier PORTAL = WorldShaderRenderer.texture("visuals/jumpcircle/bk_portal.png");
    private static final Identifier SCIFI = WorldShaderRenderer.texture("visuals/jumpcircle/bk_scifi.png");
    private static final Identifier GLOW = WorldShaderRenderer.texture("particles/glow.png");
    private static final Identifier SPARKLE = WorldShaderRenderer.texture("particles/sparkle.png");

    private static final long LIFETIME_NANOS = 780_000_000L;
    private static final int MAX_EFFECTS = 12;

    private final List<JumpFx> effects = new ArrayList<>();
    private boolean wasOnGround;
    private boolean hasGroundSample;

    public JumpCircle() {
        super("Jump Circle", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Expanding ground ring when you jump";
    }

    @Override
    public void onEnable() {
        clear();
    }

    @Override
    public void onDisable() {
        clear();
    }

    @Override
    public void onWorld(WorldEvent event) {
        clear();
    }

    private void clear() {
        effects.clear();
        wasOnGround = false;
        hasGroundSample = false;
    }

    @Override
    public void onTick(TickEvent event) {
        if (mc.player == null || mc.level == null) {
            hasGroundSample = false;
            return;
        }
        boolean onGround = mc.player.onGround();
        if (hasGroundSample && wasOnGround && !onGround && mc.player.getDeltaMovement().y > 0.03D) {
            if (effects.size() >= MAX_EFFECTS)
                effects.remove(0);
            effects.add(new JumpFx(mc.player.position(), System.nanoTime()));
        }
        wasOnGround = onGround;
        hasGroundSample = true;
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (mc.player == null || mc.level == null) {
            effects.clear();
            return;
        }
        if (!WorldShaderRenderer.ready())
            return;
        long now = System.nanoTime();
        Iterator<JumpFx> iterator = effects.iterator();
        while (iterator.hasNext()) {
            JumpFx effect = iterator.next();
            float elapsed = (now - effect.startNanos) / (float) LIFETIME_NANOS;
            if (elapsed >= 1f || elapsed < 0f) {
                iterator.remove();
                continue;
            }
            Color color = effectColor(effect);
            int rgb = color.getRGB() & 0xFFFFFF;
            double scale = size.get();
            int ringCount = rings.get();
            for (int ring = 0; ring < ringCount; ring++) {
                float delay = ring * 0.09f;
                float progress = Math.clamp((elapsed - delay) / (1f - delay), 0f, 1f);
                if (progress <= 0f)
                    continue;
                float ease = 1f - (1f - progress) * (1f - progress);
                float alpha = (1f - progress) * (1f - progress);
                double radius = (0.52D + ease * 2.05D) * scale * (1.0D - ring * 0.12D);
                double y = effect.position.y + 0.055D + ring * 0.012D;
                float diameter = (float) (radius * 2.35D);
                Identifier ringTexture = ring % 2 == 0 ? JUMP_NEW : RING_BOLD;
                WorldShaderRenderer.ground(ringTexture, effect.position.x, y, effect.position.z,
                        diameter, diameter, (float) (effect.startNanos * 1.0E-9D + ring * 0.4D),
                        argb(rgb, alpha * 0.95f), Blend.ADDITIVE, true);
                WorldShaderRenderer.ground(ringTexturesForHalo(ring), effect.position.x, y + 0.004D, effect.position.z,
                        diameter * 1.18f, diameter * 1.18f, (float) (-effect.startNanos * 1.0E-9D),
                        argb(rgb, alpha * 0.4f), Blend.ADDITIVE, true);
            }
            if (particles.get() && elapsed < 0.62f) {
                float progress = elapsed / 0.62f;
                float alpha = 1f - progress;
                for (int i = 0; i < 12; i++) {
                    double angle = i * Math.PI * 2.0 / 12.0 + effect.seed;
                    double radius = (0.45D + progress * 1.85D) * scale;
                    double px = effect.position.x + Math.cos(angle) * radius;
                    double pz = effect.position.z + Math.sin(angle) * radius;
                    double py = effect.position.y + 0.09D + Math.sin(progress * Math.PI) * 0.3D;
                    float particleSize = (float) ((0.2D + alpha * 0.16D) * scale);
                    Identifier texture = (i & 1) == 0 ? SPARKLE : GLOW;
                    WorldShaderRenderer.billboard(texture, px, py, pz,
                            particleSize, particleSize, (float) (progress * 240D + i * 31D),
                            argb(rgb, alpha * 0.9f), Blend.ADDITIVE, true);
                }
            }
        }
    }

    private static Identifier ringTexturesForHalo(int ring) {
        return switch (ring % 4) {
            case 1 -> PORTAL;
            case 2 -> SCIFI;
            case 3 -> RING_CIRCLE;
            default -> GLOW;
        };
    }

    private Color effectColor(JumpFx effect) {
        if (colorMode.get().equals("Rainbow"))
            return WorldFx.rainbow(effect.startNanos * 1.0E-9D, 0.72f, 1.0f, 1f);
        if (colorMode.get().equals("Custom"))
            return customColor.get();
        return RenderColors.LINE;
    }

    private static int argb(int rgb, float alpha) {
        int a = Math.clamp((int) (alpha * 255f), 0, 255);
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    private static final class JumpFx {
        private final Vec3 position;
        private final long startNanos;
        private final double seed;

        private JumpFx(Vec3 position, long startNanos) {
            this.position = position;
            this.startNanos = startNanos;
            this.seed = (startNanos & 0xFFFFL) * 0.001D;
        }
    }
}
