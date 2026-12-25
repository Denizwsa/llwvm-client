package gg.llwvm.module;

import gg.llwvm.core.Module;
import gg.llwvm.core.Setting;
import gg.llwvm.core.event.Events;
import gg.llwvm.core.event.Subscribe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Entity bounding boxes drawn through 26.4's gizmo collector (no raw GL). */
public final class Esp extends Module {
    private final Setting.Bool players = bool("Players", true);
    private final Setting.Bool mobs = bool("Mobs", false);
    private final Setting.Color playerColor = color("Player color", 0xFF55FFFF);
    private final Setting.Color mobColor = color("Mob color", 0xFFFFFF55);
    private final Setting.Number strokeWidth = num("Stroke width", 2.0, 0.5, 6.0, 0.5);
    private final Setting.Number fillAlpha = num("Fill alpha", 0.0, 0.0, 0.5, 0.02);
    private final Setting.Number maxDistance = num("Max distance", 80.0, 10.0, 200.0, 5.0);

    public Esp() {
        super("ESP", Category.RENDER, 71); // G
    }

    @Override protected void onEnable() {}

    @Override protected void onDisable() {}

    @Subscribe(priority = 0)
    public void onRenderWorld(Events.RenderWorldEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.levelRenderer == null) return;

        float partial = event.partialTicks;
        int alpha = (int) (fillAlpha.get() * 255.0) << 24;

        try (Gizmos.TemporaryCollection ignored = mc.levelRenderer.collectPerFrameRenderThreadGizmos()) {
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (entity == player || !entity.isAlive()) continue;
                boolean isPlayer = entity instanceof Player;
                if (isPlayer ? !players.get() : !mobs.get()) continue;
                double dist = player.distanceTo(entity);
                if (dist > maxDistance.get()) continue;

                int color = isPlayer ? playerColor.get() : mobColor.get();
                int stroke = color | 0xFF000000;
                int fill = alpha | (color & 0x00FFFFFF);
                GizmoStyle style = alpha > 0
                        ? GizmoStyle.strokeAndFill(stroke, strokeWidth.getFloat(), fill)
                        : GizmoStyle.stroke(stroke, strokeWidth.getFloat());

                Vec3 lerped = entity.getPosition(partial);
                AABB box = entity.getBoundingBox()
                        .move(lerped.x - entity.getX(), lerped.y - entity.getY(), lerped.z - entity.getZ());
                Gizmos.cuboid(box, style);
            }
        }
    }
}
