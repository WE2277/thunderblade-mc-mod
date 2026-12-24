package com.antigravity.thunderblade;

import com.antigravity.thunderblade.network.ThunderVfxPayload;
import com.antigravity.thunderblade.network.WingsControlPayload;
import net.fabricmc.fabric.api.entity.event.v1.EntityElytraEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;

import java.util.Random;

/**
 * v6.0 Server-side manager for Han Li's Wind-Thunder Wings (《凡人修仙传》风雷翅):
 * - Registers native Fabric EntityElytraEvents.CUSTOM for true horizontal Elytra flight posture!
 * - Intercepts FALL & FLY_INTO_WALL damage so Mach 3 dives & landings never hurt the player!
 * - Broadcasts colossal 12-block 3D Sonic Boom Rings & 3-layer explosive sonic boom sounds!
 */
public final class WingsManager {
    private static final Random RNG = new Random();
    private static final int COL_JADE = 0x00F5B8;
    private static final int COL_GOLD = 0xFFD93D;
    private static final int COL_CYAN = 0x00F0FF;

    private WingsManager() {}

    public static boolean isWearingWings(PlayerEntity player) {
        return player != null && player.getEquippedStack(EquipmentSlot.CHEST).isOf(ThunderbladeMod.WIND_THUNDER_WINGS);
    }

    public static void init() {
        // 1. Native Fabric Custom Elytra Hook — enables true horizontal Elytra flight posture (isFallFlying)!
        EntityElytraEvents.CUSTOM.register((entity, tickElytra) ->
                entity instanceof PlayerEntity p && isWearingWings(p)
        );

        // 2. 100% immunity to Fall Damage & High-Speed Wall-Crash Damage while wearing Wind-Thunder Wings!
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (entity instanceof PlayerEntity p && isWearingWings(p)) {
                if (source.isOf(DamageTypes.FALL) || source.isOf(DamageTypes.FLY_INTO_WALL)) {
                    return false;
                }
            }
            return true;
        });

        // 3. Handle C2S Takeoff, Mach Sonic Boom, and Creative-to-Elytra instant launch packets!
        ServerPlayNetworking.registerGlobalReceiver(WingsControlPayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            context.server().execute(() -> {
                if (!isWearingWings(player)) return;
                ServerWorld world = player.getServerWorld();
                Vec3d pos = player.getPos().add(0, 0.8, 0);
                Vec3d dir = new Vec3d(payload.vx(), payload.vy(), payload.vz());
                if (dir.lengthSquared() < 1e-4) dir = player.getRotationVec(1.0f);
                dir = dir.normalize();

                switch (payload.eventType()) {
                    case WingsControlPayload.EVENT_CREATIVE_SWITCH -> {
                        if (player.getAbilities().flying) {
                            player.getAbilities().flying = false;
                            player.sendAbilitiesUpdate();
                        }
                        player.startFallFlying();
                        player.setVelocity(dir.multiply(1.45).add(0, 0.55, 0));
                        player.velocityModified = true;
                        triggerTakeoffEffects(world, player, pos, dir);
                    }
                    case WingsControlPayload.EVENT_TAKEOFF_LAUNCH -> {
                        triggerTakeoffEffects(world, player, pos, dir);
                    }
                    case WingsControlPayload.EVENT_SONIC_BOOM -> {
                        triggerSonicBoomEffects(world, player, pos, dir);
                    }
                }
            });
        });
    }

    private static void triggerTakeoffEffects(ServerWorld world, ServerPlayerEntity player, Vec3d pos, Vec3d dir) {
        ThunderVfxPayload.broadcast(world, pos, new ThunderVfxPayload(
                ThunderVfxPayload.TYPE_SONIC_RING,
                pos.x, pos.y, pos.z, dir.x, dir.y, dir.z,
                8.5f, 16, COL_JADE, RNG.nextLong()
        ));
        world.spawnParticles(ParticleTypes.CLOUD, pos.x, pos.y, pos.z, 18, 0.9, 0.6, 0.9, 0.12);
        world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, pos.x, pos.y, pos.z, 28, 1.2, 0.8, 1.2, 0.25);
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_ENDER_DRAGON_FLAP, SoundCategory.PLAYERS, 1.5f, 1.25f);
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, SoundCategory.PLAYERS, 1.1f, 1.55f);
        player.sendMessage(Text.translatable("message.thunderblade.wings_takeoff").formatted(Formatting.AQUA, Formatting.BOLD), true);
    }

    private static void triggerSonicBoomEffects(ServerWorld world, ServerPlayerEntity player, Vec3d pos, Vec3d dir) {
        // COLOSSAL 12.5-block 3D Mach Sonic Boom Shockwave Ring!
        ThunderVfxPayload.broadcast(world, pos, new ThunderVfxPayload(
                ThunderVfxPayload.TYPE_SONIC_RING,
                pos.x, pos.y, pos.z, dir.x, dir.y, dir.z,
                12.5f, 18, RNG.nextBoolean() ? COL_GOLD : COL_CYAN, RNG.nextLong()
        ));
        // Secondary trailing emerald Mach ring!
        Vec3d behind = pos.subtract(dir.multiply(2.4));
        ThunderVfxPayload.broadcast(world, behind, new ThunderVfxPayload(
                ThunderVfxPayload.TYPE_SONIC_RING,
                behind.x, behind.y, behind.z, dir.x, dir.y, dir.z,
                9.5f, 16, COL_JADE, RNG.nextLong()
        ));

        // Explosive 3-Layer Sonic Boom Audio!
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 2.2f, 1.35f);
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 2.0f, 1.25f);
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 1.2f, 1.35f);

        world.spawnParticles(ParticleTypes.FLASH, pos.x, pos.y, pos.z, 2, 0.4, 0.4, 0.4, 0.0);
        world.spawnParticles(ParticleTypes.CLOUD, pos.x, pos.y, pos.z, 26, 1.8, 1.4, 1.8, 0.18);
        world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, pos.x, pos.y, pos.z, 45, 2.0, 1.6, 2.0, 0.35);

        player.sendMessage(Text.translatable("message.thunderblade.wings_sonic_boom").formatted(Formatting.GOLD, Formatting.BOLD), true);
    }

    public static void tick(MinecraftServer server) {
        long time = server.getTicks();
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            if (!isWearingWings(player)) continue;

            player.fallDistance = 0.0f;

            // Cultivator buffs: Jump Boost II makes jumping from flat ground into true Elytra flight effortless!
            if (time % 20 == 0) {
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 50, 1, true, false, false));
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.JUMP_BOOST, 50, 1, true, false, false));
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 60, 0, true, false, false));
            }

            // Rich atmospheric sparks & cloud contrail particles visible to everyone during true flight!
            if (player.isFallFlying() && time % 2 == 0) {
                ServerWorld world = player.getServerWorld();
                Vec3d p = player.getPos().add(0, 0.5, 0);
                world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 8, 0.9, 0.6, 0.9, 0.14);
                world.spawnParticles(ParticleTypes.CLOUD, p.x, p.y, p.z, 3, 0.5, 0.3, 0.5, 0.03);
                if (time % 4 == 0) {
                    world.spawnParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 4, 0.8, 0.5, 0.8, 0.05);
                }
            }
        }
    }
}
