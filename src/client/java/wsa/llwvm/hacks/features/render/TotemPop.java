package wsa.llwvm.hacks.features.render;

import wsa.llwvm.Client;
import wsa.llwvm.events.features.ReceivedPacketEvent;
import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.RenderHudEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.WorldFx;
import wsa.llwvm.utils.value.ColorValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.ListValue;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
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

    private static final long LIFETIME_NANOS = 1_050_000_000L;
    private static final int PARTICLE_COUNT = 28;
    private static final int MAX_EFFECTS = 8;

    private final List<TotemFx> effects = new ArrayList<>();
    private final WorldFx fx = new WorldFx();
    private final Random random = new Random();
    private boolean projected;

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
        fx.reset();
        projected = false;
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
            return WorldFx.rainbow(effect.startNanos * 1.0E-9D + index * 0.08D, 0.7f, 1.0f, 1f);
        if (colorMode.get().equals("Custom"))
            return customColor.get();
        if (index % 4 == 0)
            return new Color(150, 255, 200);
        if (index % 4 == 1)
            return new Color(255, 240, 160);
        return new Color(255, 196, 65);
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        fx.reset();
        projected = false;
        if (mc.player == null || mc.level == null) {
            effects.clear();
            return;
        }
        long now = System.nanoTime();
        float sw = NanoVGManager.getScaledScreenWidth();
        float sh = NanoVGManager.getScaledScreenHeight();
        Iterator<TotemFx> iterator = effects.iterator();
        while (iterator.hasNext()) {
            TotemFx effect = iterator.next();
            float progress = (now - effect.startNanos) / (float) LIFETIME_NANOS;
            if (progress >= 1f || progress < 0f) {
                iterator.remove();
                continue;
            }
            double scale = size.get();
            float fade = 1f - progress;
            float eased = 1f - (1f - progress) * (1f - progress);
            Vec3 center = effect.position;
            Color base = effectColor(effect, 0);
            double groundRadius = (0.35D + eased * 1.7D) * scale;
            fx.ring3D(center.x, center.y + 0.05D, center.z,
                    groundRadius, 0, 0,
                    0, 0, groundRadius,
                    36, 1.2f + fade * 2.8f, base, fade * 0.9f, sw, sh);
            fx.ring3D(center.x, center.y + 0.06D, center.z,
                    groundRadius * 1.07D, 0, 0,
                    0, 0, groundRadius * 1.07D,
                    36, 4.8f, base, fade * 0.14f, sw, sh);
            double midY = center.y + effect.height * 0.55D;
            for (int i = 0; i < PARTICLE_COUNT; i++) {
                double vx = effect.vx[i], vy = effect.vy[i], vz = effect.vz[i];
                double t = progress * 0.9D;
                double px = center.x + vx * t * scale;
                double py = midY + vy * t * scale - 1.1D * t * t * scale;
                double pz = center.z + vz * t * scale;
                Color color = effectColor(effect, i);
                float alpha = fade * (0.65f + 0.35f * (float) Math.sin(effect.seed + i));
                if (progress > 0.55f)
                    alpha *= (1f - (progress - 0.55f) / 0.45f) * 0.9f + 0.1f;
                if (py < center.y)
                    py = center.y + 0.02D;
                fx.dot3D(px, py, pz, (2.2f + fade * 2.2f) * (float) scale, color, alpha, sw, sh);
            }
            // Vertical highlight at the popping entity.
            double beamHeight = (0.4D + eased * 1.2D) * effect.height;
            fx.line3D(center.x, center.y + effect.height * 0.5D, center.z,
                    center.x, center.y + effect.height * 0.5D + beamHeight, center.z,
                    2.0f * (float) scale, base, fade * 0.4f, sw, sh);
        }
        projected = fx.hasPrimitives();
    }

    @Override
    public void onRenderHud(RenderHudEvent event) {
        if (projected && fx.hasPrimitives())
            Client.nanoVgManager.loadWorldAnchored(fx::draw);
    }

    private static final class TotemFx {
        private final Vec3 position;
        private final double height;
        private final long startNanos = System.nanoTime();
        private final double seed;
        private final double[] vx = new double[PARTICLE_COUNT];
        private final double[] vy = new double[PARTICLE_COUNT];
        private final double[] vz = new double[PARTICLE_COUNT];

        private TotemFx(Vec3 position, double height, Random random) {
            this.position = position;
            this.height = height;
            this.seed = random.nextDouble() * 6.28D;
            for (int i = 0; i < PARTICLE_COUNT; i++) {
                double angle = (i + random.nextDouble() * 0.8D) * Math.PI * 2.0D / PARTICLE_COUNT;
                double speed = 0.55D + random.nextDouble() * 0.75D;
                vx[i] = Math.cos(angle) * speed;
                vz[i] = Math.sin(angle) * speed;
                vy[i] = 0.25D + random.nextDouble() * 1.25D;
            }
        }
    }
}
