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
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Fading movement ribbon behind the player when moving fast. */
public class DashTrail extends Module {
    @Setting
    private final ListValue colorMode = new ListValue("Color",
            new String[]{"Theme", "Rainbow", "Custom"}, "Theme");
    @Setting
    private final ColorValue customColor = new ColorValue("Custom color", new Color(130, 200, 255));
    @Setting
    private final FloatValue width = new FloatValue("Width", 2.2f, 0.5f, 6f).step(0.1f);
    @Setting
    private final FloatValue duration = new FloatValue("Duration", 0.7f, 0.2f, 2f).step(0.05f);
    @Setting
    private final FloatValue minSpeed = new FloatValue("Min speed", 0.15f, 0.05f, 1f).step(0.01f);
    @Setting
    private final BooleanValue glow = new BooleanValue("Glow", true);

    private static final Identifier GLOW = WorldNanoRenderer.texture("particles/glow.png");
    private static final Identifier SPARKLE = WorldNanoRenderer.texture("particles/sparkle.png");
    private static final int MAX_POINTS = 64;
    private final ArrayDeque<Point> points = new ArrayDeque<>();

    public DashTrail() {
        super("Dash Trail", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Fading trail ribbon while moving fast";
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
        points.clear();
    }

    @Override
    public void onTick(TickEvent event) {
        if (mc.player == null || mc.level == null) {
            points.clear();
            return;
        }
        Vec3 delta = mc.player.getDeltaMovement();
        double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        if (horizontal < minSpeed.get())
            return;
        Vec3 pos = mc.player.position();
        double y = pos.y + Math.min(1.0D, mc.player.getBbHeight() * 0.45D);
        if (points.size() >= MAX_POINTS)
            points.removeFirst();
        points.addLast(new Point(pos.x, y, pos.z, System.nanoTime()));
    }

    private Color trailColor(double seconds, Point point) {
        if (colorMode.get().equals("Rainbow"))
            return WorldFx.rainbow(seconds * 0.4D + point.startNanos * 1.0E-10D, 0.72f, 1f, 1f);
        if (colorMode.get().equals("Custom"))
            return customColor.get();
        return RenderColors.LINE;
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (mc.player == null || mc.level == null) {
            points.clear();
            return;
        }
        if (!WorldNanoRenderer.ready())
            return;
        long now = System.nanoTime();
        long lifetime = (long) (duration.get() * 1.0E9F);
        while (!points.isEmpty() && now - points.peekFirst().startNanos > lifetime)
            points.removeFirst();
        if (points.size() < 2)
            return;
        double seconds = now * 1.0E-9D;
        List<Vec3> all = new ArrayList<>(points.size());
        List<Integer> colors = new ArrayList<>(points.size());
        List<Integer> glowColors = new ArrayList<>(points.size());
        for (Point point : points) {
            all.add(new Vec3(point.x, point.y, point.z));
            float progress = (now - point.startNanos) / (float) Math.max(1L, lifetime);
            float fade = Math.clamp(1f - progress, 0f, 1f);
            fade *= fade * (3f - 2f * fade);
            Color color = trailColor(seconds, point);
            int rgb = color.getRGB() & 0xFFFFFF;
            int argb = argb(rgb, fade * 0.88f);
            colors.add(argb);
            glowColors.add(WorldNanoRenderer.withAlpha(argb, 0.18f));
        }
        float ribbonWidth = width.get() * 0.055f;
        WorldNanoRenderer.ribbonGradient(GLOW, all, ribbonWidth * 1.8f, colors,
                Blend.ADDITIVE, false);
        if (glow.get()) {
            WorldNanoRenderer.ribbonGradient(SPARKLE, all, ribbonWidth * 3.8f, glowColors,
                    Blend.GLOW, false);
        }
        Point head = points.peekLast();
        if (head != null) {
            Color headColor = trailColor(seconds, head);
            int headRgb = headColor.getRGB() & 0xFFFFFF;
            float headSize = Math.max(0.18f, width.get() * 0.12f);
            WorldNanoRenderer.billboard(GLOW, head.x, head.y, head.z, headSize * 2.4f, headSize * 2.4f,
                    0f, argb(headRgb, 0.38f), Blend.ADDITIVE);
            WorldNanoRenderer.billboard(SPARKLE, head.x, head.y, head.z, headSize, headSize,
                    (float) Math.toDegrees(seconds * 1.6D), argb(headRgb, 0.85f), Blend.ADDITIVE);
            WorldNanoRenderer.billboard(SPARKLE, head.x, head.y, head.z, headSize * 0.55f, headSize * 0.55f,
                    (float) Math.toDegrees(-seconds * 2.2D), argb(0xFFFFFF, 0.65f), Blend.ADDITIVE);
        }
    }

    private static int argb(int rgb, float alpha) {
        int a = Math.clamp((int) (alpha * 255f), 0, 255);
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    private record Point(double x, double y, double z, long startNanos) {
    }
}
