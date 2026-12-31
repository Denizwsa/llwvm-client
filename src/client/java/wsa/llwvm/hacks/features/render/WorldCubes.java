package wsa.llwvm.hacks.features.render;

import wsa.llwvm.Client;
import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.RenderHudEvent;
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

    private final WorldFx fx = new WorldFx();
    private boolean projected;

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
        fx.reset();
        projected = false;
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
        fx.reset();
        projected = false;
        if (mc.player == null || mc.level == null)
            return;
        float sw = NanoVGManager.getScaledScreenWidth();
        float sh = NanoVGManager.getScaledScreenHeight();
        double seconds = System.nanoTime() * 1.0E-9D;
        Color color = gridColor(seconds);
        float alpha = lineAlpha.get();
        int radius = range.get();
        int height = vRange.get();
        int baseX = mc.player.blockPosition().getX();
        int baseY = mc.player.blockPosition().getY();
        int baseZ = mc.player.blockPosition().getZ();
        float width = 1.05f;
        double pulse = 0.75D + 0.25D * Math.sin(seconds * 2.0D);

        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                double wx = baseX + x, wz = baseZ + z;
                for (int y = 0; y <= height; y++) {
                    double wy = baseY + y;
                    fx.line3D(wx, wy, wz, wx + 1.0D, wy, wz, width, color, alpha, sw, sh);
                    fx.line3D(wx, wy, wz, wx, wy, wz + 1.0D, width, color, alpha, sw, sh);
                    fx.line3D(wx + 1.0D, wy, wz, wx + 1.0D, wy, wz + 1.0D, width, color, alpha, sw, sh);
                    fx.line3D(wx, wy, wz + 1.0D, wx + 1.0D, wy, wz + 1.0D, width, color, alpha, sw, sh);
                }
                for (int y = 0; y <= height; y++) {
                    double wy = baseY + y;
                    fx.line3D(wx, wy, wz, wx, wy + 1.0D, wz, width, color, alpha, sw, sh);
                    if (showGlow.get() && ((x + z + y) & 1) == 0) {
                        float dotRadius = (float) (2.0D + glowSize.get() * 9.0D);
                        fx.dot3D(wx, wy, wz, dotRadius, color,
                                (float) Math.min(0.55D, alpha * glowBright.get() * 0.5D * pulse), sw, sh);
                    }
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
}
