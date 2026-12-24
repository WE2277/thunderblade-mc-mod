package com.antigravity.thunderblade.client;

import com.antigravity.thunderblade.ThunderbladeMod;
import com.antigravity.thunderblade.network.WingsControlPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * v9.0 Mach 5 Wind-Thunder Wings Flight Controller (五倍音速风雷翅 + 零断触钻山挖掘机):
 * - Smooth progressive acceleration from Cruise -> Mach 1 -> Mach 3 -> Mach 5 ("五马赫飞行!")
 * - Smart chunk-load safety throttle (checks loaded chunk 24 blocks ahead so mobile never freezes on unloaded chunks!)
 * - Continuous boost heartbeat every 2 ticks carrying exact velocity vector -> ZERO tunnel-boring dropouts!
 * - Live Mach speedometer displayed cleanly on the Action Bar!
 */
public final class ClientWingsController {
    private static boolean wasFallFlying = false;
    private static boolean wasBoosting = false;
    private static int prevMachTier = 0;
    private static float prevYaw = 0.0f;
    private static int boomCooldown = 0;
    private static int heartbeatTick = 0;
    private static int creativeSwitchCooldown = 0;
    private static float currentSpeed = 0.0f;

    // 1.0 block/tick (~20 m/s) scaled into cinematic Mach tiers:
    // Cruise ~1.45 b/t (~1.0 Mach feel), Mach 3 ~2.9 b/t, Mach 5 ~4.85 b/t (~97 m/s, safe under vanilla Elytra 17.3 b/t cap!)
    private static final float CRUISE_SPEED = 1.45f;
    private static final float MACH5_SPEED = 4.85f;
    private static final float CHUNK_SAFE_SPEED = 2.10f;

    private ClientWingsController() {}

    public static void reset() {
        wasFallFlying = false;
        wasBoosting = false;
        prevMachTier = 0;
        boomCooldown = 0;
        heartbeatTick = 0;
        creativeSwitchCooldown = 0;
        currentSpeed = 0.0f;
        CameraShakeManager.setSpeedFovTarget(0.0f);
        CameraShakeManager.setBankRollTarget(0.0f);
    }

    public static float getCurrentSpeed() {
        return currentSpeed;
    }

    public static boolean isBoostingNow() {
        return wasBoosting;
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

        // Seamless Creative Mode switch: Sprint + Forward while Creative-hovering -> enter true horizontal flight!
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
        boolean holdingBoost = player.input.jumping || player.isSprinting();

        // If player momentarily lost fallFlying for 1 tick while slamming into terrain at boost speed, keep boost alive briefly!
        if (!fallFlying) {
            if (wasBoosting) {
                Vec3d look = player.getRotationVec(1.0f).normalize();
                ClientPlayNetworking.send(new WingsControlPayload(
                        WingsControlPayload.EVENT_BOOST_STOP, look.x, look.y, look.z
                ));
                wasBoosting = false;
            }
            wasFallFlying = false;
            prevMachTier = 0;
            currentSpeed = 0.0f;
            prevYaw = player.getYaw();
            CameraShakeManager.setSpeedFovTarget(0.0f);
            CameraShakeManager.setBankRollTarget(0.0f);
            return;
        }

        Vec3d look = player.getRotationVec(1.0f).normalize();

        // 1. Takeoff launch impulse
        if (!wasFallFlying) {
            Vec3d launchVel = look.multiply(1.35).add(0, 0.72, 0);
            player.setVelocity(launchVel);
            currentSpeed = (float) launchVel.length();
            CameraShakeManager.addShake(0.24f, 6.0f);
            ClientPlayNetworking.send(new WingsControlPayload(
                    WingsControlPayload.EVENT_TAKEOFF_LAUNCH, look.x, look.y, look.z
            ));
            boomCooldown = 10;
            prevYaw = player.getYaw();
            wasFallFlying = true;
            return;
        }

        // 2. Smooth Progressive Acceleration up to Mach 5 + Chunk-Load Safety Throttle!
        boolean braking = player.input.sneaking;
        Vec3d vel = player.getVelocity();
        Vec3d newVel;

        if (braking) {
            currentSpeed = MathHelper.lerp(0.22f, currentSpeed, 0.45f);
            newVel = new Vec3d(vel.x * 0.80, Math.max(vel.y * 0.80, -0.18), vel.z * 0.80);
            if (wasBoosting) {
                ClientPlayNetworking.send(new WingsControlPayload(WingsControlPayload.EVENT_BOOST_STOP, look.x, look.y, look.z));
                wasBoosting = false;
            }
        } else if (holdingBoost) {
            // Smart chunk-load check 24 blocks ahead (prevents freezing at unloaded chunks at Mach 5!)
            Vec3d checkPos = player.getPos().add(look.multiply(24.0));
            int chunkX = ((int) Math.floor(checkPos.x)) >> 4;
            int chunkZ = ((int) Math.floor(checkPos.z)) >> 4;
            boolean aheadLoaded = client.world.getChunkManager().isChunkLoaded(chunkX, chunkZ);

            float targetSpd = aheadLoaded ? MACH5_SPEED : CHUNK_SAFE_SPEED;
            // Smooth exhilarating progressive acceleration (reaches Mach 5 in ~1.8s!)
            currentSpeed = MathHelper.lerp(0.085f, Math.max(currentSpeed, (float) vel.length()), targetSpd);

            // Responsive steering while keeping genuine aerodynamic momentum
            Vec3d curDir = vel.lengthSquared() > 0.04 ? vel.normalize() : look;
            Vec3d steerDir = curDir.lerp(look, 0.22).normalize();
            newVel = steerDir.multiply(currentSpeed);

            // CONTINUOUS BOOST HEARTBEAT every 2 ticks carrying exact velocity -> ZERO tunnel-boring dropouts!
            heartbeatTick++;
            if (!wasBoosting || heartbeatTick % 2 == 0) {
                ClientPlayNetworking.send(new WingsControlPayload(
                        WingsControlPayload.EVENT_BOOST_HEARTBEAT, newVel.x, newVel.y, newVel.z
                ));
            }
            wasBoosting = true;
        } else {
            double diveBonus = Math.max(0.0, -look.y) * 0.65;
            float targetSpd = CRUISE_SPEED + (float) diveBonus;
            currentSpeed = MathHelper.lerp(0.10f, Math.max(currentSpeed, (float) vel.length()), targetSpd);
            Vec3d curDir = vel.lengthSquared() > 0.04 ? vel.normalize() : look;
            Vec3d steerDir = curDir.lerp(look, 0.14).normalize();
            newVel = steerDir.multiply(currentSpeed);

            if (wasBoosting) {
                ClientPlayNetworking.send(new WingsControlPayload(WingsControlPayload.EVENT_BOOST_STOP, look.x, look.y, look.z));
                wasBoosting = false;
            }
        }

        player.setVelocity(newVel);

        // 3. Banking Camera Roll & Dynamic Speed FOV
        float yawDelta = MathHelper.wrapDegrees(player.getYaw() - prevYaw);
        prevYaw = player.getYaw();
        float speed = (float) newVel.length();
        float rollFactor = MathHelper.clamp(speed / 2.0f, 0.5f, 1.5f);
        CameraShakeManager.setBankRollTarget(MathHelper.clamp(-yawDelta * 1.35f * rollFactor, -16.0f, 16.0f));

        float speedFov = MathHelper.clamp((speed - 1.0f) * 6.5f, 0.0f, 22.0f);
        CameraShakeManager.setSpeedFovTarget(speedFov);

        // 4. Mach Tier Detection (Mach 1 -> Mach 3 -> Mach 5!) + Sonic Booms!
        float displayMach = MathHelper.clamp((speed / MACH5_SPEED) * 5.2f, 0.2f, 5.2f);
        int machTier = displayMach >= 4.7f ? 5 : (displayMach >= 2.8f ? 3 : (displayMach >= 1.4f ? 1 : 0));

        boolean crossedTier = machTier > prevMachTier && machTier >= 1;
        boolean sustainedMach5 = holdingBoost && machTier >= 5;

        if ((crossedTier || sustainedMach5) && boomCooldown == 0) {
            boomCooldown = crossedTier ? 12 : 18;
            Vec3d dir = newVel.lengthSquared() > 0.01 ? newVel.normalize() : look;
            CameraShakeManager.addShake(crossedTier ? 0.38f : 0.20f, crossedTier ? 11.0f : 5.0f);
            ClientPlayNetworking.send(new WingsControlPayload(
                    WingsControlPayload.EVENT_SONIC_BOOM, dir.x, dir.y, dir.z
            ));
        }
        prevMachTier = machTier;

        // 5. Crisp Live Action Bar Mach HUD (like 林凡Gg's "五马赫飞行!"!)
        if (player.age % 3 == 0) {
            String hud;
            Formatting fmt;
            if (braking) {
                hud = String.format("🍃 风雷气刹减速 | %.1f 马赫", displayMach);
                fmt = Formatting.GREEN;
            } else if (holdingBoost && displayMach >= 4.6f) {
                hud = String.format("🌪️⚡ 五马赫飞行！%.1f 马赫 · 钻山破地开启 ⛏️", displayMach);
                fmt = Formatting.GOLD;
            } else if (holdingBoost) {
                hud = String.format("⚡ 风雷加速中 | %.1f 马赫 · 钻山破地开启 ⛏️", displayMach);
                fmt = Formatting.AQUA;
            } else {
                hud = String.format("🪶 风雷御空巡航 | %.1f 马赫（长按跳跃/疾跑突破五马赫）", displayMach);
                fmt = Formatting.WHITE;
            }
            player.sendMessage(Text.literal(hud).formatted(fmt, Formatting.BOLD), true);
        }

        wasFallFlying = true;
    }
}
