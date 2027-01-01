package wsa.llwvm.hacks.features.render;

import wsa.llwvm.events.features.Render3DEvent;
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
import wsa.llwvm.utils.value.IntValue;
import wsa.llwvm.utils.value.ListValue;
import net.minecraft.resources.Identifier;

import java.awt.Color;

/** Glowing grid of world-space cubes around the player. */
public class WorldCubes extends Module {
    @Setting
    private final ListValue colorMode = new ListValue("Color Mode",
            new String[]{"Theme", "Rainbow", "Custom"}, "Theme");
    @Setting
    private final FloatValue rainbowSpeed = new FloatValue("Rainbow speed", 1f, 0.1f, 4f).step(0.1f);
    @Setting
    private final ColorValue tintColor = new ColorValue("Color", new Color(0, 255, 255));
    @Setting
    private final IntValue range = new IntValue("Radius (cells)", 4, 1, 12);
    @Setting
    private final IntValue vRange = new IntValue("Height (cells)", 2, 1, 8);
    @Setting
    private final FloatValue lineAlpha = new FloatValue("Line opacity", 0.22f, 0.04f, 1f).step(0.02f);
    @Setting
    private final BooleanValue showGlow = new BooleanValue("Corner glow", true);
    @Setting
    private final FloatValue glowSize = new FloatValue("Glow size", 0.08f, 0.02f, 1f).step(0.02f);
    @Setting
    private final FloatValue glowBright = new FloatValue("Glow brightness", 1.8f, 0.5f, 4f).step(0.1f);

    private static final Identifier GLOW = WorldNanoRenderer.texture("particles/glow.png");
    private static final Identifier CIRCLE = WorldNanoRenderer.texture("particles/circle.png");

    public WorldCubes() {
        super("World Cubes", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Glowing grid of cubes around you";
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

    private Color gridColor(double seconds) {
        if (colorMode.get().equals("Rainbow"))
            return WorldFx.rainbow(seconds * rainbowSpeed.get(), 0.7f, 1f, 1f);
        if (colorMode.get().equals("Custom"))
            return tintColor.get();
        return RenderColors.LINE;
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (mc.player == null || mc.level == null)
            return;
        if (!WorldNanoRenderer.ready())
            return;
        double seconds = System.nanoTime() * 1.0E-9D;
        Color color = gridColor(seconds);
        int rgb = color.getRGB() & 0xFFFFFF;
        float alpha = lineAlpha.get();
        int radius = Math.min(range.get(), 8);
        int height = Math.min(vRange.get(), 4);
        int baseX = mc.player.blockPosition().getX();
        int baseY = mc.player.blockPosition().getY();
        int baseZ = mc.player.blockPosition().getZ();
        float lineWidth = 0.035f;
        double pulse = 0.75D + 0.25D * Math.sin(seconds * 2.0D);
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                double wx = baseX + x;
                double wz = baseZ + z;
                double distance = Math.sqrt(x * x + z * z) / Math.max(1f, radius);
                float falloff = 1f - 0.65f * (float) Math.clamp(
                        (distance - 0.35D) / 0.65D, 0D, 1D);
                int lineColor = argb(rgb, alpha * falloff * (0.88f + 0.12f * (float) pulse));
                int verticalColor = argb(rgb, alpha * falloff * 0.78f);
                for (int y = 0; y <= height; y++) {
                    double wy = baseY + y;
                    WorldNanoRenderer.beam(GLOW, wx, wy, wz, wx + 1.0D, wy, wz,
                            lineWidth, lineColor, Blend.ADDITIVE, false);
                    WorldNanoRenderer.beam(GLOW, wx, wy, wz, wx, wy, wz + 1.0D,
                            lineWidth, lineColor, Blend.ADDITIVE, false);
                    WorldNanoRenderer.beam(GLOW, wx + 1.0D, wy, wz, wx + 1.0D, wy, wz + 1.0D,
                            lineWidth, lineColor, Blend.ADDITIVE, false);
                    WorldNanoRenderer.beam(GLOW, wx, wy, wz + 1.0D, wx + 1.0D, wy, wz + 1.0D,
                            lineWidth, lineColor, Blend.ADDITIVE, false);
                }
                for (int y = 0; y <= height; y++) {
                    double wy = baseY + y;
                    WorldNanoRenderer.beam(GLOW, wx, wy, wz, wx, wy + 1.0D, wz,
                            lineWidth, verticalColor, Blend.ADDITIVE, false);
                    if (showGlow.get() && ((x + z + y) & 1) == 0) {
                        float dotSize = (float) (0.12D + glowSize.get() * 0.85D);
                        float dotAlpha = (float) Math.min(0.75D,
                                alpha * falloff * glowBright.get() * 0.65D * pulse);
                        WorldNanoRenderer.billboard(GLOW, wx, wy, wz, dotSize, dotSize, 0f,
                                argb(rgb, dotAlpha), Blend.ADDITIVE, false);
                        WorldNanoRenderer.billboard(CIRCLE, wx, wy, wz, dotSize * 0.55f, dotSize * 0.55f, 0f,
                                argb(0xFFFFFF, dotAlpha * 0.45f), Blend.ADDITIVE, false);
                    }
                }
            }
        }
    }

    private static int argb(int rgb, float alpha) {
        int a = Math.clamp((int) (alpha * 255f), 0, 255);
        return (a << 24) | (rgb & 0xFFFFFF);
    }
}
