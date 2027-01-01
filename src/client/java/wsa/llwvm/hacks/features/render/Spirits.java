package wsa.llwvm.hacks.features.render;

import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.render.RenderColors;
import wsa.llwvm.utils.render.RenderUtil;
import wsa.llwvm.utils.render.WorldFx;
import wsa.llwvm.utils.render.WorldNanoRenderer;
import wsa.llwvm.utils.render.WorldNanoRenderer.Blend;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.ColorValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.IntValue;
import wsa.llwvm.utils.value.ListValue;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

/** Orbiting glowing spirit trails around the player. */
public class Spirits extends Module {
    @Setting
    private final IntValue count = new IntValue("Count", 8, 3, 16);
    @Setting
    private final ListValue palette = new ListValue("Palette",
            new String[]{"Theme", "Rainbow", "Flame", "Phantom", "Abyss", "Custom"}, "Theme");
    @Setting
    private final ColorValue color1 = new ColorValue("Color 1", new Color(150, 200, 255));
    @Setting
    private final ColorValue color2 = new ColorValue("Color 2", new Color(190, 120, 255));
    @Setting
    private final ColorValue hitColor = new ColorValue("Hit color", new Color(255, 90, 120));
    @Setting
    private final FloatValue size = new FloatValue("Size", 1f, 0.4f, 2f).step(0.05f);
    @Setting
    private final FloatValue speed = new FloatValue("Speed", 1f, 0.3f, 3f).step(0.05f);
    @Setting
    private final FloatValue radius = new FloatValue("Radius", 1.15f, 0.6f, 2.5f).step(0.05f);
    @Setting
    private final FloatValue trailLength = new FloatValue("Trail length", 0.55f, 0f, 1.5f).step(0.05f);
    @Setting
    private final FloatValue trailWidth = new FloatValue("Trail width", 1f, 0.2f, 2f).step(0.05f);
    @Setting
    private final FloatValue brightness = new FloatValue("Brightness", 1f, 0.2f, 2f).step(0.05f);
    @Setting
    private final BooleanValue sparks = new BooleanValue("Sparks", true);

    private static final Identifier BLOOM = WorldNanoRenderer.texture("particles/firefly_bloom.png");
    private static final Identifier CORE = WorldNanoRenderer.texture("particles/firefly_core.png");
    private static final Identifier GLOW = WorldNanoRenderer.texture("particles/glow.png");
    private static final Identifier SPARKLE = WorldNanoRenderer.texture("particles/sparkle.png");
    private static final Identifier RING = WorldNanoRenderer.texture("particles/circle.png");

    public Spirits() {
        super("Spirits", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Orbiting spirit trails around the player";
    }

    @Override
    public void onEnable() {
        clear();
    }

    @Override
    public void onDisable() {
        clear();
    }

    private void clear() {
    }

    private Color baseColor(int index, double time) {
        return switch (palette.get()) {
            case "Rainbow" -> WorldFx.rainbow(time * 0.35D + index * 0.05D, 0.75f, 1f, 1f);
            case "Flame" -> WorldFx.mix(new Color(255, 86, 30), new Color(255, 220, 90),
                    (float) (Math.sin(time * 2.1D + index) * 0.5D + 0.5D));
            case "Phantom" -> WorldFx.mix(new Color(110, 220, 255), new Color(180, 120, 255),
                    (float) (Math.sin(time * 1.7D + index * 0.7D) * 0.5D + 0.5D));
            case "Abyss" -> WorldFx.mix(new Color(40, 80, 220), new Color(150, 40, 200),
                    (float) (Math.sin(time * 1.4D + index) * 0.5D + 0.5D));
            case "Custom" -> WorldFx.mix(color1.get(), color2.get(),
                    (float) (Math.sin(time * 1.8D + index) * 0.5D + 0.5D));
            default -> WorldFx.mix(RenderColors.LINE, new Color(255, 255, 255),
                    (float) (Math.sin(time * 1.8D + index) * 0.35D + 0.35D));
        };
    }

    private Color brighten(Color color, float amount) {
        return new Color(
                Math.clamp((int) (color.getRed() * amount), 0, 255),
                Math.clamp((int) (color.getGreen() * amount), 0, 255),
                Math.clamp((int) (color.getBlue() * amount), 0, 255));
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (mc.player == null || mc.level == null)
            return;
        if (!WorldNanoRenderer.ready())
            return;
        double seconds = System.nanoTime() * 1.0E-9D;
        double time = seconds * speed.get();
        double scale = size.get();
        Vec3 center = RenderUtil.INSTANCE.getLerpedPos(mc.player, event.partialTicks);
        double midY = center.y + mc.player.getBbHeight() * 0.62D;
        double orbitRadius = radius.get() * scale;
        int spiritCount = count.get();
        int trailSteps = Math.max(2, Math.round(trailLength.get() * 14f));
        boolean hurt = mc.player.hurtTime > 0;
        List<Vec3> trail = new ArrayList<>(trailSteps + 1);
        List<Integer> trailColors = new ArrayList<>(trailSteps + 1);
        List<Integer> glowColors = new ArrayList<>(trailSteps + 1);
        for (int i = 0; i < spiritCount; i++) {
            double phase = time * 1.55D + i * Math.PI * 2.0D / spiritCount;
            Color color = baseColor(i, time);
            if (hurt)
                color = WorldFx.mix(color, hitColor.get(), 0.65f);
            color = brighten(color, brightness.get());
            int rgb = color.getRGB() & 0xFFFFFF;
            trail.clear();
            trailColors.clear();
            glowColors.clear();
            double headX = center.x, headY = midY, headZ = center.z;
            for (int step = trailSteps; step >= 0; step--) {
                double angle = phase - step * 0.075D;
                double r = orbitRadius * (0.86D + 0.14D * Math.sin(time * 0.9D + i * 0.6D));
                double px = center.x + Math.cos(angle) * r;
                double pz = center.z + Math.sin(angle) * r;
                double py = midY + Math.sin(time * 2.2D + i * 1.7D + step * 0.12D) * 0.26D * scale;
                trail.add(new Vec3(px, py, pz));
                float along = 1f - (float) step / Math.max(1, trailSteps);
                float t = along * along * (3f - 2f * along);
                trailColors.add(argb(rgb, t * 0.85f));
                glowColors.add(argb(rgb, t * 0.30f));
                if (step == 0) {
                    headX = px;
                    headY = py;
                    headZ = pz;
                }
            }
            float ribbonWidth = (float) (0.075D * trailWidth.get() * scale);
            WorldNanoRenderer.ribbonGradient(GLOW, trail, ribbonWidth * 2.3f, glowColors,
                    Blend.GLOW, false);
            WorldNanoRenderer.ribbonGradient(SPARKLE, trail, ribbonWidth, trailColors,
                    Blend.ADDITIVE, false);
            float headSize = (float) (0.34D * scale);
            WorldNanoRenderer.billboard(BLOOM, headX, headY, headZ, headSize, headSize, 0f,
                    argb(rgb, 0.9f), Blend.ADDITIVE);
            WorldNanoRenderer.billboard(CORE, headX, headY, headZ, headSize * 0.55f, headSize * 0.55f, 0f,
                    argb(0xFFFFFF, 0.85f), Blend.ADDITIVE);
            WorldNanoRenderer.billboard(RING, headX, headY, headZ, headSize * 1.6f, headSize * 1.6f,
                    (float) (time * 60D + i * 25D), argb(rgb, 0.35f), Blend.ADDITIVE);
            if (sparks.get()) {
                for (int s = 0; s < 3; s++) {
                    double sa = time * 2.7D + i * 1.3D + s * Math.PI * 2.0D / 3.0D;
                    double sr = 0.24D * scale;
                    double sx = headX + Math.cos(sa) * sr;
                    double sy = headY + Math.sin(sa * 1.4D) * sr * 0.7D;
                    double sz = headZ + Math.sin(sa) * sr;
                    float sparkleSize = (float) (0.16D * scale);
                    WorldNanoRenderer.billboard(SPARKLE, sx, sy, sz, sparkleSize, sparkleSize,
                            (float) (time * 120D + s * 40D), argb(rgb, 0.8f), Blend.ADDITIVE);
                }
            }
        }
    }

    private static int argb(int rgb, float alpha) {
        int a = Math.clamp((int) (alpha * 255f), 0, 255);
        return (a << 24) | (rgb & 0xFFFFFF);
    }
}
