package com.antigravity.thunderblade;

import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolMaterial;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

public class ThunderSwordItem extends SwordItem {
    private static final Random RNG = new Random();

    public ThunderSwordItem(ToolMaterial toolMaterial, Settings settings) {
        super(toolMaterial, settings);
    }

    @Override
    public boolean hasGlint(ItemStack stack) {
        return true;
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        tooltip.add(Text.translatable("tooltip.thunderblade.thunder_sword.passive").formatted(Formatting.AQUA));
        tooltip.add(Text.translatable("tooltip.thunderblade.thunder_sword.skill1").formatted(Formatting.GOLD));
        tooltip.add(Text.translatable("tooltip.thunderblade.thunder_sword.skill2").formatted(Formatting.LIGHT_PURPLE));
    }

    /**
     * Passive aura: rotating ground thunder rune ring + crackling mini jagged arcs around the wielder.
     */
    @Override
    public void inventoryTick(ItemStack stack, World world, Entity entity, int slot, boolean selected) {
        super.inventoryTick(stack, world, entity, slot, selected);
        if (world.isClient() || !(entity instanceof PlayerEntity player)) {
            return;
        }
        boolean holding = selected || player.getOffHandStack() == stack;
        if (!holding) {
            return;
        }

        long time = world.getTime();
        if (time % 20 == 0) {
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 50, 1, true, false, false));
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 50, 0, true, false, false));
        }

        if (world instanceof ServerWorld serverWorld) {
            // Rotating double electric helix around the player
            if (time % 2 == 0) {
                double t = time * 0.26;
                double r = 1.05;
                double x1 = player.getX() + Math.cos(t) * r;
                double z1 = player.getZ() + Math.sin(t) * r;
                double y1 = player.getY() + 0.15;
                serverWorld.spawnParticles(ThunderEffects.CYAN_MED, x1, y1, z1, 1, 0.03, 0.03, 0.03, 0.0);
                serverWorld.spawnParticles(ParticleTypes.ELECTRIC_SPARK, x1, y1 + 0.4 + ((time % 16) * 0.09), z1, 1, 0.05, 0.05, 0.05, 0.03);

                double x2 = player.getX() + Math.cos(t + Math.PI) * r;
                double z2 = player.getZ() + Math.sin(t + Math.PI) * r;
                serverWorld.spawnParticles(ThunderEffects.GOLD_SPARK, x2, y1, z2, 1, 0.03, 0.03, 0.03, 0.0);
                serverWorld.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, x2, y1 + 0.35, z2, 1, 0.03, 0.05, 0.03, 0.01);
            }
            // Occasional crackling micro-lightning arc snapping around the wielder!
            if (time % 12 == 0) {
                double a1 = RNG.nextDouble() * Math.PI * 2.0;
                double a2 = a1 + 1.4 + RNG.nextDouble();
                Vec3d p1 = new Vec3d(player.getX() + Math.cos(a1) * 1.1, player.getY() + 0.3 + RNG.nextDouble() * 1.4, player.getZ() + Math.sin(a1) * 1.1);
                Vec3d p2 = new Vec3d(player.getX() + Math.cos(a2) * 1.1, player.getY() + 0.3 + RNG.nextDouble() * 1.4, player.getZ() + Math.sin(a2) * 1.1);
                ThunderEffects.drawJaggedBolt(serverWorld, p1, p2, 3, 0.25, false);
            }
        }
    }

    /**
     * Melee hit: glowing crescent arc + Chain Lightning leaping across up to 4 nearby enemies!
     */
    @Override
    public boolean postHit(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (attacker.getWorld() instanceof ServerWorld serverWorld) {
            grantBriefStormShield(attacker, 30);

            Vec3d look = attacker.getRotationVec(1.0f).normalize();
            Vec3d right = safeRight(look);
            Vec3d up = right.crossProduct(look).normalize();

            // Glowing melee crescent slash
            ThunderEffects.drawCrescentWave(serverWorld, target.getPos().add(0, 1.1, 0), look, right, up, 2.2, (RNG.nextDouble() - 0.5) * 0.9);
            ThunderEffects.spawnLightning(serverWorld, target.getX(), target.getY(), target.getZ(), attacker);
            serverWorld.spawnParticles(ParticleTypes.FLASH, target.getX(), target.getY() + 1.0, target.getZ(), 1, 0, 0, 0, 0);
            serverWorld.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, SoundCategory.PLAYERS, 1.0f, 1.35f);

            // Chain lightning jumping to nearby enemies!
            Set<Entity> hit = new HashSet<>();
            hit.add(attacker);
            hit.add(target);
            LivingEntity current = target;
            for (int jump = 0; jump < 4; jump++) {
                Box search = current.getBoundingBox().expand(7.0);
                LivingEntity prev = current;
                List<LivingEntity> candidates = serverWorld.getEntitiesByClass(
                        LivingEntity.class, search, e -> e.isAlive() && !hit.contains(e)
                );
                if (candidates.isEmpty()) {
                    break;
                }
                LivingEntity next = candidates.get(0);
                hit.add(next);
                ThunderEffects.drawJaggedBolt(serverWorld, prev.getEyePos(), next.getEyePos(), 5, 0.45, true);
                ThunderEffects.spawnLightning(serverWorld, next.getX(), next.getY(), next.getZ(), attacker);
                next.damage(serverWorld.getDamageSources().lightningBolt(), 12.0f);
                current = next;
            }
        }
        return super.postHit(stack, target, attacker);
    }

    /**
     * Right-Click: Thunder Dragon Cleave — traveling giant glowing crescent wave that carves terrain,
     * launches flying debris blocks, snaps fractal lightning arcs, and detonates in a thunder sphere!
     * Sneak + Right-Click: Celestial Thunder Cataclysm — summons a real thunderstorm, floats the player,
     * draws a giant rotating 6-pointed hexagram rune circle, rains 30 bolts across 3 expanding waves,
     * and finishes with a colossal 26-block Orbital Thunder Pillar!
     */
    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (world.isClient()) {
            return TypedActionResult.success(stack, true);
        }

        ServerWorld serverWorld = (ServerWorld) world;
        if (user.isSneaking()) {
            castCelestialCataclysm(serverWorld, user);
            user.getItemCooldownManager().set(this, 100); // 5 seconds
        } else {
            castThunderDragonCleave(serverWorld, user);
            user.getItemCooldownManager().set(this, 36); // 1.8 seconds
        }

        if (!user.getAbilities().creativeMode) {
            stack.damage(2, user, LivingEntity.getSlotForHand(hand));
        }

        return TypedActionResult.success(stack, false);
    }

    private void castThunderDragonCleave(ServerWorld world, PlayerEntity user) {
        grantBriefStormShield(user, 55);

        final Vec3d start = user.getEyePos().subtract(0, 0.25, 0);
        final Vec3d forward = user.getRotationVec(1.0f).normalize();
        final Vec3d right = safeRight(forward);
        final Vec3d up = right.crossProduct(forward).normalize();
        final double tilt = (RNG.nextDouble() - 0.5) * 0.7;

        // Dramatic launch burst + sound
        world.playSound(null, start.x, start.y, start.z, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 1.2f, 1.3f);
        world.playSound(null, start.x, start.y, start.z, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 1.1f, 1.35f);
        world.spawnParticles(ParticleTypes.FLASH, start.x + forward.x * 1.5, start.y + forward.y * 1.5, start.z + forward.z * 1.5, 2, 0.2, 0.2, 0.2, 0.0);

        if (user instanceof ServerPlayerEntity sp) {
            sp.sendMessage(Text.translatable("message.thunderblade.cleave").formatted(Formatting.GOLD, Formatting.BOLD), true);
        }

        final int totalSteps = 12;
        final double stepDist = 2.4;

        // Animated flying crescent wave advancing step-by-step across 12 ticks!
        for (int s = 1; s <= totalSteps; s++) {
            final int stepIdx = s;
            ThunderScheduler.schedule(stepIdx, () -> {
                grantBriefStormShield(user, 25);
                Vec3d center = start.add(forward.multiply(stepIdx * stepDist));

                // Giant glowing cyan-gold-violet crescent sword wave!
                ThunderEffects.drawCrescentWave(world, center, forward, right, up, 3.3, tilt);

                // Wild branching lightning arcs snapping from left/right flanks to the center!
                Vec3d flankL = center.add(right.multiply(-3.8)).add(0, 2.4, 0);
                Vec3d flankR = center.add(right.multiply(3.8)).add(0, 2.4, 0);
                ThunderEffects.drawJaggedBolt(world, flankL, center, 4, 0.55, false);
                ThunderEffects.drawJaggedBolt(world, flankR, center, 4, 0.55, false);

                if (stepIdx % 2 == 0) {
                    world.spawnParticles(ParticleTypes.SONIC_BOOM, center.x, center.y, center.z, 1, 0, 0, 0, 0);
                    ThunderEffects.spawnLightning(world, center.x, center.y - 1.0, center.z, user);
                }

                // Carve blocks along the slash path + launch real flying debris!
                carveSlashCorridor(world, center, 2);
                if (stepIdx % 2 == 1) {
                    ThunderEffects.launchFlyingDebris(world, center, 3, 6);
                }

                // Damage & electrify mobs caught in the flying slash
                Box sliceBox = new Box(center.x - 4.0, center.y - 3.0, center.z - 4.0, center.x + 4.0, center.y + 3.0, center.z + 4.0);
                for (LivingEntity mob : world.getEntitiesByClass(LivingEntity.class, sliceBox, e -> e != user && e.isAlive())) {
                    mob.damage(world.getDamageSources().lightningBolt(), 18.0f);
                    Vec3d knock = forward.multiply(1.35).add(0, 0.75, 0);
                    mob.addVelocity(knock.x, knock.y, knock.z);
                    mob.velocityModified = true;
                }

                // Grand Finale Detonation at the end of the slash!
                if (stepIdx == totalSteps) {
                    world.playSound(null, center.x, center.y, center.z, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 1.8f, 0.85f);
                    world.playSound(null, center.x, center.y, center.z, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 1.8f, 1.0f);
                    for (int k = 0; k < 3; k++) {
                        double ox = (RNG.nextDouble() - 0.5) * 3.5;
                        double oz = (RNG.nextDouble() - 0.5) * 3.5;
                        ThunderEffects.spawnLightning(world, center.x + ox, center.y, center.z + oz, user);
                    }
                    ThunderEffects.launchFlyingDebris(world, center, 4, 18);
                    world.createExplosion(user, center.x, center.y, center.z, 4.4f, true, World.ExplosionSourceType.TNT);
                    world.spawnParticles(ParticleTypes.FLASH, center.x, center.y + 1.0, center.z, 4, 1.2, 1.2, 1.2, 0.0);
                    world.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, center.x, center.y + 0.5, center.z, 2, 0.8, 0.8, 0.8, 0.0);
                    ThunderEffects.drawThunderSphereBurst(world, center.x, center.y + 0.8, center.z, 4.8, 95);
                    ThunderEffects.drawRing(world, center.x, center.y + 0.3, center.z, 6.0, 56, ThunderEffects.GOLD_SPARK, true);
                }
            });
        }
    }

    private void castCelestialCataclysm(ServerWorld world, PlayerEntity user) {
        grantBriefStormShield(user, 90);

        final double cx = user.getX();
        final double cy = user.getY();
        final double cz = user.getZ();
        final Vec3d forward = user.getRotationVec(1.0f);
        final Vec3d flatFwd = new Vec3d(forward.x, 0, forward.z).lengthSquared() > 0.01
                ? new Vec3d(forward.x, 0, forward.z).normalize()
                : new Vec3d(1, 0, 0);

        // Summon a dramatic brief thunderstorm sky (7 seconds) so lightning flashes illuminate the entire world!
        world.setWeather(0, 140, true, true);

        // Dramatic hero lift!
        user.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 70, 0, true, false, false));
        user.addVelocity(0, 0.52, 0);
        user.velocityModified = true;

        if (user instanceof ServerPlayerEntity sp) {
            sp.sendMessage(Text.translatable("message.thunderblade.cataclysm").formatted(Formatting.AQUA, Formatting.BOLD), true);
        }

        // Phase 0 (Tick 0): Rotating 6-Pointed Hexagram Thunder Circle + Sky Vortex + Charge Roar!
        world.playSound(null, cx, cy, cz, SoundEvents.ENTITY_WARDEN_SONIC_CHARGE, SoundCategory.PLAYERS, 1.8f, 1.15f);
        world.playSound(null, cx, cy, cz, SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 1.6f, 1.4f);
        ThunderEffects.drawHexagramCircle(world, cx, cy + 0.15, cz, 8.5, 0.0);
        world.spawnParticles(ParticleTypes.FLASH, cx, cy + 2.0, cz, 3, 0.8, 0.8, 0.8, 0.0);

        // Animated rotating hexagram & rising lightning tornado ticks 4 & 8
        for (int t = 4; t <= 8; t += 4) {
            final int tickMark = t;
            ThunderScheduler.schedule(tickMark, () -> {
                ThunderEffects.drawHexagramCircle(world, cx, cy + 0.15, cz, 9.2, tickMark * 0.14);
                for (int k = 0; k < 4; k++) {
                    double a = k * (Math.PI / 2.0) + tickMark * 0.3;
                    Vec3d bot = new Vec3d(cx + Math.cos(a) * 5.0, cy + 0.3, cz + Math.sin(a) * 5.0);
                    Vec3d top = new Vec3d(cx + Math.cos(a + 1.2) * 3.0, cy + 16.0, cz + Math.sin(a + 1.2) * 3.0);
                    ThunderEffects.drawJaggedBolt(world, bot, top, 6, 0.9, false);
                }
            });
        }

        // Wave 1 (Tick 12): Inner Ring (6 Bolts + Flying Debris + Block Shattering)
        ThunderScheduler.schedule(12, () -> {
            grantBriefStormShield(user, 60);
            world.playSound(null, cx, cy, cz, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 1.8f, 0.95f);
            world.playSound(null, cx, cy, cz, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 2.0f, 1.1f);
            spawnRingBarrage(world, user, cx, cy, cz, 5.5, 6, 3.0f, 14);
            ThunderEffects.drawRing(world, cx, cy + 0.6, cz, 6.0, 64, ThunderEffects.CYAN_BIG, true);
        });

        // Wave 2 (Tick 22): Mid Ring (10 Bolts + Giant Shockwave + Flying Debris)
        ThunderScheduler.schedule(22, () -> {
            grantBriefStormShield(user, 55);
            world.playSound(null, cx, cy, cz, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 2.0f, 0.9f);
            spawnRingBarrage(world, user, cx, cy, cz, 9.2, 10, 3.4f, 18);
            ThunderEffects.drawRing(world, cx, cy + 0.8, cz, 9.8, 84, ThunderEffects.GOLD_SPARK, true);
            world.spawnParticles(ParticleTypes.FLASH, cx, cy + 3.0, cz, 3, 3.0, 1.5, 3.0, 0.0);
        });

        // Wave 3 (Tick 32): Outer Storm Ring (12 Bolts + Cross-Sky Fractal Arcs)
        ThunderScheduler.schedule(32, () -> {
            grantBriefStormShield(user, 45);
            world.playSound(null, cx, cy, cz, SoundEvents.ENTITY_ENDER_DRAGON_GROWL, SoundCategory.PLAYERS, 1.5f, 1.2f);
            world.playSound(null, cx, cy, cz, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 2.2f, 0.8f);
            spawnRingBarrage(world, user, cx, cy, cz, 13.0, 12, 3.2f, 16);
            ThunderEffects.drawRing(world, cx, cy + 1.0, cz, 13.5, 96, ThunderEffects.VIOLET_ARC, true);
        });

        // Finale (Tick 42): Colossal 26-Block Orbital Thunder Pillar slamming down ahead of the player!
        ThunderScheduler.schedule(42, () -> {
            grantBriefStormShield(user, 45);
            double fx = cx + flatFwd.x * 8.5;
            double fz = cz + flatFwd.z * 8.5;

            world.playSound(null, fx, cy, fz, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 2.2f, 0.75f);
            world.playSound(null, fx, cy, fz, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 2.2f, 0.7f);
            world.playSound(null, fx, cy, fz, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 2.5f, 0.75f);

            // 5 simultaneous lightning bolts + colossal orbital pillar!
            for (int k = 0; k < 5; k++) {
                ThunderEffects.spawnLightning(world, fx + (RNG.nextDouble() - 0.5) * 3.0, cy, fz + (RNG.nextDouble() - 0.5) * 3.0, user);
            }
            ThunderEffects.drawOrbitalThunderPillar(world, fx, cy - 1.0, fz, 26.0);
            ThunderEffects.launchFlyingDebris(world, new Vec3d(fx, cy, fz), 6, 26);
            world.createExplosion(user, fx, cy, fz, 5.5f, true, World.ExplosionSourceType.TNT);
            world.spawnParticles(ParticleTypes.FLASH, fx, cy + 3.0, fz, 5, 2.5, 2.5, 2.5, 0.0);
            world.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, fx, cy + 1.5, fz, 3, 1.5, 1.5, 1.5, 0.0);
            ThunderEffects.drawThunderSphereBurst(world, fx, cy + 2.0, fz, 6.5, 140);

            // Annihilate & launch all enemies within 16 blocks!
            Box stormBox = new Box(cx - 16.0, cy - 6.0, cz - 16.0, cx + 16.0, cy + 12.0, cz + 16.0);
            for (LivingEntity victim : world.getEntitiesByClass(LivingEntity.class, stormBox, e -> e != user && e.isAlive())) {
                victim.damage(world.getDamageSources().lightningBolt(), 30.0f);
                Vec3d away = victim.getPos().subtract(cx, cy, cz).normalize().multiply(2.1).add(0, 1.25, 0);
                victim.addVelocity(away.x, away.y, away.z);
                victim.velocityModified = true;
            }
        });
    }

    private void spawnRingBarrage(ServerWorld world, PlayerEntity user, double cx, double cy, double cz,
                                  double radius, int bolts, float blastPower, int debrisCount) {
        for (int i = 0; i < bolts; i++) {
            double ang = (2.0 * Math.PI * i) / bolts + RNG.nextDouble() * 0.25;
            double sx = cx + Math.cos(ang) * radius;
            double sz = cz + Math.sin(ang) * radius;
            ThunderEffects.spawnLightning(world, sx, cy, sz, user);
            if (i % 2 == 0) {
                world.createExplosion(user, sx, cy, sz, blastPower, true, World.ExplosionSourceType.TNT);
            }
            // Fractal sky-to-ground electric arc + sonic boom
            ThunderEffects.drawJaggedBolt(world, new Vec3d(sx, cy + 14.0, sz), new Vec3d(sx, cy, sz), 5, 0.85, false);
            world.spawnParticles(ParticleTypes.SONIC_BOOM, sx, cy + 1.2, sz, 1, 0, 0, 0, 0);
            world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, sx, cy + 1.5, sz, 18, 0.9, 1.4, 0.9, 0.22);
            world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, sx, cy + 1.0, sz, 10, 0.7, 0.9, 0.7, 0.1);
        }
        // Launch flying debris blocks around the ring!
        double sampleAng = RNG.nextDouble() * Math.PI * 2.0;
        ThunderEffects.launchFlyingDebris(world, new Vec3d(cx + Math.cos(sampleAng) * radius, cy, cz + Math.sin(sampleAng) * radius), 4, debrisCount);
    }

    private void carveSlashCorridor(ServerWorld world, Vec3d center, int radius) {
        BlockPos origin = BlockPos.ofFloored(center);
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -1; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (dx * dx + dy * dy + dz * dz > radius * radius + 1) {
                        continue;
                    }
                    BlockPos pos = origin.add(dx, dy, dz);
                    BlockState state = world.getBlockState(pos);
                    if (state.isAir() || !state.getFluidState().isEmpty() || state.hasBlockEntity()) {
                        continue;
                    }
                    float hardness = state.getHardness(world, pos);
                    if (hardness >= 0.0f && hardness < 50.0f) {
                        world.breakBlock(pos, false);
                    }
                }
            }
        }
    }

    private Vec3d safeRight(Vec3d forward) {
        Vec3d right = forward.crossProduct(new Vec3d(0, 1, 0));
        if (right.lengthSquared() < 0.001) {
            return new Vec3d(1, 0, 0);
        }
        return right.normalize();
    }

    private void grantBriefStormShield(LivingEntity entity, int ticks) {
        entity.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, ticks, 4, true, false, false));
        entity.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, ticks + 60, 0, true, false, false));
    }
}
