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

/** Icy footprint trail left on the ground while walking. */
public class FrostTrail extends Module {
    private static final double STEP_LENGTH = 0.52D;
    private static final int MAX_FOOTPRINTS = 96;

    @Setting
    private final ListValue colorMode = new ListValue("Color",
            new String[]{"Ice", "Theme", "Custom"}, "Ice");
    @Setting
    private final ColorValue customColor = new ColorValue("Custom color", new Color(170, 225, 255));
    @Setting
    private final FloatValue lifetime = new FloatValue("Lifetime", 3f, 0.5f, 8f).step(0.1f);
    @Setting
    private final FloatValue size = new FloatValue("Size", 1f, 0.4f, 2f).step(0.05f);
    @Setting
    private final BooleanValue glow = new BooleanValue("Glow", true);

    private final ArrayDeque<Footprint> footprints = new ArrayDeque<>();
    private final WorldFx fx = new WorldFx();
    private boolean projected;
    private Vec3 lastPos;
    private double distanceSinceStep;
    private boolean leftFoot;

    public FrostTrail() {
        super("Frost Trail", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Icy footprints left behind while walking";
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
        footprints.clear();
        fx.reset();
        projected = false;
        lastPos = null;
        distanceSinceStep = 0.0D;
        leftFoot = false;
    }

    @Override
    public void onTick(TickEvent event) {
        if (mc.player == null || mc.level == null) {
            lastPos = null;
            return;
        }
        Vec3 pos = mc.player.position();
        if (lastPos == null) {
            lastPos = pos;
            return;
        }
        double dx = pos.x - lastPos.x;
        double dz = pos.z - lastPos.z;
        double moved = Math.sqrt(dx * dx + dz * dz);
        lastPos = pos;
        if (!mc.player.onGround() || moved <= 0.0001D || moved > 1.2D)
            return;
        distanceSinceStep += moved;
        if (distanceSinceStep < STEP_LENGTH * size.get())
            return;
        distanceSinceStep = 0.0D;
        leftFoot = !leftFoot;
        double yaw = Math.toRadians(mc.player.getYRot());
        double sideX = Math.cos(yaw) * 0.18D * size.get() * (leftFoot ? 1.0D : -1.0D);
        double sideZ = Math.sin(yaw) * 0.18D * size.get() * (leftFoot ? 1.0D : -1.0D);
        double x = pos.x + sideX;
        double z = pos.z + sideZ;
        double y = pos.y + 0.02D;
        if (footprints.size() >= MAX_FOOTPRINTS)
            footprints.removeFirst();
        footprints.addLast(new Footprint(x, y, z, (float) yaw, System.nanoTime()));
    }

    private Color footprintColor(Footprint footprint, double seconds) {
        if (colorMode.get().equals("Custom"))
            return customColor.get();
        if (colorMode.get().equals("Theme"))
            return RenderColors.LINE;
        return WorldFx.mix(new Color(190, 235, 255), new Color(110, 180, 255),
                (float) (Math.sin(footprint.startNanos * 1.0E-9D * 2.0D) * 0.5D + 0.5D));
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        fx.reset();
        projected = false;
        if (mc.player == null || mc.level == null) {
            footprints.clear();
            return;
        }
        long now = System.nanoTime();
        long life = (long) (lifetime.get() * 1.0E9F);
        while (!footprints.isEmpty() && now - footprints.peekFirst().startNanos > life)
            footprints.removeFirst();
        float sw = NanoVGManager.getScaledScreenWidth();
        float sh = NanoVGManager.getScaledScreenHeight();
        double seconds = now * 1.0E-9D;
        Iterator<Footprint> iterator = footprints.iterator();
        while (iterator.hasNext()) {
            Footprint footprint = iterator.next();
            float progress = (now - footprint.startNanos) / (float) Math.max(1L, life);
            if (progress >= 1f || progress < 0f) {
                iterator.remove();
                continue;
            }
            float fade = 1f - progress;
            Color color = footprintColor(footprint, seconds);
            double s = 0.16D * size.get() * (0.75D + 0.25D * fade);
            double sin = Math.sin(footprint.yaw), cos = Math.cos(footprint.yaw);
            double ux = cos * s, uz = sin * s;
            double vx = -sin * s, vz = cos * s;
            double y = footprint.y + 0.01D;
            // Simple six-armed snowflake on the ground plane.
            for (int i = 0; i < 3; i++) {
                double angle = i * Math.PI / 3.0D;
                double ax = (cos * Math.cos(angle) - sin * Math.sin(angle)) * s * 1.7D;
                double az = (sin * Math.cos(angle) + cos * Math.sin(angle)) * s * 1.7D;
                fx.line3D(footprint.x - ax, y, footprint.z - az, footprint.x + ax, y, footprint.z + az,
                        1.1f + fade, color, fade * 0.85f, sw, sh);
            }
            fx.dot3D(footprint.x, y + 0.01D, footprint.z, 2.0f + fade * 1.8f, color, fade * 0.9f, sw, sh);
            if (glow.get())
                fx.dot3D(footprint.x, y, footprint.z, 4.6f * Math.max(0.5f, size.get()), color, fade * 0.16f, sw, sh);
        }
        projected = fx.hasPrimitives();
    }

    @Override
    public void onRenderHud(RenderHudEvent event) {
        if (projected && fx.hasPrimitives())
            Client.nanoVgManager.loadWorldAnchored(fx::draw);
    }

    private record Footprint(double x, double y, double z, float yaw, long startNanos) {
    }
}
