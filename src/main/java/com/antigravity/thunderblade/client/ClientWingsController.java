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
 * v7.0 Client-side true-flight physics controller for Wind-Thunder Wings (风雷翅):
 * - Native horizontal Elytra flight posture with effortless self-powered soaring & real turn inertia
 * - Hold JUMP or SPRINT -> Mach 3 Afterburner + Supersonic Excavator Mode (bores straight through mountains & ground!)
 * - Hold SNEAK -> Smooth wind-brake for safe landing (zero block destruction when not boosting!)
 * - Clean banking camera roll & speed FOV without blinding shakes
 */
public final class ClientWingsController {
    private static boolean wasFallFlying = false;
    private static boolean wasSupersonic = false;
    private static boolean wasBoosting = false;
    private static float prevYaw = 0.0f;
    private static int boomCooldown = 0;
    private static int creativeSwitchCooldown = 0;

    private ClientWingsController() {}

    public static void reset() {
        wasFallFlying = false;
        wasSupersonic = false;
        wasBoosting = false;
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
            if (wasBoosting) {
                ClientPlayNetworking.send(new WingsControlPayload(WingsControlPayload.EVENT_BOOST_STOP, 0, 0, 0));
            }
            reset();
            return;
        }

        // Seamless Creative Mode transition: Sprint + Forward while Creative-hovering -> enter true horizontal flight!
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
            if (wasBoosting) {
                Vec3d look = player.getRotationVec(1.0f).normalize();
                ClientPlayNetworking.send(new WingsControlPayload(
                        WingsControlPayload.EVENT_BOOST_STOP, look.x, look.y, look.z
                ));
                wasBoosting = false;
            }
            wasFallFlying = false;
            wasSupersonic = false;
            prevYaw = player.getYaw();
            CameraShakeManager.setSpeedFovTarget(0.0f);
            CameraShakeManager.setBankRollTarget(0.0f);
            return;
        }

        Vec3d look = player.getRotationVec(1.0f).normalize();

        // 1. Takeoff launch boost: soar straight off flat ground into graceful horizontal flight!
        if (!wasFallFlying) {
            Vec3d launchVel = look.multiply(1.30).add(0, 0.72, 0);
            player.setVelocity(launchVel);
            CameraShakeManager.addShake(0.24f, 6.0f);
            ClientPlayNetworking.send(new WingsControlPayload(
                    WingsControlPayload.EVENT_TAKEOFF_LAUNCH, look.x, look.y, look.z
            ));
            boomCooldown = 12;
            prevYaw = player.getYaw();
            wasFallFlying = true;
            return;
        }

        // 2. Aerodynamic True Flight Physics + Boost State Sync (for Mountain-Boring Excavator!)
        boolean boosting = player.input.jumping || player.isSprinting();
        boolean braking = player.input.sneaking;

        if (boosting && !wasBoosting) {
            ClientPlayNetworking.send(new WingsControlPayload(
                    WingsControlPayload.EVENT_BOOST_START, look.x, look.y, look.z
            ));
            wasBoosting = true;
        } else if (!boosting && wasBoosting) {
            ClientPlayNetworking.send(new WingsControlPayload(
                    WingsControlPayload.EVENT_BOOST_STOP, look.x, look.y, look.z
            ));
            wasBoosting = false;
        }

        Vec3d vel = player.getVelocity();
        Vec3d newVel;

        if (braking) {
            newVel = new Vec3d(vel.x * 0.82, Math.max(vel.y * 0.80, -0.18), vel.z * 0.82);
        } else if (boosting) {
            // MACH 3 SUPERSONIC BOOST + EXCAVATOR DRILL (~58 blocks/sec!)
            Vec3d targetVel = look.multiply(2.90);
            newVel = vel.lerp(targetVel, 0.15);
        } else {
            // Effortless Infinite Cruise Soaring (~29 blocks/sec, safe around builds!)
            double diveBonus = Math.max(0.0, -look.y) * 0.50;
            Vec3d targetVel = look.multiply(1.42 + diveBonus);
            newVel = vel.lerp(targetVel, 0.10);
        }

        player.setVelocity(newVel);

        // 3. Smooth Fighter-Jet Banking Camera Roll & Clean Speed FOV
        float yawDelta = MathHelper.wrapDegrees(player.getYaw() - prevYaw);
        prevYaw = player.getYaw();
        float speed = (float) newVel.length();
        float rollFactor = MathHelper.clamp(speed / 1.8f, 0.5f, 1.4f);
        CameraShakeManager.setBankRollTarget(MathHelper.clamp(-yawDelta * 1.35f * rollFactor, -15.0f, 15.0f));

        float speedFov = MathHelper.clamp((speed - 0.90f) * 9.5f, 0.0f, 18.0f);
        CameraShakeManager.setSpeedFovTarget(speedFov);

        // 4. REAL SONIC BOOM DETECTION (rings spawn cleanly BEHIND player!)
        boolean nowSupersonic = speed >= 1.85f;
        boolean brokeMachBarrier = nowSupersonic && !wasSupersonic;
        boolean repeatedMachSurge = boosting && speed >= 2.20f;

        if ((brokeMachBarrier || repeatedMachSurge) && boomCooldown == 0) {
            boomCooldown = brokeMachBarrier ? 14 : 18;
            Vec3d dir = newVel.lengthSquared() > 0.01 ? newVel.normalize() : look;
            CameraShakeManager.addShake(brokeMachBarrier ? 0.36f : 0.22f, brokeMachBarrier ? 10.0f : 5.0f);
            ClientPlayNetworking.send(new WingsControlPayload(
                    WingsControlPayload.EVENT_SONIC_BOOM, dir.x, dir.y, dir.z
            ));
        }

        wasSupersonic = nowSupersonic;
        wasFallFlying = true;
    }
}
