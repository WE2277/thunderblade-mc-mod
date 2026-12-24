package com.antigravity.thunderblade;

import com.antigravity.thunderblade.network.ThunderVfxPayload;
import net.minecraft.entity.EquipmentSlot;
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

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Manages Han Li's Wind-Thunder Wings (风雷翅) flight physics, blazing supersonic flySpeed scaling,
 * Mach Sonic Boom Rings, and clean restoration of player abilities when unequipped.
 */
public final class WingsManager {
    private static final Random RNG = new Random();
    private static final float VANILLA_FLY_SPEED = 0.05f;
    private static final float WINGS_CRUISE_SPEED = 0.16f;    // 3.2x vanilla creative flight!
    private static final float WINGS_OVERDRIVE_SPEED = 0.36f; // 7.2x vanilla speed — true Supersonic Wind-Thunder Surge!

    private static final int COL_JADE = 0x00F5B8;
    private static final int COL_GOLD = 0xFFD93D;
    private static final int COL_VIOLET = 0x9D4EDD;

    private static final Map<UUID, WingState> ACTIVE_WEARERS = new HashMap<>();

    private WingsManager() {}

    private static final class WingState {
        final boolean hadAllowFlying;
        boolean wasOverdrive;
        boolean wasFlying;
        int tickCounter;

        WingState(boolean hadAllowFlying) {
            this.hadAllowFlying = hadAllowFlying;
            this.wasOverdrive = false;
            this.wasFlying = false;
            this.tickCounter = 0;
        }
    }

    public static boolean isWearingWings(PlayerEntity player) {
        return player != null && player.getEquippedStack(EquipmentSlot.CHEST).isOf(ThunderbladeMod.WIND_THUNDER_WINGS);
    }

    public static void tick(MinecraftServer server) {
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            UUID id = player.getUuid();
            boolean wearing = isWearingWings(player);

            if (wearing) {
                WingState state = ACTIVE_WEARERS.computeIfAbsent(id, k -> new WingState(
                        player.isCreative() || player.isSpectator() || player.getAbilities().allowFlying
                ));
                state.tickCounter++;
                handleWearingTick(player, state);
            } else if (ACTIVE_WEARERS.containsKey(id)) {
                WingState removed = ACTIVE_WEARERS.remove(id);
                restoreAbilities(player, removed);
            }
        }

        // Clean up disconnected players
        Iterator<UUID> it = ACTIVE_WEARERS.keySet().iterator();
        while (it.hasNext()) {
            UUID id = it.next();
            if (server.getPlayerManager().getPlayer(id) == null) {
                it.remove();
            }
        }
    }

    private static void handleWearingTick(ServerPlayerEntity player, WingState state) {
        ServerWorld world = player.getServerWorld();
        player.fallDistance = 0.0f;

        boolean flying = player.getAbilities().flying;
        boolean overdrive = flying && player.isSprinting();
        float desiredFlySpeed = overdrive ? WINGS_OVERDRIVE_SPEED : WINGS_CRUISE_SPEED;

        boolean needsSync = false;
        if (!player.isCreative() && !player.isSpectator() && !player.getAbilities().allowFlying) {
            player.getAbilities().allowFlying = true;
            needsSync = true;
        }
        if (Math.abs(player.getAbilities().getFlySpeed() - desiredFlySpeed) > 0.002f) {
            player.getAbilities().setFlySpeed(desiredFlySpeed);
            needsSync = true;
        }
        if (needsSync) {
            player.sendAbilitiesUpdate();
        }

        // Cultivator ground & air passive buffs
        if (state.tickCounter % 20 == 0) {
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 50, 2, true, false, false));
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.JUMP_BOOST, 50, 1, true, false, false));
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 60, 0, true, false, false));
        }

        // Takeoff chime & wing-gust burst!
        if (flying && !state.wasFlying) {
            Vec3d p = player.getPos();
            ThunderVfxPayload.broadcast(world, p, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_SHOCKWAVE_RING,
                    p.x, p.y + 0.15, p.z, 0, 0, 0,
                    5.0f, 12, COL_JADE, RNG.nextLong()
            ));
            world.playSound(null, p.x, p.y, p.z, SoundEvents.ENTITY_ENDER_DRAGON_FLAP, SoundCategory.PLAYERS, 1.0f, 1.45f);
            player.sendMessage(Text.translatable("message.thunderblade.wings_takeoff").formatted(Formatting.AQUA), true);
        }
        state.wasFlying = flying;

        // Entering Supersonic Wind-Thunder Surge (超音速风雷遁): Explosive Mach Boom!
        if (overdrive && !state.wasOverdrive) {
            Vec3d pos = player.getPos().add(0, 1.0, 0);
            Vec3d look = player.getRotationVec(1.0f).normalize();
            ThunderVfxPayload.broadcast(world, pos, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_SONIC_RING,
                    pos.x, pos.y, pos.z, look.x, look.y, look.z,
                    6.8f, 15, COL_GOLD, RNG.nextLong()
            ));
            ThunderVfxPayload.sendShake(world, pos, 0.42f, 12.0f, 36.0);
            world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 1.15f, 1.75f);
            world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 1.1f, 1.55f);
            player.sendMessage(Text.translatable("message.thunderblade.wings_overdrive").formatted(Formatting.GOLD, Formatting.BOLD), true);
        }
        state.wasOverdrive = overdrive;

        // Continuous Supersonic VFX: Tilted 3D Mach Sonic Boom Rings + Crackling Wind-Thunder Wake!
        if (overdrive) {
            Vec3d pos = player.getPos().add(0, 1.0, 0);
            Vec3d dir = player.getRotationVec(1.0f).normalize();

            if (state.tickCounter % 5 == 0) {
                int col = (state.tickCounter % 10 == 0) ? COL_GOLD : COL_JADE;
                ThunderVfxPayload.broadcast(world, pos, new ThunderVfxPayload(
                        ThunderVfxPayload.TYPE_SONIC_RING,
                        pos.x, pos.y, pos.z, dir.x, dir.y, dir.z,
                        5.2f, 13, col, RNG.nextLong()
                ));
            }
            if (state.tickCounter % 2 == 0) {
                world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, pos.x, pos.y, pos.z, 6, 0.7, 0.5, 0.7, 0.12);
                world.spawnParticles(ParticleTypes.CLOUD, pos.x - dir.x * 1.2, pos.y - dir.y * 1.2, pos.z - dir.z * 1.2,
                        2, 0.35, 0.35, 0.35, 0.03);
            }
            if (state.tickCounter % 12 == 0) {
                world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_BREEZE_IDLE_AIR, SoundCategory.PLAYERS, 0.7f, 1.6f);
                world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, SoundCategory.PLAYERS, 0.45f, 1.85f);
            }
        } else if (flying && state.tickCounter % 4 == 0) {
            // Normal cruise flight: graceful emerald-cyan wind & electric sparkles!
            Vec3d pos = player.getPos().add(0, 1.0, 0);
            world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, pos.x, pos.y, pos.z, 3, 0.8, 0.5, 0.8, 0.06);
            if (state.tickCounter % 16 == 0) {
                Vec3d dir = player.getRotationVec(1.0f).normalize();
                ThunderVfxPayload.broadcast(world, pos, new ThunderVfxPayload(
                        ThunderVfxPayload.TYPE_SONIC_RING,
                        pos.x, pos.y, pos.z, dir.x, dir.y, dir.z,
                        3.4f, 11, COL_VIOLET, RNG.nextLong()
                ));
            }
        }
    }

    private static void restoreAbilities(ServerPlayerEntity player, WingState state) {
        boolean changed = false;
        if (Math.abs(player.getAbilities().getFlySpeed() - VANILLA_FLY_SPEED) > 0.002f) {
            player.getAbilities().setFlySpeed(VANILLA_FLY_SPEED);
            changed = true;
        }
        boolean keepFlight = player.isCreative()
                || player.isSpectator()
                || state.hadAllowFlying
                || DomainManager.hasActiveDomain(player.getUuid());
        if (!keepFlight && player.getAbilities().allowFlying) {
            player.getAbilities().allowFlying = false;
            player.getAbilities().flying = false;
            changed = true;
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 100, 0, true, false, false));
        }
        if (changed) {
            player.sendAbilitiesUpdate();
        }
    }
}
