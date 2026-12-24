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
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.Iterator;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * v9.0 Server-side Wind-Thunder Wings Manager:
 * - Zero-dropout continuous Boost Lease (10-tick lease refreshed every 2 ticks while boosting!)
 * - Dual-vector (actual velocity + gaze) dynamic look-ahead tunnel boring (carves up to 20 blocks ahead at Mach 5!)
 * - Automatically keeps you boring through mountains and the earth without ever randomly stopping!
 * - Native Fabric EntityElytraEvents.CUSTOM + 100% FALL & FLY_INTO_WALL immunity!
 */
public final class WingsManager {
    private static final Random RNG = new Random();
    private static final int COL_JADE = 0x00F5B8;
    private static final int COL_GOLD = 0xFFD93D;
    private static final int COL_CYAN = 0x00F0FF;

    private static final class BoostLease {
        int ticksLeft;
        Vec3d vel;

        BoostLease(int ticksLeft, Vec3d vel) {
            this.ticksLeft = ticksLeft;
            this.vel = vel;
        }
    }

    private static final Map<UUID, BoostLease> BOOST_LEASES = new ConcurrentHashMap<>();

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
                    BOOST_LEASES.remove(player.getUuid());
                    return;
                }
                ServerWorld world = player.getServerWorld();
                Vec3d pos = player.getPos().add(0, 0.7, 0);
                Vec3d rawVec = new Vec3d(payload.vx(), payload.vy(), payload.vz());
                Vec3d dir = rawVec.lengthSquared() > 1e-4 ? rawVec.normalize() : player.getRotationVec(1.0f).normalize();

                switch (payload.eventType()) {
                    case WingsControlPayload.EVENT_CREATIVE_SWITCH -> {
                        if (player.getAbilities().flying) {
                            player.getAbilities().flying = false;
                            player.sendAbilitiesUpdate();
                        }
                        player.startFallFlying();
                        player.setVelocity(dir.multiply(1.45).add(0, 0.55, 0));
                        player.velocityModified = true;
                        triggerTakeoffEffects(world, pos, dir);
                    }
                    case WingsControlPayload.EVENT_TAKEOFF_LAUNCH -> {
                        triggerTakeoffEffects(world, pos, dir);
                    }
                    case WingsControlPayload.EVENT_SONIC_BOOM -> {
                        triggerSonicBoomEffects(world, pos, dir);
                    }
                    case WingsControlPayload.EVENT_BOOST_HEARTBEAT -> {
                        // Refresh 10-tick lease with exact client velocity vector -> NEVER drops out mid-flight!
                        BOOST_LEASES.put(player.getUuid(), new BoostLease(10, rawVec));
                        // Immediately carve one look-ahead pass right on packet receipt for zero latency!
                        double speed = Math.min(6.0, rawVec.length());
                        double reach = Math.max(9.0, speed * 3.2 + 5.0);
                        carveDualVectorTunnel(world, player, pos, dir, player.getRotationVec(1.0f).normalize(), reach, 2.8, false);
                    }
                    case WingsControlPayload.EVENT_BOOST_STOP -> {
                        BoostLease old = BOOST_LEASES.remove(player.getUuid());
                        // If player just slammed into terrain as they stopped boosting, carve an impact cavity!
                        if (old != null && !player.isFallFlying() && player.isOnGround()) {
                            int broken = carveDualVectorTunnel(world, player, pos, dir, player.getRotationVec(1.0f).normalize(), 5.5, 3.0, true);
                            if (broken > 0) {
                                playDrillImpactSound(world, player.getPos(), true);
                            }
                        }
                    }
                }
            });
        });
    }

    private static void triggerTakeoffEffects(ServerWorld world, Vec3d pos, Vec3d dir) {
        Vec3d behind = pos.subtract(dir.multiply(2.4));
        ThunderVfxPayload.broadcast(world, behind, new ThunderVfxPayload(
                ThunderVfxPayload.TYPE_SONIC_RING,
                behind.x, behind.y, behind.z, dir.x, dir.y, dir.z,
                5.8f, 14, COL_JADE, RNG.nextLong()
        ));
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_ENDER_DRAGON_FLAP, SoundCategory.PLAYERS, 1.3f, 1.28f);
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, SoundCategory.PLAYERS, 0.9f, 1.55f);
    }

    private static void triggerSonicBoomEffects(ServerWorld world, Vec3d pos, Vec3d dir) {
        Vec3d behind = pos.subtract(dir.multiply(4.0));
        ThunderVfxPayload.broadcast(world, behind, new ThunderVfxPayload(
                ThunderVfxPayload.TYPE_SONIC_RING,
                behind.x, behind.y, behind.z, dir.x, dir.y, dir.z,
                8.2f, 16, RNG.nextBoolean() ? COL_JADE : COL_GOLD, RNG.nextLong()
        ));
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 1.75f, 1.40f);
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 1.55f, 1.30f);
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 0.9f, 1.40f);
        world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, behind.x, behind.y, behind.z, 22, 1.4, 1.2, 1.4, 0.25);
    }

    public static void tick(MinecraftServer server) {
        long time = server.getTicks();

        // Decay boost leases cleanly
        Iterator<Map.Entry<UUID, BoostLease>> leaseIt = BOOST_LEASES.entrySet().iterator();
        while (leaseIt.hasNext()) {
            Map.Entry<UUID, BoostLease> entry = leaseIt.next();
            entry.getValue().ticksLeft--;
            if (entry.getValue().ticksLeft <= 0 || server.getPlayerManager().getPlayer(entry.getKey()) == null) {
                leaseIt.remove();
            }
        }

        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            UUID id = player.getUuid();
            if (!isWearingWings(player)) {
                BOOST_LEASES.remove(id);
                continue;
            }

            player.fallDistance = 0.0f;

            if (time % 20 == 0) {
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 50, 1, true, false, false));
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.JUMP_BOOST, 50, 1, true, false, false));
                player.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 60, 0, true, false, false));
            }

            BoostLease lease = BOOST_LEASES.get(id);
            if (lease != null && lease.ticksLeft > 0) {
                ServerWorld world = player.getServerWorld();
                Vec3d look = player.getRotationVec(1.0f).normalize();
                Vec3d velDir = lease.vel.lengthSquared() > 1e-4 ? lease.vel.normalize() : look;
                double speed = Math.min(6.0, lease.vel.length());
                // Scale look-ahead distance dynamically with speed (up to ~20 blocks ahead at Mach 5!)
                double reach = Math.max(9.5, speed * 3.4 + 5.0);
                Vec3d origin = player.getPos().add(0, 0.65, 0);

                int broken = carveDualVectorTunnel(world, player, origin, velDir, look, reach, 2.85, time % 3 == 0);
                if (broken > 0) {
                    if (time % 4 == 0) {
                        playDrillImpactSound(world, origin.add(velDir.multiply(3.5)), broken > 35);
                    }
                    if (time % 6 == 0) {
                        Vec3d ringPos = origin.subtract(velDir.multiply(2.5));
                        ThunderVfxPayload.broadcast(world, ringPos, new ThunderVfxPayload(
                                ThunderVfxPayload.TYPE_SONIC_RING,
                                ringPos.x, ringPos.y, ringPos.z, velDir.x, velDir.y, velDir.z,
                                5.0f, 11, COL_GOLD, RNG.nextLong()
                        ));
                    }
                    // Ram through any mobs inside the tunnel!
                    Vec3d aheadCenter = origin.add(velDir.multiply(4.0));
                    Box ramBox = new Box(aheadCenter.x - 3.5, aheadCenter.y - 3.5, aheadCenter.z - 3.5,
                            aheadCenter.x + 3.5, aheadCenter.y + 3.5, aheadCenter.z + 3.5);
                    for (LivingEntity mob : world.getEntitiesByClass(LivingEntity.class, ramBox, e -> e != player && e.isAlive())) {
                        mob.damage(world.getDamageSources().lightningBolt(), 40.0f);
                        mob.addVelocity(velDir.x * 2.0, 1.1, velDir.z * 2.0);
                        mob.velocityModified = true;
                    }
                }
            }

            // Clean sparse cyan-gold sparks strictly BEHIND the player during flight!
            if (player.isFallFlying() && time % 2 == 0) {
                ServerWorld world = player.getServerWorld();
                Vec3d dir = player.getRotationVec(1.0f).normalize();
                Vec3d behind = player.getPos().add(0, 0.5, 0).subtract(dir.multiply(2.4));
                world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, behind.x, behind.y, behind.z, 4, 0.55, 0.45, 0.55, 0.08);
            }
        }
    }

    /**
     * Carves along BOTH actual velocity vector (full dynamic Mach 5 reach) AND look vector (6 blocks)
     * plus a 3.0-block safety bubble around the player so you NEVER catch on a wall corner during turns!
     */
    private static int carveDualVectorTunnel(ServerWorld world, ServerPlayerEntity player,
                                             Vec3d origin, Vec3d velDir, Vec3d lookDir,
                                             double reach, double radius, boolean spawnDebris) {
        int broken = carveTube(world, origin, velDir, reach, radius, spawnDebris);
        if (velDir.dotProduct(lookDir) < 0.96) {
            broken += carveTube(world, origin, lookDir, Math.min(7.5, reach), radius * 0.92, false);
        }
        return broken;
    }

    private static int carveTube(ServerWorld world, Vec3d origin, Vec3d dir,
                                 double reach, double radius, boolean spawnDebris) {
        int broken = 0;
        int debrisSpawned = 0;
        int ceilR = (int) Math.ceil(radius);
        double r2 = radius * radius;
        BlockPos.Mutable mutable = new BlockPos.Mutable();

        // Step every 1.8 blocks along the tube (overlapping 2.85-radius spheres = seamless circular bore!)
        for (double dist = -1.2; dist <= reach; dist += 1.8) {
            double cx = origin.x + dir.x * dist;
            double cy = origin.y + dir.y * dist;
            double cz = origin.z + dir.z * dist;
            int bx = (int) Math.floor(cx);
            int by = (int) Math.floor(cy);
            int bz = (int) Math.floor(cz);

            // Never force-load unloaded chunks!
            if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
                break;
            }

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
                        if (hardness < 0.0f || hardness >= 50.0f) continue;

                        if (spawnDebris && debrisSpawned < 3 && dist >= 2.0 && RNG.nextFloat() < 0.06f) {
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
