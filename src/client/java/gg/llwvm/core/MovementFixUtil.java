package gg.llwvm.core;

import net.minecraft.util.Mth;

/** 8-sector movement snapping so travel agrees with the yaw sent to the server. */
public final class MovementFixUtil {
    private MovementFixUtil() {}

    /** World-space movement direction (degrees) implied by a yaw and input vector. */
    public static float direction(float yaw, float forward, float strafe) {
        if (forward < 0.0F) yaw += 180.0F;
        float scale = forward < 0.0F ? -0.5F : forward > 0.0F ? 0.5F : 1.0F;
        if (strafe > 0.0F) yaw -= 90.0F * scale;
        else if (strafe < 0.0F) yaw += 90.0F * scale;
        return yaw;
    }

    /** Returns {forward, strafe} of the -1/0/1 sector closest to the desired direction at serverYaw. */
    public static float[] snap(float clientYaw, float serverYaw, float forward, float strafe,
                               boolean sneaking, float sneakScale) {
        float desired = (float) Mth.wrapDegrees(direction(clientYaw, forward, strafe));
        float bestForward = 0.0F;
        float bestStrafe = 0.0F;
        float bestDiff = Float.MAX_VALUE;
        for (float f = -1.0F; f <= 1.0F; f++) {
            for (float s = -1.0F; s <= 1.0F; s++) {
                if (f == 0.0F && s == 0.0F) continue;
                float candidate = (float) Mth.wrapDegrees(direction(serverYaw, f, s));
                float diff = (float) Math.abs(Mth.wrapDegrees(candidate - desired));
                if (diff < bestDiff) {
                    bestDiff = diff;
                    bestForward = f;
                    bestStrafe = s;
                }
            }
        }
        if (sneaking) {
            bestForward *= sneakScale;
            bestStrafe *= sneakScale;
        }
        return new float[]{bestForward, bestStrafe};
    }
}
