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
import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.util.ArrayDeque;
import java.util.Iterator;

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

    private static final int MAX_POINTS = 64;
    private final ArrayDeque<Point> points = new ArrayDeque<>();
    private final WorldFx fx = new WorldFx();
    private boolean projected;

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
        fx.reset();
        projected = false;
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
        fx.reset();
        projected = false;
        if (mc.player == null || mc.level == null) {
            points.clear();
            return;
        }
        long now = System.nanoTime();
        long lifetime = (long) (duration.get() * 1.0E9F);
        while (!points.isEmpty() && now - points.peekFirst().startNanos > lifetime)
            points.removeFirst();
        if (points.size() < 2)
            return;
        float sw = NanoVGManager.getScaledScreenWidth();
        float sh = NanoVGManager.getScaledScreenHeight();
        double seconds = now * 1.0E-9D;
        Point previous = null;
        for (Point point : points) {
            if (previous != null) {
                float progress = (now - point.startNanos) / (float) Math.max(1L, lifetime);
                float fade = Math.clamp(1f - progress, 0f, 1f);
                Color color = trailColor(seconds, point);
                fx.line3D(previous.x, previous.y, previous.z, point.x, point.y, point.z,
                        width.get() * (0.35f + fade * 0.9f), color, fade * 0.8f, sw, sh);
                if (glow.get())
                    fx.line3D(previous.x, previous.y, previous.z, point.x, point.y, point.z,
                            width.get() * (1.4f + fade * 2.4f), color, fade * 0.16f, sw, sh);
            }
            previous = point;
        }
        Point head = points.peekLast();
        if (head != null) {
            Color headColor = trailColor(seconds, head);
            fx.dot3D(head.x, head.y, head.z, 3.4f * Math.max(0.5f, width.get() * 0.5f),
                    headColor, 0.7f, sw, sh);
        }
        projected = fx.hasPrimitives();
    }

    @Override
    public void onRenderHud(RenderHudEvent event) {
        if (projected && fx.hasPrimitives())
            Client.nanoVgManager.loadWorldAnchored(fx::draw);
    }

    private record Point(double x, double y, double z, long startNanos) {
    }
}
