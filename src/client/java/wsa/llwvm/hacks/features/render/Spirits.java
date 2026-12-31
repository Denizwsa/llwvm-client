package wsa.llwvm.hacks.features.render;

import wsa.llwvm.Client;
import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.RenderHudEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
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
import net.minecraft.world.phys.Vec3;

import java.awt.Color;

/** Orbiting glowing spirit trails around the player. */
public class Spirits extends Module {
    @Setting
    private final IntValue count = new IntValue("Count", 8, 3, 16);
    @Setting
    private final ListValue palette = new ListValue("Palette",
            new String[]{"Theme", "Rainbow", "Flame", "Phantom", "Abyss", "Custom"}, "Theme");
    @Setting
    private final ColorValue color1 = new ColorValue("Color 1", new Color(150, 200, 255));
    @Setting
    private final ColorValue color2 = new ColorValue("Color 2", new Color(190, 120, 255));
    @Setting
    private final ColorValue hitColor = new ColorValue("Hit color", new Color(255, 90, 120));
    @Setting
    private final FloatValue size = new FloatValue("Size", 1f, 0.4f, 2f).step(0.05f);
    @Setting
    private final FloatValue speed = new FloatValue("Speed", 1f, 0.3f, 3f).step(0.05f);
    @Setting
    private final FloatValue radius = new FloatValue("Radius", 1.15f, 0.6f, 2.5f).step(0.05f);
    @Setting
    private final FloatValue trailLength = new FloatValue("Trail length", 0.55f, 0f, 1.5f).step(0.05f);
    @Setting
    private final FloatValue trailWidth = new FloatValue("Trail width", 1f, 0.2f, 2f).step(0.05f);
    @Setting
    private final FloatValue brightness = new FloatValue("Brightness", 1f, 0.2f, 2f).step(0.05f);
    @Setting
    private final BooleanValue sparks = new BooleanValue("Sparks", true);

    private final WorldFx fx = new WorldFx();
    private boolean projected;

    public Spirits() {
        super("Spirits", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Orbiting spirit trails around the player";
    }

    @Override
    public void onEnable() {
        clear();
    }

    @Override
    public void onDisable() {
        clear();
    }

    private void clear() {
        fx.reset();
        projected = false;
    }

    private Color baseColor(int index, double time) {
        return switch (palette.get()) {
            case "Rainbow" -> WorldFx.rainbow(time * 0.35D + index * 0.05D, 0.75f, 1f, 1f);
            case "Flame" -> WorldFx.mix(new Color(255, 86, 30), new Color(255, 220, 90),
                    (float) (Math.sin(time * 2.1D + index) * 0.5D + 0.5D));
            case "Phantom" -> WorldFx.mix(new Color(110, 220, 255), new Color(180, 120, 255),
                    (float) (Math.sin(time * 1.7D + index * 0.7D) * 0.5D + 0.5D));
            case "Abyss" -> WorldFx.mix(new Color(40, 80, 220), new Color(150, 40, 200),
                    (float) (Math.sin(time * 1.4D + index) * 0.5D + 0.5D));
            case "Custom" -> WorldFx.mix(color1.get(), color2.get(),
                    (float) (Math.sin(time * 1.8D + index) * 0.5D + 0.5D));
            default -> WorldFx.mix(RenderColors.LINE, new Color(255, 255, 255),
                    (float) (Math.sin(time * 1.8D + index) * 0.35D + 0.35D));
        };
    }

    private Color brighten(Color color, float amount) {
        return new Color(
                Math.clamp((int) (color.getRed() * amount), 0, 255),
                Math.clamp((int) (color.getGreen() * amount), 0, 255),
                Math.clamp((int) (color.getBlue() * amount), 0, 255));
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        fx.reset();
        projected = false;
        if (mc.player == null || mc.level == null)
            return;
        float sw = NanoVGManager.getScaledScreenWidth();
        float sh = NanoVGManager.getScaledScreenHeight();
        double seconds = System.nanoTime() * 1.0E-9D;
        double time = seconds * speed.get();
        double scale = size.get();
        Vec3 center = RenderUtil.INSTANCE.getLerpedPos(mc.player, event.partialTicks);
        double midY = center.y + mc.player.getBbHeight() * 0.62D;
        double orbitRadius = radius.get() * scale;
        int spiritCount = count.get();
        int trailSteps = Math.max(2, Math.round(trailLength.get() * 14f));
        boolean hurt = mc.player.hurtTime > 0;

        for (int i = 0; i < spiritCount; i++) {
            double phase = time * 1.55D + i * Math.PI * 2.0D / spiritCount;
            Color color = baseColor(i, time);
            if (hurt)
                color = WorldFx.mix(color, hitColor.get(), 0.65f);
            color = brighten(color, brightness.get());
            double prevX = 0, prevY = 0, prevZ = 0;
            boolean hasPrev = false;
            for (int step = trailSteps; step >= 0; step--) {
                double angle = phase - step * 0.075D;
                double r = orbitRadius * (0.86D + 0.14D * Math.sin(time * 0.9D + i * 0.6D));
                double px = center.x + Math.cos(angle) * r;
                double pz = center.z + Math.sin(angle) * r;
                double py = midY + Math.sin(time * 2.2D + i * 1.7D + step * 0.12D) * 0.26D * scale;
                float fade = 1f - step / (float) (trailSteps + 1);
                if (hasPrev) {
                    float alpha = fade * 0.72f;
                    fx.line3D(prevX, prevY, prevZ, px, py, pz,
                            trailWidth.get() * (0.5f + fade * 1.4f), color, alpha, sw, sh);
                    fx.line3D(prevX, prevY, prevZ, px, py, pz,
                            trailWidth.get() * (1.6f + fade * 2.8f), color, alpha * 0.18f, sw, sh);
                }
                if (step == 0) {
                    fx.dot3D(px, py, pz, 4.2f * (float) scale, color, 0.95f, sw, sh);
                    fx.dot3D(px, py, pz, 1.8f * (float) scale, Color.WHITE, 0.85f, sw, sh);
                    if (sparks.get()) {
                        for (int s = 0; s < 3; s++) {
                            double sa = time * 2.7D + i * 1.3D + s * Math.PI * 2.0D / 3.0D;
                            double sr = 0.24D * scale;
                            fx.dot3D(px + Math.cos(sa) * sr, py + Math.sin(sa * 1.4D) * sr * 0.7D,
                                    pz + Math.sin(sa) * sr, 1.8f * (float) scale, color, 0.8f, sw, sh);
                        }
                    }
                }
                prevX = px;
                prevY = py;
                prevZ = pz;
                hasPrev = true;
            }
        }
        projected = fx.hasPrimitives();
    }

    @Override
    public void onRenderHud(RenderHudEvent event) {
        if (projected && fx.hasPrimitives())
            Client.nanoVgManager.loadWorldAnchored(fx::draw);
    }
}
