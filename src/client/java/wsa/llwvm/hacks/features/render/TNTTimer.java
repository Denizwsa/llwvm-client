package wsa.llwvm.hacks.features.render;

import wsa.llwvm.Client;
import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.RenderHudEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.RenderUtil;
import wsa.llwvm.utils.render.WorldFx;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.ColorValue;
import wsa.llwvm.utils.value.FloatValue;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.util.Locale;

/** Fuse countdown labels above primed TNT. */
public class TNTTimer extends Module {
    @Setting
    private final FloatValue range = new FloatValue("Range", 32f, 8f, 64f).step(1f);
    @Setting
    private final FloatValue fontSize = new FloatValue("Font size", 13f, 8f, 22f).step(0.5f);
    @Setting
    private final FloatValue heightOffset = new FloatValue("Height offset", 0.35f, 0f, 2f).step(0.05f);
    @Setting
    private final BooleanValue scaleWithDistance = new BooleanValue("Scale with distance", false);
    @Setting
    private final BooleanValue colorByTime = new BooleanValue("Color by time", true);
    @Setting
    private final BooleanValue showBox = new BooleanValue("Box", true);
    @Setting
    private final ColorValue textColor = new ColorValue("Text color", new Color(255, 255, 255));

    private final WorldFx fx = new WorldFx();
    private boolean projected;

    public TNTTimer() {
        super("TNT Timer", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Fuse countdown above primed TNT";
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

    @Override
    public void onRender3D(Render3DEvent event) {
        fx.reset();
        projected = false;
        if (mc.player == null || mc.level == null)
            return;
        float sw = NanoVGManager.getScaledScreenWidth();
        float sh = NanoVGManager.getScaledScreenHeight();
        float maxRange = range.get();
        for (var entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof PrimedTnt tnt) || tnt.isRemoved())
                continue;
            Vec3 pos = RenderUtil.INSTANCE.getLerpedPos(tnt, event.partialTicks);
            double distance = mc.player.position().distanceTo(pos);
            if (distance > maxRange)
                continue;
            int fuseTicks = Math.max(0, tnt.getFuse());
            float seconds = fuseTicks / 20f;
            float progress = Math.clamp(seconds / 4f, 0f, 1f);
            Color color;
            if (colorByTime.get()) {
                if (seconds <= 1f)
                    color = new Color(255, 70, 70);
                else if (seconds <= 2f)
                    color = new Color(255, 170, 50);
                else
                    color = new Color(255, 240, 190);
            } else {
                color = textColor.get();
            }
            float size = fontSize.get();
            if (scaleWithDistance.get())
                size *= (float) Math.clamp(6.0D / Math.max(1.0D, distance), 0.45D, 1.0D);
            if (showBox.get()) {
                fx.box3D(pos.x - 0.38D, pos.y, pos.z - 0.38D,
                        pos.x + 0.38D, pos.y + 0.98D, pos.z + 0.38D,
                        1.2f, color, 0.35f + progress * 0.3f, sw, sh);
            }
            fx.text3D(pos.x, pos.y + tnt.getBbHeight() + heightOffset.get(), pos.z,
                    String.format(Locale.ROOT, "%.1fs", seconds), size, color, 0.95f, sw, sh);
        }
        projected = fx.hasPrimitives();
    }

    @Override
    public void onRenderHud(RenderHudEvent event) {
        if (projected && fx.hasPrimitives())
            Client.nanoVgManager.loadWorldAnchored(fx::draw);
    }
}
