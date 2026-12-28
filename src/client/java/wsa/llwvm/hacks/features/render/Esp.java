package wsa.llwvm.hacks.features.render;

import gg.llwvm.gui.Theme;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;
import org.nvgu.NVGU;
import org.nvgu.util.Border;
import org.nvgu.util.LinearGradientDirection;
import wsa.llwvm.Client;
import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.RenderHudEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.hacks.ModuleManager;
import wsa.llwvm.hacks.features.combat.AntiBot;
import wsa.llwvm.hacks.features.player.OpSec;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.RenderUtil;
import wsa.llwvm.utils.render.Shader2DRenderer;
import wsa.llwvm.utils.render.WsaTheme;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.FloatValue;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** 2D boxes, glass fills and health bars projected on players (1.21.11 ESP port). */
public class Esp extends Module {

    @Setting
    private static final BooleanValue outlines = new BooleanValue("Outlines", false);

    @Setting
    private static final BooleanValue box = new BooleanValue("Box", true);

    @Setting
    private static final BooleanValue blurBox = new BooleanValue("Blur box", false);

    @Setting
    private static final BooleanValue sexyGlass = new BooleanValue("SexyGlass", true);

    @Setting
    private static final BooleanValue boxOutlines = new BooleanValue("Box outlines", true, box::get);

    @Setting
    private static final BooleanValue healthBar = new BooleanValue("Health bar", true);

    @Setting
    private static final FloatValue healthBarScale = new FloatValue(
            "Health bar scale", 0.5f, 0.5f, 2.0f, healthBar::get).step(0.5f);

    @Setting
    private static final BooleanValue healthBarGradient = new BooleanValue(
            "Health bar gradient", false, healthBar::get);

    @Setting
    private static final BooleanValue self = new BooleanValue("Self", false);

    private static final Color BOX_SHADOW = new Color(8, 8, 10, 190);
    private static final Color BAR_SHADOW = new Color(25, 25, 25, 200);
    private static final float MAX_COORD = 1_000_000f;

    private final ArrayList<EspBox> boxes = new ArrayList<>();
    private final ArrayList<EspBox> pool = new ArrayList<>();
    private final Vector4f clip = new Vector4f();
    private final float[] bounds = new float[4];

    public Esp() {
        super("ESP", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Boxes and health bars on players";
    }

    @Override
    public void onEnable() {
    }

    @Override
    public void onDisable() {
        boxes.clear();
    }

    @Override
    public void onWorld(WorldEvent event) {
        boxes.clear();
    }

    private static boolean antiBotFiltered(Player player) {
        return ModuleManager.getModuleState(AntiBot.class) && AntiBot.inBotList(player);
    }

    public static boolean shouldOutline(Entity entity) {
        if (OpSec.isActive() || !(entity instanceof Player player))
            return false;
        Esp module = ModuleManager.getModule(Esp.class);
        if (module == null || !module.tempEnabled || !outlines.get())
            return false;
        if (player == mc.player && !self.get())
            return false;
        return !antiBotFiltered(player);
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        boxes.clear();
        if (OpSec.isActive() || mc.player == null || mc.level == null || !RenderUtil.shouldRenderWorldHudOverlays())
            return;

        float partialTicks = event.partialTicks;
        float screenW = NanoVGManager.getScaledScreenWidth();
        float screenH = NanoVGManager.getScaledScreenHeight();
        boolean renderSelf = self.get() && !mc.options.getCameraType().isFirstPerson();
        int pooled = 0;

        for (Player player : mc.level.players()) {
            if (player == null || !player.isAlive())
                continue;
            if (player instanceof LocalPlayer && !renderSelf)
                continue;
            if (antiBotFiltered(player))
                continue;
            if (!RenderUtil.INSTANCE.isEntityInRenderedWorldFrustum(player, partialTicks))
                continue;

            float health = player.getHealth();
            float maxHealth = Math.max(1f, player.getMaxHealth());
            Vec3 position = RenderUtil.INSTANCE.getLerpedPos(player, partialTicks);
            double halfWidth = player.getBbWidth() / 2.0;
            double height = player.getBbHeight() + (player.isCrouching() ? -0.3 : 0.2);
            double minX = position.x - halfWidth;
            double minY = position.y;
            double minZ = position.z - halfWidth;
            double maxX = position.x + halfWidth;
            double maxY = position.y + height;
            double maxZ = position.z + halfWidth;

            if (!projectBox(minX, minY, minZ, maxX, maxY, maxZ, screenW, screenH))
                continue;
            if (bounds[2] < -4f || bounds[0] > screenW + 4f || bounds[3] < -4f || bounds[1] > screenH + 4f)
                continue;

            EspBox entry;
            if (pooled < pool.size()) {
                entry = pool.get(pooled);
            } else {
                entry = new EspBox();
                pool.add(entry);
            }
            pooled++;
            entry.x1 = bounds[0];
            entry.y1 = bounds[1];
            entry.x2 = bounds[2];
            entry.y2 = bounds[3];
            entry.health = health;
            entry.maxHealth = maxHealth;
            entry.depth = position.distanceToSqr(
                    RenderUtil.INSTANCE.getLerpedPos(mc.player, partialTicks));
            boxes.add(entry);
        }

        if (boxes.size() > 1)
            boxes.sort(Comparator.comparingDouble((EspBox b) -> b.depth).reversed());
    }

    private boolean projectBox(double minX, double minY, double minZ,
                               double maxX, double maxY, double maxZ,
                               float screenW, float screenH) {
        float sx1 = MAX_COORD, sy1 = MAX_COORD, sx2 = -MAX_COORD, sy2 = -MAX_COORD;
        for (int i = 0; i < 8; i++) {
            double wx = (i & 1) == 0 ? minX : maxX;
            double wy = (i & 2) == 0 ? minY : maxY;
            double wz = (i & 4) == 0 ? minZ : maxZ;
            if (!RenderUtil.INSTANCE.renderedWorldToClip(wx, wy, wz, clip))
                return false;
            if (clip.w <= 1e-5f || Float.isNaN(clip.w) || Float.isInfinite(clip.w))
                return false;
            float ndcX = clip.x / clip.w;
            float ndcY = clip.y / clip.w;
            if (Float.isNaN(ndcX) || Float.isNaN(ndcY) || Float.isInfinite(ndcX) || Float.isInfinite(ndcY))
                return false;
            float sx = (ndcX * 0.5f + 0.5f) * screenW;
            float sy = (1f - (ndcY * 0.5f + 0.5f)) * screenH;
            sx = Math.clamp(sx, -screenW, screenW * 2f);
            sy = Math.clamp(sy, -screenH, screenH * 2f);
            sx1 = Math.min(sx1, sx);
            sy1 = Math.min(sy1, sy);
            sx2 = Math.max(sx2, sx);
            sy2 = Math.max(sy2, sy);
        }
        if (sx2 - sx1 < 1f || sy2 - sy1 < 1f)
            return false;
        bounds[0] = sx1;
        bounds[1] = sy1;
        bounds[2] = sx2;
        bounds[3] = sy2;
        return true;
    }

    @Override
    public void onRenderHud(RenderHudEvent event) {
        if (OpSec.isActive() || mc.player == null || mc.level == null || boxes.isEmpty())
            return;
        if (!RenderUtil.shouldRenderWorldHudOverlays())
            return;
        Client.nanoVgManager.loadWorldAnchored(this::renderBoxes);
    }

    private void renderBoxes(NVGU vg) {
        if (boxes.isEmpty())
            return;
        boolean blur = blurBox.get();
        boolean glass = blur && sexyGlass.get();
        boolean effects = blur && WsaTheme.effectsEnabled();

        if (effects) {
            try {
                vg.beginEffectBatch();
                for (EspBox b : boxes) {
                    float w = b.x2 - b.x1;
                    float h = b.y2 - b.y1;
                    if (glass) {
                        vg.liquidGlassRoundedRectangle(b.x1, b.y1, w, h, 0f, 0.4f,
                                Shader2DRenderer.GlassRequest.compact());
                    } else {
                        vg.blurRoundedRectangle(b.x1, b.y1, w, h, 0f, 9f, 0.55f);
                    }
                }
                vg.flushEffectBatch();
            } catch (Exception ignored) {
            }
        }

        boolean drawBox = box.get();
        boolean drawOutlines = drawBox && boxOutlines.get();
        Color accent = Theme.accent();
        Color accentSoft = WsaTheme.withAlpha(accent, 225);
        boolean drawHealth = healthBar.get();
        float barWidth = Math.clamp(healthBarScale.get(), 0.5f, 2f);
        boolean gradient = healthBarGradient.get();

        for (EspBox b : boxes) {
            float x = b.x1;
            float y = b.y1;
            float w = b.x2 - b.x1;
            float h = b.y2 - b.y1;

            if (drawBox) {
                if (drawOutlines) {
                    vg.roundedRectangleBorder(x - 1f, y - 1f, w + 2f, h + 2f, 1.5f, 1.4f,
                            BOX_SHADOW, Border.OUTSIDE);
                }
                vg.roundedRectangleBorder(x, y, w, h, 1f, 1f, accentSoft, Border.INSIDE);
            }

            if (drawHealth) {
                float ratio = Math.clamp(b.health / b.maxHealth, 0f, 1f);
                float scaled = ratio * h;
                float barX = x - 2f - barWidth;
                vg.roundedRectangle(barX - 0.6f, y - 0.6f, barWidth + 1.2f, h + 1.2f, 0f, BAR_SHADOW);
                if (scaled > 0f) {
                    float fillY = y + (h - scaled);
                    if (gradient) {
                        vg.roundedRectangle(barX, fillY, barWidth, scaled, 0f,
                                vg.linearGradient(barX, fillY, barWidth, scaled,
                                        Theme.accentBright(), accent, LinearGradientDirection.TOP_TO_BOTTOM));
                    } else {
                        Color healthColor = mixHealth(ratio);
                        vg.roundedRectangle(barX, fillY, barWidth, scaled, 0f, healthColor);
                    }
                }
            }
        }
    }

    private static Color mixHealth(float ratio) {
        Color danger = Theme.danger();
        Color ok = Theme.ok();
        float t = Math.clamp(ratio, 0f, 1f);
        if (t < 0.5f) {
            return Theme.mix(danger, Theme.accent(), t * 2f);
        }
        return Theme.mix(Theme.accent(), ok, (t - 0.5f) * 2f);
    }

    private static final class EspBox {
        float x1;
        float y1;
        float x2;
        float y2;
        float health;
        float maxHealth;
        double depth;
    }
}
