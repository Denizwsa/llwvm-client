package gg.llwvm.feature.grim;

import gg.llwvm.bridge.WsaBridge;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.phys.Vec3;
import wsa.llwvm.hacks.Module;

/** Passive anti-cheat feedback: logs server position corrections, setbacks and velocity changes. */
public final class GrimFeedback {
    public record Event(long time, String type, String detail, String modules, float amount) {}

    private static final int MAX_EVENTS = 40;
    private static final List<Event> EVENTS = new ArrayList<>();
    private static Vec3 lastPos;
    private static int lastEntityId = -1;
    private static int corrections;
    private static int setbacks;
    private static int velocity;
    private static float maxDelta;

    private GrimFeedback() {}

    /** Client tick snapshot so packets arriving on the Netty thread compare against client position. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            lastPos = null;
            lastEntityId = -1;
            return;
        }
        lastPos = mc.player.position();
        lastEntityId = mc.player.getId();
    }

    public static synchronized void onPacket(Packet<?> packet) {
        if (packet instanceof ClientboundPlayerPositionPacket position) {
            Vec3 target = position.change().position();
            float delta = 0f;
            if (lastPos != null && target != null) delta = (float) lastPos.distanceTo(target);
            boolean setback = delta >= 1.25f;
            if (setback) setbacks++;
            else corrections++;
            maxDelta = Math.max(maxDelta, delta);
            String detail = String.format(Locale.ROOT, "%.2f blocks%s", delta, setback ? " \u00b7 setback" : "");
            record(setback ? "SETBACK" : "CORRECTION", detail, delta);
        } else if (packet instanceof ClientboundSetEntityMotionPacket motion) {
            if (lastEntityId < 0 || motion.id() != lastEntityId) return;
            Vec3 mv = motion.movement();
            if (mv == null) return;
            velocity++;
            double speed = mv.length() * 20.0;
            record("VELOCITY", String.format(Locale.ROOT, "%.1f m/s knockback", speed), (float) speed);
        }
    }

    private static void record(String type, String detail, float amount) {
        String mods = activeModules();
        Event event = new Event(System.currentTimeMillis(), type, detail, mods, amount);
        synchronized (GrimFeedback.class) {
            EVENTS.add(0, event);
            while (EVENTS.size() > MAX_EVENTS) EVENTS.remove(EVENTS.size() - 1);
        }
        BypassLab.onGrimEvent();
    }

    private static String activeModules() {
        try {
            StringBuilder sb = new StringBuilder();
            int count = 0;
            for (Module m : WsaBridge.allModules()) {
                if (!m.tempEnabled || !m.showOnArray) continue;
                if (sb.length() > 0) sb.append(", ");
                sb.append(m.moduleName);
                if (++count >= 3) break;
            }
            return sb.length() == 0 ? "Vanilla" : sb.toString();
        } catch (Throwable ignored) {
            return "Vanilla";
        }
    }

    public static synchronized List<Event> events() {
        return new ArrayList<>(EVENTS);
    }

    public static synchronized int corrections() { return corrections; }
    public static synchronized int setbacks() { return setbacks; }
    public static synchronized int velocity() { return velocity; }
    public static synchronized float maxDelta() { return maxDelta; }

    public static synchronized int total() { return corrections + setbacks + velocity; }

    public static synchronized void clear() {
        EVENTS.clear();
        corrections = 0;
        setbacks = 0;
        velocity = 0;
        maxDelta = 0f;
    }

    public static synchronized String summary() {
        if (total() == 0) return "No corrections recorded";
        return setbacks + " setbacks \u00b7 " + corrections + " corrections \u00b7 " + velocity
                + " velocity \u00b7 max " + String.format(Locale.ROOT, "%.2f", maxDelta) + "b";
    }
}
