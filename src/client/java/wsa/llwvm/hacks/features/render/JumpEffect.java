package wsa.llwvm.hacks.features.render;

import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.TickEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.render.RenderColors;
import wsa.llwvm.utils.render.WorldFx;
import wsa.llwvm.utils.render.WorldNanoRenderer;
import wsa.llwvm.utils.render.WorldNanoRenderer.Blend;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.ColorValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.ListValue;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;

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

    private static final Identifier GLOW = WorldNanoRenderer.texture("particles/glow.png");
    private static final Identifier SPARKLE = WorldNanoRenderer.texture("particles/sparkle.png");
    private static final int MAX_WAVES = 6;
    private final List<Wave> waves = new ArrayList<>();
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

    private void square(int rgb, double cx, double cz, double y, double min, double max, float width, float alpha) {
        double x0 = cx - max, x1 = cx + max, z0 = cz - max, z1 = cz + max;
        int color = argb(rgb, alpha);
        WorldNanoRenderer.beam(GLOW, x0, y, z0, x1, y, z0, width, color, Blend.GLOW, true);
        WorldNanoRenderer.beam(GLOW, x1, y, z0, x1, y, z1, width, color, Blend.GLOW, true);
        WorldNanoRenderer.beam(GLOW, x1, y, z1, x0, y, z1, width, color, Blend.GLOW, true);
        WorldNanoRenderer.beam(GLOW, x0, y, z1, x0, y, z0, width, color, Blend.GLOW, true);
        if (max - min > 0.05D) {
            double ix0 = cx - min, ix1 = cx + min, iz0 = cz - min, iz1 = cz + min;
            WorldNanoRenderer.beam(GLOW, ix0, y, iz0, ix1, y, iz0, width, color, Blend.GLOW, true);
            WorldNanoRenderer.beam(GLOW, ix1, y, iz0, ix1, y, iz1, width, color, Blend.GLOW, true);
            WorldNanoRenderer.beam(GLOW, ix1, y, iz1, ix0, y, iz1, width, color, Blend.GLOW, true);
            WorldNanoRenderer.beam(GLOW, ix0, y, iz1, ix0, y, iz0, width, color, Blend.GLOW, true);
        }
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (mc.player == null || mc.level == null) {
            waves.clear();
            return;
        }
        if (!WorldNanoRenderer.ready())
            return;
        long now = System.nanoTime();
        long lifetime = (long) (duration.get() * 1.0E9F);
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
            int rgb = color.getRGB() & 0xFFFFFF;
            float fade = 1f - progress;
            float ease = 1f - fade * fade;
            double radius = ease * maxRadius.get();
            double band = Math.max(0.4D, waveWidth.get() * (0.5D + ease * 0.5D));
            double min = Math.max(0.0D, radius - band);
            double cx = wave.pos.getX() + 0.5D, cz = wave.pos.getZ() + 0.5D;
            double y = wave.pos.getY() + 1.002D;
            float glowSize = (float) Math.max(0.4D, radius * 2.35D);
            WorldNanoRenderer.ground(GLOW, cx, y - 0.002D, cz, glowSize, glowSize,
                    (float) (seconds * 0.65D), argb(rgb, fade * fade * 0.15f),
                    Blend.ADDITIVE, true);
            if (outline.get()) {
                square(rgb, cx, cz, y, min, radius, 0.035f + fade * 0.035f, fade * 0.85f);
                square(rgb, cx, cz, y + 0.002D, min, radius, 0.11f, fade * 0.13f);
            }
            if (progress < 0.65f) {
                int corners = 8;
                for (int i = 0; i < corners; i++) {
                    double angle = i * Math.PI * 2.0D / corners + seconds * 0.4D;
                    double px = cx + Math.cos(angle) * radius;
                    double pz = cz + Math.sin(angle) * radius;
                    float dotSize = (float) ((0.22D + fade * 0.26D) * Math.max(0.5f, waveWidth.get()));
                    WorldNanoRenderer.billboard(SPARKLE, px, y + 0.05D, pz, dotSize, dotSize,
                            (float) Math.toDegrees(seconds * 2.0D + i), argb(rgb, fade * 0.85f),
                            Blend.ADDITIVE, true);
                }
            }
        }
    }

    private static int argb(int rgb, float alpha) {
        int a = Math.clamp((int) (alpha * 255f), 0, 255);
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    private record Wave(BlockPos pos, long startNanos) {
    }
}
