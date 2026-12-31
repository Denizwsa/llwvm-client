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
import wsa.llwvm.utils.value.ListValue;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Expanding square ground wave when jumping. */
public class JumpEffect extends Module {
    @Setting
    private final BooleanValue outline = new BooleanValue("Outline", true);
    @Setting
    private final FloatValue duration = new FloatValue("Duration", 1.2f, 0.5f, 3f).step(0.1f);
    @Setting
    private final FloatValue maxRadius = new FloatValue("Max radius", 8f, 2f, 16f).step(1f);
    @Setting
    private final FloatValue waveWidth = new FloatValue("Wave width", 1f, 0.3f, 3f).step(0.1f);
    @Setting
    private final ListValue colorMode = new ListValue("Color",
            new String[]{"Theme", "Rainbow", "Custom"}, "Theme");
    @Setting
    private final ColorValue customColor = new ColorValue("Custom color", new Color(120, 190, 255));
    @Setting
    private final FloatValue rainbowSpeed = new FloatValue("Rainbow speed", 1f, 0.1f, 4f).step(0.1f);

    private static final int MAX_WAVES = 6;
    private final List<Wave> waves = new ArrayList<>();
    private final WorldFx fx = new WorldFx();
    private boolean projected;
    private boolean wasOnGround = true;

    public JumpEffect() {
        super("Jump Effect", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Expanding ground wave when you jump";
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
        waves.clear();
        fx.reset();
        projected = false;
        wasOnGround = true;
    }

    @Override
    public void onTick(TickEvent event) {
        if (mc.player == null || mc.level == null) {
            wasOnGround = true;
            return;
        }
        boolean onGround = mc.player.onGround();
        if (wasOnGround && !onGround && mc.player.getDeltaMovement().y > 0.0D) {
            BlockPos pos = BlockPos.containing(mc.player.getX(), mc.player.getY() - 0.1D, mc.player.getZ());
            if (waves.size() >= MAX_WAVES)
                waves.remove(0);
            waves.add(new Wave(pos, System.nanoTime()));
        }
        wasOnGround = onGround;
    }

    private Color waveColor(Wave wave, double seconds) {
        double t = wave.startNanos * 1.0E-9D;
        if (colorMode.get().equals("Rainbow"))
            return WorldFx.rainbow(t * rainbowSpeed.get(), 0.75f, 1f, 1f);
        if (colorMode.get().equals("Custom"))
            return customColor.get();
        return RenderColors.LINE;
    }

    private void square(float sw, float sh, Color color, double cx, double cz, double y,
                        double min, double max, float width, float alpha) {
        double x0 = cx - max, x1 = cx + max, z0 = cz - max, z1 = cz + max;
        fx.line3D(x0, y, z0, x1, y, z0, width, color, alpha, sw, sh);
        fx.line3D(x1, y, z0, x1, y, z1, width, color, alpha, sw, sh);
        fx.line3D(x1, y, z1, x0, y, z1, width, color, alpha, sw, sh);
        fx.line3D(x0, y, z1, x0, y, z0, width, color, alpha, sw, sh);
        if (max - min > 0.05D) {
            double ix0 = cx - min, ix1 = cx + min, iz0 = cz - min, iz1 = cz + min;
            fx.line3D(ix0, y, iz0, ix1, y, iz0, width, color, alpha, sw, sh);
            fx.line3D(ix1, y, iz0, ix1, y, iz1, width, color, alpha, sw, sh);
            fx.line3D(ix1, y, iz1, ix0, y, iz1, width, color, alpha, sw, sh);
            fx.line3D(ix0, y, iz1, ix0, y, iz0, width, color, alpha, sw, sh);
        }
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        fx.reset();
        projected = false;
        if (mc.player == null || mc.level == null) {
            waves.clear();
            return;
        }
        long now = System.nanoTime();
        long lifetime = (long) (duration.get() * 1.0E9F);
        float sw = NanoVGManager.getScaledScreenWidth();
        float sh = NanoVGManager.getScaledScreenHeight();
        double seconds = now * 1.0E-9D;
        Iterator<Wave> iterator = waves.iterator();
        while (iterator.hasNext()) {
            Wave wave = iterator.next();
            float progress = (now - wave.startNanos) / (float) Math.max(1L, lifetime);
            if (progress >= 1f || progress < 0f) {
                iterator.remove();
                continue;
            }
            Color color = waveColor(wave, seconds);
            float fade = 1f - progress;
            float ease = 1f - fade * fade;
            double radius = ease * maxRadius.get();
            double band = Math.max(0.4D, waveWidth.get() * (0.5D + ease * 0.5D));
            double min = Math.max(0.0D, radius - band);
            double cx = wave.pos.getX() + 0.5D, cz = wave.pos.getZ() + 0.5D;
            double y = wave.pos.getY() + 1.002D;
            if (outline.get()) {
                square(sw, sh, color, cx, cz, y, min, radius, 1.4f + fade * 1.6f, fade * 0.85f);
                square(sw, sh, color, cx, cz, y + 0.002D, min, radius,
                        4.5f, fade * 0.13f);
            }
            if (progress < 0.65f) {
                int corners = 8;
                for (int i = 0; i < corners; i++) {
                    double angle = i * Math.PI * 2.0D / corners + seconds * 0.4D;
                    double px = cx + Math.cos(angle) * radius;
                    double pz = cz + Math.sin(angle) * radius;
                    fx.dot3D(px, y + 0.04D, pz,
                            (2.2f + fade * 2.4f) * Math.max(0.5f, waveWidth.get()),
                            color, fade * 0.85f, sw, sh);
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

    private record Wave(BlockPos pos, long startNanos) {
    }
}
