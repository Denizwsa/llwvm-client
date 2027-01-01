package wsa.llwvm.hacks.features.render;

import wsa.llwvm.events.features.ReceivedPacketEvent;
import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.render.WorldNanoRenderer;
import wsa.llwvm.utils.render.WorldNanoRenderer.Blend;
import wsa.llwvm.utils.value.ColorValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.ListValue;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

public class TotemPop extends Module {
    @Setting
    private final ListValue colorMode = new ListValue("Color", new String[]{"Gold", "Rainbow", "Custom"}, "Gold");
    @Setting
    private final ColorValue customColor = new ColorValue("Custom color",
            new Color(255, 210, 80), () -> colorMode.get().equals("Custom"));
    @Setting
    private final FloatValue size = new FloatValue("Size", 1.0f, 0.5f, 2.0f).step(0.05f);

    private static final Identifier[] PARTICLE_TEXTURES = {
            WorldNanoRenderer.texture("particles/star.png"),
            WorldNanoRenderer.texture("particles/glow.png"),
            WorldNanoRenderer.texture("particles/heart.png"),
            WorldNanoRenderer.texture("particles/snowflake.png"),
            WorldNanoRenderer.texture("particles/circle.png")
    };
    private static final Identifier CIRCLE_TEXTURE = WorldNanoRenderer.texture("particles/circle.png");
    private static final Identifier GLOW_TEXTURE = WorldNanoRenderer.texture("particles/glow.png");
    private static final Identifier SPARKLE_TEXTURE = WorldNanoRenderer.texture("particles/sparkle.png");

    private static final long LIFETIME_NANOS = 1_150_000_000L;
    private static final int PARTICLE_COUNT = 34;
    private static final int MAX_EFFECTS = 8;

    private final List<TotemFx> effects = new ArrayList<>();
    private final Random random = new Random();
    private long lastFrameNanos = System.nanoTime();

    public TotemPop() {
        super("Totem Pop", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Particle burst when a totem pops";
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
        effects.clear();
    }

    @Override
    public void onReceivedPacket(ReceivedPacketEvent event) {
        if (event == null || !(event.packet instanceof ClientboundEntityEventPacket packet))
            return;
        if (packet.getEventId() != EntityEvent.PROTECTED_FROM_DEATH)
            return;
        if (mc.isSameThread())
            spawn(packet);
        else
            mc.execute(() -> spawn(packet));
    }

    private void spawn(ClientboundEntityEventPacket packet) {
        if (mc.level == null || !tempEnabled)
            return;
        Entity entity = packet.getEntity(mc.level);
        if (entity == null)
            return;
        if (effects.size() >= MAX_EFFECTS)
            effects.remove(0);
        effects.add(new TotemFx(entity.position(), Math.max(0.6D, entity.getBbHeight()), random));
    }

    private Color effectColor(TotemFx effect, int index) {
        if (colorMode.get().equals("Rainbow"))
            return rainbow(effect.startNanos * 1.0E-9D + index * 0.08D);
        if (colorMode.get().equals("Custom"))
            return customColor.get();
        if (index % 4 == 0)
            return new Color(150, 255, 200);
        if (index % 4 == 1)
            return new Color(255, 240, 160);
        return new Color(255, 196, 65);
    }

    private static Color rainbow(double seconds) {
        Color base = new Color(Color.HSBtoRGB((float) ((seconds * 0.16D) % 1.0D), 0.7f, 1.0f));
        return new Color(base.getRed(), base.getGreen(), base.getBlue());
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (mc.player == null || mc.level == null) {
            effects.clear();
            return;
        }
        if (!WorldNanoRenderer.ready())
            return;
        long now = System.nanoTime();
        float delta = Math.min((now - lastFrameNanos) / 1.0E9f, 0.05f);
        lastFrameNanos = now;
        float scale = size.get();
        Iterator<TotemFx> iterator = effects.iterator();
        while (iterator.hasNext()) {
            TotemFx effect = iterator.next();
            float progress = (now - effect.startNanos) / (float) LIFETIME_NANOS;
            if (progress >= 1f || progress < 0f) {
                iterator.remove();
                continue;
            }
            float fade = 1f - progress;
            float eased = 1f - (1f - progress) * (1f - progress);
            Vec3 center = effect.position;
            Color base = effectColor(effect, 0);
            int baseRgb = base.getRGB() & 0xFFFFFF;
            double groundRadius = (0.4D + eased * 1.9D) * scale;

            WorldNanoRenderer.ground(CIRCLE_TEXTURE, center.x, center.y + 0.05D, center.z,
                    (float) (groundRadius * 2.4D), (float) (groundRadius * 2.4D), progress * 1.4f,
                    argb(baseRgb, fade * fade * 0.95f), Blend.ADDITIVE);
            WorldNanoRenderer.ground(GLOW_TEXTURE, center.x, center.y + 0.06D, center.z,
                    (float) (groundRadius * 3.6D), (float) (groundRadius * 3.6D), -progress * 0.6f,
                    argb(baseRgb, fade * 0.35f), Blend.ADDITIVE);
            if (progress > 0.10f) {
                float ringP = (progress - 0.10f) / 0.90f;
                float ringEase = 1f - (1f - ringP) * (1f - ringP);
                float ringFade = (1f - ringP) * (1f - ringP);
                float ringSize = (float) ((0.5D + ringEase * 3.1D) * scale);
                WorldNanoRenderer.ground(CIRCLE_TEXTURE, center.x, center.y + 0.045D, center.z,
                        ringSize, ringSize, -ringP * 2.6f,
                        argb(0xFFFFFF, ringFade * 0.55f), Blend.ADDITIVE);
            }
            float flash = (float) Math.exp(-progress * 8f);
            WorldNanoRenderer.billboard(GLOW_TEXTURE, center.x, center.y + effect.height * 0.58D, center.z,
                    1.35f * scale * (0.65f + eased * 0.9f), 1.35f * scale * (0.65f + eased * 0.9f), 0f,
                    argb(baseRgb, fade * 0.55f), Blend.ADDITIVE);
            WorldNanoRenderer.billboard(GLOW_TEXTURE, center.x, center.y + effect.height * 0.58D, center.z,
                    0.8f * scale * (0.5f + eased * 0.7f), 0.8f * scale * (0.5f + eased * 0.7f), 0f,
                    argb(0xFFFFFF, flash * 0.55f), Blend.ADDITIVE);

            double midY = center.y + effect.height * 0.55D;
            float drag = (float) Math.pow(0.94, delta * 60f);
            for (int i = 0; i < PARTICLE_COUNT; i++) {
                effect.vx[i] *= drag;
                effect.vy[i] = effect.vy[i] * drag - 0.0012D * delta * 60D;
                effect.vz[i] *= drag;
                double px = center.x + effect.vx[i] * progress * 2.4D * scale;
                double py = midY + effect.vy[i] * progress * 2.4D * scale - 1.05D * progress * progress * scale;
                double pz = center.z + effect.vz[i] * progress * 2.4D * scale;
                if (py < center.y + 0.02D)
                    py = center.y + 0.02D;
                int index = effect.textureIndex[i];
                Color color = effectColor(effect, i);
                int rgb = color.getRGB() & 0xFFFFFF;
                float alpha = fade * (0.65f + 0.35f * (float) Math.sin(effect.seed + i));
                if (progress > 0.55f)
                    alpha *= (1f - (progress - 0.55f) / 0.45f) * 0.9f + 0.1f;
                float particleSize = (0.32f + fade * 0.22f) * scale * effect.particleScale[i];
                WorldNanoRenderer.billboard(PARTICLE_TEXTURES[index], px, py, pz,
                        particleSize, particleSize, (progress * 180f + i * 23f) * effect.spin[i],
                        argb(rgb, Math.clamp(alpha, 0f, 1f)),
                        index == 1 ? Blend.GLOW : Blend.ADDITIVE);
            }

            double beamHeight = (0.45D + eased * 1.35D) * effect.height;
            int beamColor = argb(baseRgb, fade * 0.3f);
            WorldNanoRenderer.billboard(GLOW_TEXTURE, center.x, center.y + effect.height * 0.5D + beamHeight * 0.5D, center.z,
                    0.4f * scale, (float) (beamHeight * 2.2D), 0f, beamColor, Blend.ADDITIVE);
            WorldNanoRenderer.billboard(GLOW_TEXTURE, center.x, center.y + effect.height * 0.5D + beamHeight * 0.5D, center.z,
                    0.16f * scale, (float) (beamHeight * 2.0D), 0f, argb(0xFFFFFF, fade * 0.38f), Blend.ADDITIVE);

            for (int i = 0; i < 6; i++) {
                double angle = i * Math.PI * 2.0 / 6.0 + effect.seed;
                double radius = (0.25D + progress * 1.5D) * scale;
                double px = center.x + Math.cos(angle) * radius;
                double pz = center.z + Math.sin(angle) * radius;
                double py = center.y + 0.1D + Math.sin(progress * Math.PI) * 0.8D;
                float sparkSize = Math.max(0.01f, 0.22f * scale * fade);
                WorldNanoRenderer.billboard(SPARKLE_TEXTURE, px, py, pz,
                        sparkSize, sparkSize, progress * 200f + i * 60f,
                        argb(baseRgb, fade * 0.9f), Blend.ADDITIVE);
            }
        }
    }

    private static int argb(int rgb, float alpha) {
        int a = Math.clamp((int) (alpha * 255f), 0, 255);
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    private static final class TotemFx {
        private final Vec3 position;
        private final double height;
        private final long startNanos = System.nanoTime();
        private final double seed;
        private final double[] vx = new double[PARTICLE_COUNT];
        private final double[] vy = new double[PARTICLE_COUNT];
        private final double[] vz = new double[PARTICLE_COUNT];
        private final int[] textureIndex = new int[PARTICLE_COUNT];
        private final float[] particleScale = new float[PARTICLE_COUNT];
        private final float[] spin = new float[PARTICLE_COUNT];

        private TotemFx(Vec3 position, double height, Random random) {
            this.position = position;
            this.height = height;
            this.seed = random.nextDouble() * 6.28D;
            for (int i = 0; i < PARTICLE_COUNT; i++) {
                double angle = (i + random.nextDouble() * 0.8D) * Math.PI * 2.0D / PARTICLE_COUNT;
                double speed = 0.55D + random.nextDouble() * 0.95D;
                vx[i] = Math.cos(angle) * speed;
                vz[i] = Math.sin(angle) * speed;
                vy[i] = 0.3D + random.nextDouble() * 1.5D;
                textureIndex[i] = i < PARTICLE_TEXTURES.length ? i : random.nextInt(PARTICLE_TEXTURES.length);
                particleScale[i] = 0.7f + random.nextFloat() * 0.7f;
                spin[i] = (random.nextBoolean() ? 1f : -1f) * (0.5f + random.nextFloat());
            }
        }
    }
}
