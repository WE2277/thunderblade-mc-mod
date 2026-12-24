package com.antigravity.thunderblade;

import com.antigravity.thunderblade.network.ThunderVfxPayload;
import com.antigravity.thunderblade.network.WingsControlPayload;
import net.fabricmc.fabric.api.entity.event.v1.EntityElytraEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.LivingEntity;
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
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * v7.0 Server-side manager for Han Li's Wind-Thunder Wings (《凡人修仙传》风雷翅):
 * - Native Fabric EntityElytraEvents.CUSTOM for true horizontal Elytra flight posture
 * - 100% immune to FALL & FLY_INTO_WALL damage
 * - Supersonic Excavator Tunnel-Boring Mode: while boosting (Jump/Sprint), carves a clean 5.6-block circular tunnel
 *   straight ahead through mountains, hills, and the ground like an unstoppable thunder excavator (zero item-drop lag!)
 * - Clean Sonic Boom Rings spawned BEHIND the player so forward visibility stays 100% crystal clear!
 */
public final class WingsManager {
    private static final Random RNG = new Random();
    private static final int COL_JADE = 0x00F5B8;
    private static final int COL_GOLD = 0xFFD93D;
    private static final int COL_CYAN = 0x00F0FF;

    private static final Set<UUID> BOOSTING_PLAYERS = ConcurrentHashMap.newKeySet();

    private WingsManager() {}

    public static boolean isWearingWings(PlayerEntity player) {
        return player != null && player.getEquippedStack(EquipmentSlot.CHEST).isOf(ThunderbladeMod.WIND_THUNDER_WINGS);
    }

    public static void init() {
        EntityElytraEvents.CUSTOM.register((entity, tickElytra) ->
                entity instanceof PlayerEntity p && isWearingWings(p)
        );

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (entity instanceof PlayerEntity p && isWearingWings(p)) {
                if (source.isOf(DamageTypes.FALL) || source.isOf(DamageTypes.FLY_INTO_WALL)) {
                    return false;
                }
            }
            return true;
        });

        ServerPlayNetworking.registerGlobalReceiver(WingsControlPayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            context.server().execute(() -> {
                if (!isWearingWings(player)) {
                    BOOSTING_PLAYERS.remove(player.getUuid());
                    return;
                }
                ServerWorld world = player.getServerWorld();
                Vec3d pos = player.getPos().add(0, 0.7, 0);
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
                        player.setVelocity(dir.multiply(1.40).add(0, 0.55, 0));
                        player.velocityModified = true;
                        triggerTakeoffEffects(world, player, pos, dir);
                    }
                    case WingsControlPayload.EVENT_TAKEOFF_LAUNCH -> {
                        triggerTakeoffEffects(world, player, pos, dir);
                    }
                    case WingsControlPayload.EVENT_SONIC_BOOM -> {
                        triggerSonicBoomEffects(world, player, pos, dir);
                    }
                    case WingsControlPayload.EVENT_BOOST_START -> {
                        BOOSTING_PLAYERS.add(player.getUuid());
                        player.sendMessage(Text.translatable("message.thunderblade.wings_drill_on").formatted(Formatting.GOLD, Formatting.BOLD), true);
                    }
                    case WingsControlPayload.EVENT_BOOST_STOP -> {
                        // If they stopped boosting right upon slamming into the ground, punch an impact crater!
                        if (BOOSTING_PLAYERS.remove(player.getUuid()) && !player.isFallFlying() && player.isOnGround()) {
                            int broken = carveExcavatorTunnel(world, player, player.getPos().add(0, 0.5, 0), dir, 4.5, 2.9, true);
                            if (broken > 0) {
                                playDrillImpactSound(world, player.getPos(), true);
                            }
                        }
                    }
                }
            });
        });
    }

    private static void triggerTakeoffEffects(ServerWorld world, ServerPlayerEntity player, Vec3d pos, Vec3d dir) {
        Vec3d behind = pos.subtract(dir.multiply(2.2));
        ThunderVfxPayload.broadcast(world, behind, new ThunderVfxPayload(
                ThunderVfxPayload.TYPE_SONIC_RING,
                behind.x, behind.y, behind.z, dir.x, dir.y, dir.z,
                5.5f, 14, COL_JADE, RNG.nextLong()
        ));
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_ENDER_DRAGON_FLAP, SoundCategory.PLAYERS, 1.3f, 1.3f);
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, SoundCategory.PLAYERS, 0.9f, 1.55f);
        player.sendMessage(Text.translatable("message.thunderblade.wings_takeoff").formatted(Formatting.AQUA, Formatting.BOLD), true);
    }

    private static void triggerSonicBoomEffects(ServerWorld world, ServerPlayerEntity player, Vec3d pos, Vec3d dir) {
        // Spawn crisp hollow Sonic Boom Ring 3.8 blocks BEHIND player so forward vision is 100% clear!
        Vec3d behind = pos.subtract(dir.multiply(3.8));
        ThunderVfxPayload.broadcast(world, behind, new ThunderVfxPayload(
                ThunderVfxPayload.TYPE_SONIC_RING,
                behind.x, behind.y, behind.z, dir.x, dir.y, dir.z,
                7.6f, 16, RNG.nextBoolean() ? COL_GOLD : COL_CYAN, RNG.nextLong()
        ));

        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 1.7f, 1.4f);
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 1.5f, 1.3f);
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 0.9f, 1.4f);

        // Clean sparks strictly BEHIND the player (zero FLASH or CLOUD in the player's eyes!)
        world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, behind.x, behind.y, behind.z, 22, 1.4, 1.2, 1.4, 0.25);
        player.sendMessage(Text.translatable("message.thunderblade.wings_sonic_boom").formatted(Formatting.GOLD, Formatting.BOLD), true);
    }

    public static void tick(MinecraftServer server) {
        long time = server.getTicks();
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            UUID id = player.getUuid();
            if (!isWearingWings(player)) {
                BOOSTING_PLAYERS.remove(id);
                continue;
            }

            player.fallDistance = 0.0f;

            if (time % 20 == 0) {
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 50, 1, true, false, false));
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.JUMP_BOOST, 50, 1, true, false, false));
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 60, 0, true, false, false));
            }

            boolean fallFlying = player.isFallFlying();
            boolean boosting = BOOSTING_PLAYERS.contains(id);

            // Handle Excavator Tunnel Boring while boosting!
            if (boosting && fallFlying) {
                ServerWorld world = player.getServerWorld();
                Vec3d dir = player.getRotationVec(1.0f).normalize();
                Vec3d origin = player.getPos().add(0, 0.65, 0);

                // Look-ahead 8.0-block cylinder carving (radius 2.7 = ~5.4-block circular tunnel!)
                // Clears solid rock/ground BEFORE the player's hitbox reaches it so you fly right through mountains & earth!
                int broken = carveExcavatorTunnel(world, player, origin, dir, 8.0, 2.7, time % 3 == 0);
                if (broken > 0) {
                    if (time % 4 == 0) {
                        playDrillImpactSound(world, origin.add(dir.multiply(3.0)), broken > 35);
                    }
                    if (time % 6 == 0) {
                        Vec3d ringPos = origin.subtract(dir.multiply(2.0));
                        ThunderVfxPayload.broadcast(world, ringPos, new ThunderVfxPayload(
                                ThunderVfxPayload.TYPE_SONIC_RING,
                                ringPos.x, ringPos.y, ringPos.z, dir.x, dir.y, dir.z,
                                4.6f, 10, COL_GOLD, RNG.nextLong()
                        ));
                    }
                    // Ram through any hostile/living entities in the tunnel path!
                    Vec3d aheadCenter = origin.add(dir.multiply(3.5));
                    Box ramBox = new Box(aheadCenter.x - 3.2, aheadCenter.y - 3.2, aheadCenter.z - 3.2,
                            aheadCenter.x + 3.2, aheadCenter.y + 3.2, aheadCenter.z + 3.2);
                    for (LivingEntity mob : world.getEntitiesByClass(LivingEntity.class, ramBox, e -> e != player && e.isAlive())) {
                        mob.damage(world.getDamageSources().lightningBolt(), 35.0f);
                        mob.addVelocity(dir.x * 1.8, 1.0, dir.z * 1.8);
                        mob.velocityModified = true;
                    }
                }
            } else if (boosting && !fallFlying) {
                // Player slammed into ground/cliff while boosting -> carve an impact cavity immediately!
                BOOSTING_PLAYERS.remove(id);
                ServerWorld world = player.getServerWorld();
                Vec3d dir = player.getRotationVec(1.0f).normalize();
                int broken = carveExcavatorTunnel(world, player, player.getPos().add(0, 0.5, 0), dir, 4.5, 3.0, true);
                if (broken > 0) {
                    playDrillImpactSound(world, player.getPos(), true);
                }
            }

            // Sparse, clean electric sparks strictly BEHIND the player during flight (never blocks view!)
            if (fallFlying && time % 3 == 0) {
                ServerWorld world = player.getServerWorld();
                Vec3d dir = player.getRotationVec(1.0f).normalize();
                Vec3d behind = player.getPos().add(0, 0.5, 0).subtract(dir.multiply(2.2));
                world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, behind.x, behind.y, behind.z, 4, 0.5, 0.4, 0.5, 0.08);
            }
        }

        BOOSTING_PLAYERS.removeIf(id -> server.getPlayerManager().getPlayer(id) == null);
    }

    /**
     * Ultra-fast, zero-item-lag Supersonic Excavator Tunnel Carver!
     * Sweeps overlapping spheres along the player's forward flight vector so mountains, cliffs, and terrain
     * open up cleanly into a circular ~5.4-block diameter tunnel right in front of the speeding cultivator.
     */
    private static int carveExcavatorTunnel(ServerWorld world, ServerPlayerEntity player,
                                            Vec3d origin, Vec3d dir, double reach, double radius, boolean spawnDebris) {
        int broken = 0;
        int debrisSpawned = 0;
        int ceilR = (int) Math.ceil(radius);
        double r2 = radius * radius;
        BlockPos.Mutable mutable = new BlockPos.Mutable();

        for (double dist = 0.0; dist <= reach; dist += 1.6) {
            double cx = origin.x + dir.x * dist;
            double cy = origin.y + dir.y * dist;
            double cz = origin.z + dir.z * dist;
            int bx = (int) Math.floor(cx);
            int by = (int) Math.floor(cy);
            int bz = (int) Math.floor(cz);

            for (int dx = -ceilR; dx <= ceilR; dx++) {
                for (int dy = -ceilR; dy <= ceilR; dy++) {
                    for (int dz = -ceilR; dz <= ceilR; dz++) {
                        if (dx * dx + dy * dy + dz * dz > r2) continue;
                        int y = by + dy;
                        if (y <= world.getBottomY() + 1) continue;

                        mutable.set(bx + dx, y, bz + dz);
                        BlockState state = world.getBlockState(mutable);
                        if (state.isAir() || !state.getFluidState().isEmpty() || state.hasBlockEntity()) continue;
                        float hardness = state.getHardness(world, mutable);
                        if (hardness < 0.0f || hardness >= 50.0f) continue; // Keep bedrock & obsidian

                        // Launch a couple of real flying rock debris blocks for awesome excavator feedback (zero lag!)
                        if (spawnDebris && debrisSpawned < 3 && dist >= 2.0 && RNG.nextFloat() < 0.08f) {
                            FallingBlockEntity debris = FallingBlockEntity.spawnFromBlock(world, mutable.toImmutable(), state);
                            if (debris != null) {
                                debris.dropItem = false;
                                Vec3d out = Vec3d.ofCenter(mutable).subtract(cx, cy, cz);
                                if (out.lengthSquared() < 0.05) out = new Vec3d(RNG.nextDouble() - 0.5, 0.6, RNG.nextDouble() - 0.5);
                                Vec3d vel = out.normalize().multiply(0.75).add(dir.multiply(-0.35)).add(0, 0.45, 0);
                                debris.setVelocity(vel.x, vel.y, vel.z);
                                debris.velocityModified = true;
                                debrisSpawned++;
                                broken++;
                                continue;
                            }
                        }

                        world.setBlockState(mutable, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
                        broken++;
                    }
                }
            }
        }
        return broken;
    }

    private static void playDrillImpactSound(ServerWorld world, Vec3d pos, boolean heavy) {
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.BLOCK_STONE_BREAK, SoundCategory.PLAYERS, 1.3f, 0.72f);
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, heavy ? 1.15f : 0.65f, 1.1f);
        if (heavy) {
            world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, SoundCategory.PLAYERS, 1.1f, 1.35f);
        }
    }
}
