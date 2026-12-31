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
import wsa.llwvm.utils.value.BooleanValue;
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

public class HitEffect extends Module {
    @Setting
    private final ListValue colorMode = new ListValue("Color", new String[]{"Theme", "Hit", "Rainbow"}, "Theme");
    @Setting
    private final ColorValue customColor = new ColorValue("Custom color",
            new Color(255, 88, 112), () -> colorMode.get().equals("Hit"));
    @Setting
    private final FloatValue size = new FloatValue("Size", 1.0f, 0.5f, 2.0f).step(0.05f);
    @Setting
    private final BooleanValue ring = new BooleanValue("Ring", true);
    @Setting
    private final BooleanValue sparks = new BooleanValue("Sparks", true);
    @Setting
    private final BooleanValue hitMarker = new BooleanValue("Hit marker", true);

    private static final long LIFETIME_NANOS = 460_000_000L;
    private static final int MAX_EFFECTS = 16;

    private final List<HitFx> effects = new ArrayList<>();
    private final WorldFx fx = new WorldFx();
    private boolean projected;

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
        fx.reset();
        projected = false;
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
            case "Rainbow" -> WorldFx.rainbow(effect.startNanos * 1.0E-9D, 0.78f, 1.0f, 1f);
            case "Hit" -> customColor.get();
            default -> RenderColors.LINE;
        };
        return new Color(color.getRed(), color.getGreen(), color.getBlue());
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        fx.reset();
        projected = false;
        if (mc.player == null || mc.level == null) {
            effects.clear();
            return;
        }
        long now = System.nanoTime();
        float sw = NanoVGManager.getScaledScreenWidth();
        float sh = NanoVGManager.getScaledScreenHeight();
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
            float fade = 1f - progress;
            float eased = 1f - (1f - progress) * (1f - progress);
            double scale = size.get();

            if (ring.get()) {
                double radius = (0.28D + eased * 0.95D) * scale;
                fx.ring3D(center.x, center.y, center.z,
                        radius, 0, 0,
                        0, 0, radius,
                        32, 1.2f + 2.8f * fade, color, fade * 0.9f, sw, sh);
                double delayed = (0.10D + Math.max(0f, progress - 0.18f) * 1.05D) * scale;
                if (progress > 0.18f)
                    fx.ring3D(center.x, center.y, center.z,
                            delayed, 0, 0,
                            0, 0, delayed,
                            28, 1.0f + 1.6f * fade, color, fade * 0.45f, sw, sh);
            }
            if (sparks.get()) {
                int sparksCount = 8;
                for (int i = 0; i < sparksCount; i++) {
                    double angle = i * Math.PI * 2.0 / sparksCount + 0.35D;
                    double spread = (0.35D + eased * 1.15D) * scale;
                    double px = center.x + Math.cos(angle) * spread;
                    double pz = center.z + Math.sin(angle) * spread;
                    double py = center.y + Math.sin(progress * Math.PI) * 0.22D
                            + Math.sin(i * 1.9D) * 0.10D * scale;
                    fx.dot3D(px, py, pz, (2.4f + fade * 2.2f) * (float) scale, color, fade, sw, sh);
                }
            }
            if (hitMarker.get()) {
                float[] proj = new float[2];
                if (fx.project(center.x, center.y, center.z, sw, sh, proj)) {
                    float radius = (9f + progress * 15f) * (float) scale;
                    float arm = (4.5f + progress * 4f) * (float) scale;
                    float width = 2.2f * (float) scale;
                    Color markerColor = progress < 0.18f ? Color.WHITE : color;
                    float alpha = progress < 0.18f ? 0.95f : fade * 0.95f;
                    fx.segment(proj[0] - radius - arm, proj[1] - radius - arm,
                            proj[0] - radius, proj[1] - radius, width, markerColor, alpha);
                    fx.segment(proj[0] + radius, proj[1] - radius,
                            proj[0] + radius + arm, proj[1] - radius - arm, width, markerColor, alpha);
                    fx.segment(proj[0] - radius, proj[1] + radius,
                            proj[0] - radius - arm, proj[1] + radius + arm, width, markerColor, alpha);
                    fx.segment(proj[0] + radius + arm, proj[1] + radius + arm,
                            proj[0] + radius, proj[1] + radius, width, markerColor, alpha);
                    fx.dot(proj[0], proj[1], 3.0f * (float) scale, markerColor, fade * 0.8f);
                }
            }
        }
        projected = fx.hasPrimitives();
    }

    @Override
    public void onRenderHud(RenderHudEvent event) {
        if (projected && fx.hasPrimitives())
            Client.nanoVgManager.loadWorldAnchored(fx::draw);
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
}
