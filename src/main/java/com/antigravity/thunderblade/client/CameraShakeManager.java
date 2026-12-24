package com.antigravity.thunderblade.client;

import net.minecraft.util.math.MathHelper;

public final class CameraShakeManager {
    private static float trauma = 0.0f;
    private static float fovOffset = 0.0f;
    private static float prevFovOffset = 0.0f;
    private static float speedFov = 0.0f;
    private static float prevSpeedFov = 0.0f;
    private static float targetSpeedFov = 0.0f;
    private static float bankRoll = 0.0f;
    private static float prevBankRoll = 0.0f;
    private static float targetBankRoll = 0.0f;
    private static float shakeSeed = 0.0f;

    private CameraShakeManager() {}

    public static void addShake(float addTrauma, float addFov) {
        trauma = MathHelper.clamp(trauma + addTrauma, 0.0f, 1.0f);
        fovOffset = MathHelper.clamp(fovOffset + addFov, -16.0f, 28.0f);
    }

    public static void setSpeedFovTarget(float target) {
        targetSpeedFov = MathHelper.clamp(target, 0.0f, 24.0f);
    }

    public static void setBankRollTarget(float degrees) {
        targetBankRoll = MathHelper.clamp(degrees, -18.0f, 18.0f);
    }

    public static void tick() {
        prevFovOffset = fovOffset;
        prevSpeedFov = speedFov;
        prevBankRoll = bankRoll;

        trauma = Math.max(0.0f, trauma - 0.055f);
        fovOffset *= 0.80f;
        if (Math.abs(fovOffset) < 0.05f) {
            fovOffset = 0.0f;
        }
        speedFov = MathHelper.lerp(0.20f, speedFov, targetSpeedFov);
        if (Math.abs(speedFov) < 0.05f && targetSpeedFov == 0.0f) {
            speedFov = 0.0f;
        }
        bankRoll = MathHelper.lerp(0.24f, bankRoll, targetBankRoll);
        if (Math.abs(bankRoll) < 0.05f && targetBankRoll == 0.0f) {
            bankRoll = 0.0f;
        }
        shakeSeed += 1.73f;
    }

    public static float getShakeStrength() {
        return trauma * trauma;
    }

    public static boolean hasCameraTransform() {
        return getShakeStrength() > 0.001f || Math.abs(bankRoll) > 0.05f || Math.abs(prevBankRoll) > 0.05f;
    }

    public static float getRollDegrees(float tickDelta) {
        float bank = MathHelper.lerp(tickDelta, prevBankRoll, bankRoll);
        float s = getShakeStrength();
        float shakeRoll = s > 0.001f ? (float) Math.sin((shakeSeed + tickDelta * 1.73f) * 3.9) * s * 6.5f : 0.0f;
        return bank + shakeRoll;
    }

    public static float getOffsetX(float tickDelta) {
        float s = getShakeStrength();
        if (s <= 0.001f) return 0.0f;
        return (float) Math.cos((shakeSeed + tickDelta * 1.73f) * 5.3) * s * 0.14f;
    }

    public static float getOffsetY(float tickDelta) {
        float s = getShakeStrength();
        if (s <= 0.001f) return 0.0f;
        return (float) Math.sin((shakeSeed + tickDelta * 1.73f) * 6.7) * s * 0.14f;
    }

    public static double getFovOffset(float tickDelta) {
        double punch = MathHelper.lerp(tickDelta, prevFovOffset, fovOffset);
        double speed = MathHelper.lerp(tickDelta, prevSpeedFov, speedFov);
        return punch + speed;
    }
}
