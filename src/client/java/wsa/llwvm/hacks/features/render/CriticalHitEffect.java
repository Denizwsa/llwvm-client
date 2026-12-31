package wsa.llwvm.hacks.features.render;

import wsa.llwvm.Client;
import wsa.llwvm.events.features.AttackEvent;
import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.RenderHudEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.RenderColors;
import wsa.llwvm.utils.render.RenderUtil;
import wsa.llwvm.utils.render.WorldFx;
import wsa.llwvm.utils.value.ColorValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.ListValue;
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

    private final List<Burst> bursts = new ArrayList<>();
    private final WorldFx fx = new WorldFx();
    private boolean projected;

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
        fx.reset();
        projected = false;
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
        fx.reset();
        projected = false;
        if (mc.player == null || mc.level == null) {
            bursts.clear();
            return;
        }
        long now = System.nanoTime();
        long lifetime = (long) (duration.get() * 1.0E9F);
        float sw = NanoVGManager.getScaledScreenWidth();
        float sh = NanoVGManager.getScaledScreenHeight();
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
            float fade = 1f - progress;
            float ease = 1f - fade * fade;
            float scale = size.get() * intensity.get();
            double ringRadius = (0.25D + ease * 1.1D) * scale * 0.5D;
            fx.ring3D(pos.x, centerY, pos.z,
                    ringRadius, 0, 0,
                    0, 0, ringRadius,
                    28, 1.2f + fade * 2.6f, color, fade * 0.85f, sw, sh);
            for (int i = 0; i < 3; i++) {
                double y = pos.y + entity.getBbHeight() * (0.35D + i * 0.22D);
                fx.ring3D(pos.x, y, pos.z,
                        ringRadius * (0.8D + i * 0.15D), 0, 0,
                        0, 0, ringRadius * (0.8D + i * 0.15D),
                        24, 1.0f + fade * 1.4f, color, fade * 0.35f, sw, sh);
            }
            float[] out = new float[2];
            if (fx.project(pos.x, centerY, pos.z, sw, sh, out)) {
                int spikes = 8;
                float outer = (14f + ease * 30f) * scale;
                float inner = outer * 0.28f;
                float rotation = (float) (seconds * 1.4D);
                for (int i = 0; i < spikes; i++) {
                    double angle = rotation + i * Math.PI * 2.0D / spikes;
                    float ox = (float) Math.cos(angle), oy = (float) Math.sin(angle);
                    fx.segment(out[0] + ox * inner, out[1] + oy * inner,
                            out[0] + ox * outer, out[1] + oy * outer,
                            1.3f + fade * 2.6f, i % 2 == 0 ? Color.WHITE : color, fade * 0.95f);
                }
                fx.dot(out[0], out[1], 4f * scale * (0.6f + fade * 0.5f), color, fade * 0.9f);
                fx.dot(out[0], out[1], 1.8f * scale, Color.WHITE, fade * 0.9f);
            }
        }
        projected = fx.hasPrimitives();
    }

    @Override
    public void onRenderHud(RenderHudEvent event) {
        if (projected && fx.hasPrimitives())
            Client.nanoVgManager.loadWorldAnchored(fx::draw);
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
