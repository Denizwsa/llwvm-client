package wsa.llwvm.hacks.features.render;

import wsa.llwvm.Client;
import wsa.llwvm.events.features.Render3DEvent;
import wsa.llwvm.events.features.RenderHudEvent;
import wsa.llwvm.events.features.TickEvent;
import wsa.llwvm.events.features.WorldEvent;
import wsa.llwvm.hacks.Module;
import wsa.llwvm.hacks.ModuleCategory;
import wsa.llwvm.utils.input.Keys;
import wsa.llwvm.utils.nanovg.NanoVGManager;
import wsa.llwvm.utils.render.RenderColors;
import wsa.llwvm.utils.render.WorldFx;
import wsa.llwvm.utils.value.BooleanValue;
import wsa.llwvm.utils.value.ColorValue;
import wsa.llwvm.utils.value.IntValue;
import wsa.llwvm.utils.value.ListValue;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Marks where nearby players were last seen before they disappear. */
public class LogoutSpots extends Module {
    @Setting
    private final IntValue duration = new IntValue("Duration (sec)", 30, 5, 120);
    @Setting
    private final BooleanValue showBox = new BooleanValue("Box", true);
    @Setting
    private final BooleanValue showName = new BooleanValue("Name", true);
    @Setting
    private final ListValue colorMode = new ListValue("Color",
            new String[]{"Theme", "Red", "Custom"}, "Theme");
    @Setting
    private final ColorValue customColor = new ColorValue("Custom color", new Color(255, 110, 110));

    private final Map<UUID, Tracked> tracked = new HashMap<>();
    private final List<Spot> spots = new ArrayList<>();
    private final WorldFx fx = new WorldFx();
    private boolean projected;

    public LogoutSpots() {
        super("Logout Spots", ModuleCategory.Render, Keys.KEY_UNKNOWN, false, true);
    }

    @Override
    public String description() {
        return "Marks where nearby players logged out";
    }

    @Override
    public void onEnable() {
        reset();
    }

    @Override
    public void onDisable() {
        reset();
    }

    @Override
    public void onWorld(WorldEvent event) {
        reset();
    }

    private void reset() {
        tracked.clear();
        spots.clear();
        fx.reset();
        projected = false;
    }

    @Override
    public void onTick(TickEvent event) {
        if (mc.player == null || mc.level == null) {
            tracked.clear();
            return;
        }
        Set<UUID> seen = new HashSet<>();
        for (Player player : mc.level.players()) {
            if (player == mc.player || !player.isAlive())
                continue;
            UUID id = player.getUUID();
            seen.add(id);
            Vec3 pos = player.position();
            tracked.put(id, new Tracked(player.getName().getString(), pos, player.getBbHeight(),
                    player.distanceToSqr(mc.player) <= 96.0D * 96.0D));
        }
        long now = System.currentTimeMillis();
        long lifeMillis = duration.get() * 1000L;
        Iterator<Map.Entry<UUID, Tracked>> iterator = tracked.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Tracked> entry = iterator.next();
            if (seen.contains(entry.getKey()))
                continue;
            Tracked trackedPlayer = entry.getValue();
            iterator.remove();
            if (!trackedPlayer.nearby)
                continue;
            spots.removeIf(spot -> spot.name.equals(trackedPlayer.name));
            spots.add(new Spot(trackedPlayer.name, trackedPlayer.position, trackedPlayer.height, now, now + lifeMillis));
        }
        spots.removeIf(spot -> spot.expiresAt <= now);
    }

    private Color spotColor() {
        return switch (colorMode.get()) {
            case "Red" -> new Color(255, 90, 90);
            case "Custom" -> customColor.get();
            default -> RenderColors.LINE;
        };
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        fx.reset();
        projected = false;
        if (mc.player == null || mc.level == null || spots.isEmpty())
            return;
        float sw = NanoVGManager.getScaledScreenWidth();
        float sh = NanoVGManager.getScaledScreenHeight();
        Color color = spotColor();
        long now = System.currentTimeMillis();
        for (Spot spot : spots) {
            float remaining = Math.clamp((spot.expiresAt - now) / (float) Math.max(1L, spot.expiresAt - spot.startedAt), 0f, 1f);
            float alpha = Math.min(1f, remaining * 2.2f);
            Vec3 pos = spot.position;
            double height = Math.max(1.2D, spot.height);
            if (showBox.get()) {
                fx.box3D(pos.x - 0.38D, pos.y, pos.z - 0.38D,
                        pos.x + 0.38D, pos.y + height, pos.z + 0.38D,
                        1.5f, color, alpha * 0.85f, sw, sh);
                fx.box3D(pos.x - 0.42D, pos.y - 0.03D, pos.z - 0.42D,
                        pos.x + 0.42D, pos.y + height + 0.03D, pos.z + 0.42D,
                        4.4f, color, alpha * 0.14f, sw, sh);
            }
            if (showName.get()) {
                fx.text3D(pos.x, pos.y + height + 0.35D, pos.z, spot.name,
                        12.5f, color, alpha, sw, sh);
            }
        }
        projected = fx.hasPrimitives();
    }

    @Override
    public void onRenderHud(RenderHudEvent event) {
        if (projected && fx.hasPrimitives())
            Client.nanoVgManager.loadWorldAnchored(fx::draw);
    }

    private record Tracked(String name, Vec3 position, double height, boolean nearby) {
    }

    private record Spot(String name, Vec3 position, double height, long startedAt, long expiresAt) {
    }
}
