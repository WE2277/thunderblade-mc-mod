package com.antigravity.thunderblade;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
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
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.List;

public class ThunderSwordItem extends SwordItem {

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
     * Passive aura while holding the sword: swirling electric sparks, soul flames, speed & fire immunity.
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

        if (world.getTime() % 20 == 0) {
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 45, 0, true, false, false));
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 45, 0, true, false, false));
        }

        if (world instanceof ServerWorld serverWorld && world.getTime() % 2 == 0) {
            double t = world.getTime() * 0.28;
            double r = 0.85;
            double px = player.getX() + Math.cos(t) * r;
            double pz = player.getZ() + Math.sin(t) * r;
            double py = player.getY() + 0.3 + ((world.getTime() % 20) * 0.08);
            serverWorld.spawnParticles(ParticleTypes.ELECTRIC_SPARK, px, py, pz, 2, 0.06, 0.06, 0.06, 0.02);

            double px2 = player.getX() + Math.cos(t + Math.PI) * r;
            double pz2 = player.getZ() + Math.sin(t + Math.PI) * r;
            serverWorld.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, px2, player.getY() + 0.45, pz2, 1, 0.03, 0.05, 0.03, 0.01);
            if (world.getTime() % 6 == 0) {
                serverWorld.spawnParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1.0, player.getZ(), 1, 0.5, 0.5, 0.5, 0.01);
            }
        }
    }

    /**
     * Melee strike calls down a real lightning bolt and bursts an electric ring around the victim.
     */
    @Override
    public boolean postHit(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (attacker.getWorld() instanceof ServerWorld serverWorld) {
            grantBriefStormShield(attacker, 25);
            spawnLightning(serverWorld, target.getX(), target.getY(), target.getZ(), attacker);
            spawnElectricRing(serverWorld, target.getX(), target.getY() + 0.5, target.getZ(), 2.2, 24);
            serverWorld.spawnParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY() + 1.0, target.getZ(), 2, 0.3, 0.2, 0.3, 0.0);
            serverWorld.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, SoundCategory.PLAYERS, 0.9f, 1.3f);
        }
        return super.postHit(stack, target, attacker);
    }

    /**
     * Right-click: Thunder Cleave (high-energy lightning beam + block-shattering explosion + particles).
     * Sneak + Right-click: Skyfall Cataclysm (360-degree multi-wave lightning storm + ring crater destruction).
     */
    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (world.isClient()) {
            return TypedActionResult.success(stack, true);
        }

        ServerWorld serverWorld = (ServerWorld) world;
        if (user.isSneaking()) {
            castSkyfallCataclysm(serverWorld, user);
            user.getItemCooldownManager().set(this, 100); // 5 seconds
        } else {
            castThunderCleave(serverWorld, user);
            user.getItemCooldownManager().set(this, 40); // 2 seconds
        }

        if (!user.getAbilities().creativeMode) {
            stack.damage(2, user, LivingEntity.getSlotForHand(hand));
        }

        return TypedActionResult.success(stack, false);
    }

    private void castThunderCleave(ServerWorld world, PlayerEntity user) {
        grantBriefStormShield(user, 35);

        Vec3d start = user.getEyePos();
        Vec3d look = user.getRotationVec(1.0f).normalize();
        double maxRange = 26.0;
        Vec3d end = start.add(look.multiply(maxRange));

        HitResult blockHit = world.raycast(new RaycastContext(
                start, end,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                user
        ));

        Vec3d impact = blockHit.getType() != HitResult.Type.MISS ? blockHit.getPos() : end;
        double dist = start.distanceTo(impact);

        // Charge & sonic launch sound
        world.playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 1.1f, 1.35f);
        world.playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 1.0f, 1.2f);

        // High-energy beam particles + spiraling helix along the ray
        Vec3d right = look.crossProduct(new Vec3d(0, 1, 0));
        if (right.lengthSquared() < 0.001) {
            right = new Vec3d(1, 0, 0);
        } else {
            right = right.normalize();
        }
        Vec3d up = right.crossProduct(look).normalize();

        for (double d = 1.2; d <= dist; d += 0.55) {
            Vec3d p = start.add(look.multiply(d));
            world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 4, 0.14, 0.14, 0.14, 0.05);
            world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, p.x, p.y, p.z, 2, 0.08, 0.08, 0.08, 0.02);

            double angle = d * 1.4;
            Vec3d helix = right.multiply(Math.cos(angle) * 0.65).add(up.multiply(Math.sin(angle) * 0.65));
            Vec3d hp = p.add(helix);
            world.spawnParticles(ParticleTypes.END_ROD, hp.x, hp.y, hp.z, 1, 0.02, 0.02, 0.02, 0.01);

            if (((int) (d * 2)) % 6 == 0) {
                world.spawnParticles(ParticleTypes.SONIC_BOOM, p.x, p.y, p.z, 1, 0, 0, 0, 0);
            }
            if (d > 5.0 && ((int) d) % 6 == 0 && Math.abs(d - Math.floor(d)) < 0.55) {
                spawnLightning(world, p.x, p.y, p.z, user);
            }
        }

        // Impact: real block-destroying thunder explosion + lightning + shockwave particles
        spawnLightning(world, impact.x, impact.y, impact.z, user);
        world.createExplosion(user, impact.x, impact.y, impact.z, 3.8f, true, World.ExplosionSourceType.TNT);
        world.spawnParticles(ParticleTypes.FLASH, impact.x, impact.y + 0.5, impact.z, 2, 0.2, 0.2, 0.2, 0.0);
        world.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, impact.x, impact.y + 0.5, impact.z, 1, 0.3, 0.3, 0.3, 0.0);
        world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, impact.x, impact.y + 1.0, impact.z, 75, 2.2, 1.8, 2.2, 0.25);
        world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, impact.x, impact.y + 0.8, impact.z, 45, 1.8, 1.2, 1.8, 0.14);
        spawnElectricRing(world, impact.x, impact.y + 0.4, impact.z, 4.2, 48);

        // Damage & launch enemies near impact
        Box area = new Box(impact.x - 5.5, impact.y - 4.0, impact.z - 5.5, impact.x + 5.5, impact.y + 4.5, impact.z + 5.5);
        for (LivingEntity victim : world.getEntitiesByClass(LivingEntity.class, area, e -> e != user && e.isAlive())) {
            victim.damage(world.getDamageSources().lightningBolt(), 16.0f);
            Vec3d push = victim.getPos().subtract(impact).normalize().multiply(1.3).add(0, 0.7, 0);
            victim.addVelocity(push.x, push.y, push.z);
            victim.velocityModified = true;
        }
    }

    private void castSkyfallCataclysm(ServerWorld world, PlayerEntity user) {
        grantBriefStormShield(user, 60);

        final double cx = user.getX();
        final double cy = user.getY();
        final double cz = user.getZ();

        // Phase 0: Giant glowing magic circle & charge roar around player
        world.playSound(null, cx, cy, cz, SoundEvents.ENTITY_WARDEN_SONIC_CHARGE, SoundCategory.PLAYERS, 1.5f, 1.2f);
        world.playSound(null, cx, cy, cz, SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 1.4f, 1.4f);
        spawnElectricRing(world, cx, cy + 0.25, cz, 3.2, 40);
        spawnElectricRing(world, cx, cy + 0.25, cz, 6.2, 72);
        world.spawnParticles(ParticleTypes.FLASH, cx, cy + 1.5, cz, 2, 0.5, 0.5, 0.5, 0.0);
        world.spawnParticles(ParticleTypes.END_ROD, cx, cy + 1.2, cz, 60, 2.5, 1.6, 2.5, 0.12);

        if (user instanceof ServerPlayerEntity sp) {
            sp.sendMessage(Text.translatable("message.thunderblade.cataclysm").formatted(Formatting.AQUA, Formatting.BOLD), true);
        }

        // Phase 1 (8 ticks): 4 cardinal lightning bolts + block-shattering explosions
        ThunderScheduler.schedule(8, () -> {
            grantBriefStormShield(user, 45);
            world.playSound(null, cx, cy, cz, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 1.6f, 0.9f);
            for (int i = 0; i < 4; i++) {
                double ang = i * (Math.PI / 2.0);
                double sx = cx + Math.cos(ang) * 5.8;
                double sz = cz + Math.sin(ang) * 5.8;
                strikePillarAndBlast(world, user, sx, cy, sz, 3.2f);
            }
            spawnElectricRing(world, cx, cy + 0.6, cz, 6.5, 80);
        });

        // Phase 2 (16 ticks): 4 diagonal lightning bolts + final shockwave
        ThunderScheduler.schedule(16, () -> {
            grantBriefStormShield(user, 35);
            world.playSound(null, cx, cy, cz, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 2.0f, 0.85f);
            for (int i = 0; i < 4; i++) {
                double ang = (Math.PI / 4.0) + i * (Math.PI / 2.0);
                double sx = cx + Math.cos(ang) * 6.4;
                double sz = cz + Math.sin(ang) * 6.4;
                strikePillarAndBlast(world, user, sx, cy, sz, 3.5f);
            }
            world.spawnParticles(ParticleTypes.FLASH, cx, cy + 2.0, cz, 3, 1.5, 1.0, 1.5, 0.0);
            world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, cx, cy + 1.5, cz, 120, 5.5, 2.5, 5.5, 0.3);
            world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, cx, cy + 1.2, cz, 80, 5.0, 2.0, 5.0, 0.18);

            Box stormBox = new Box(cx - 11.0, cy - 5.0, cz - 11.0, cx + 11.0, cy + 8.0, cz + 11.0);
            for (LivingEntity victim : world.getEntitiesByClass(LivingEntity.class, stormBox, e -> e != user && e.isAlive())) {
                victim.damage(world.getDamageSources().lightningBolt(), 22.0f);
                Vec3d away = victim.getPos().subtract(cx, cy, cz).normalize().multiply(1.8).add(0, 1.0, 0);
                victim.addVelocity(away.x, away.y, away.z);
                victim.velocityModified = true;
            }
        });
    }

    private void strikePillarAndBlast(ServerWorld world, PlayerEntity user, double x, double y, double z, float power) {
        spawnLightning(world, x, y, z, user);
        world.createExplosion(user, x, y, z, power, true, World.ExplosionSourceType.TNT);
        for (double h = 0.0; h <= 8.0; h += 0.8) {
            world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, x, y + h, z, 6, 0.35, 0.2, 0.35, 0.08);
            world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, x, y + h, z, 3, 0.25, 0.2, 0.25, 0.03);
        }
        world.spawnParticles(ParticleTypes.SONIC_BOOM, x, y + 1.2, z, 1, 0, 0, 0, 0);
        world.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, x, y + 0.5, z, 1, 0.2, 0.2, 0.2, 0.0);
    }

    private void spawnLightning(ServerWorld world, double x, double y, double z, LivingEntity channeler) {
        LightningEntity bolt = EntityType.LIGHTNING_BOLT.create(world);
        if (bolt != null) {
            bolt.refreshPositionAfterTeleport(x, y, z);
            bolt.setCosmetic(false);
            if (channeler instanceof ServerPlayerEntity sp) {
                bolt.setChanneler(sp);
            }
            world.spawnEntity(bolt);
        }
    }

    private void spawnElectricRing(ServerWorld world, double cx, double cy, double cz, double radius, int points) {
        for (int i = 0; i < points; i++) {
            double ang = (2.0 * Math.PI * i) / points;
            double px = cx + Math.cos(ang) * radius;
            double pz = cz + Math.sin(ang) * radius;
            world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, px, cy, pz, 2, 0.05, 0.15, 0.05, 0.04);
            if (i % 2 == 0) {
                world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, px, cy + 0.1, pz, 1, 0.03, 0.08, 0.03, 0.02);
            }
            if (i % 4 == 0) {
                world.spawnParticles(ParticleTypes.END_ROD, px, cy + 0.3, pz, 1, 0.02, 0.1, 0.02, 0.01);
            }
        }
    }

    private void grantBriefStormShield(LivingEntity entity, int ticks) {
        entity.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, ticks, 4, true, false, false));
        entity.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, ticks + 40, 0, true, false, false));
    }
}
