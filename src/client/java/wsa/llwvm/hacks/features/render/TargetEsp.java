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

    private static final double FADE_OUT_SECONDS = 0.55D;
    private static final double FADE_IN_SECONDS = 0.18D;

    private final double[] cubeCorners = new double[24];

    private Entity attackedTarget;
    private long attackedAtNanos;
    private Vec3 fadeBase;
    private double fadeHeight;
    private double fadeScale = 1.0D;
    private int fadeRgb;
    private float fadeAlpha;
    private float effectAlpha = 1.0F;
    private long lastRenderNanos;

    public TargetEsp() {
        super("Target ESP", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Animated target markers anchored to your combat target";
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
        fadeBase = null;
        fadeHeight = 0.0D;
        fadeScale = 1.0D;
        fadeRgb = 0;
        fadeAlpha = 0.0F;
        effectAlpha = 1.0F;
        lastRenderNanos = 0L;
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
        if (!WorldNanoRenderer.ready())
            return;
        long now = System.nanoTime();
        double delta = lastRenderNanos == 0L ? 0.0D
                : Math.clamp((now - lastRenderNanos) * 1.0E-9D, 0.0D, 0.1D);
        lastRenderNanos = now;
        double seconds = now * 1.0E-9D;
        Entity target = resolveTarget();
        Vec3 base;
        double height;
        double scale;
        int rgb;
        if (target != null) {
            base = RenderUtil.INSTANCE.getLerpedPos(target, event.partialTicks);
            height = Math.max(0.6D, target.getBbHeight());
            scale = size.get();
            rgb = targetColor(target, seconds).getRGB() & 0xFFFFFF;
            fadeBase = base;
            fadeHeight = height;
            fadeScale = scale;
            fadeRgb = rgb;
            fadeAlpha = (float) Math.min(1.0D, fadeAlpha + delta / FADE_IN_SECONDS);
        } else if (fadeBase != null && fadeAlpha > 0.0F) {
            base = fadeBase;
            height = fadeHeight;
            scale = fadeScale;
            rgb = fadeRgb;
            fadeAlpha = (float) Math.max(0.0D, fadeAlpha - delta / FADE_OUT_SECONDS);
            if (fadeAlpha <= 0.0F) {
                clear();
                return;
            }
        } else {
            fadeAlpha = 0.0F;
            return;
        }
        effectAlpha = fadeAlpha;
        double time = seconds * speed.get();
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

    /** Orbiting ghost trails around a ring that bobs from feet to head. */
    private void renderGhosts(Vec3 base, double height, double scale, double time, int rgb) {
        int count = ghostCount.get();
        double radius = 0.78D * scale;
        double mid = base.y + height * 0.56D;
        double ringY = base.y + height * (0.5D - 0.42D * Math.cos(time * 1.9D));
        float ringSize = (float) (radius * 2.5D);
        float ringPulse = pulse(time, 0.0D, 0.6f, 0.9f);
        WorldNanoRenderer.billboard(TARGET_GLOW, base.x, ringY, base.z,
                ringSize * 1.2f, ringSize * 0.75f, 0f,
                argb(rgb, 0.26f * ringPulse), Blend.ADDITIVE);
        WorldNanoRenderer.ground(CIRCLE_BOLD, base.x, ringY, base.z,
                ringSize, ringSize, 0f, argb(rgb, 0.62f * ringPulse), Blend.ADDITIVE, true);
        double spin = time * 1.85D;
        for (int i = 0; i < count; i++) {
            double phase = i * Math.PI * 2.0D / count + Math.PI * 0.25D;
            for (int trail = 4; trail >= 0; trail--) {
                double angle = spin + phase - trail * 0.24D;
                double px = base.x + Math.cos(angle) * radius;
                double pz = base.z + Math.sin(angle) * radius;
                double py = mid + Math.sin(angle * 2.0D + i * 0.7D) * 0.16D * scale;
                if (trail == 0) {
                    float glowPulse = pulse(time, i * 1.3D, 0.78f, 0.96f);
                    float dotSize = (float) (0.54D * scale);
                    WorldNanoRenderer.billboard(TARGET_GLOW, px, py, pz, dotSize, dotSize, 0f,
                            argb(rgb, 0.82f * glowPulse), Blend.ADDITIVE);
                    WorldNanoRenderer.billboard(CIRCLE, px, py, pz, dotSize * 0.52f, dotSize * 0.52f, 0f,
                            argb(0xFFFFFF, 0.72f * glowPulse), Blend.ADDITIVE);
                    WorldNanoRenderer.billboard(GLOW, px, py, pz, dotSize * 1.45f, dotSize * 1.45f, 0f,
                            argb(rgb, 0.22f * glowPulse), Blend.ADDITIVE);
                } else {
                    float fade = 1.0f - trail / 5.0f;
                    float trailSize = (float) (0.3D * fade * scale);
                    int trailColor = mixRgb(rgb, fade > 0.5f ? 0.45f : 0.15f);
                    WorldNanoRenderer.billboard(GLOW, px, py, pz,
                            trailSize * 1.2f, trailSize * 1.2f, 0f,
                            argb(trailColor, 0.48f * fade), Blend.ADDITIVE);
                    WorldNanoRenderer.billboard(CIRCLE, px, py, pz,
                            trailSize * 0.55f, trailSize * 0.55f, 0f,
                            argb(0xFFFFFF, 0.3f * fade), Blend.ADDITIVE);
                }
            }
        }
    }

    /** Rotating ghost ring with orbiting trails and a vertical bob. */
    private void renderGhostRing(Vec3 base, double height, double scale, double time, int rgb) {
        double radius = 0.82D * scale;
        double ringPhase = time * 2.1D;
        double lift = 0.5D - 0.5D * Math.cos(ringPhase);
        double ringY = base.y + height * (0.08D + 0.88D * lift);
        float ringSize = (float) (radius * 2.45D);
        float ringPulse = pulse(time, 0.0D, 0.72f, 0.95f);
        WorldNanoRenderer.billboard(TARGET_GLOW, base.x, ringY, base.z,
                ringSize * 1.18f, ringSize * 0.8f, 0f,
                argb(rgb, 0.28f * ringPulse), Blend.ADDITIVE);
        WorldNanoRenderer.ground(CIRCLE_BOLD, base.x, ringY, base.z,
                ringSize, ringSize, 0f, argb(rgb, 0.78f * ringPulse), Blend.ADDITIVE, true);
        WorldNanoRenderer.ground(TARGET3, base.x, ringY + 0.005D, base.z,
                ringSize * 0.72f, ringSize * 0.72f, (float) time, argb(rgb, 0.36f * ringPulse),
                Blend.ADDITIVE, true);
        int count = ghostCount.get();
        double spin = -time * 2.35D;
        for (int i = 0; i < count; i++) {
            double phase = i * Math.PI * 2.0D / count - Math.PI * 0.5D;
            for (int trail = 5; trail >= 0; trail--) {
                double angle = spin + phase - trail * 0.18D;
                double px = base.x + Math.cos(angle) * radius;
                double pz = base.z + Math.sin(angle) * radius;
                double py = ringY + Math.sin(angle * 2.0D + time * 1.4D) * 0.06D * scale + 0.06D * scale;
                float fade = 1.0f - trail / 6.0f;
                if (trail == 0) {
                    float dotPulse = pulse(time, i * 0.9D, 0.78f, 0.98f);
                    float dotSize = (float) (0.4D * scale);
                    WorldNanoRenderer.billboard(TARGET_GLOW, px, py, pz, dotSize, dotSize, 0f,
                            argb(rgb, 0.92f * dotPulse), Blend.ADDITIVE);
                    WorldNanoRenderer.billboard(SPARKLE, px, py, pz, dotSize * 0.66f, dotSize * 0.66f,
                            (float) Math.toDegrees(-time * 1.4D), argb(0xFFFFFF, 0.84f * dotPulse), Blend.ADDITIVE);
                } else {
                    float size = (float) (0.24D * fade * scale);
                    int trailColor = mixRgb(rgb, 0.35f * fade);
                    WorldNanoRenderer.billboard(GLOW, px, py, pz, size * 1.3f, size * 1.3f, 0f,
                            argb(trailColor, 0.55f * fade), Blend.ADDITIVE);
                    WorldNanoRenderer.billboard(CIRCLE, px, py, pz, size * 0.55f, size * 0.55f, 0f,
                            argb(0xFFFFFF, 0.32f * fade), Blend.ADDITIVE);
                }
            }
        }
    }

    /** Spinning emblem with a breathing scale and gentle hover. */
    private void renderEmblem(Vec3 base, double height, double scale, double time, int rgb) {
        double bob = Math.sin(time * 1.8D) * 0.045D * scale;
        double py = base.y + height * 0.55D + bob;
        float breath = 1.0f + 0.05f * (float) Math.sin(time * 2.6D);
        float emblemPulse = pulse(time, 0.0D, 0.82f, 0.98f);
        float emblemSize = (float) (0.95D * scale) * breath;
        float spin = (float) Math.toDegrees(time * 1.15D);
        WorldNanoRenderer.billboard(TARGET_GLOW, base.x, py, base.z, emblemSize * 1.5f, emblemSize * 1.5f,
                spin * 0.35f, argb(rgb, 0.26f * emblemPulse), Blend.ADDITIVE);
        WorldNanoRenderer.billboard(BRACKETS, base.x, py, base.z, emblemSize, emblemSize,
                spin, argb(rgb, 0.94f * emblemPulse), Blend.ADDITIVE);
        WorldNanoRenderer.billboard(RHOMB, base.x, py, base.z, emblemSize * 0.62f, emblemSize * 0.62f,
                -spin * 1.4f, argb(rgb, 0.32f * emblemPulse), Blend.ADDITIVE);
        WorldNanoRenderer.billboard(MARKER, base.x, py, base.z, emblemSize * 0.34f, emblemSize * 0.34f,
                -spin, argb(0xFFFFFF, 0.82f * emblemPulse), Blend.ADDITIVE);
    }

    /** Halo ring that smoothly rises and falls along the target with orbiting sparkles. */
    private void renderHalo(Vec3 base, double height, double scale, double time, int rgb) {
        double radius = 0.72D * scale;
        double cycle = 0.5D - 0.5D * Math.cos(time * 1.9D);
        double ringY = base.y + 0.08D * scale + (height + 0.2D * scale) * cycle;
        float breath = 1.0f + 0.04f * (float) Math.sin(time * 3.0D);
        float ringSize = (float) (radius * 2.6D * breath);
        float haloPulse = pulse(time, 0.4D, 0.78f, 0.96f);
        WorldNanoRenderer.billboard(TARGET_GLOW, base.x, ringY, base.z, ringSize, ringSize * 0.55f,
                0f, argb(rgb, 0.36f * haloPulse), Blend.ADDITIVE);
        WorldNanoRenderer.ground(RHOMB, base.x, ringY, base.z, ringSize * 0.88f, ringSize * 0.88f,
                (float) time * 1.3f, argb(rgb, 0.9f * haloPulse), Blend.ADDITIVE, true);
        WorldNanoRenderer.ground(CIRCLE_BOLD, base.x, ringY + 0.004D, base.z, ringSize * 0.74f, ringSize * 0.74f,
                0f, argb(0xFFFFFF, 0.34f * haloPulse), Blend.ADDITIVE, true);
        for (int i = 0; i < 5; i++) {
            double angle = i * Math.PI * 2.0D / 5.0D + time * 1.8D;
            double px = base.x + Math.cos(angle) * radius;
            double pz = base.z + Math.sin(angle) * radius;
            float dotPulse = pulse(time, i * 1.1D, 0.72f, 0.96f);
            float dotSize = (float) (0.28D * scale);
            WorldNanoRenderer.billboard(SPARKLE, px, ringY + 0.06D * scale, pz,
                    dotSize, dotSize, (float) Math.toDegrees(time * 1.1D),
                    argb(rgb, 0.94f * dotPulse), Blend.ADDITIVE);
            WorldNanoRenderer.billboard(GLOW, px, ringY + 0.06D * scale, pz,
                    dotSize * 1.4f, dotSize * 1.4f, 0f,
                    argb(rgb, 0.24f * dotPulse), Blend.ADDITIVE);
        }
    }

    /** Ring of tumbling wire cubes orbiting the target at staggered heights. */
    private void renderCubes(Vec3 base, double height, double scale, double time, int rgb) {
        int count = 10;
        double orbitRadius = 0.96D * scale;
        double cubeSize = 0.095D * scale;
        double spin = time * 1.15D;
        for (int i = 0; i < count; i++) {
            double phase = i * Math.PI * 2.0D / count;
            double angle = spin + phase;
            double px = base.x + Math.cos(angle) * orbitRadius;
            double pz = base.z + Math.sin(angle) * orbitRadius;
            double lift = Math.abs(Math.sin(phase));
            double py = base.y + height * (0.12D + 0.74D * lift)
                    + Math.sin(time * 1.6D + i * 0.9D) * 0.03D * scale;
            float cubePulse = pulse(time, i * 1.2D, 0.75f, 0.96f);
            drawCube(px, py, pz, cubeSize, time * 1.5D + i * 0.55D, rgb, cubePulse);
            float glowSize = (float) (0.3D * scale);
            WorldNanoRenderer.billboard(GLOW, px, py, pz, glowSize, glowSize, 0f,
                    argb(mixRgb(rgb, 0.35f), 0.6f * cubePulse), Blend.ADDITIVE);
            WorldNanoRenderer.billboard(SPARKLE, px, py, pz, glowSize * 0.5f, glowSize * 0.5f,
                    (float) Math.toDegrees(-time * 1.2D), argb(0xFFFFFF, 0.5f * cubePulse), Blend.ADDITIVE);
        }
    }

    private void drawCube(double cx, double cy, double cz, double half, double angle, int rgb, float opacity) {
        double yawCos = Math.cos(angle), yawSin = Math.sin(angle);
        double pitchCos = Math.cos(angle * 0.7D), pitchSin = Math.sin(angle * 0.7D);
        for (int c = 0; c < 8; c++) {
            double lx = ((c & 1) != 0 ? half : -half);
            double ly = ((c & 2) != 0 ? half : -half);
            double lz = ((c & 4) != 0 ? half : -half);
            double rx = lx * yawCos - lz * yawSin;
            double rz = lx * yawSin + lz * yawCos;
            double ry = ly * pitchCos - rz * pitchSin;
            double rz2 = ly * pitchSin + rz * pitchCos;
            cubeCorners[c * 3] = cx + rx;
            cubeCorners[c * 3 + 1] = cy + ry;
            cubeCorners[c * 3 + 2] = cz + rz2;
        }
        int lineColor = argb(rgb, 0.88f * opacity);
        int glowColor = argb(mixRgb(rgb, 0.55f), 0.38f * opacity);
        float edge = (float) (half * 0.42D);
        for (int c = 0; c < 8; c++) {
            for (int axis = 0; axis < 3; axis++) {
                if ((c >> axis & 1) != 0)
                    continue;
                int other = c | (1 << axis);
                int a = c * 3, b = other * 3;
                WorldNanoRenderer.beam(GLOW, cubeCorners[a], cubeCorners[a + 1], cubeCorners[a + 2],
                        cubeCorners[b], cubeCorners[b + 1], cubeCorners[b + 2],
                        edge * 2.2f, glowColor, Blend.ADDITIVE, false);
                WorldNanoRenderer.beam(GLOW, cubeCorners[a], cubeCorners[a + 1], cubeCorners[a + 2],
                        cubeCorners[b], cubeCorners[b + 1], cubeCorners[b + 2],
                        edge, lineColor, Blend.ADDITIVE, false);
            }
        }
    }

    /** Counter-rotating pentagram circles with a soft breathing scale. */
    private void renderPentagram(Vec3 base, double scale, double time, int rgb) {
        double radius = 1.05D * scale;
        double y = base.y + 0.065D;
        float breath = 1.0f + 0.05f * (float) Math.sin(time * 2.1D);
        double diameter = radius * 2.5D * breath;
        float rotation = (float) time * 1.15f;
        float pentagramPulse = pulse(time, 0.0D, 0.78f, 0.96f);
        float d = (float) diameter;
        WorldNanoRenderer.ground(PENTAGRAM1, base.x, y - 0.002D, base.z, d * 1.16f, d * 1.16f,
                rotation, argb(rgb, 0.24f * pentagramPulse), Blend.ADDITIVE, true);
        WorldNanoRenderer.ground(PENTAGRAM1, base.x, y, base.z, d, d,
                rotation, argb(rgb, 0.86f * pentagramPulse), Blend.ADDITIVE, true);
        WorldNanoRenderer.ground(PENTAGRAM2, base.x, y + 0.004D, base.z, d * 1.08f, d * 1.08f,
                -rotation, argb(rgb, 0.58f * pentagramPulse), Blend.ADDITIVE, true);
        double sparkleRadius = radius * breath;
        for (int i = 0; i < 5; i++) {
            double angle = i * Math.PI * 2.0D / 5.0D - Math.PI * 0.5D + rotation;
            double px = base.x + Math.cos(angle) * sparkleRadius;
            double pz = base.z + Math.sin(angle) * sparkleRadius;
            float dotPulse = pulse(time, i * 0.8D, 0.72f, 0.95f);
            float dotSize = (float) (0.28D * scale);
            WorldNanoRenderer.billboard(SPARKLE, px, y + 0.06D, pz, dotSize, dotSize,
                    (float) Math.toDegrees(rotation * 1.6D), argb(rgb, 0.9f * dotPulse), Blend.ADDITIVE, true);
            WorldNanoRenderer.billboard(GLOW, px, y + 0.06D, pz, dotSize * 1.3f, dotSize * 1.3f, 0f,
                    argb(rgb, 0.22f * dotPulse), Blend.ADDITIVE, true);
        }
    }

    /** Tilted glowing orbit ring that bobs over the target with a travelling highlight and embers. */
    private void renderOrbitRing(Vec3 base, double height, double scale, double time, int rgb) {
        double radius = 0.85D * scale;
        double ringPhase = time * 1.8D;
        double ringY = base.y + height * (0.52D - 0.46D * Math.cos(ringPhase));
        double tilt = 0.26D * scale;
        double wavePhase = time * 1.35D;
        double highlightPhase = time * 2.6D;
        WorldNanoRenderer.billboard(TARGET_GLOW, base.x, ringY, base.z,
                (float) (radius * 3.1D), (float) (radius * 1.7D), 0f,
                argb(rgb, 0.18f), Blend.ADDITIVE);
        int segments = 36;
        for (int i = 0; i < segments; i++) {
            double a0 = i * Math.PI * 2.0D / segments;
            double a1 = (i + 1) * Math.PI * 2.0D / segments;
            double x0 = base.x + Math.cos(a0) * radius;
            double z0 = base.z + Math.sin(a0) * radius;
            double x1 = base.x + Math.cos(a1) * radius;
            double z1 = base.z + Math.sin(a1) * radius;
            double y0 = ringY + tilt * Math.sin(a0 + wavePhase);
            double y1 = ringY + tilt * Math.sin(a1 + wavePhase);
            double mid = (a0 + a1) * 0.5D;
            float highlight = (float) (0.5D + 0.5D * Math.cos(mid - highlightPhase));
            float alpha = 0.34f + 0.56f * highlight * highlight;
            int segmentColor = mixRgb(rgb, highlight * 0.65f);
            WorldNanoRenderer.beam(GLOW, x0, y0, z0, x1, y1, z1,
                    (float) (0.16D * scale * (0.6D + 0.5D * highlight)),
                    argb(segmentColor, 0.18f * alpha), Blend.ADDITIVE, false);
            WorldNanoRenderer.beam(GLOW, x0, y0, z0, x1, y1, z1,
                    (float) (0.07D * scale * (0.7D + 0.5D * highlight)),
                    argb(segmentColor, alpha), Blend.ADDITIVE, false);
        }
        double hx = base.x + Math.cos(highlightPhase) * radius;
        double hz = base.z + Math.sin(highlightPhase) * radius;
        double hy = ringY + tilt * Math.sin(highlightPhase + wavePhase);
        float hSize = (float) (0.42D * scale);
        WorldNanoRenderer.billboard(TARGET_GLOW, hx, hy, hz, hSize, hSize, 0f,
                argb(0xFFFFFF, 0.72f), Blend.ADDITIVE);
        WorldNanoRenderer.billboard(SPARKLE, hx, hy, hz, hSize * 0.6f, hSize * 0.6f,
                (float) Math.toDegrees(time * 1.5D), argb(0xFFFFFF, 0.85f), Blend.ADDITIVE);
        for (int i = 0; i < 12; i++) {
            double life = (time * 0.55D + i * 0.37D) % 1.0D;
            double angle = i * 2.399963D + time * 0.65D;
            double r = radius * (1.02D + 0.18D * Math.sin(time * 0.8D + i));
            double px = base.x + Math.cos(angle) * r;
            double pz = base.z + Math.sin(angle) * r;
            double py = ringY + tilt * Math.sin(angle + wavePhase)
                    + height * 0.18D * Math.sin(life * Math.PI) - life * height * 0.12D;
            float fade = (float) Math.sin(life * Math.PI);
            float emberSize = (float) (0.2D * scale * (0.6D + 0.4D * fade));
            WorldNanoRenderer.billboard(GLOW, px, py, pz, emberSize, emberSize, 0f,
                    argb(mixRgb(rgb, 0.4f * fade), 0.58f * fade), Blend.ADDITIVE);
        }
    }

    private static int mixRgb(int rgb, float amount) {
        float t = Math.clamp(amount, 0f, 1f);
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        r = Math.clamp((int) (r + (255 - r) * t), 0, 255);
        g = Math.clamp((int) (g + (255 - g) * t), 0, 255);
        b = Math.clamp((int) (b + (255 - b) * t), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    private int argb(int rgb, float alpha) {
        int a = Math.clamp((int) (alpha * effectAlpha * 255f), 0, 255);
        return (a << 24) | (rgb & 0xFFFFFF);
    }
}
