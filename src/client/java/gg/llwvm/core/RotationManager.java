package gg.llwvm.core;

import gg.llwvm.core.event.Events;
import gg.llwvm.core.event.Subscribe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Central silent-rotation coordinator with instant and smooth turns.
 * Requests are collected during PreTick, resolved before movement is applied,
 * written into outgoing movement packets (never the camera), and cleared at
 * the end of the tick.
 */
public final class RotationManager {
    public static final Setting.Mode MODE = new Setting.Mode(
            "Rotation mode", "Smooth", "Instant", "Smooth");
    public static final Setting.Number SPEED = new Setting.Number(
            "Turn speed", 45.0, 1.0, 180.0, 1.0);
    public static final Setting.Bool SENSITIVITY_FIX = new Setting.Bool("Sensitivity fix", false);

    public record Request(Object owner, float yaw, float pitch, int priority, boolean movementFix) {}
    private record Rot(float yaw, float pitch) {}

    private static Request current;
    private static boolean lastMovementFix;
    private static Rot resolved;
    private static Rot lastSent;

    private RotationManager() {}

    public static void request(Object owner, float yaw, float pitch, int priority, boolean movementFix) {
        if (current == null || priority >= current.priority()) {
            current = new Request(owner, yaw, pitch, priority, movementFix);
        }
    }

    public static Request active() { return current; }
    public static boolean hasActive() { return current != null; }

    /** Yaw actually sent this tick (what the server and MovementFix must agree on). */
    public static float activeYaw() {
        if (resolved != null) return resolved.yaw();
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null ? player.getYRot() : 0.0F;
    }

    public static float activePitch() {
        if (resolved != null) return resolved.pitch();
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null ? player.getXRot() : 0.0F;
    }

    public static boolean lastMovementFix() { return lastMovementFix; }

    public static void clear() {
        lastMovementFix = current != null && current.movementFix();
        current = null;
        resolved = null;
    }

    @Subscribe(priority = -1000)
    public static void onPreTick(Events.PreTickEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            lastSent = null;
            return;
        }
        if (current == null) {
            lastSent = new Rot(Mth.wrapDegrees(player.getYRot()), player.getXRot());
            return;
        }

        Rot from = lastSent != null ? lastSent
                : new Rot(Mth.wrapDegrees(player.getYRot()), player.getXRot());
        Rot target = new Rot(Mth.wrapDegrees(current.yaw()), Math.clamp(current.pitch(), -90.0F, 90.0F));
        float speed = SPEED.getFloat();

        Rot next = MODE.get().equals("Instant")
                ? target
                : smooth(from, target, speed);
        if (SENSITIVITY_FIX.get()) next = quantize(next, from);
        resolved = next;
        lastSent = next;
    }

    private static Rot smooth(Rot from, Rot target, float turnSpeed) {
        float dYaw = Mth.wrapDegrees(target.yaw() - from.yaw());
        float dPitch = target.pitch() - from.pitch();
        float yaw = Math.abs(dYaw) < turnSpeed ? target.yaw()
                : from.yaw() + Math.signum(dYaw) * turnSpeed;
        float pitch = Math.abs(dPitch) < turnSpeed ? target.pitch()
                : Math.clamp(from.pitch() + Math.signum(dPitch) * turnSpeed, -90.0F, 90.0F);
        return new Rot(Mth.wrapDegrees(yaw), pitch);
    }

    /** Snap the delta to the client's mouse sensitivity quantum (GCD fix). */
    private static Rot quantize(Rot next, Rot from) {
        float sens = Minecraft.getInstance().options.sensitivity().get().floatValue();
        double step = Math.pow(sens * 0.6F + 0.2F, 3.0) * 8.0 * 0.15;
        if (step <= 0.0) return next;
        float dYaw = (float) Math.round(Mth.wrapDegrees(next.yaw() - from.yaw()) / step) * (float) step;
        float dPitch = (float) Math.round((next.pitch() - from.pitch()) / step) * (float) step;
        return new Rot(Mth.wrapDegrees(from.yaw() + dYaw),
                Math.clamp(from.pitch() + dPitch, -90.0F, 90.0F));
    }

    @Subscribe(priority = -1000)
    public static void onSendPacket(Events.SendPacketEvent event) {
        if (resolved == null || !(event.packet instanceof ServerboundMovePlayerPacket move)) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;

        // Vanilla omits rotation from Pos packets whenever the camera yaw hasn't
        // changed (the usual case with silent rotation). Upgrade every movement
        // packet to carry the resolved yaw/pitch, leaving position and flags intact.
        ServerboundMovePlayerPacket replacement;
        if (move.hasPosition()) {
            replacement = new ServerboundMovePlayerPacket.PosRot(
                    new Vec3(move.getX(player.getX()), move.getY(player.getY()), move.getZ(player.getZ())),
                    resolved.yaw(), resolved.pitch(), move.isOnGround(), move.horizontalCollision());
        } else {
            replacement = new ServerboundMovePlayerPacket.Rot(
                    resolved.yaw(), resolved.pitch(), move.isOnGround(), move.horizontalCollision());
        }
        event.replace(replacement);
    }

    @Subscribe(priority = -1000)
    public static void onPostTick(Events.PostTickEvent event) {
        clear();
    }
}
