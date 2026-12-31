package wsa.llwvm.hacks.features.render;

import wsa.llwvm.Client;
import wsa.llwvm.events.features.AttackEvent;
import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.RenderHudEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.features.combat.KillAura;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.RenderColors;
import wsa.llwvm.utils.render.RenderUtil;
import wsa.llwvm.utils.render.WorldFx;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.ColorValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.IntValue;
import wsa.llwvm.utils.value.ListValue;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;

/**
 * Combat target marker. Uses projected NanoVG geometry so it works on every
 * renderer backend without custom shader pipelines.
 */
public class TargetEsp extends Module {
    @Setting
    private final ListValue mode = new ListValue("Mode",
            new String[]{"Ghosts", "Ghost Ring", "Emblem", "Halo", "Cubes", "Pentagram", "Orbit Ring"},
            "Ghosts");
    @Setting
    private final ListValue colorMode = new ListValue("Color",
            new String[]{"Theme", "Rainbow", "Custom"}, "Theme");
    @Setting
    private final ColorValue customColor = new ColorValue("Custom color",
            new Color(255, 255, 255), () -> colorMode.get().equals("Custom"));
    @Setting
    private final BooleanValue colorOnHit = new BooleanValue("Color on hit", true);
    @Setting
    private final ColorValue hitColor = new ColorValue("Hit color",
            new Color(255, 70, 95), colorOnHit::get);
    @Setting
    private final FloatValue size = new FloatValue("Size", 1.0f, 0.4f, 2.5f).step(0.05f);
    @Setting
    private final FloatValue speed = new FloatValue("Speed", 1.0f, 0.2f, 3.0f).step(0.1f);
    @Setting
    private final IntValue ghostCount = new IntValue("Ghost count", 4, 2, 8,
            () -> mode.get().equals("Ghosts") || mode.get().equals("Ghost Ring"));

    private final WorldFx fx = new WorldFx();
    private Entity attackedTarget;
    private long attackedAtNanos;
    private boolean projected;

    public TargetEsp() {
        super("Target ESP", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Animated target markers around your combat target";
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
        attackedTarget = null;
        attackedAtNanos = 0L;
        fx.reset();
        projected = false;
    }

    @Override
    public void onAttack(AttackEvent event) {
        if (event.entity instanceof LivingEntity living && living != mc.player) {
            attackedTarget = living;
            attackedAtNanos = System.nanoTime();
        }
    }

    private Entity resolveTarget() {
        long now = System.nanoTime();
        if (attackedTarget != null
                && now - attackedAtNanos <= 3_000_000_000L
                && isValid(attackedTarget))
            return attackedTarget;
        Entity auraTarget = KillAura.closestEntity;
        if (isValid(auraTarget))
            return auraTarget;
        return null;
    }

    private boolean isValid(Entity entity) {
        return entity != null && entity != mc.player && entity.isAlive() && !entity.isRemoved()
                && mc.player != null && mc.player.distanceToSqr(entity) <= 64.0D;
    }

    private Color targetColor(Entity target, double seconds) {
        Color color;
        if (colorMode.get().equals("Rainbow")) {
            color = WorldFx.rainbow(seconds, 0.72f, 1.0f, 1f);
        } else if (colorMode.get().equals("Custom")) {
            color = customColor.get();
        } else {
            color = RenderColors.LINE;
        }
        boolean recentlyHit = System.nanoTime() - attackedAtNanos <= 250_000_000L;
        if (colorOnHit.get() && (recentlyHit || (target instanceof LivingEntity living && living.hurtTime > 0)))
            color = WorldFx.mix(color, hitColor.get(), 0.72f);
        return color;
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        fx.reset();
        projected = false;
        if (mc.player == null || mc.level == null)
            return;
        Entity target = resolveTarget();
        if (target == null)
            return;

        float sw = NanoVGManager.getScaledScreenWidth();
        float sh = NanoVGManager.getScaledScreenHeight();
        double seconds = System.nanoTime() * 1.0E-9D;
        double time = seconds * speed.get();
        double scale = size.get();
        Vec3 base = RenderUtil.INSTANCE.getLerpedPos(target, event.partialTicks);
        double height = Math.max(0.6D, target.getBbHeight());
        double cx = base.x, cy = base.y, cz = base.z;
        Color color = targetColor(target, seconds);
        String selected = mode.get();

        switch (selected) {
            case "Ghost Ring" -> renderGhostRing(cx, cy, cz, height, scale, time, color, sw, sh);
            case "Emblem" -> renderEmblem(cx, cy, cz, height, scale, time, color, sw, sh);
            case "Halo" -> renderHalo(cx, cy, cz, height, scale, time, color, sw, sh);
            case "Cubes" -> renderCubes(cx, cy, cz, height, scale, time, color, sw, sh);
            case "Pentagram" -> renderPentagram(cx, cy, cz, scale, time, color, sw, sh);
            case "Orbit Ring" -> renderOrbitRing(cx, cy, cz, height, scale, time, color, sw, sh);
            default -> renderGhosts(cx, cy, cz, height, scale, time, color, sw, sh);
        }
        projected = fx.hasPrimitives();
    }

    private void renderGhosts(double cx, double cy, double cz, double height, double scale,
                              double time, Color color, float sw, float sh) {
        int count = ghostCount.get();
        double radius = 0.78D * scale;
        double mid = cy + height * 0.55D;
        for (int i = 0; i < count; i++) {
            double baseAngle = time * 1.35D + i * Math.PI * 2.0D / count;
            double bob = Math.sin(time * 1.9D + i * 1.7D) * height * 0.32D;
            for (int trail = 5; trail >= 0; trail--) {
                double angle = baseAngle - trail * 0.11D;
                double px = cx + Math.cos(angle) * radius;
                double pz = cz + Math.sin(angle) * radius;
                double py = mid + bob - trail * 0.035D;
                float alpha = trail == 0 ? 0.95f : (0.44f - trail * 0.065f);
                float dotRadius = (trail == 0 ? 4.6f : 3.6f - trail * 0.35f) * (float) scale;
                fx.dot3D(px, py, pz, dotRadius, color, alpha, sw, sh);
            }
            double px = cx + Math.cos(baseAngle) * radius;
            double pz = cz + Math.sin(baseAngle) * radius;
            double py = mid + bob;
            fx.dot3D(px, py, pz, 2.0f * (float) scale, Color.WHITE, 0.8f, sw, sh);
        }
    }

    private void renderGhostRing(double cx, double cy, double cz, double height, double scale,
                                 double time, Color color, float sw, float sh) {
        double radius = 0.82D * scale;
        double mid = cy + height * 0.58D;
        fx.ring3D(cx, mid, cz,
                radius, 0, 0,
                0, 0, radius,
                36, 1.5f, color, 0.55f, sw, sh);
        fx.ring3D(cx, mid, cz,
                radius * 1.08D, 0, 0,
                0, 0, radius * 1.08D,
                36, 3.6f, color, 0.12f, sw, sh);
        int count = ghostCount.get();
        for (int i = 0; i < count; i++) {
            double angle = time * 1.5D + i * Math.PI * 2.0D / count;
            double bob = Math.sin(time * 2.3D + i) * 0.12D * scale;
            double px = cx + Math.cos(angle) * radius;
            double pz = cz + Math.sin(angle) * radius;
            fx.dot3D(px, mid + bob, pz, 4.0f * (float) scale, color, 0.95f, sw, sh);
            fx.dot3D(px, mid + bob, pz, 1.7f * (float) scale, Color.WHITE, 0.85f, sw, sh);
        }
    }

    private void renderEmblem(double cx, double cy, double cz, double height, double scale,
                              double time, Color color, float sw, float sh) {
        double px = cx, py = cy + height * 0.55D, pz = cz;
        float[] proj = new float[2];
        if (!fx.project(px, py, pz, sw, sh, proj))
            return;
        float x = proj[0], y = proj[1];
        double distance = mc.player == null ? 4.0D : Math.sqrt(mc.player.distanceToSqr(px, py, pz));
        float radius = (float) (34.0D * scale * Math.clamp(5.0D / Math.max(1.5D, distance), 0.6D, 2.0D));
        float pulse = 0.86f + 0.14f * (float) Math.sin(time * 4.0D);
        float arm = radius * 0.38f;
        float gap = radius * 0.72f;
        float width = 2.4f * (float) scale;
        Color c = color;
        // four corner brackets
        fx.segment(x - gap, y - gap, x - gap + arm, y - gap, width, c, pulse);
        fx.segment(x - gap, y - gap, x - gap, y - gap + arm, width, c, pulse);
        fx.segment(x + gap, y - gap, x + gap - arm, y - gap, width, c, pulse);
        fx.segment(x + gap, y - gap, x + gap, y - gap + arm, width, c, pulse);
        fx.segment(x - gap, y + gap, x - gap + arm, y + gap, width, c, pulse);
        fx.segment(x - gap, y + gap, x - gap, y + gap - arm, width, c, pulse);
        fx.segment(x + gap, y + gap, x + gap - arm, y + gap, width, c, pulse);
        fx.segment(x + gap, y + gap, x + gap, y + gap - arm, width, c, pulse);
        // inner crosshair
        fx.segment(x - radius * 0.16f, y, x - radius * 0.05f, y, width * 0.7f, c, pulse * 0.8f);
        fx.segment(x + radius * 0.05f, y, x + radius * 0.16f, y, width * 0.7f, c, pulse * 0.8f);
        fx.segment(x, y - radius * 0.16f, x, y - radius * 0.05f, width * 0.7f, c, pulse * 0.8f);
        fx.segment(x, y + radius * 0.05f, x, y + radius * 0.16f, width * 0.7f, c, pulse * 0.8f);
        fx.dot(x, y, 3.2f * (float) scale, color, pulse);
    }

    private void renderHalo(double cx, double cy, double cz, double height, double scale,
                            double time, Color color, float sw, float sh) {
        double radius = 0.72D * scale;
        double baseY = cy + height + 0.36D * scale;
        double tilt = 0.42D;
        double spin = time * 0.8D;
        double ux = Math.cos(spin) * radius;
        double uz = Math.sin(spin) * radius;
        double vx = -Math.sin(spin) * radius * Math.cos(tilt);
        double vy = radius * Math.sin(tilt);
        double vz = Math.cos(spin) * radius * Math.cos(tilt);
        fx.ring3D(cx, baseY, cz, ux, 0, uz, vx, vy, vz,
                40, 1.8f, color, 0.78f, sw, sh);
        fx.ring3D(cx, baseY, cz, ux * 1.06D, 0, uz * 1.06D,
                vx * 1.06D, vy * 1.06D, vz * 1.06D,
                40, 4.8f, color, 0.14f, sw, sh);
        for (int i = 0; i < 3; i++) {
            double angle = time * 2.1D + i * Math.PI * 2.0D / 3.0D;
            double px = cx + ux * Math.cos(angle) + vx * Math.sin(angle);
            double py = baseY + vy * Math.sin(angle);
            double pz = cz + uz * Math.cos(angle) + vz * Math.sin(angle);
            fx.dot3D(px, py, pz, 3.4f * (float) scale, color, 0.95f, sw, sh);
        }
    }

    private void renderCubes(double cx, double cy, double cz, double height, double scale,
                             double time, Color color, float sw, float sh) {
        double orbitRadius = 0.95D * scale;
        double cubeSize = 0.14D * scale;
        double mid = cy + height * 0.58D;
        for (int i = 0; i < 3; i++) {
            double angle = time * 1.1D + i * Math.PI * 2.0D / 3.0D;
            double px = cx + Math.cos(angle) * orbitRadius;
            double pz = cz + Math.sin(angle) * orbitRadius;
            double py = mid + Math.sin(time * 1.4D + i * 2.0D) * height * 0.28D;
            drawCube(px, py, pz, cubeSize, time * 1.6D + i, color, sw, sh);
            fx.dot3D(px, py, pz, 2.0f * (float) scale, Color.WHITE, 0.7f, sw, sh);
        }
    }

    private void drawCube(double cx, double cy, double cz, double half, double angle,
                          Color color, float sw, float sh) {
        double cos = Math.cos(angle), sin = Math.sin(angle);
        double[][] corners = new double[8][3];
        for (int c = 0; c < 8; c++) {
            double lx = ((c & 1) != 0 ? half : -half);
            double ly = ((c & 2) != 0 ? half : -half);
            double lz = ((c & 4) != 0 ? half : -half);
            double rx = lx * cos - lz * sin;
            double rz = lx * sin + lz * cos;
            corners[c][0] = cx + rx;
            corners[c][1] = cy + ly;
            corners[c][2] = cz + rz;
        }
        for (int c = 0; c < 8; c++) {
            for (int axis = 0; axis < 3; axis++) {
                if ((c >> axis & 1) != 0)
                    continue;
                int other = c | (1 << axis);
                fx.line3D(corners[c][0], corners[c][1], corners[c][2],
                        corners[other][0], corners[other][1], corners[other][2],
                        1.6f, color, 0.9f, sw, sh);
            }
        }
    }

    private void renderPentagram(double cx, double cy, double cz, double scale,
                                 double time, Color color, float sw, float sh) {
        double radius = 1.05D * scale;
        double y = cy + 0.06D;
        double spin = time * 0.55D;
        double[] xs = new double[5];
        double[] zs = new double[5];
        for (int i = 0; i < 5; i++) {
            double angle = spin + i * Math.PI * 2.0D / 5.0D;
            xs[i] = cx + Math.cos(angle) * radius;
            zs[i] = cz + Math.sin(angle) * radius;
        }
        for (int i = 0; i < 5; i++) {
            int j = (i * 2) % 5;
            fx.line3D(xs[i], y, zs[i], xs[j], y, zs[j], 1.8f, color, 0.85f, sw, sh);
        }
        fx.ring3D(cx, y, cz, radius, 0, 0, 0, 0, radius,
                36, 1.2f, color, 0.45f, sw, sh);
        for (int i = 0; i < 5; i++)
            fx.dot3D(xs[i], y, zs[i], 2.8f * (float) scale, color, 0.9f, sw, sh);
    }

    private void renderOrbitRing(double cx, double cy, double cz, double height, double scale,
                                 double time, Color color, float sw, float sh) {
        double radius = 0.92D * scale;
        double mid = cy + height * 0.55D;
        double tilt = 0.9D;
        double spin = time * 0.7D;
        for (int ring = 0; ring < 2; ring++) {
            double angle = spin + ring * Math.PI * 0.5D;
            double ux = Math.cos(angle) * radius;
            double uz = Math.sin(angle) * radius;
            double vx = -Math.sin(angle) * radius * Math.cos(tilt);
            double vy = radius * Math.sin(tilt) * (ring == 0 ? 1.0D : -1.0D);
            double vz = Math.cos(angle) * radius * Math.cos(tilt);
            fx.ring3D(cx, mid, cz, ux, 0, uz, vx, vy, vz,
                    40, 1.5f, color, 0.72f, sw, sh);
            fx.ring3D(cx, mid, cz, ux * 1.05D, 0, uz * 1.05D,
                    vx * 1.05D, vy * 1.05D, vz * 1.05D,
                    40, 4.2f, color, 0.12f, sw, sh);
            double dotAngle = time * 1.8D + ring * 2.0D;
            double px = cx + ux * Math.cos(dotAngle) + vx * Math.sin(dotAngle);
            double py = mid + vy * Math.sin(dotAngle);
            double pz = cz + uz * Math.cos(dotAngle) + vz * Math.sin(dotAngle);
            fx.dot3D(px, py, pz, 3.4f * (float) scale, color, 0.95f, sw, sh);
        }
    }

    @Override
    public void onRenderHud(RenderHudEvent event) {
        if (projected && fx.hasPrimitives())
            Client.nanoVgManager.loadWorldAnchored(fx::draw);
    }
}
