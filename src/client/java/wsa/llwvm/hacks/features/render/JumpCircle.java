package wsa.llwvm.hacks.features.render;

import wsa.llwvm.Client;
import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.RenderHudEvent;
import wsa.llwvm.events.features.TickEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.RenderColors;
import wsa.llwvm.utils.render.WorldFx;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.ColorValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.IntValue;
import wsa.llwvm.utils.value.ListValue;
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

    private static final long LIFETIME_NANOS = 780_000_000L;
    private static final int MAX_EFFECTS = 12;

    private final List<JumpFx> effects = new ArrayList<>();
    private final WorldFx fx = new WorldFx();
    private boolean projected;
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
        fx.reset();
        projected = false;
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
        fx.reset();
        projected = false;
        if (mc.player == null || mc.level == null) {
            effects.clear();
            return;
        }
        long now = System.nanoTime();
        float sw = NanoVGManager.getScaledScreenWidth();
        float sh = NanoVGManager.getScaledScreenHeight();
        Iterator<JumpFx> iterator = effects.iterator();
        while (iterator.hasNext()) {
            JumpFx effect = iterator.next();
            float elapsed = (now - effect.startNanos) / (float) LIFETIME_NANOS;
            if (elapsed >= 1f || elapsed < 0f) {
                iterator.remove();
                continue;
            }
            Color color = effectColor(effect);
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
                double y = effect.position.y + 0.045D + ring * 0.012D;
                fx.ring3D(effect.position.x, y, effect.position.z,
                        radius, 0, 0,
                        0, 0, radius,
                        40, 1.0f + alpha * 3.2f, color, alpha * 0.9f, sw, sh);
                fx.ring3D(effect.position.x, y, effect.position.z,
                        radius * 1.06D, 0, 0,
                        0, 0, radius * 1.06D,
                        40, 4.8f, color, alpha * 0.13f, sw, sh);
            }
            if (particles.get() && elapsed < 0.6f) {
                float progress = elapsed / 0.6f;
                float alpha = 1f - progress;
                for (int i = 0; i < 10; i++) {
                    double angle = i * Math.PI * 2.0 / 10.0 + effect.seed;
                    double radius = (0.45D + progress * 1.7D) * scale;
                    double px = effect.position.x + Math.cos(angle) * radius;
                    double pz = effect.position.z + Math.sin(angle) * radius;
                    double py = effect.position.y + 0.06D + Math.sin(progress * Math.PI) * 0.28D;
                    fx.dot3D(px, py, pz, (2.4f + alpha * 1.8f) * (float) scale, color, alpha, sw, sh);
                }
            }
        }
        projected = fx.hasPrimitives();
    }

    private Color effectColor(JumpFx effect) {
        if (colorMode.get().equals("Rainbow"))
            return WorldFx.rainbow(effect.startNanos * 1.0E-9D, 0.72f, 1.0f, 1f);
        if (colorMode.get().equals("Custom"))
            return customColor.get();
        return RenderColors.LINE;
    }

    @Override
    public void onRenderHud(RenderHudEvent event) {
        if (projected && fx.hasPrimitives())
            Client.nanoVgManager.loadWorldAnchored(fx::draw);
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
