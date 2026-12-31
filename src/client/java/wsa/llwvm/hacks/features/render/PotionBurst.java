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
import wsa.llwvm.utils.render.RenderColors;
import wsa.llwvm.utils.render.RenderUtil;
import wsa.llwvm.utils.render.WorldFx;
import wsa.llwvm.utils.value.ColorValue;
import wsa.llwvm.utils.value.FloatValue;
import wsa.llwvm.utils.value.IntValue;
import wsa.llwvm.utils.value.ListValue;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Ring and particle burst when a potion effect is applied. */
public class PotionBurst extends Module {
    @Setting
    private final ListValue colorMode = new ListValue("Color",
            new String[]{"Theme", "Effect", "Rainbow", "Custom"}, "Effect");
    @Setting
    private final ColorValue customColor = new ColorValue("Custom color", new Color(160, 120, 255));
    @Setting
    private final FloatValue size = new FloatValue("Size", 1f, 0.4f, 2f).step(0.05f);
    @Setting
    private final FloatValue duration = new FloatValue("Duration", 0.8f, 0.3f, 2f).step(0.05f);
    @Setting
    private final IntValue ringCount = new IntValue("Rings", 2, 1, 4);

    private static final int MAX_BURSTS = 8;
    private final List<Burst> bursts = new ArrayList<>();
    private final WorldFx fx = new WorldFx();
    private boolean projected;
    private long lastBurstMillis;

    public PotionBurst() {
        super("Potion Burst", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Ring burst when a potion effect is applied";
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
        bursts.clear();
        fx.reset();
        projected = false;
        lastBurstMillis = 0L;
    }

    @Override
    public void onReceivedPacket(ReceivedPacketEvent event) {
        if (event == null || !(event.packet instanceof ClientboundUpdateMobEffectPacket packet))
            return;
        if (mc.player == null || mc.level == null || packet.getEntityId() != mc.player.getId())
            return;
        if (mc.isSameThread())
            spawn(packet);
        else
            mc.execute(() -> spawn(packet));
    }

    private void spawn(ClientboundUpdateMobEffectPacket packet) {
        if (!tempEnabled || mc.player == null || mc.level == null)
            return;
        long now = System.currentTimeMillis();
        if (now - lastBurstMillis < 250L)
            return;
        lastBurstMillis = now;
        Color color;
        switch (colorMode.get()) {
            case "Effect" -> {
                int hash = Math.floorMod(packet.getEffect().hashCode(), 360);
                color = Color.getHSBColor(hash / 360f, 0.62f, 1f);
            }
            case "Rainbow" -> color = WorldFx.rainbow(now * 0.001D, 0.7f, 1f, 1f);
            case "Custom" -> color = customColor.get();
            default -> color = RenderColors.LINE;
        }
        if (bursts.size() >= MAX_BURSTS)
            bursts.remove(0);
        bursts.add(new Burst(mc.player.position(), mc.player.getBbHeight(), new Color(color.getRed(), color.getGreen(), color.getBlue()),
                System.nanoTime()));
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        fx.reset();
        projected = false;
        if (mc.player == null || mc.level == null) {
            bursts.clear();
            return;
        }
        long now = System.nanoTime();
        long lifetime = (long) (duration.get() * 1.0E9F);
        float sw = NanoVGManager.getScaledScreenWidth();
        float sh = NanoVGManager.getScaledScreenHeight();
        Iterator<Burst> iterator = bursts.iterator();
        while (iterator.hasNext()) {
            Burst burst = iterator.next();
            float progress = (now - burst.startNanos) / (float) Math.max(1L, lifetime);
            if (progress >= 1f || progress < 0f) {
                iterator.remove();
                continue;
            }
            float fade = 1f - progress;
            float ease = 1f - fade * fade;
            double scale = size.get();
            Vec3 center = burst.position;
            int rings = ringCount.get();
            for (int ring = 0; ring < rings; ring++) {
                float delay = ring * 0.1f;
                float p = Math.clamp((progress - delay) / (1f - delay), 0f, 1f);
                if (p <= 0f)
                    continue;
                float e = 1f - (1f - p) * (1f - p);
                float alpha = (1f - p) * (1f - p);
                double radius = (0.4D + e * 1.6D) * scale * (1.0D - ring * 0.13D);
                for (double y = 0.05D; y <= burst.height + 0.1D; y += Math.max(0.35D, burst.height / 3.0D)) {
                    fx.ring3D(center.x, center.y + y, center.z,
                            radius, 0, 0,
                            0, 0, radius,
                            32, 1.1f + alpha * 2.8f, burst.color, alpha * 0.82f, sw, sh);
                }
            }
            if (progress < 0.7f) {
                float p = progress / 0.7f;
                float alpha = 1f - p;
                for (int i = 0; i < 12; i++) {
                    double angle = i * Math.PI * 2.0D / 12.0D + progress * 1.6D;
                    double radius = (0.35D + ease * 1.4D) * scale;
                    double px = center.x + Math.cos(angle) * radius;
                    double pz = center.z + Math.sin(angle) * radius;
                    double py = center.y + burst.height * (0.2D + 0.6D * (0.5D + 0.5D * Math.sin(progress * Math.PI + i)));
                    fx.dot3D(px, py, pz, (2.4f + alpha * 2.0f) * (float) scale, burst.color, alpha, sw, sh);
                }
            }
        }
        projected = fx.hasPrimitives();
    }

    @Override
    public void onRenderHud(RenderHudEvent event) {
        if (projected && fx.hasPrimitives())
            Client.nanoVgManager.loadWorldAnchored(fx::draw);
    }

    private record Burst(Vec3 position, double height, Color color, long startNanos) {
    }
}
