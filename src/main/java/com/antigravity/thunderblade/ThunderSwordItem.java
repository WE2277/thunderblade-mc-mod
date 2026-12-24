package com.antigravity.thunderblade;

import com.antigravity.thunderblade.network.ThunderVfxPayload;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolMaterial;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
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
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

public class ThunderSwordItem extends SwordItem {
    private static final Random RNG = new Random();

    private static final int COL_CYAN = 0x00F0FF;
    private static final int COL_GOLD = 0xFFD93D;
    private static final int COL_VIOLET = 0x9D4EDD;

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
        tooltip.add(Text.translatable("tooltip.thunderblade.thunder_sword.skill3").formatted(Formatting.RED));
    }

    /**
     * Lightweight server passive buffs (the 3D passive rune & arcs render locally on the GPU!).
     */
    @Override
    public void inventoryTick(ItemStack stack, World world, Entity entity, int slot, boolean selected) {
        super.inventoryTick(stack, world, entity, slot, selected);
        if (world.isClient() || !(entity instanceof PlayerEntity player)) {
            return;
        }
        boolean holding = selected || player.getOffHandStack() == stack;
        if (holding && world.getTime() % 20 == 0) {
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 50, 1, true, false, false));
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 50, 0, true, false, false));
        }
    }

    /**
     * Melee Hit: crisp 3D glowing crescent slash + 3D branching Chain Lightning jumping across 4 enemies + camera shake!
     */
    @Override
    public boolean postHit(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (attacker.getWorld() instanceof ServerWorld serverWorld) {
            grantBriefStormShield(attacker, 30);

            Vec3d look = attacker.getRotationVec(1.0f).normalize();
            Vec3d origin = attacker.getEyePos().subtract(0, 0.3, 0);

            ThunderVfxPayload.broadcast(serverWorld, origin, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_CRESCENT_SLASH,
                    origin.x, origin.y, origin.z,
                    look.x, look.y, look.z,
                    2.6f, 8, COL_CYAN, RNG.nextLong()
            ));
            ThunderVfxPayload.sendShake(serverWorld, target.getPos(), 0.28f, 3.0f, 18.0);
            ThunderEffects.spawnLightning(serverWorld, target.getX(), target.getY(), target.getZ(), attacker);
            serverWorld.spawnParticles(ParticleTypes.FLASH, target.getX(), target.getY() + 1.0, target.getZ(), 1, 0, 0, 0, 0);
            serverWorld.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 0.9f, 1.85f);
            serverWorld.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, SoundCategory.PLAYERS, 0.95f, 1.35f);

            Set<Entity> hit = new HashSet<>();
            hit.add(attacker);
            hit.add(target);
            LivingEntity current = target;
            for (int jump = 0; jump < 4; jump++) {
                Box search = current.getBoundingBox().expand(8.0);
                List<LivingEntity> candidates = serverWorld.getEntitiesByClass(
                        LivingEntity.class, search, e -> e.isAlive() && !hit.contains(e)
                );
                if (candidates.isEmpty()) break;
                LivingEntity next = candidates.get(0);
                hit.add(next);

                Vec3d a = current.getEyePos();
                Vec3d b = next.getEyePos();
                ThunderVfxPayload.broadcast(serverWorld, a, new ThunderVfxPayload(
                        ThunderVfxPayload.TYPE_LIGHTNING_ARC,
                        a.x, a.y, a.z, b.x, b.y, b.z,
                        0.15f, 10, jump % 2 == 0 ? COL_CYAN : COL_GOLD, RNG.nextLong()
                ));
                ThunderEffects.spawnLightning(serverWorld, next.getX(), next.getY(), next.getZ(), attacker);
                next.damage(serverWorld.getDamageSources().lightningBolt(), 12.0f);
                current = next;
            }
        }
        return super.postHit(stack, target, attacker);
    }

    /**
     * v4.0 Cataclysm Controls (100% mobile-friendly, zero extra keybinds!):
     * 1. Sneak + Right-Click (no active domain): DOMAIN EXPANSION (领域展开 · 终焉雷狱) — 72-block 3D Barrier Dome + Flight + Auto Sky Lightning!
     * 2. Sneak + Right-Click (inside active domain) OR Jump + Right-Click (anytime): ORBITAL EXTINCTION CANNON (神罚 · 天基雷神陨星炮) — 96-block Beam + 36-block Meteor Crater!
     * 3. Ground Right-Click: Flashstep Thunderclap (霹雳一闪 · 瞬雷居合斩) — 13.5-block blink dash + delayed anime sheathe blast!
     */
    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (world.isClient()) {
            return TypedActionResult.success(stack, true);
        }

        ServerWorld serverWorld = (ServerWorld) world;
        boolean domainActive = DomainManager.hasActiveDomain(user.getUuid());

        if (user.isSneaking()) {
            if (!domainActive) {
                castDomainExpansion(serverWorld, user);
                user.getItemCooldownManager().set(this, 30); // 1.5s so you can immediately fire the Domain Finisher!
            } else {
                castOrbitalExtinctionCannon(serverWorld, user, true);
                user.getItemCooldownManager().set(this, 90); // 4.5s
            }
        } else if (!user.isOnGround() && !user.isTouchingWater()) {
            castOrbitalExtinctionCannon(serverWorld, user, domainActive);
            user.getItemCooldownManager().set(this, 90); // 4.5s
        } else {
            castFlashstepThunderclap(serverWorld, user);
            user.getItemCooldownManager().set(this, 24); // 1.2s fast combo dash!
        }

        if (!user.getAbilities().creativeMode) {
            stack.damage(2, user, LivingEntity.getSlotForHand(hand));
        }

        return TypedActionResult.success(stack, false);
    }

    /**
     * SKILL 1 (Ground Right-Click): 霹雳一闪 · 瞬雷居合斩
     */
    private void castFlashstepThunderclap(ServerWorld world, PlayerEntity user) {
        grantBriefStormShield(user, 45);
        user.fallDistance = 0.0f;

        Vec3d start = user.getPos().add(0, 1.0, 0);
        Vec3d look = user.getRotationVec(1.0f).normalize();
        double dashDist = 13.5;
        Vec3d targetEye = user.getEyePos().add(look.multiply(dashDist));

        HitResult hit = world.raycast(new RaycastContext(
                user.getEyePos(), targetEye,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                user
        ));

        Vec3d dest;
        if (hit.getType() != HitResult.Type.MISS) {
            dest = hit.getPos().subtract(look.multiply(0.9));
        } else {
            dest = user.getPos().add(look.multiply(dashDist));
        }
        Vec3d endCenter = dest.add(0, 1.0, 0);

        List<LivingEntity> slicedEnemies = new ArrayList<>();
        Box pathBox = new Box(start, endCenter).expand(3.0);
        for (LivingEntity mob : world.getEntitiesByClass(LivingEntity.class, pathBox, e -> e != user && e.isAlive())) {
            slicedEnemies.add(mob);
            mob.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 30, 3));
            mob.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 30, 0));
        }

        world.playSound(null, start.x, start.y, start.z, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 1.2f, 1.9f);
        world.playSound(null, start.x, start.y, start.z, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 1.1f, 1.55f);
        world.playSound(null, endCenter.x, endCenter.y, endCenter.z, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, SoundCategory.PLAYERS, 1.2f, 1.3f);

        user.teleport(world, dest.x, dest.y + 0.15, dest.z, Set.of(), user.getYaw(), user.getPitch());
        user.setVelocity(look.multiply(0.45).add(0, 0.15, 0));
        user.velocityModified = true;

        if (user instanceof ServerPlayerEntity sp) {
            sp.sendMessage(Text.translatable("message.thunderblade.flashstep").formatted(Formatting.GOLD, Formatting.BOLD), true);
        }

        ThunderVfxPayload.sendShake(world, endCenter, 0.55f, 16.0f, 32.0);
        ThunderVfxPayload.broadcast(world, start, new ThunderVfxPayload(
                ThunderVfxPayload.TYPE_SHOCKWAVE_RING,
                start.x, start.y - 0.9, start.z, 0, 0, 0,
                4.2f, 12, COL_GOLD, RNG.nextLong()
        ));
        ThunderVfxPayload.broadcast(world, start, new ThunderVfxPayload(
                ThunderVfxPayload.TYPE_LIGHTNING_ARC,
                start.x, start.y, start.z, endCenter.x, endCenter.y, endCenter.z,
                0.28f, 14, COL_GOLD, RNG.nextLong()
        ));
        ThunderVfxPayload.broadcast(world, start, new ThunderVfxPayload(
                ThunderVfxPayload.TYPE_LIGHTNING_ARC,
                start.x, start.y + 0.4, start.z, endCenter.x, endCenter.y + 0.4, endCenter.z,
                0.18f, 14, COL_CYAN, RNG.nextLong()
        ));
        ThunderVfxPayload.broadcast(world, endCenter, new ThunderVfxPayload(
                ThunderVfxPayload.TYPE_CRESCENT_SLASH,
                endCenter.x, endCenter.y, endCenter.z, look.x, look.y, look.z,
                4.2f, 11, COL_GOLD, RNG.nextLong()
        ));
        world.spawnParticles(ParticleTypes.FLASH, endCenter.x, endCenter.y, endCenter.z, 2, 0.4, 0.4, 0.4, 0.0);

        final Vec3d blastSpot = endCenter.add(look.multiply(2.8));
        ThunderScheduler.schedule(5, () -> {
            grantBriefStormShield(user, 35);
            ThunderVfxPayload.sendShake(world, blastSpot, 0.65f, 8.0f, 36.0);
            world.playSound(null, blastSpot.x, blastSpot.y, blastSpot.z, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 1.7f, 1.15f);
            world.playSound(null, blastSpot.x, blastSpot.y, blastSpot.z, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 1.3f, 0.95f);

            ThunderEffects.spawnLightning(world, blastSpot.x, blastSpot.y, blastSpot.z, user);
            ThunderEffects.launchFlyingDebris(world, blastSpot, 4, 12);
            world.createExplosion(user, blastSpot.x, blastSpot.y, blastSpot.z, 3.6f, true, World.ExplosionSourceType.TNT);
            ThunderVfxPayload.broadcast(world, blastSpot, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_SHOCKWAVE_RING,
                    blastSpot.x, blastSpot.y - 0.6, blastSpot.z, 0, 0, 0,
                    6.8f, 14, COL_CYAN, RNG.nextLong()
            ));
            ThunderVfxPayload.broadcast(world, blastSpot, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_CROSS_SLASH_STORM,
                    blastSpot.x, blastSpot.y + 0.5, blastSpot.z, 0, 0, 0,
                    3.8f, 12, COL_GOLD, RNG.nextLong()
            ));
            world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, blastSpot.x, blastSpot.y + 0.5, blastSpot.z, 55, 2.2, 1.5, 2.2, 0.25);

            for (LivingEntity mob : slicedEnemies) {
                if (!mob.isAlive()) continue;
                ThunderEffects.spawnLightning(world, mob.getX(), mob.getY(), mob.getZ(), user);
                ThunderVfxPayload.broadcast(world, mob.getPos(), new ThunderVfxPayload(
                        ThunderVfxPayload.TYPE_LIGHTNING_ARC,
                        mob.getX(), mob.getY() + 14.0, mob.getZ(),
                        mob.getX(), mob.getY(), mob.getZ(),
                        0.22f, 10, COL_GOLD, RNG.nextLong()
                ));
                mob.damage(world.getDamageSources().lightningBolt(), 20.0f);
                mob.addVelocity(0, 0.85, 0);
                mob.velocityModified = true;
            }
        });
    }

    /**
     * SKILL 2 (Sneak + Right-Click): 🌌 领域展开 · 终焉雷狱 (Domain Expansion: Sanctuary of Infinite Thunder)
     * Encloses a colossal 72-block-diameter (radius 36) hemisphere of glowing violet-cyan energy,
     * 12 sky-piercing 52-block pillars, giant ground hexagram rune, full-screen anime Title card,
     * temporary flight inside the domain, and continuous guaranteed-hit sky lightning on every enemy!
     */
    private void castDomainExpansion(ServerWorld world, PlayerEntity user) {
        grantBriefStormShield(user, 100);
        user.fallDistance = 0.0f;

        final double cx = user.getX();
        final double cy = user.getY();
        final double cz = user.getZ();
        final Vec3d center = new Vec3d(cx, cy, cz);

        // Darken the heavens with a dramatic roaring thunderstorm!
        world.setWeather(0, 380, true, true);

        // Register active Domain (grants domain flight & continuous guaranteed-hit strikes!)
        if (user instanceof ServerPlayerEntity sp) {
            DomainManager.activateDomain(world, sp);
            sendFullScreenTitle(
                    world, center, 90.0,
                    Text.literal("⚡ 领 域 展 开 ⚡").formatted(Formatting.LIGHT_PURPLE, Formatting.BOLD),
                    Text.literal("「 终 焉 雷 狱 · 天 穹 裁 决 」").formatted(Formatting.AQUA, Formatting.BOLD),
                    4, 38, 16
            );
            sp.sendMessage(Text.translatable("message.thunderblade.domain_open").formatted(Formatting.LIGHT_PURPLE, Formatting.BOLD), true);
        }

        // Majestic hover lift so the caster rises into their newly expanded world!
        user.setVelocity(0, 0.72, 0);
        user.velocityModified = true;

        // Stage 1 (Tick 0): Charge vacuum + sound layers + launch the 72-block expanding 3D Domain Dome!
        ThunderVfxPayload.sendShake(world, center, 0.55f, -12.0f, 96.0);
        world.playSound(null, cx, cy, cz, SoundEvents.ENTITY_WARDEN_SONIC_CHARGE, SoundCategory.PLAYERS, 2.4f, 0.85f);
        world.playSound(null, cx, cy, cz, SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 2.4f, 1.35f);
        world.playSound(null, cx, cy, cz, SoundEvents.ENTITY_ENDER_DRAGON_GROWL, SoundCategory.PLAYERS, 1.8f, 0.9f);

        ThunderVfxPayload.broadcast(world, center, new ThunderVfxPayload(
                ThunderVfxPayload.TYPE_DOMAIN_DOME,
                cx, cy, cz, 0, 0, 0,
                DomainManager.DOMAIN_RADIUS, DomainManager.DOMAIN_DURATION_TICKS, COL_VIOLET, RNG.nextLong()
        ));
        ThunderVfxPayload.broadcast(world, center, new ThunderVfxPayload(
                ThunderVfxPayload.TYPE_SHOCKWAVE_RING,
                cx, cy + 0.3, cz, 0, 0, 0,
                DomainManager.DOMAIN_RADIUS, 24, COL_CYAN, RNG.nextLong()
        ));
        world.spawnParticles(ParticleTypes.FLASH, cx, cy + 2.5, cz, 5, 1.8, 1.8, 1.8, 0.0);

        // Stage 2 (Tick 8): Barrier snaps fully open — massive FOV expansion + 12 perimeter thunder strikes!
        ThunderScheduler.schedule(8, () -> {
            ThunderVfxPayload.sendShake(world, center, 0.92f, 20.0f, 110.0);
            world.playSound(null, cx, cy, cz, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 2.6f, 0.72f);
            world.playSound(null, cx, cy, cz, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 3.0f, 0.75f);

            ThunderVfxPayload.broadcast(world, center, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_SHOCKWAVE_RING,
                    cx, cy + 0.5, cz, 0, 0, 0,
                    DomainManager.DOMAIN_RADIUS * 1.05f, 22, COL_GOLD, RNG.nextLong()
            ));

            // 8 dramatic real lightning bolts around the inner ring + push/damage nearby enemies
            for (int i = 0; i < 8; i++) {
                double a = (Math.PI * 2.0 * i) / 8.0;
                double bx = cx + Math.cos(a) * 14.0;
                double bz = cz + Math.sin(a) * 14.0;
                ThunderEffects.spawnLightning(world, bx, cy, bz, user);
            }

            Box knockBox = new Box(cx - 36.0, cy - 8.0, cz - 36.0, cx + 36.0, cy + 24.0, cz + 36.0);
            for (LivingEntity mob : world.getEntitiesByClass(LivingEntity.class, knockBox, e -> e != user && e.isAlive())) {
                mob.damage(world.getDamageSources().lightningBolt(), 24.0f);
                mob.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 100, 3));
                mob.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 200, 0));
            }
        });
    }

    /**
     * SKILL 3 (Sneak+Right-Click inside Domain OR Jump+Right-Click anytime):
     * ☄️ 神罚 · 天基雷神陨星炮 (Orbital Thunder Extinction Cannon)
     * Summons a 17-block rotating plasma sun 52 blocks in the sky, pulls in 10 giant lightning arcs,
     * then fires a 96-block-tall 12-block-wide Extinction Beam that carves a 36-block-diameter meteor crater
     * and deals 200 apocalyptic damage across a 44-block blast zone!
     */
    private void castOrbitalExtinctionCannon(ServerWorld world, PlayerEntity user, boolean domainOverdrive) {
        grantBriefStormShield(user, 100);
        user.fallDistance = 0.0f;

        Vec3d target = findGroundZeroTarget(world, user, 52.0);
        final double tx = target.x;
        final double ty = target.y;
        final double tz = target.z;
        final Vec3d groundZero = new Vec3d(tx, ty, tz);

        // Darken sky if not already storming
        world.setWeather(0, 260, true, true);

        // Full-screen anime boss-tier Title card!
        sendFullScreenTitle(
                world, groundZero, 110.0,
                Text.literal(domainOverdrive ? "☄️ 领 域 终 结 · 神 罚 降 临 ☄️" : "☄️ 神 罚 降 临 ☄️")
                        .formatted(Formatting.GOLD, Formatting.BOLD),
                Text.literal("「 天 基 雷 神 陨 星 炮 · 夷 为 平 地 」").formatted(Formatting.RED, Formatting.BOLD),
                3, 36, 16
        );
        if (user instanceof ServerPlayerEntity sp) {
            sp.sendMessage(Text.translatable("message.thunderblade.extinction").formatted(Formatting.RED, Formatting.BOLD), true);
        }

        // === PHASE 1 (Tick 0 - 22, ~1.1s): SKY PLASMA SUN CHARGE (天基雷核蓄能) ===
        ThunderVfxPayload.sendShake(world, groundZero, 0.52f, -15.0f, 115.0);
        world.playSound(null, tx, ty + 18.0, tz, SoundEvents.ENTITY_WARDEN_SONIC_CHARGE, SoundCategory.PLAYERS, 3.0f, 0.72f);
        world.playSound(null, tx, ty + 18.0, tz, SoundEvents.ENTITY_WITHER_SPAWN, SoundCategory.PLAYERS, 1.6f, 1.35f);
        world.playSound(null, tx, ty, tz, SoundEvents.BLOCK_BEACON_POWER_SELECT, SoundCategory.PLAYERS, 2.4f, 0.65f);

        float orbRadius = domainOverdrive ? 9.5f : 8.2f;
        ThunderVfxPayload.broadcast(world, groundZero, new ThunderVfxPayload(
                ThunderVfxPayload.TYPE_ORBITAL_METEOR_CHARGE,
                tx, ty, tz,
                0, 52.0, 0, // skyHeight = 52 blocks above ground zero!
                orbRadius, 24, COL_GOLD, RNG.nextLong()
        ));

        // Mid-charge warning rumble at tick 12
        ThunderScheduler.schedule(12, () -> {
            ThunderVfxPayload.sendShake(world, groundZero, 0.65f, -10.0f, 115.0);
            world.playSound(null, tx, ty + 10.0, tz, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 2.8f, 1.25f);
            world.spawnParticles(ParticleTypes.FLASH, tx, ty + 48.0, tz, 4, 3.0, 3.0, 3.0, 0.0);
        });

        // === PHASE 2 (Tick 23): APOCALYPTIC EXTINCTION IMPACT! ===
        final int craterRadius = domainOverdrive ? 20 : 18; // 36 to 40 blocks diameter crater!
        final int craterDepth = domainOverdrive ? 14 : 12;
        final float nukeVfxRadius = domainOverdrive ? 48.0f : 44.0f;

        ThunderScheduler.schedule(23, () -> {
            grantBriefStormShield(user, 90);

            // MAXIMUM CAMERA SHAKE + EXPLOSIVE FOV BLAST!
            ThunderVfxPayload.sendShake(world, groundZero, 1.0f, 26.0f, 130.0);

            // 5-Layer Apocalyptic Sound Design!
            world.playSound(null, tx, ty, tz, SoundEvents.ENTITY_ENDER_DRAGON_GROWL, SoundCategory.PLAYERS, 2.6f, 0.65f);
            world.playSound(null, tx, ty, tz, SoundEvents.ENTITY_WITHER_SPAWN, SoundCategory.PLAYERS, 2.2f, 0.75f);
            world.playSound(null, tx, ty, tz, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 3.2f, 0.55f);
            world.playSound(null, tx, ty, tz, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 3.2f, 0.55f);
            world.playSound(null, tx, ty, tz, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 3.6f, 0.62f);

            // Colossal 96-block Extinction Beam + 3 nested 44-block 3D Nuke Shockwave Spheres!
            ThunderVfxPayload.broadcast(world, groundZero, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_NUKE_SPHERE_DETONATION,
                    tx, ty, tz, 0, 0, 0,
                    nukeVfxRadius, 46, COL_CYAN, RNG.nextLong()
            ));
            ThunderVfxPayload.broadcast(world, groundZero, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_CROSS_SLASH_STORM,
                    tx, ty + 6.0, tz, 0, 0, 0,
                    20.0f, 28, COL_GOLD, RNG.nextLong()
            ));

            // Launch 34 real flying terrain boulders BEFORE carving so real grass/stone flies into the sky!
            ThunderEffects.launchFlyingDebris(world, groundZero, 12, 34);

            // Fast, mobile-friendly, zero-item-lag 36-40 block diameter Meteor Crater!
            carveMeteorCrater(world, BlockPos.ofFloored(tx, ty, tz), craterRadius, craterDepth);

            // Center + 6 perimeter real explosions for dramatic smoke, fire & knockback
            world.createExplosion(user, tx, ty + 1.0, tz, 5.2f, true, World.ExplosionSourceType.TNT);
            for (int i = 0; i < 6; i++) {
                double a = (Math.PI * 2.0 * i) / 6.0;
                double ex = tx + Math.cos(a) * (craterRadius * 0.58);
                double ez = tz + Math.sin(a) * (craterRadius * 0.58);
                world.createExplosion(user, ex, ty, ez, 4.2f, true, World.ExplosionSourceType.TNT);
            }

            // 10 real sky LightningEntity bolts hammering the blast zone!
            for (int k = 0; k < 10; k++) {
                double a = (Math.PI * 2.0 * k) / 10.0;
                double dist = 2.0 + RNG.nextDouble() * (craterRadius * 0.85);
                ThunderEffects.spawnLightning(world, tx + Math.cos(a) * dist, ty, tz + Math.sin(a) * dist, user);
            }

            world.spawnParticles(ParticleTypes.FLASH, tx, ty + 6.0, tz, 10, 5.0, 5.0, 5.0, 0.0);
            world.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, tx, ty + 3.0, tz, 8, 5.5, 3.0, 5.5, 0.0);
            world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, tx, ty + 5.0, tz, 180, 12.0, 8.0, 12.0, 0.45);

            // Annihilate everything within 44 blocks with 200.0f apocalyptic lightning damage!
            double dmgR = domainOverdrive ? 48.0 : 44.0;
            Box blastBox = new Box(tx - dmgR, ty - 18.0, tz - dmgR, tx + dmgR, ty + 36.0, tz + dmgR);
            for (LivingEntity victim : world.getEntitiesByClass(LivingEntity.class, blastBox, e -> e != user && e.isAlive())) {
                double dist = victim.getPos().distanceTo(groundZero);
                if (dist > dmgR) continue;
                float falloff = (float) Math.max(0.35, 1.0 - (dist / dmgR) * 0.65);
                victim.damage(world.getDamageSources().lightningBolt(), 200.0f * falloff);
                victim.setOnFireFor(8);
                Vec3d away = victim.getPos().subtract(groundZero);
                if (away.lengthSquared() < 0.05) away = new Vec3d(1, 0, 0);
                Vec3d push = away.normalize().multiply(3.2 * falloff).add(0, 1.9 * falloff, 0);
                victim.addVelocity(push.x, push.y, push.z);
                victim.velocityModified = true;
            }
        });

        // Secondary aftershock rumble & shockwave 12 ticks later!
        ThunderScheduler.schedule(35, () -> {
            ThunderVfxPayload.sendShake(world, groundZero, 0.68f, 10.0f, 115.0);
            world.playSound(null, tx, ty, tz, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 3.0f, 0.58f);
            ThunderVfxPayload.broadcast(world, groundZero, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_SHOCKWAVE_RING,
                    tx, ty + 0.4, tz, 0, 0, 0,
                    nukeVfxRadius * 1.15f, 22, COL_VIOLET, RNG.nextLong()
            ));
        });
    }

    /**
     * Picks the exact ground-zero coordinates along the player's gaze (up to maxDist blocks).
     * If aiming into open sky, projects forward and snaps down to the terrain surface so the orbital cannon always hits the earth!
     */
    private Vec3d findGroundZeroTarget(ServerWorld world, PlayerEntity user, double maxDist) {
        Vec3d eye = user.getEyePos();
        Vec3d look = user.getRotationVec(1.0f).normalize();
        Vec3d far = eye.add(look.multiply(maxDist));

        HitResult hit = world.raycast(new RaycastContext(
                eye, far,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.ANY,
                user
        ));
        if (hit.getType() != HitResult.Type.MISS) {
            return hit.getPos();
        }

        // Aiming above horizon: project 32 blocks forward horizontally and snap to surface height
        Vec3d flatFwd = new Vec3d(look.x, 0, look.z);
        if (flatFwd.lengthSquared() < 0.01) flatFwd = new Vec3d(1, 0, 0);
        else flatFwd = flatFwd.normalize();

        double px = user.getX() + flatFwd.x * 32.0;
        double pz = user.getZ() + flatFwd.z * 32.0;
        int surfaceY = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(px), (int) Math.floor(pz));
        return new Vec3d(px, surfaceY, pz);
    }

    /**
     * Carves an organic, bowl-shaped 36-40 block diameter meteor crater at ultra-high speed with ZERO item-drop lag!
     * Preserves bedrock, obsidian, fluids, and chests/block entities; scorches the crater floor with magma & fire.
     */
    private void carveMeteorCrater(ServerWorld world, BlockPos center, int radius, int depth) {
        BlockPos.Mutable mutable = new BlockPos.Mutable();
        double invR2 = 1.0 / (radius * radius);
        double invD2 = 1.0 / (depth * depth);

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                double horizNorm = (dx * dx + dz * dz) * invR2;
                if (horizNorm > 1.08) continue;

                // Subtle deterministic organic irregularity so the rim looks like a real meteor impact!
                double angleNoise = Math.sin(dx * 0.45) * Math.cos(dz * 0.45) * 0.09;
                double effectiveHoriz = horizNorm + angleNoise;
                if (effectiveHoriz > 1.0) continue;

                // Clear upward sky column too (shatters trees, hills, towers above ground zero!)
                int maxUp = (int) Math.ceil((1.0 - effectiveHoriz) * (radius * 0.9));
                int minDown = -(int) Math.ceil(Math.sqrt(Math.max(0.0, 1.0 - effectiveHoriz)) * depth);

                for (int dy = minDown; dy <= maxUp; dy++) {
                    if (dy < 0) {
                        double ellip = effectiveHoriz + (dy * dy) * invD2;
                        if (ellip > 1.0) continue;
                    }
                    mutable.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (mutable.getY() <= world.getBottomY() + 1) continue;

                    BlockState state = world.getBlockState(mutable);
                    if (state.isAir() || !state.getFluidState().isEmpty() || state.hasBlockEntity()) continue;
                    float hardness = state.getHardness(world, mutable);
                    if (hardness < 0.0f || hardness >= 50.0f) continue; // Keep bedrock / obsidian

                    world.setBlockState(mutable, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
                }

                // Scorch crater floor with sparse glowing Magma & Fire patches!
                if (effectiveHoriz < 0.82 && RNG.nextFloat() < 0.14f) {
                    mutable.set(center.getX() + dx, center.getY() + minDown - 1, center.getZ() + dz);
                    BlockState floor = world.getBlockState(mutable);
                    if (!floor.isAir() && floor.getFluidState().isEmpty() && !floor.hasBlockEntity()) {
                        float h = floor.getHardness(world, mutable);
                        if (h >= 0.0f && h < 50.0f) {
                            if (RNG.nextFloat() < 0.45f) {
                                world.setBlockState(mutable, Blocks.MAGMA_BLOCK.getDefaultState(), Block.NOTIFY_LISTENERS);
                            }
                            mutable.set(center.getX() + dx, center.getY() + minDown, center.getZ() + dz);
                            if (world.getBlockState(mutable).isAir()) {
                                world.setBlockState(mutable, Blocks.FIRE.getDefaultState(), Block.NOTIFY_LISTENERS);
                            }
                        }
                    }
                }
            }
        }
    }

    private void sendFullScreenTitle(ServerWorld world, Vec3d origin, double range,
                                     Text title, Text subtitle, int fadeIn, int stay, int fadeOut) {
        double rangeSq = range * range;
        for (ServerPlayerEntity sp : world.getPlayers()) {
            if (sp.squaredDistanceTo(origin) <= rangeSq) {
                sp.networkHandler.sendPacket(new TitleFadeS2CPacket(fadeIn, stay, fadeOut));
                sp.networkHandler.sendPacket(new TitleS2CPacket(title));
                sp.networkHandler.sendPacket(new SubtitleS2CPacket(subtitle));
            }
        }
    }

    private void grantBriefStormShield(LivingEntity entity, int ticks) {
        entity.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, ticks, 4, true, false, false));
        entity.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, ticks + 60, 0, true, false, false));
    }
}
