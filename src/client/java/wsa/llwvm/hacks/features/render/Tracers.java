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
import wsa.llwvm.utils.value.ListValue;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.util.Locale;

/** Entity tracer lines with optional offscreen arrows. */
public class Tracers extends Module {
    @Setting
    private final BooleanValue players = new BooleanValue("Players", true);
    @Setting
    private final BooleanValue mobs = new BooleanValue("Mobs", true);
    @Setting
    private final ListValue startPoint = new ListValue("Start point",
            new String[]{"Crosshair", "Screen center", "Feet"}, "Screen center");
    @Setting
    private final ListValue targetPoint = new ListValue("Target point",
            new String[]{"Feet", "Center", "Head"}, "Center");
    @Setting
    private final BooleanValue onlyNotVisible = new BooleanValue("Only offscreen", false);
    @Setting
    private final BooleanValue onlyNetherite = new BooleanValue("Only netherite", false);
    @Setting
    private final BooleanValue offscreenArrows = new BooleanValue("Offscreen arrows", true);
    @Setting
    private final FloatValue lineWidth = new FloatValue("Line width", 1.5f, 0.5f, 5f).step(0.1f);
    @Setting
    private final FloatValue maxDistance = new FloatValue("Max distance", 150f, 20f, 300f).step(5f);
    @Setting
    private final FloatValue arrowRadius = new FloatValue("Arrow radius", 120f, 50f, 250f).step(5f);
    @Setting
    private final FloatValue arrowSize = new FloatValue("Arrow size", 12f, 6f, 24f).step(1f);
    @Setting
    private final ListValue colorMode = new ListValue("Color mode",
            new String[]{"Theme", "Entity type", "Rainbow", "Custom"}, "Theme");
    @Setting
    private final FloatValue rainbowSpeed = new FloatValue("Rainbow speed", 1f, 0.1f, 4f).step(0.1f);
    @Setting
    private final ColorValue playersColor = new ColorValue("Players color", new Color(255, 80, 120));
    @Setting
    private final ColorValue mobsColor = new ColorValue("Mobs color", new Color(110, 220, 150));
    @Setting
    private final ColorValue customColor = new ColorValue("Custom color", new Color(120, 190, 255));
    @Setting
    private final BooleanValue showDistance = new BooleanValue("Show distance", true);
    @Setting
    private final BooleanValue showNames = new BooleanValue("Show names", false);

    private final WorldFx fx = new WorldFx();
    private boolean projected;

    public Tracers() {
        super("Tracers", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Entity tracer lines and offscreen arrows";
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

    private Color colorFor(Entity entity, double seconds) {
        return switch (colorMode.get()) {
            case "Entity type" -> entity instanceof Player ? playersColor.get() : mobsColor.get();
            case "Rainbow" -> WorldFx.rainbow(seconds * rainbowSpeed.get(), 0.75f, 1f, 1f);
            case "Custom" -> customColor.get();
            default -> RenderColors.LINE;
        };
    }

    private boolean wearsNetherite(LivingEntity entity) {
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (!stack.isEmpty() && stack.getHoverName().getString().toLowerCase(Locale.ROOT).contains("netherite"))
                return true;
        }
        return false;
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        fx.reset();
        projected = false;
        if (mc.player == null || mc.level == null)
            return;
        float sw = NanoVGManager.getScaledScreenWidth();
        float sh = NanoVGManager.getScaledScreenHeight();
        float cx = sw * 0.5f, cy = sh * 0.5f;
        double seconds = System.nanoTime() * 1.0E-9D;
        double maxDistSq = maxDistance.get() * maxDistance.get();

        float startX = cx, startY = cy;
        if (startPoint.get().equals("Feet")) {
            Vec3 feet = RenderUtil.INSTANCE.getLerpedPos(mc.player, event.partialTicks);
            float[] out = new float[2];
            if (fx.project(feet.x, feet.y, feet.z, sw, sh, out)) {
                startX = out[0];
                startY = out[1];
            }
        }

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || living == mc.player || !living.isAlive() || living.isRemoved())
                continue;
            boolean isPlayer = entity instanceof Player;
            if (isPlayer && !players.get())
                continue;
            if (!isPlayer && !mobs.get())
                continue;
            if (onlyNetherite.get() && !wearsNetherite(living))
                continue;
            if (entity.distanceToSqr(mc.player) > maxDistSq)
                continue;

            Vec3 pos = RenderUtil.INSTANCE.getLerpedPos(entity, event.partialTicks);
            double height = Math.max(0.4D, entity.getBbHeight());
            double targetY = switch (targetPoint.get()) {
                case "Feet" -> pos.y + 0.05D;
                case "Head" -> pos.y + height;
                default -> pos.y + height * 0.55D;
            };
            float[] out = new float[2];
            boolean ready = fx.project(pos.x, targetY, pos.z, sw, sh, out);
            boolean onScreen = ready && out[0] >= 0f && out[0] <= sw && out[1] >= 0f && out[1] <= sh;
            if (onlyNotVisible.get() && onScreen)
                continue;
            Color color = colorFor(entity, seconds);
            if (onScreen && !onlyNotVisible.get()) {
                float width = lineWidth.get();
                fx.segment(startX, startY, out[0], out[1], width + 3.5f, color, 0.12f);
                fx.segment(startX, startY, out[0], out[1], width, color, 0.88f);
                fx.dot(out[0], out[1], 2.4f, color, 0.95f);
            }
            if (!onScreen && offscreenArrows.get()) {
                Vec3 eye = mc.player.getEyePosition();
                Vec3 dir = new Vec3(pos.x - eye.x, 0.0D, pos.z - eye.z);
                if (dir.horizontalDistanceSqr() < 0.001D)
                    continue;
                float yaw = (float) Math.toRadians(mc.player.getYRot());
                double forwardX = -Math.sin(yaw), forwardZ = Math.cos(yaw);
                double rightX = -Math.cos(yaw), rightZ = -Math.sin(yaw);
                double forward = dir.x * forwardX + dir.z * forwardZ;
                double right = dir.x * rightX + dir.z * rightZ;
                double angle = Math.atan2(right, forward);
                float ax = cx + (float) (Math.sin(angle) * arrowRadius.get());
                float ay = cy - (float) (Math.cos(angle) * arrowRadius.get());
                float size = arrowSize.get();
                float rx = (float) Math.sin(angle), ry = (float) -Math.cos(angle);
                float px = (float) Math.cos(angle), py = (float) Math.sin(angle);
                float tipX = ax + rx * size * 0.65f, tipY = ay + ry * size * 0.65f;
                float base1X = ax - rx * size * 0.45f + px * size * 0.42f;
                float base1Y = ay - ry * size * 0.45f + py * size * 0.42f;
                float base2X = ax - rx * size * 0.45f - px * size * 0.42f;
                float base2Y = ay - ry * size * 0.45f - py * size * 0.42f;
                fx.segment(tipX, tipY, base1X, base1Y, lineWidth.get() + 1.4f, color, 0.92f);
                fx.segment(tipX, tipY, base2X, base2Y, lineWidth.get() + 1.4f, color, 0.92f);
                fx.segment(base1X, base1Y, base2X, base2Y, lineWidth.get(), color, 0.65f);
                double distance = mc.player.distanceTo(entity);
                String label = "";
                if (showNames.get() && isPlayer)
                    label = living.getName().getString();
                if (showDistance.get()) {
                    String dist = String.format(Locale.ROOT, "%.0fm", distance);
                    label = label.isEmpty() ? dist : label + " " + dist;
                }
                if (!label.isEmpty())
                    fx.text(ax + rx * (size + 9f), ay + ry * (size + 9f), label, 11f, color, 0.9f);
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
