package wsa.llwvm.hacks.features.render;

import wsa.llwvm.events.features.AttackEvent;
import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.render.RenderColors;
import wsa.llwvm.utils.render.RenderUtil;
import wsa.llwvm.utils.render.shader.WorldShaderRenderer;
import wsa.llwvm.utils.render.shader.WorldShaderRenderer.Blend;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.ColorValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.ListValue;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class HitEffect extends Module {
    @Setting
    private final ListValue colorMode = new ListValue("Color", new String[]{"Theme", "Hit", "Rainbow"}, "Theme");
    @Setting
    private final ColorValue customColor = new ColorValue("Custom color",
            new Color(255, 88, 112), () -> colorMode.get().equals("Hit"));
    @Setting
    private final FloatValue size = new FloatValue("Size", 1.0f, 0.5f, 2.0f).step(0.05f);
    @Setting
    private final ListValue mode = new ListValue("Mode", new String[]{"Bubble", "Sprite", "Both", "X Marker"}, "Both");
    @Setting
    private final BooleanValue ring = new BooleanValue("Ring", true);
    @Setting
    private final BooleanValue sparks = new BooleanValue("Sparks", true);
    @Setting
    private final BooleanValue hitMarker = new BooleanValue("Hit marker", true);

    private static final Identifier BUBBLE_SPRITE_1 = WorldShaderRenderer.texture("effects/bubble_1.png");
    private static final Identifier BUBBLE_SPRITE_2 = WorldShaderRenderer.texture("effects/bubble_2.png");
    private static final Identifier X_MARKER_TEXTURE = WorldShaderRenderer.texture("effects/hit_marker_x.png");
    private static final Identifier BUBBLE_TEXTURE = WorldShaderRenderer.texture("visuals/jumpcircle/bubble.png");
    private static final Identifier CIRCLE_TEXTURE = WorldShaderRenderer.texture("visuals/jumpcircle/circle.png");
    private static final Identifier RING_TEXTURE = WorldShaderRenderer.texture("visuals/jumpcircle/circle_bold.png");
    private static final Identifier SPARKLE_TEXTURE = WorldShaderRenderer.texture("particles/sparkle.png");

    private static final long LIFETIME_NANOS = 620_000_000L;
    private static final int MAX_EFFECTS = 16;

    private final List<HitFx> effects = new ArrayList<>();

    public HitEffect() {
        super("Hit Effect", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Glowing hit ring, sparks and hit marker";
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
    }

    @Override
    public void onAttack(AttackEvent event) {
        Entity target = event.entity;
        if (!(target instanceof LivingEntity living) || target == mc.player || mc.level == null)
            return;
        if (effects.size() >= MAX_EFFECTS)
            effects.remove(0);
        effects.add(new HitFx(living, living.position(), living.getBbHeight()));
    }

    private Color effectColor(HitFx effect) {
        Color color = switch (colorMode.get()) {
            case "Rainbow" -> WorldFxColor.rainbow(effect.startNanos * 1.0E-9D, 0.78f, 1.0f, 1f);
            case "Hit" -> customColor.get();
            default -> RenderColors.LINE;
        };
        return new Color(color.getRed(), color.getGreen(), color.getBlue());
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
        float scale = size.get();
        boolean showBubble = mode.get().equals("Bubble") || mode.get().equals("Both");
        boolean showSprite = mode.get().equals("Sprite") || mode.get().equals("Both") || mode.get().equals("X Marker");
        Iterator<HitFx> iterator = effects.iterator();
        while (iterator.hasNext()) {
            HitFx effect = iterator.next();
            float progress = (now - effect.startNanos) / (float) LIFETIME_NANOS;
            if (progress >= 1f || progress < 0f) {
                iterator.remove();
                continue;
            }
            Entity target = effect.target;
            if (target != null && target.isAlive() && !target.isRemoved()) {
                effect.lastPos = RenderUtil.INSTANCE.getLerpedPos(target, event.partialTicks);
                effect.height = Math.max(0.4D, target.getBbHeight());
            }
            Vec3 center = effect.lastPos.add(0.0D, effect.height * 0.55D, 0.0D);
            Color color = effectColor(effect);
            int rgb = color.getRGB() & 0xFFFFFF;
            float fade = 1f - progress;
            float eased = 1f - (1f - progress) * (1f - progress);

            if (showBubble) {
                float swell = 0.55f + eased * 0.65f;
                int c1 = argb(rgb, Math.min(1f, progress * 10f) * fade * 0.95f);
                WorldShaderRenderer.billboard(BUBBLE_SPRITE_1, center.x, center.y, center.z,
                        1.25f * scale * swell, 1.25f * scale * swell, progress * 60f, c1, Blend.ADDITIVE);
                if (progress > 0.18f) {
                    float p2 = (progress - 0.18f) / 0.82f;
                    int c2 = argb(rgb, (1f - p2) * 0.7f);
                    WorldShaderRenderer.billboard(BUBBLE_SPRITE_2, center.x, center.y, center.z,
                            0.85f * scale * (0.5f + p2 * 0.7f), 0.85f * scale * (0.5f + p2 * 0.7f),
                            -progress * 80f, c2, Blend.ADDITIVE);
                }
                WorldShaderRenderer.billboard(BUBBLE_TEXTURE, center.x, center.y, center.z,
                        1.5f * scale * (0.4f + eased * 0.6f), 1.5f * scale * (0.4f + eased * 0.6f),
                        0f, argb(rgb, fade * 0.55f), Blend.ADDITIVE);
            }

            if (showSprite) {
                boolean marker = mode.get().equals("X Marker");
                float spriteAlpha = marker
                        ? (progress < 0.15f ? progress / 0.15f : progress < 0.55f ? 1f : (1f - progress) / 0.45f)
                        : (progress < 0.15f ? progress / 0.15f : (1f - progress) / 0.45f + 0.2f);
                float spriteScale = marker
                        ? 0.65f + Math.min(progress / 0.2f, 1f) * 0.35f
                        : (progress < 0.2f ? 0.4f + progress * 4.0f : 1f);
                float rotation = progress * 90f;
                Identifier texture = marker ? X_MARKER_TEXTURE : (progress < 0.5f ? BUBBLE_SPRITE_1 : BUBBLE_SPRITE_2);
                WorldShaderRenderer.billboard(texture, center.x, center.y, center.z,
                        0.72f * scale * spriteScale, 0.72f * scale * spriteScale, rotation,
                        argb(rgb, Math.clamp(spriteAlpha, 0f, 1f)), Blend.ADDITIVE);
            }

            if (ring.get()) {
                double radius = (0.35D + eased * 1.15D) * scale;
                float ringAlpha = fade * fade;
                WorldShaderRenderer.ground(CIRCLE_TEXTURE, center.x, center.y - effect.height * 0.5D, center.z,
                        (float) (radius * 2.6D), (float) (radius * 2.6D), progress * 1.2f,
                        argb(rgb, ringAlpha * 0.8f), Blend.ADDITIVE);
                WorldShaderRenderer.ground(RING_TEXTURE, center.x, center.y - effect.height * 0.5D + 0.01D, center.z,
                        (float) (radius * 2.15D), (float) (radius * 2.15D), -progress * 0.8f,
                        argb(rgb, ringAlpha * 0.55f), Blend.ADDITIVE);
            }

            if (sparks.get()) {
                int sparksCount = 10;
                for (int i = 0; i < sparksCount; i++) {
                    double angle = i * Math.PI * 2.0 / sparksCount + 0.35D;
                    double spread = (0.35D + eased * 1.2D) * scale;
                    double px = center.x + Math.cos(angle) * spread;
                    double pz = center.z + Math.sin(angle) * spread;
                    double py = center.y + Math.sin(progress * Math.PI) * 0.25D + Math.sin(i * 1.9D) * 0.1D * scale;
                    WorldShaderRenderer.billboard(SPARKLE_TEXTURE, px, py, pz,
                            (float) (0.34 * scale * (0.5 + fade)), (float) (0.34 * scale * (0.5 + fade)),
                            (float) (progress * 240.0 + i * 37.0), argb(rgb, fade), Blend.ADDITIVE);
                }
            }

            if (hitMarker.get() && !showSprite) {
                float markerAlpha = progress < 0.18f ? 0.95f : fade * 0.95f;
                WorldShaderRenderer.billboard(X_MARKER_TEXTURE, center.x, center.y, center.z,
                        0.5f * scale * (1f + progress * 0.25f), 0.5f * scale * (1f + progress * 0.25f),
                        0f, argb(0xFFFFFF, markerAlpha), Blend.ADDITIVE);
            }
        }
    }

    private static int argb(int rgb, float alpha) {
        int a = Math.clamp((int) (alpha * 255f), 0, 255);
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    private static final class HitFx {
        private final Entity target;
        private final long startNanos = System.nanoTime();
        private Vec3 lastPos;
        private double height;

        private HitFx(Entity target, Vec3 lastPos, double height) {
            this.target = target;
            this.lastPos = lastPos;
            this.height = height;
        }
    }

    private static final class WorldFxColor {
        static Color rainbow(double seconds, float saturation, float brightness, float alpha) {
            Color base = new Color(Color.HSBtoRGB((float) ((seconds * 0.16D) % 1.0D), saturation, brightness));
            return new Color(base.getRed(), base.getGreen(), base.getBlue(), Math.clamp((int) (alpha * 255f), 0, 255));
        }
    }
}
