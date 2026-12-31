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
import wsa.llwvm.utils.value.ListValue;
import net.minecraft.world.entity.player.Player;

import java.awt.Color;
import java.util.Locale;

/** Circular HUD arrows pointing to nearby players. */
public class Arrows extends Module {
    @Setting
    private final FloatValue arrowsDistance = new FloatValue("Distance", 25f, 1f, 60f).step(1f);
    @Setting
    private final FloatValue arrowSize = new FloatValue("Size", 16f, 8f, 32f).step(1f);
    @Setting
    private final ListValue colorMode = new ListValue("Color mode",
            new String[]{"Theme", "Rainbow", "Custom"}, "Theme");
    @Setting
    private final FloatValue rainbowSpeed = new FloatValue("Rainbow speed", 1f, 0.1f, 4f).step(0.1f);
    @Setting
    private final ColorValue arrowColor = new ColorValue("Color", new Color(255, 190, 130));
    @Setting
    private final BooleanValue glow = new BooleanValue("Glow", true);
    @Setting
    private final BooleanValue distanceFade = new BooleanValue("Distance fade", true);
    @Setting
    private final BooleanValue showDistance = new BooleanValue("Show distance", true);

    private final WorldFx fx = new WorldFx();
    private boolean projected;

    public Arrows() {
        super("Arrows", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Directional arrows around the screen for nearby players";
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

    private Color arrowColor(double seconds) {
        if (colorMode.get().equals("Rainbow"))
            return WorldFx.rainbow(seconds * rainbowSpeed.get(), 0.75f, 1f, 1f);
        if (colorMode.get().equals("Custom"))
            return arrowColor.get();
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
        float cx = sw * 0.5f, cy = sh * 0.5f;
        float radius = Math.min(sw, sh) * 0.19f;
        double seconds = System.nanoTime() * 1.0E-9D;
        float yaw = (float) Math.toRadians(mc.player.getYRot());
        double forwardX = -Math.sin(yaw), forwardZ = Math.cos(yaw);
        double rightX = -Math.cos(yaw), rightZ = -Math.sin(yaw);
        float maxDistance = arrowsDistance.get();

        for (Player player : mc.level.players()) {
            if (player == mc.player || !player.isAlive() || player.isRemoved())
                continue;
            double dx = player.getX() - mc.player.getX();
            double dz = player.getZ() - mc.player.getZ();
            double distance = Math.sqrt(dx * dx + dz * dz);
            if (distance > maxDistance || distance < 0.001D)
                continue;
            double forward = dx * forwardX + dz * forwardZ;
            double right = dx * rightX + dz * rightZ;
            double angle = Math.atan2(right, forward);
            float alpha = 0.9f;
            if (distanceFade.get())
                alpha = (float) Math.clamp(1.15D - distance / maxDistance, 0.2D, 1.0D);
            Color color = arrowColor(seconds);
            float ax = cx + (float) (Math.sin(angle) * radius);
            float ay = cy - (float) (Math.cos(angle) * radius);
            float size = arrowSize.get() * (0.85f + 0.15f * alpha);
            float rx = (float) Math.sin(angle), ry = (float) -Math.cos(angle);
            float px = (float) Math.cos(angle), py = (float) Math.sin(angle);
            float tipX = ax + rx * size * 0.65f, tipY = ay + ry * size * 0.65f;
            float base1X = ax - rx * size * 0.45f + px * size * 0.42f;
            float base1Y = ay - ry * size * 0.45f + py * size * 0.42f;
            float base2X = ax - rx * size * 0.45f - px * size * 0.42f;
            float base2Y = ay - ry * size * 0.45f - py * size * 0.42f;
            if (glow.get()) {
                fx.segment(tipX, tipY, base1X, base1Y, 5.5f, color, alpha * 0.16f);
                fx.segment(tipX, tipY, base2X, base2Y, 5.5f, color, alpha * 0.16f);
            }
            fx.segment(tipX, tipY, base1X, base1Y, 2.1f, color, alpha);
            fx.segment(tipX, tipY, base2X, base2Y, 2.1f, color, alpha);
            fx.segment(base1X, base1Y, base2X, base2Y, 1.4f, color, alpha * 0.55f);
            if (showDistance.get())
                fx.text(ax + rx * (size + 9f), ay + ry * (size + 9f),
                        String.format(Locale.ROOT, "%.0fm", distance), 10.5f, color, alpha);
        }
        projected = fx.hasPrimitives();
    }

    @Override
    public void onRenderHud(RenderHudEvent event) {
        if (projected && fx.hasPrimitives())
            Client.nanoVgManager.loadWorldAnchored(fx::draw);
    }
}
