package com.antigravity.thunderblade.client;

import com.antigravity.thunderblade.ThunderbladeMod;
import com.antigravity.thunderblade.network.WingsControlPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Client-side fighter-jet / Xianxia true-flight physics controller for Wind-Thunder Wings (风雷翅).
 * Runs natively on top of Minecraft's true horizontal Elytra posture (isFallFlying()):
 * - Effortless powered infinite 3D soaring with real aerodynamic turn inertia (no fireworks needed!)
 * - Hold JUMP or SPRINT in mid-air -> Mach 3 Supersonic Afterburner (~61 blocks/sec) + Real Sonic Booms!
 * - Hold SNEAK -> Smooth wind-brake for gentle precision landings
 * - Dynamic fighter-jet banking camera roll & speed FOV!
 */
public final class ClientWingsController {
    private static boolean wasFallFlying = false;
    private static boolean wasSupersonic = false;
    private static float prevYaw = 0.0f;
    private static int boomCooldown = 0;
    private static int creativeSwitchCooldown = 0;

    private ClientWingsController() {}

    public static void reset() {
        wasFallFlying = false;
        wasSupersonic = false;
        boomCooldown = 0;
        creativeSwitchCooldown = 0;
        CameraShakeManager.setSpeedFovTarget(0.0f);
        CameraShakeManager.setBankRollTarget(0.0f);
    }

    public static void tick() {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;
        if (player == null || client.world == null) {
            reset();
            return;
        }

        if (boomCooldown > 0) boomCooldown--;
        if (creativeSwitchCooldown > 0) creativeSwitchCooldown--;

        boolean wearing = player.getEquippedStack(EquipmentSlot.CHEST).isOf(ThunderbladeMod.WIND_THUNDER_WINGS);
        if (!wearing) {
            reset();
            return;
        }

        // Seamless Creative Mode transition: if hovering in Creative and pressing Sprint + Forward,
        // instantly dive into TRUE horizontal Elytra Mach Flight!
        if (player.getAbilities().flying && player.isSprinting() && player.input.pressingForward && creativeSwitchCooldown == 0) {
            creativeSwitchCooldown = 20;
            Vec3d look = player.getRotationVec(1.0f).normalize();
            ClientPlayNetworking.send(new WingsControlPayload(
                    WingsControlPayload.EVENT_CREATIVE_SWITCH, look.x, look.y, look.z
            ));
            player.getAbilities().flying = false;
            player.startFallFlying();
        }

        boolean fallFlying = player.isFallFlying();
        if (!fallFlying) {
            wasFallFlying = false;
            wasSupersonic = false;
            prevYaw = player.getYaw();
            CameraShakeManager.setSpeedFovTarget(0.0f);
            CameraShakeManager.setBankRollTarget(0.0f);
            return;
        }

        Vec3d look = player.getRotationVec(1.0f).normalize();

        // 1. Takeoff launch impulse: rocket straight off flat ground into graceful horizontal flight!
        if (!wasFallFlying) {
            Vec3d launchVel = look.multiply(1.35).add(0, 0.72, 0);
            player.setVelocity(launchVel);
            CameraShakeManager.addShake(0.32f, 8.0f);
            ClientPlayNetworking.send(new WingsControlPayload(
                    WingsControlPayload.EVENT_TAKEOFF_LAUNCH, look.x, look.y, look.z
            ));
            boomCooldown = 10;
            prevYaw = player.getYaw();
            wasFallFlying = true;
            return;
        }

        // 2. Aerodynamic Self-Powered True Flight Physics (Zero Fireworks Needed!)
        boolean boosting = player.input.jumping || player.isSprinting();
        boolean braking = player.input.sneaking;
        Vec3d vel = player.getVelocity();
        Vec3d newVel;

        if (braking) {
            // Wind-Thunder Air Brake for smooth hover-landing!
            newVel = new Vec3d(vel.x * 0.82, Math.max(vel.y * 0.80, -0.18), vel.z * 0.82);
        } else if (boosting) {
            // MACH 3 SUPERSONIC AFTERBURNER (~61 blocks/sec!) with authentic aerodynamic banking inertia
            Vec3d targetVel = look.multiply(3.05);
            newVel = vel.lerp(targetVel, 0.14);
        } else {
            // Effortless Infinite Cruise Soaring (~30 blocks/sec, dives speed up slightly, climbs stay strong!)
            double diveBonus = Math.max(0.0, -look.y) * 0.55;
            Vec3d targetVel = look.multiply(1.48 + diveBonus);
            newVel = vel.lerp(targetVel, 0.10);
        }

        player.setVelocity(newVel);

        // 3. Fighter-Jet Banking Camera Roll & Dynamic Speed FOV!
        float yawDelta = MathHelper.wrapDegrees(player.getYaw() - prevYaw);
        prevYaw = player.getYaw();
        float speed = (float) newVel.length();
        float rollFactor = MathHelper.clamp(speed / 1.8f, 0.5f, 1.5f);
        CameraShakeManager.setBankRollTarget(MathHelper.clamp(-yawDelta * 1.45f * rollFactor, -18.0f, 18.0f));

        float speedFov = MathHelper.clamp((speed - 0.85f) * 10.5f, 0.0f, 22.0f);
        CameraShakeManager.setSpeedFovTarget(speedFov);

        // 4. REAL SONIC BOOM DETECTION (突破音障产生巨大音爆!)
        boolean nowSupersonic = speed >= 1.85f;
        boolean brokeMachBarrier = nowSupersonic && !wasSupersonic;
        boolean repeatedMachSurge = boosting && speed >= 2.25f;

        if ((brokeMachBarrier || repeatedMachSurge) && boomCooldown == 0) {
            boomCooldown = brokeMachBarrier ? 12 : 16;
            Vec3d dir = newVel.lengthSquared() > 0.01 ? newVel.normalize() : look;
            CameraShakeManager.addShake(brokeMachBarrier ? 0.58f : 0.36f, brokeMachBarrier ? 14.0f : 8.0f);
            ClientPlayNetworking.send(new WingsControlPayload(
                    WingsControlPayload.EVENT_SONIC_BOOM, dir.x, dir.y, dir.z
            ));
        }

        wasSupersonic = nowSupersonic;
        wasFallFlying = true;
    }
}
