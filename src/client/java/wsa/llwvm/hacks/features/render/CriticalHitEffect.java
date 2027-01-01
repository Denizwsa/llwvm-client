package wsa.llwvm.hacks.features.render;

import wsa.llwvm.events.features.AttackEvent;
import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.render.RenderColors;
import wsa.llwvm.utils.render.RenderUtil;
import wsa.llwvm.utils.render.WorldFx;
import wsa.llwvm.utils.render.WorldNanoRenderer;
import wsa.llwvm.utils.render.WorldNanoRenderer.Blend;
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

/** Star-burst flash on critical hits. */
public class CriticalHitEffect extends Module {
    @Setting
    private final FloatValue duration = new FloatValue("Duration", 0.5f, 0.2f, 1.5f).step(0.05f);
    @Setting
    private final FloatValue size = new FloatValue("Size", 2.5f, 0.5f, 5f).step(0.1f);
    @Setting
    private final FloatValue intensity = new FloatValue("Intensity", 1f, 0.2f, 1f).step(0.05f);
    @Setting
    private final ListValue colorMode = new ListValue("Color",
            new String[]{"Theme", "Rainbow", "Custom"}, "Theme");
    @Setting
    private final FloatValue rainbowSpeed = new FloatValue("Rainbow speed", 1f, 0.1f, 4f).step(0.1f);
    @Setting
    private final ColorValue customColor = new ColorValue("Color", new Color(255, 215, 0));

    private static final Identifier STAR = WorldNanoRenderer.texture("effects/star.png");
    private static final Identifier SPARKLE = WorldNanoRenderer.texture("particles/sparkle.png");
    private static final Identifier GLOW = WorldNanoRenderer.texture("particles/glow.png");
    private static final Identifier RING = WorldNanoRenderer.texture("particles/circle.png");
    private static final Identifier BURST = WorldNanoRenderer.texture("visuals/jumpcircle/circle_bold.png");

    private final List<Burst> bursts = new ArrayList<>();

    public CriticalHitEffect() {
        super("Critical Hit Effect", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Critical hit star burst effect";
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
        bursts.clear();
    }

    @Override
    public void onAttack(AttackEvent event) {
        Entity target = event.entity;
        if (!(target instanceof LivingEntity living) || living == mc.player || mc.player == null || mc.level == null)
            return;
        if (!isCriticalHit())
            return;
        if (bursts.size() >= 12)
            bursts.remove(0);
        bursts.add(new Burst(living, System.nanoTime()));
    }

    private boolean isCriticalHit() {
        if (mc.player == null)
            return false;
        return mc.player.fallDistance > 0f
                && !mc.player.onGround()
                && !mc.player.isPassenger()
                && !mc.player.isInWater()
                && !mc.player.isSprinting();
    }

    private Color burstColor(double seconds) {
        if (colorMode.get().equals("Rainbow"))
            return WorldFx.rainbow(seconds * rainbowSpeed.get(), 0.8f, 1f, 1f);
        if (colorMode.get().equals("Custom"))
            return customColor.get();
        return RenderColors.LINE;
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (mc.player == null || mc.level == null) {
            bursts.clear();
            return;
        }
        if (!WorldNanoRenderer.ready())
            return;
        long now = System.nanoTime();
        long lifetime = (long) (duration.get() * 1.0E9F);
        double seconds = now * 1.0E-9D;
        Iterator<Burst> iterator = bursts.iterator();
        while (iterator.hasNext()) {
            Burst burst = iterator.next();
            float progress = (now - burst.startNanos) / (float) Math.max(1L, lifetime);
            Entity entity = burst.entity;
            if (progress >= 1f || progress < 0f || entity == null || !entity.isAlive() || entity.isRemoved()) {
                iterator.remove();
                continue;
            }
            if (entity.level() != mc.level) {
                iterator.remove();
                continue;
            }
            Vec3 pos = RenderUtil.INSTANCE.getLerpedPos(entity, event.partialTicks);
            double centerY = pos.y + entity.getBbHeight() * 0.72D;
            Color color = burstColor(seconds);
            int rgb = color.getRGB() & 0xFFFFFF;
            float fade = 1f - progress;
            float ease = 1f - fade * fade;
            float scale = size.get() * intensity.get();
            double radius = (0.25D + ease * 1.1D) * scale * 0.5D;
            float ringSize = (float) (radius * 2.9D);
            float groundSize = (float) (radius * 5.2D);
            WorldNanoRenderer.ground(RING, pos.x, pos.y + 0.03D, pos.z, groundSize, groundSize,
                    (float) (seconds * 1.1D), argb(rgb, fade * fade * 0.55f),
                    Blend.ADDITIVE, true);
            WorldNanoRenderer.billboard(RING, pos.x, centerY, pos.z, ringSize, ringSize,
                    (float) Math.toDegrees(seconds), argb(rgb, fade * 0.85f), Blend.ADDITIVE);
            for (int i = 0; i < 3; i++) {
                double y = pos.y + entity.getBbHeight() * (0.35D + i * 0.22D);
                float layerSize = ringSize * (0.8f + i * 0.15f);
                WorldNanoRenderer.billboard(RING, pos.x, y, pos.z, layerSize, layerSize,
                        (float) Math.toDegrees(-seconds * 0.8D + i), argb(rgb, fade * 0.35f), Blend.ADDITIVE);
            }
            float starSize = (float) (0.85D + ease * 1.35D) * scale * 0.55f;
            WorldNanoRenderer.billboard(STAR, pos.x, centerY, pos.z, starSize, starSize,
                    (float) Math.toDegrees(seconds * 1.4D), argb(rgb, fade * 0.95f), Blend.ADDITIVE);
            WorldNanoRenderer.billboard(SPARKLE, pos.x, centerY, pos.z, starSize * 0.75f, starSize * 0.75f,
                    (float) Math.toDegrees(-seconds * 2.0D), argb(0xFFFFFF, fade * 0.85f), Blend.ADDITIVE);
            WorldNanoRenderer.billboard(BURST, pos.x, centerY, pos.z, starSize * 1.5f, starSize * 1.5f,
                    (float) Math.toDegrees(seconds * 0.9D), argb(rgb, fade * 0.6f), Blend.ADDITIVE);
            WorldNanoRenderer.billboard(GLOW, pos.x, centerY, pos.z, starSize * 1.9f, starSize * 1.9f,
                    0f, argb(rgb, fade * 0.45f), Blend.ADDITIVE);
            int sparks = 8;
            float outer = (0.5f + ease * 1.15f) * scale * 0.55f;
            float rotation = (float) (seconds * 1.4D);
            for (int i = 0; i < sparks; i++) {
                double angle = rotation + i * Math.PI * 2.0D / sparks;
                double px = pos.x + Math.cos(angle) * outer;
                double py = centerY + Math.sin(angle) * outer;
                float sparkSize = (0.22f + fade * 0.18f) * scale * 0.55f;
                WorldNanoRenderer.billboard(i % 2 == 0 ? SPARKLE : STAR, px, py, pos.z + Math.sin(angle + 1.0D) * outer * 0.15D,
                        sparkSize, sparkSize, (float) Math.toDegrees(seconds * 3.0D + i * 0.8D),
                        argb(i % 2 == 0 ? 0xFFFFFF : rgb, fade * 0.95f), Blend.ADDITIVE);
            }
        }
    }

    private static int argb(int rgb, float alpha) {
        int a = Math.clamp((int) (alpha * 255f), 0, 255);
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    private static final class Burst {
        private final Entity entity;
        private final long startNanos;

        private Burst(Entity entity, long startNanos) {
            this.entity = entity;
            this.startNanos = startNanos;
        }
    }
}
