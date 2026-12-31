package wsa.llwvm.hacks.features.render;

import wsa.llwvm.events.features.AttackEvent;
import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.hacks.features.combat.Backtrack;
import wsa.llwvm.hacks.features.combat.KillAura;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;

/** Combat target marker drawn with the world-space shader renderer. */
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

    private static final Identifier TARGET_GLOW = WorldNanoRenderer.texture("visuals/targetesps/glow.png");
    private static final Identifier BRACKETS = WorldNanoRenderer.texture("visuals/targetesps/brackets.png");
    private static final Identifier RHOMB = WorldNanoRenderer.texture("visuals/targetesps/rhomb.png");
    private static final Identifier TARGET3 = WorldNanoRenderer.texture("visuals/targetesps/targetesp3.png");
    private static final Identifier PENTAGRAM1 = WorldNanoRenderer.texture("visuals/pentagram_circle1.png");
    private static final Identifier PENTAGRAM2 = WorldNanoRenderer.texture("visuals/pentagram_circle2.png");
    private static final Identifier CIRCLE_BOLD = WorldNanoRenderer.texture("visuals/jumpcircle/circle_bold.png");
    private static final Identifier MARKER = WorldNanoRenderer.texture("visuals/marker.png");
    private static final Identifier GLOW = WorldNanoRenderer.texture("particles/glow.png");
    private static final Identifier CIRCLE = WorldNanoRenderer.texture("particles/circle.png");
    private static final Identifier SPARKLE = WorldNanoRenderer.texture("particles/sparkle.png");

    private Entity attackedTarget;
    private long attackedAtNanos;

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
        if (mc.player == null || mc.level == null)
            return;
        Entity target = resolveTarget();
        if (target == null)
            return;
        if (!WorldNanoRenderer.ready())
            return;
        double seconds = System.nanoTime() * 1.0E-9D;
        double time = seconds * speed.get();
        double scale = size.get();
        Vec3 base = RenderUtil.INSTANCE.getLerpedPos(target, event.partialTicks);
        Backtrack backtrack = ModuleManager.getModule(Backtrack.class);
        if (backtrack != null && backtrack.isTracking(target)) {
            Vec3 tracked = backtrack.getTrackedPosition(target);
            if (tracked != null)
                base = tracked;
        }
        double height = Math.max(0.6D, target.getBbHeight());
        Color color = targetColor(target, seconds);
        int rgb = color.getRGB() & 0xFFFFFF;
        switch (mode.get()) {
            case "Ghost Ring" -> renderGhostRing(base, height, scale, time, rgb);
            case "Emblem" -> renderEmblem(base, height, scale, time, rgb);
            case "Halo" -> renderHalo(base, height, scale, time, rgb);
            case "Cubes" -> renderCubes(base, height, scale, time, rgb);
            case "Pentagram" -> renderPentagram(base, scale, time, rgb);
            case "Orbit Ring" -> renderOrbitRing(base, height, scale, time, rgb);
            default -> renderGhosts(base, height, scale, time, rgb);
        }
    }

    private void renderGhosts(Vec3 base, double height, double scale, double time, int rgb) {
        int count = ghostCount.get();
        double radius = 0.78D * scale;
        double mid = base.y + height * 0.55D;
        for (int i = 0; i < count; i++) {
            double baseAngle = time * 1.35D + i * Math.PI * 2.0D / count;
            double bob = Math.sin(time * 1.9D + i * 1.7D) * height * 0.32D;
            for (int trail = 5; trail >= 0; trail--) {
                double angle = baseAngle - trail * 0.11D;
                double px = base.x + Math.cos(angle) * radius;
                double pz = base.z + Math.sin(angle) * radius;
                double py = mid + bob - trail * 0.035D;
                float alpha = trail == 0 ? 0.95f : (0.44f - trail * 0.065f);
                float dotSize = (float) ((trail == 0 ? 0.55D : 0.42D - trail * 0.045D) * scale);
                WorldNanoRenderer.billboard(trail == 0 ? TARGET_GLOW : GLOW,
                        px, py, pz, dotSize, dotSize, (float) (trail * 25D),
                        argb(rgb, alpha), Blend.ADDITIVE);
                if (trail == 0) {
                    WorldNanoRenderer.billboard(CIRCLE, px, py, pz,
                            dotSize * 0.55f, dotSize * 0.55f, 0f,
                            argb(0xFFFFFF, 0.8f), Blend.ADDITIVE);
                }
            }
        }
    }

    private void renderGhostRing(Vec3 base, double height, double scale, double time, int rgb) {
        double radius = 0.82D * scale;
        double mid = base.y + height * 0.58D;
        float ringSize = (float) (radius * 2.4D);
        WorldNanoRenderer.billboard(TARGET_GLOW, base.x, mid, base.z, ringSize * 1.25f, ringSize * 1.25f,
                0f, argb(rgb, 0.35f), Blend.ADDITIVE);
        WorldNanoRenderer.billboard(CIRCLE_BOLD, base.x, mid, base.z, ringSize, ringSize,
                (float) Math.toDegrees(time * 0.9D), argb(rgb, 0.85f), Blend.ADDITIVE);
        int count = ghostCount.get();
        for (int i = 0; i < count; i++) {
            double angle = time * 1.5D + i * Math.PI * 2.0D / count;
            double bob = Math.sin(time * 2.3D + i) * 0.12D * scale;
            double px = base.x + Math.cos(angle) * radius;
            double pz = base.z + Math.sin(angle) * radius;
            float dotSize = (float) (0.38D * scale);
            WorldNanoRenderer.billboard(TARGET_GLOW, px, mid + bob, pz, dotSize, dotSize, 0f,
                    argb(rgb, 0.95f), Blend.ADDITIVE);
            WorldNanoRenderer.billboard(CIRCLE, px, mid + bob, pz, dotSize * 0.5f, dotSize * 0.5f, 0f,
                    argb(0xFFFFFF, 0.85f), Blend.ADDITIVE);
        }
    }

    private void renderEmblem(Vec3 base, double height, double scale, double time, int rgb) {
        double py = base.y + height * 0.55D;
        float pulse = 0.86f + 0.14f * (float) Math.sin(time * 4.0D);
        float emblemSize = (float) (0.95D * scale);
        WorldNanoRenderer.billboard(TARGET_GLOW, base.x, py, base.z, emblemSize * 1.5f, emblemSize * 1.5f,
                0f, argb(rgb, 0.25f * pulse), Blend.ADDITIVE);
        WorldNanoRenderer.billboard(BRACKETS, base.x, py, base.z, emblemSize, emblemSize,
                (float) Math.toDegrees(Math.sin(time * 0.8D) * 0.12D), argb(rgb, 0.95f * pulse), Blend.ADDITIVE);
        WorldNanoRenderer.billboard(MARKER, base.x, py, base.z, emblemSize * 0.35f, emblemSize * 0.35f,
                (float) Math.toDegrees(time * 1.2D), argb(0xFFFFFF, 0.85f * pulse), Blend.ADDITIVE);
    }

    private void renderHalo(Vec3 base, double height, double scale, double time, int rgb) {
        double radius = 0.72D * scale;
        double baseY = base.y + height + 0.36D * scale;
        float haloSize = (float) (radius * 2.6D);
        WorldNanoRenderer.billboard(TARGET_GLOW, base.x, baseY, base.z, haloSize, haloSize * 0.55f,
                (float) Math.toDegrees(time * 0.4D), argb(rgb, 0.4f), Blend.ADDITIVE);
        WorldNanoRenderer.billboard(RHOMB, base.x, baseY, base.z, haloSize * 0.85f, haloSize * 0.42f,
                (float) Math.toDegrees(time * 0.8D), argb(rgb, 0.9f), Blend.ADDITIVE);
        for (int i = 0; i < 3; i++) {
            double angle = time * 2.1D + i * Math.PI * 2.0D / 3.0D;
            double px = base.x + Math.cos(angle) * radius;
            double pz = base.z + Math.sin(angle) * radius;
            double py = baseY + Math.sin(angle) * 0.16D * scale;
            float dotSize = (float) (0.28D * scale);
            WorldNanoRenderer.billboard(SPARKLE, px, py, pz, dotSize, dotSize,
                    (float) Math.toDegrees(time * 1.8D + i), argb(rgb, 0.95f), Blend.ADDITIVE);
        }
    }

    private void renderCubes(Vec3 base, double height, double scale, double time, int rgb) {
        double orbitRadius = 0.95D * scale;
        double cubeSize = 0.14D * scale;
        double mid = base.y + height * 0.58D;
        for (int i = 0; i < 3; i++) {
            double angle = time * 1.1D + i * Math.PI * 2.0D / 3.0D;
            double px = base.x + Math.cos(angle) * orbitRadius;
            double pz = base.z + Math.sin(angle) * orbitRadius;
            double py = mid + Math.sin(time * 1.4D + i * 2.0D) * height * 0.28D;
            drawCube(px, py, pz, cubeSize, time * 1.6D + i, rgb);
            WorldNanoRenderer.billboard(GLOW, px, py, pz,
                    (float) (0.32D * scale), (float) (0.32D * scale), 0f,
                    argb(0xFFFFFF, 0.7f), Blend.ADDITIVE);
        }
    }

    private void drawCube(double cx, double cy, double cz, double half, double angle, int rgb) {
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
        int lineColor = argb(rgb, 0.9f);
        for (int c = 0; c < 8; c++) {
            for (int axis = 0; axis < 3; axis++) {
                if ((c >> axis & 1) != 0)
                    continue;
                int other = c | (1 << axis);
                WorldNanoRenderer.beam(GLOW, corners[c][0], corners[c][1], corners[c][2],
                        corners[other][0], corners[other][1], corners[other][2],
                        0.04f, lineColor, Blend.ADDITIVE, false);
            }
        }
    }

    private void renderPentagram(Vec3 base, double scale, double time, int rgb) {
        double radius = 1.05D * scale;
        double y = base.y + 0.065D;
        float diameter = (float) (radius * 2.5D);
        WorldNanoRenderer.ground(PENTAGRAM1, base.x, y, base.z, diameter, diameter,
                (float) (time * 0.55D), argb(rgb, 0.85f), Blend.ADDITIVE, true);
        WorldNanoRenderer.ground(PENTAGRAM2, base.x, y + 0.004D, base.z, diameter * 1.08f, diameter * 1.08f,
                (float) (-time * 0.4D), argb(rgb, 0.55f), Blend.ADDITIVE, true);
        for (int i = 0; i < 5; i++) {
            double angle = time * 0.55D + i * Math.PI * 2.0D / 5.0D;
            double px = base.x + Math.cos(angle) * radius;
            double pz = base.z + Math.sin(angle) * radius;
            float dotSize = (float) (0.26D * scale);
            WorldNanoRenderer.billboard(SPARKLE, px, y + 0.06D, pz, dotSize, dotSize,
                    (float) Math.toDegrees(time + i), argb(rgb, 0.9f), Blend.ADDITIVE, true);
        }
    }

    private void renderOrbitRing(Vec3 base, double height, double scale, double time, int rgb) {
        double radius = 0.92D * scale;
        double mid = base.y + height * 0.55D;
        float ringSize = (float) (radius * 2.4D);
        WorldNanoRenderer.billboard(TARGET_GLOW, base.x, mid, base.z, ringSize * 1.3f, ringSize * 1.3f,
                0f, argb(rgb, 0.22f), Blend.ADDITIVE);
        WorldNanoRenderer.billboard(CIRCLE_BOLD, base.x, mid, base.z, ringSize, ringSize,
                (float) Math.toDegrees(time * 0.7D), argb(rgb, 0.75f), Blend.ADDITIVE);
        WorldNanoRenderer.billboard(TARGET3, base.x, mid, base.z, ringSize * 0.9f, ringSize * 0.9f,
                (float) Math.toDegrees(-time * 0.5D), argb(rgb, 0.35f), Blend.ADDITIVE);
        for (int ring = 0; ring < 2; ring++) {
            double angle = time * 1.8D + ring * 2.0D;
            double dir = ring == 0 ? 1.0D : -1.0D;
            double px = base.x + Math.cos(angle) * radius;
            double pz = base.z + Math.sin(angle) * radius;
            double py = mid + dir * radius * 0.5D * Math.sin(angle * 0.5D);
            float dotSize = (float) (0.3D * scale);
            WorldNanoRenderer.billboard(SPARKLE, px, py, pz, dotSize, dotSize,
                    (float) Math.toDegrees(time * 2.0D), argb(rgb, 0.95f), Blend.ADDITIVE);
        }
    }

    private static int argb(int rgb, float alpha) {
        int a = Math.clamp((int) (alpha * 255f), 0, 255);
        return (a << 24) | (rgb & 0xFFFFFF);
    }
}
