package wsa.llwvm.hacks.features.render;

import wsa.llwvm.events.features.AttackEvent;
import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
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

/** Combat target marker drawn with the world-space NanoVG renderer. */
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
        return "Clean target markers anchored to your combat target";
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

    private static float pulse(double time, double phase, float min, float max) {
        float wave = 0.5f + 0.5f * (float) Math.sin(time * 2.6D + phase);
        return min + (max - min) * wave;
    }

    /** Fixed ghost markers arranged around the target; only a soft alpha pulse animates. */
    private void renderGhosts(Vec3 base, double height, double scale, double time, int rgb) {
        int count = ghostCount.get();
        double radius = 0.78D * scale;
        double mid = base.y + height * 0.56D;
        for (int i = 0; i < count; i++) {
            double angle = i * Math.PI * 2.0D / count + Math.PI * 0.25D;
            double px = base.x + Math.cos(angle) * radius;
            double pz = base.z + Math.sin(angle) * radius;
            double py = mid + (i % 2 == 0 ? 0.12D : -0.14D) * scale;
            float glowPulse = pulse(time, i * 1.3D, 0.72f, 0.94f);
            float dotSize = (float) (0.56D * scale);
            WorldNanoRenderer.billboard(TARGET_GLOW, px, py, pz, dotSize, dotSize, 0f,
                    argb(rgb, 0.78f * glowPulse), Blend.ADDITIVE);
            WorldNanoRenderer.billboard(CIRCLE, px, py, pz, dotSize * 0.52f, dotSize * 0.52f, 0f,
                    argb(0xFFFFFF, 0.68f * glowPulse), Blend.ADDITIVE);
            WorldNanoRenderer.billboard(GLOW, px, py, pz, dotSize * 1.45f, dotSize * 1.45f, 0f,
                    argb(rgb, 0.22f * glowPulse), Blend.ADDITIVE);
        }
    }

    /** Static bold ring with fixed satellite markers. */
    private void renderGhostRing(Vec3 base, double height, double scale, double time, int rgb) {
        double radius = 0.82D * scale;
        double mid = base.y + height * 0.58D;
        float ringSize = (float) (radius * 2.4D);
        float ringPulse = pulse(time, 0.0D, 0.78f, 0.95f);
        WorldNanoRenderer.billboard(TARGET_GLOW, base.x, mid, base.z, ringSize * 1.25f, ringSize * 1.25f,
                0f, argb(rgb, 0.32f * ringPulse), Blend.ADDITIVE);
        WorldNanoRenderer.billboard(CIRCLE_BOLD, base.x, mid, base.z, ringSize, ringSize,
                0f, argb(rgb, 0.82f * ringPulse), Blend.ADDITIVE);
        int count = ghostCount.get();
        for (int i = 0; i < count; i++) {
            double angle = i * Math.PI * 2.0D / count - Math.PI * 0.5D;
            double px = base.x + Math.cos(angle) * radius;
            double pz = base.z + Math.sin(angle) * radius;
            double py = mid + (i % 2 == 0 ? 0.1D : -0.1D) * scale;
            float dotPulse = pulse(time, i * 0.9D, 0.72f, 0.96f);
            float dotSize = (float) (0.38D * scale);
            WorldNanoRenderer.billboard(TARGET_GLOW, px, py, pz, dotSize, dotSize, 0f,
                    argb(rgb, 0.9f * dotPulse), Blend.ADDITIVE);
            WorldNanoRenderer.billboard(CIRCLE, px, py, pz, dotSize * 0.5f, dotSize * 0.5f, 0f,
                    argb(0xFFFFFF, 0.78f * dotPulse), Blend.ADDITIVE);
        }
    }

    /** Bracketed emblem with no rotation or wobble. */
    private void renderEmblem(Vec3 base, double height, double scale, double time, int rgb) {
        double py = base.y + height * 0.55D;
        float emblemPulse = pulse(time, 0.0D, 0.82f, 0.98f);
        float emblemSize = (float) (0.95D * scale);
        WorldNanoRenderer.billboard(TARGET_GLOW, base.x, py, base.z, emblemSize * 1.5f, emblemSize * 1.5f,
                0f, argb(rgb, 0.24f * emblemPulse), Blend.ADDITIVE);
        WorldNanoRenderer.billboard(BRACKETS, base.x, py, base.z, emblemSize, emblemSize,
                0f, argb(rgb, 0.94f * emblemPulse), Blend.ADDITIVE);
        WorldNanoRenderer.billboard(MARKER, base.x, py, base.z, emblemSize * 0.34f, emblemSize * 0.34f,
                0f, argb(0xFFFFFF, 0.8f * emblemPulse), Blend.ADDITIVE);
    }

    /** Static halo above the head with fixed sparkle accents. */
    private void renderHalo(Vec3 base, double height, double scale, double time, int rgb) {
        double radius = 0.72D * scale;
        double baseY = base.y + height + 0.36D * scale;
        float haloPulse = pulse(time, 0.4D, 0.78f, 0.96f);
        float haloSize = (float) (radius * 2.6D);
        WorldNanoRenderer.billboard(TARGET_GLOW, base.x, baseY, base.z, haloSize, haloSize * 0.55f,
                0f, argb(rgb, 0.38f * haloPulse), Blend.ADDITIVE);
        WorldNanoRenderer.billboard(RHOMB, base.x, baseY, base.z, haloSize * 0.85f, haloSize * 0.42f,
                0f, argb(rgb, 0.88f * haloPulse), Blend.ADDITIVE);
        double[] angles = {-1.15D, 0.0D, 1.15D};
        for (int i = 0; i < angles.length; i++) {
            double angle = angles[i];
            double px = base.x + Math.sin(angle) * radius;
            double pz = base.z + Math.cos(angle) * radius * 0.32D;
            double py = baseY + 0.12D * scale + Math.cos(angle) * 0.08D * scale;
            float dotPulse = pulse(time, i * 1.1D, 0.72f, 0.96f);
            float dotSize = (float) (0.28D * scale);
            WorldNanoRenderer.billboard(SPARKLE, px, py, pz, dotSize, dotSize,
                    0f, argb(rgb, 0.92f * dotPulse), Blend.ADDITIVE);
        }
    }

    /** Three fixed wire cubes around the target. */
    private void renderCubes(Vec3 base, double height, double scale, double time, int rgb) {
        double orbitRadius = 0.95D * scale;
        double cubeSize = 0.14D * scale;
        double mid = base.y + height * 0.58D;
        double[] vertical = {0.28D, -0.02D, -0.3D};
        for (int i = 0; i < 3; i++) {
            double angle = i * Math.PI * 2.0D / 3.0D + Math.PI * 0.16D;
            double px = base.x + Math.cos(angle) * orbitRadius;
            double pz = base.z + Math.sin(angle) * orbitRadius;
            double py = mid + vertical[i] * height;
            float cubePulse = pulse(time, i * 1.2D, 0.75f, 0.96f);
            drawCube(px, py, pz, cubeSize, i * 0.55D + 0.35D, rgb, cubePulse);
            WorldNanoRenderer.billboard(GLOW, px, py, pz,
                    (float) (0.32D * scale), (float) (0.32D * scale), 0f,
                    argb(0xFFFFFF, 0.62f * cubePulse), Blend.ADDITIVE);
        }
    }

    private void drawCube(double cx, double cy, double cz, double half, double angle, int rgb, float opacity) {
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
        int lineColor = argb(rgb, 0.88f * opacity);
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

    /** Static pentagram on the ground with fixed vertex sparkles. */
    private void renderPentagram(Vec3 base, double scale, double time, int rgb) {
        double radius = 1.05D * scale;
        double y = base.y + 0.065D;
        float pentagramPulse = pulse(time, 0.0D, 0.76f, 0.95f);
        float diameter = (float) (radius * 2.5D);
        WorldNanoRenderer.ground(PENTAGRAM1, base.x, y, base.z, diameter, diameter,
                0f, argb(rgb, 0.82f * pentagramPulse), Blend.ADDITIVE, true);
        WorldNanoRenderer.ground(PENTAGRAM2, base.x, y + 0.004D, base.z, diameter * 1.08f, diameter * 1.08f,
                0f, argb(rgb, 0.5f * pentagramPulse), Blend.ADDITIVE, true);
        for (int i = 0; i < 5; i++) {
            double angle = i * Math.PI * 2.0D / 5.0D - Math.PI * 0.5D;
            double px = base.x + Math.cos(angle) * radius;
            double pz = base.z + Math.sin(angle) * radius;
            float dotPulse = pulse(time, i * 0.8D, 0.72f, 0.95f);
            float dotSize = (float) (0.26D * scale);
            WorldNanoRenderer.billboard(SPARKLE, px, y + 0.06D, pz, dotSize, dotSize,
                    0f, argb(rgb, 0.88f * dotPulse), Blend.ADDITIVE, true);
        }
    }

    /** Static concentric rings with fixed sparkles. */
    private void renderOrbitRing(Vec3 base, double height, double scale, double time, int rgb) {
        double radius = 0.92D * scale;
        double mid = base.y + height * 0.55D;
        float ringPulse = pulse(time, 0.0D, 0.76f, 0.95f);
        float ringSize = (float) (radius * 2.4D);
        WorldNanoRenderer.billboard(TARGET_GLOW, base.x, mid, base.z, ringSize * 1.3f, ringSize * 1.3f,
                0f, argb(rgb, 0.2f * ringPulse), Blend.ADDITIVE);
        WorldNanoRenderer.billboard(CIRCLE_BOLD, base.x, mid, base.z, ringSize, ringSize,
                0f, argb(rgb, 0.72f * ringPulse), Blend.ADDITIVE);
        WorldNanoRenderer.billboard(TARGET3, base.x, mid, base.z, ringSize * 0.9f, ringSize * 0.9f,
                0f, argb(rgb, 0.32f * ringPulse), Blend.ADDITIVE);
        double[] angles = {0.0D, Math.PI * 0.5D, Math.PI, Math.PI * 1.5D};
        for (int i = 0; i < angles.length; i++) {
            double angle = angles[i];
            double px = base.x + Math.cos(angle) * radius;
            double pz = base.z + Math.sin(angle) * radius;
            double py = mid + (i % 2 == 0 ? 0.18D : -0.18D) * scale;
            float dotPulse = pulse(time, i * 0.9D, 0.72f, 0.95f);
            float dotSize = (float) (0.3D * scale);
            WorldNanoRenderer.billboard(SPARKLE, px, py, pz, dotSize, dotSize,
                    0f, argb(rgb, 0.9f * dotPulse), Blend.ADDITIVE);
        }
    }

    private static int argb(int rgb, float alpha) {
        int a = Math.clamp((int) (alpha * 255f), 0, 255);
        return (a << 24) | (rgb & 0xFFFFFF);
    }
}
