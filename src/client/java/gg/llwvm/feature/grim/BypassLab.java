package gg.llwvm.feature.grim;

import com.mojang.blaze3d.platform.InputConstants;
import gg.llwvm.bridge.WsaBridge;
import gg.llwvm.core.NotificationLog;
import gg.llwvm.gui.Hud;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import wsa.llwvm.Client;
import wsa.llwvm.hacks.Module;

/** Scripted in-game test scenarios that exercise Speed, LongJump and KillAura against a server. */
public final class BypassLab {
    public record Scenario(String name, String module, String blurb, int ticks) {}

    public static final Scenario[] SCENARIOS = {
            new Scenario("Speed", "Speed", "Sprint forward for 100 ticks", 100),
            new Scenario("LongJump", "LongJump", "Sprint-jump forward for 80 ticks", 80),
            new Scenario("KillAura", "KillAura", "Attack nearest entity for 60 ticks", 60)
    };

    private static Scenario active;
    private static Module activeModule;
    private static boolean moduleWasOn;
    private static int elapsed;
    private static int startEvents;
    private static int startSetbacks;
    private static int startCorrections;
    private static final List<KeyMapping> heldKeys = new ArrayList<>();
    private static String status = "Ready";
    private static String lastResult = "No scenario run yet";
    private static boolean lastPassed;
    private static boolean hasResult;
    private static int lastEvents;
    private static float lastMaxDelta;

    private BypassLab() {}

    public static Scenario scenario(String name) {
        for (Scenario s : SCENARIOS) if (s.name().equalsIgnoreCase(name)) return s;
        return null;
    }

    public static synchronized boolean running() {
        return active != null;
    }

    public static synchronized String activeName() {
        return active == null ? "" : active.name();
    }

    public static synchronized float progress() {
        if (active == null) return 0f;
        return Math.clamp(elapsed / (float) Math.max(1, active.ticks()), 0f, 1f);
    }

    public static synchronized String status() { return status; }
    public static synchronized String lastResult() { return lastResult; }
    public static synchronized boolean lastPassed() { return lastPassed; }
    public static synchronized boolean hasResult() { return hasResult; }
    public static synchronized int lastEvents() { return lastEvents; }
    public static synchronized float lastMaxDelta() { return lastMaxDelta; }

    public static synchronized String start(String scenarioName) {
        if (active != null) {
            return "A scenario is already running: " + active.name();
        }
        Scenario scenario = scenario(scenarioName);
        if (scenario == null) return "Unknown scenario";

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) {
            status = "Join a server or world first";
            return status;
        }
        if (mc.gui.screen() != null) {
            status = "Close open screens before running a scenario";
            return status;
        }
        Module module = WsaBridge.get(scenario.module());
        if (module == null) {
            status = "Module not found: " + scenario.module();
            return status;
        }
        if (scenario.name().equals("KillAura") && nearestTarget(mc) == null) {
            status = "KillAura needs an entity within 4.5 blocks";
            return status;
        }

        active = scenario;
        activeModule = module;
        moduleWasOn = module.tempEnabled;
        if (!moduleWasOn) {
            try {
                module.toggle();
            } catch (Throwable ignored) {
            }
        }
        elapsed = 0;
        startEvents = GrimFeedback.total();
        startSetbacks = GrimFeedback.setbacks();
        startCorrections = GrimFeedback.corrections();
        heldKeys.clear();
        status = "Running " + scenario.name() + " \u00b7 0/" + scenario.ticks() + " ticks";
        return status;
    }

    public static synchronized void cancel(String reason) {
        if (active == null) return;
        cleanup();
        status = reason == null ? "Cancelled" : reason;
    }

    public static synchronized void onGrimEvent() {
        // Events are sampled on finish; nothing to do per packet.
    }

    /** Called at Minecraft.tick HEAD, before KeyboardInput reads the key state. */
    public static synchronized void onTick() {
        if (active == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) {
            cancel("Left world");
            return;
        }
        if (mc.gui.screen() != null) {
            cancel("Cancelled (screen opened)");
            return;
        }

        if (active.name().equals("Speed")) {
            hold(mc.options.keyUp, true);
            hold(mc.options.keySprint, true);
        } else if (active.name().equals("LongJump")) {
            hold(mc.options.keyUp, true);
            hold(mc.options.keySprint, true);
            hold(mc.options.keyJump, elapsed < 8);
        } else if (active.name().equals("KillAura")) {
            // KillAura sends its own attacks; slow forward approach keeps a target in range.
            LivingEntity target = nearestTarget(mc);
            if (target == null) {
                cancel("Target lost");
                return;
            }
        }

        elapsed++;
        status = "Running " + active.name() + " \u00b7 " + elapsed + "/" + active.ticks() + " ticks";
        if (elapsed >= active.ticks()) finish();
    }

    private static void finish() {
        int events = GrimFeedback.total() - startEvents;
        int setbacks = GrimFeedback.setbacks() - startSetbacks;
        int corrections = GrimFeedback.corrections() - startCorrections;
        float max = GrimFeedback.maxDelta();
        String name = active.name();
        int ticks = active.ticks();
        cleanup();
        lastEvents = events;
        lastMaxDelta = max;
        hasResult = true;
        lastPassed = events == 0;
        if (events == 0) {
            lastResult = name + " \u00b7 PASS \u00b7 no corrections in " + ticks + " ticks";
        } else {
            lastResult = name + " \u00b7 " + events + " corrections (" + setbacks + " setbacks, "
                    + corrections + " moves) \u00b7 max " + String.format(Locale.ROOT, "%.2f", max) + "b";
        }
        status = "Finished " + name;
        Hud.notify("Bypass Lab", lastResult, lastPassed);
    }

    private static void cleanup() {
        Minecraft mc = Minecraft.getInstance();
        for (KeyMapping km : heldKeys) {
            if (km != null && km.key != null) KeyMapping.set(km.key, false);
        }
        heldKeys.clear();
        if (activeModule != null && !moduleWasOn && activeModule.tempEnabled) {
            try {
                activeModule.toggle();
            } catch (Throwable ignored) {
            }
        }
        if (Client.configManager != null) Client.configManager.saveCurrentIfFilesExist();
        active = null;
        activeModule = null;
    }

    private static void hold(KeyMapping mapping, boolean down) {
        if (mapping == null || mapping.key == null) return;
        if (down) {
            if (!heldKeys.contains(mapping)) heldKeys.add(mapping);
            KeyMapping.set(mapping.key, true);
        } else if (heldKeys.remove(mapping)) {
            KeyMapping.set(mapping.key, false);
        }
    }

    private static LivingEntity nearestTarget(Minecraft mc) {
        if (mc.player == null || mc.level == null) return null;
        LivingEntity closest = null;
        double best = 4.5 * 4.5;
        for (var entity : mc.level.getEntities(mc.player, mc.player.getBoundingBox().inflate(4.5))) {
            if (!(entity instanceof LivingEntity living) || entity == mc.player || !entity.isAlive()) continue;
            double dist = mc.player.distanceToSqr(entity);
            if (dist < best) {
                best = dist;
                closest = living;
            }
        }
        return closest;
    }
}
