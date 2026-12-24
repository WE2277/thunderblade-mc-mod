package com.antigravity.thunderblade;

import com.antigravity.thunderblade.network.ThunderVfxPayload;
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
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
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
        tooltip.add(Text.translatable("tooltip.thunderblade.thunder_sword.skill2").formatted(Formatting.YELLOW));
        tooltip.add(Text.translatable("tooltip.thunderblade.thunder_sword.skill3").formatted(Formatting.LIGHT_PURPLE));
    }

    /**
     * Lightweight server passive buffs (the gorgeous 3D passive rune & arcs render locally on the GPU!).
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

            // 3D glowing crescent slash mesh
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

            // 3D GPU Chain Lightning across up to 4 nearby enemies!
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
     * 3 Anime Signature Skills — all mobile-friendly (no extra PC keybinds needed!):
     * 1. Sneak + Right-Click: Musou no Raijin (Sky-Splitting Judgment Ultimate)
     * 2. Airborne + Right-Click: Cataclysmic Sundering Slam (18-block thunder canyon + flying debris)
     * 3. Ground Right-Click: Flashstep Thunderclap (Zenitsu-style lightning blink-dash + delayed explosion!)
     */
    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (world.isClient()) {
            return TypedActionResult.success(stack, true);
        }

        ServerWorld serverWorld = (ServerWorld) world;
        if (user.isSneaking()) {
            castMusouNoRaijin(serverWorld, user);
            user.getItemCooldownManager().set(this, 100); // 5.0s
        } else if (!user.isOnGround() && !user.isTouchingWater()) {
            castCataclysmicSlam(serverWorld, user);
            user.getItemCooldownManager().set(this, 50); // 2.5s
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
     * SKILL 1 (Right-Click): 霹雳一闪 · 瞬雷居合斩
     * Instant 13-block lightning blink-dash leaving a massive golden-cyan 3D jagged lightning trail,
     * a 155-degree 3D crescent slash at the end, and a 0.25s delayed anime "sheathe" thunder detonation!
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

        // Collect all enemies sliced along the dash corridor
        List<LivingEntity> slicedEnemies = new ArrayList<>();
        Box pathBox = new Box(start, endCenter).expand(3.0);
        for (LivingEntity mob : world.getEntitiesByClass(LivingEntity.class, pathBox, e -> e != user && e.isAlive())) {
            slicedEnemies.add(mob);
            mob.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 30, 3));
            mob.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 30, 0));
        }

        // Layered katana-unsheathe + high-voltage snap sound
        world.playSound(null, start.x, start.y, start.z, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 1.2f, 1.9f);
        world.playSound(null, start.x, start.y, start.z, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 1.1f, 1.55f);
        world.playSound(null, endCenter.x, endCenter.y, endCenter.z, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, SoundCategory.PLAYERS, 1.2f, 1.3f);

        // Teleport the player in a blinding lightning flash!
        user.teleport(world, dest.x, dest.y + 0.15, dest.z, Set.of(), user.getYaw(), user.getPitch());
        user.setVelocity(look.multiply(0.45).add(0, 0.15, 0));
        user.velocityModified = true;

        if (user instanceof ServerPlayerEntity sp) {
            sp.sendMessage(Text.translatable("message.thunderblade.flashstep").formatted(Formatting.GOLD, Formatting.BOLD), true);
        }

        // Camera FOV punch + crisp shake!
        ThunderVfxPayload.sendShake(world, endCenter, 0.55f, 16.0f, 32.0);

        // GPU 3D VFX: Takeoff ground shockwave + triple intertwined golden/cyan 3D jagged bolts + finishing 3D crescent slash!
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

        // 0.25s (5 ticks) DELAYED ANIME "SHEATHE" DETONATION!
        final Vec3d blastSpot = endCenter.add(look.multiply(2.8));
        ThunderScheduler.schedule(5, () -> {
            grantBriefStormShield(user, 35);
            ThunderVfxPayload.sendShake(world, blastSpot, 0.65f, 8.0f, 36.0);
            world.playSound(null, blastSpot.x, blastSpot.y, blastSpot.z, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 1.7f, 1.15f);
            world.playSound(null, blastSpot.x, blastSpot.y, blastSpot.z, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 1.3f, 0.95f);

            // Real block destruction + flying debris + 3D shockwave + cross slashes!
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

            // Detonate all enemies sliced during the dash!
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
     * SKILL 2 (Airborne Right-Click): 惊蛰破岳 · 雷霆裂地斩
     * Slams straight down into the earth and rips open an 18-block thunder canyon with ascending 3D plasma pillars & flying boulders!
     */
    private void castCataclysmicSlam(ServerWorld world, PlayerEntity user) {
        grantBriefStormShield(user, 60);
        user.fallDistance = 0.0f;

        Vec3d look = user.getRotationVec(1.0f);
        Vec3d flatFwd = new Vec3d(look.x, 0, look.z).lengthSquared() > 0.01
                ? new Vec3d(look.x, 0, look.z).normalize()
                : new Vec3d(1, 0, 0);

        // Meteor slam downward velocity
        user.setVelocity(flatFwd.x * 0.4, -1.65, flatFwd.z * 0.4);
        user.velocityModified = true;

        if (user instanceof ServerPlayerEntity sp) {
            sp.sendMessage(Text.translatable("message.thunderblade.slam").formatted(Formatting.YELLOW, Formatting.BOLD), true);
        }

        world.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.ENTITY_WARDEN_SONIC_CHARGE, SoundCategory.PLAYERS, 1.2f, 1.5f);

        // Trigger canyon fissure 4 ticks later on impact
        ThunderScheduler.schedule(4, () -> {
            grantBriefStormShield(user, 50);
            user.fallDistance = 0.0f;

            Vec3d origin = user.getPos();
            ThunderVfxPayload.sendShake(world, origin, 0.82f, 14.0f, 44.0);
            world.playSound(null, origin.x, origin.y, origin.z, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 1.8f, 0.85f);
            world.playSound(null, origin.x, origin.y, origin.z, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 2.0f, 0.95f);

            ThunderVfxPayload.broadcast(world, origin, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_SHOCKWAVE_RING,
                    origin.x, origin.y + 0.1, origin.z, 0, 0, 0,
                    9.5f, 18, COL_CYAN, RNG.nextLong()
            ));
            // Dual wide 3D crescent waves sweeping forward!
            ThunderVfxPayload.broadcast(world, origin, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_CRESCENT_SLASH,
                    origin.x, origin.y + 1.2, origin.z, flatFwd.x, 0.08, flatFwd.z,
                    5.2f, 16, COL_CYAN, RNG.nextLong()
            ));

            // 6 sequential ascending thunder pillars ripping an 18-block canyon forward!
            for (int i = 1; i <= 6; i++) {
                final int idx = i;
                ThunderScheduler.schedule(idx * 2, () -> {
                    grantBriefStormShield(user, 30);
                    Vec3d spot = origin.add(flatFwd.multiply(idx * 3.0));
                    double pillarHeight = 7.0 + idx * 3.2;

                    ThunderEffects.spawnLightning(world, spot.x, spot.y, spot.z, user);
                    carveCanyonCell(world, spot, 2);
                    if (idx % 2 == 0) {
                        ThunderEffects.launchFlyingDebris(world, spot, 3, 5);
                        world.createExplosion(user, spot.x, spot.y, spot.z, 3.2f, true, World.ExplosionSourceType.TNT);
                    }

                    // Ascending GPU 3D Orbital Thunder Pillars!
                    ThunderVfxPayload.broadcast(world, spot, new ThunderVfxPayload(
                            ThunderVfxPayload.TYPE_ORBITAL_BEAM,
                            spot.x, spot.y - 1.0, spot.z,
                            0, pillarHeight, 0,
                            0.75f + idx * 0.12f, 16, idx % 2 == 0 ? COL_GOLD : COL_CYAN, RNG.nextLong()
                    ));
                    ThunderVfxPayload.broadcast(world, spot, new ThunderVfxPayload(
                            ThunderVfxPayload.TYPE_SHOCKWAVE_RING,
                            spot.x, spot.y + 0.1, spot.z, 0, 0, 0,
                            3.6f + idx * 0.5f, 12, COL_GOLD, RNG.nextLong()
                    ));
                    world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, spot.x, spot.y + 1.5, spot.z, 30, 1.4, 2.0, 1.4, 0.25);

                    Box hitBox = new Box(spot.x - 4.0, spot.y - 3.0, spot.z - 4.0, spot.x + 4.0, spot.y + 6.0, spot.z + 4.0);
                    for (LivingEntity mob : world.getEntitiesByClass(LivingEntity.class, hitBox, e -> e != user && e.isAlive())) {
                        mob.damage(world.getDamageSources().lightningBolt(), 22.0f);
                        mob.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 80, 3));
                        mob.addVelocity(flatFwd.x * 0.9, 1.05, flatFwd.z * 0.9);
                        mob.velocityModified = true;
                    }
                });
            }
        });
    }

    /**
     * SKILL 3 (Sneak + Right-Click): 终极奥义 · 无想天罚 · 断空雷狱 (Musou no Raijin)
     * Full 3-phase anime ultimate with GPU 3D Hexagram Circle, Overhead Dimensional Sky Rift,
     * Colossal 3D Purple-White Space-Splitting Slash, SlashBlade Cross-Slash Storm, and 32-Block Orbital Thunder Pillar!
     */
    private void castMusouNoRaijin(ServerWorld world, PlayerEntity user) {
        grantBriefStormShield(user, 100);
        user.fallDistance = 0.0f;

        final double cx = user.getX();
        final double cy = user.getY();
        final double cz = user.getZ();
        final Vec3d look = user.getRotationVec(1.0f).normalize();
        final Vec3d flatFwd = new Vec3d(look.x, 0, look.z).lengthSquared() > 0.01
                ? new Vec3d(look.x, 0, look.z).normalize()
                : new Vec3d(1, 0, 0);

        // Darken the heavens with a dramatic thunderstorm!
        world.setWeather(0, 160, true, true);

        // Hero levitation hover
        user.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 85, 0, true, false, false));
        user.setVelocity(0, 0.62, 0);
        user.velocityModified = true;

        if (user instanceof ServerPlayerEntity sp) {
            sp.sendMessage(Text.translatable("message.thunderblade.cataclysm").formatted(Formatting.LIGHT_PURPLE, Formatting.BOLD), true);
        }

        // === PHASE 1 (0.0s - 0.65s): 天幕裂变 (FOV Charge Pull-In + 3D Hexagram + 3D Sky Rift!) ===
        ThunderVfxPayload.sendShake(world, new Vec3d(cx, cy, cz), 0.40f, -11.0f, 52.0);
        world.playSound(null, cx, cy, cz, SoundEvents.ENTITY_WARDEN_SONIC_CHARGE, SoundCategory.PLAYERS, 1.9f, 1.05f);
        world.playSound(null, cx, cy, cz, SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 1.8f, 1.55f);
        world.playSound(null, cx, cy, cz, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 1.5f, 0.6f);

        ThunderVfxPayload.broadcast(world, new Vec3d(cx, cy, cz), new ThunderVfxPayload(
                ThunderVfxPayload.TYPE_HEXAGRAM_AND_RIFT,
                cx, cy, cz, 0, 0, 0,
                9.8f, 48, COL_VIOLET, RNG.nextLong()
        ));
        world.spawnParticles(ParticleTypes.FLASH, cx, cy + 2.0, cz, 3, 1.0, 1.0, 1.0, 0.0);

        // === PHASE 2 (0.65s / Tick 13): 无想的一刀 · 断空巨刃 (COLOSSAL 3D SPACE-SPLITTING SLASH!) ===
        ThunderScheduler.schedule(13, () -> {
            grantBriefStormShield(user, 70);
            Vec3d slashOrigin = new Vec3d(cx, cy + 1.5, cz);

            // MASSIVE FOV SNAP + HEAVY CAMERA SHAKE!
            ThunderVfxPayload.sendShake(world, slashOrigin, 0.96f, 22.0f, 64.0);
            world.playSound(null, cx, cy, cz, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 2.2f, 0.8f);
            world.playSound(null, cx, cy, cz, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 2.4f, 0.85f);
            world.playSound(null, cx, cy, cz, SoundEvents.ENTITY_ENDER_DRAGON_GROWL, SoundCategory.PLAYERS, 1.5f, 1.15f);

            // Triple-layered colossal purple-cyan-gold 3D crescent slashes!
            ThunderVfxPayload.broadcast(world, slashOrigin, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_CRESCENT_SLASH,
                    slashOrigin.x, slashOrigin.y, slashOrigin.z, flatFwd.x, look.y * 0.25, flatFwd.z,
                    7.2f, 22, COL_VIOLET, 101L
            ));
            ThunderVfxPayload.broadcast(world, slashOrigin, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_CRESCENT_SLASH,
                    slashOrigin.x, slashOrigin.y, slashOrigin.z, flatFwd.x, look.y * 0.25, flatFwd.z,
                    6.4f, 20, COL_CYAN, 202L
            ));
            ThunderVfxPayload.broadcast(world, slashOrigin, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_SHOCKWAVE_RING,
                    cx, cy + 0.2, cz, 0, 0, 0,
                    15.0f, 20, COL_VIOLET, RNG.nextLong()
            ));

            // Carve a sweeping slash path forward & launch debris!
            for (int d = 4; d <= 20; d += 4) {
                Vec3d p = slashOrigin.add(flatFwd.multiply(d));
                carveCanyonCell(world, p, 3);
                ThunderEffects.spawnLightning(world, p.x, p.y, p.z, user);
                if (d % 8 == 0) {
                    ThunderEffects.launchFlyingDebris(world, p, 4, 8);
                    world.createExplosion(user, p.x, p.y, p.z, 3.8f, true, World.ExplosionSourceType.TNT);
                }
            }
        });

        // === PHASE 3A (1.15s / Tick 23): 次元雷狱 · 16重交错次元斩 + 环绕天雷 ===
        ThunderScheduler.schedule(23, () -> {
            grantBriefStormShield(user, 60);
            Vec3d focus = new Vec3d(cx + flatFwd.x * 10.5, cy + 1.5, cz + flatFwd.z * 10.5);

            ThunderVfxPayload.sendShake(world, focus, 0.72f, 10.0f, 60.0);
            world.playSound(null, focus.x, focus.y, focus.z, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 2.2f, 1.15f);

            // SlashBlade-style 16 crisscrossing glowing 3D dimensional razor lines!
            ThunderVfxPayload.broadcast(world, focus, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_CROSS_SLASH_STORM,
                    focus.x, focus.y + 1.5, focus.z, 0, 0, 0,
                    8.5f, 18, COL_VIOLET, RNG.nextLong()
            ));
            ThunderVfxPayload.broadcast(world, focus, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_CROSS_SLASH_STORM,
                    focus.x, focus.y + 1.5, focus.z, 0, 0, 0,
                    7.2f, 16, COL_CYAN, RNG.nextLong()
            ));

            // 8 real sky bolts + 3D branching lightning arcs pouring from the sky rift!
            for (int i = 0; i < 8; i++) {
                double a = (Math.PI * 2.0 * i) / 8.0;
                double sx = focus.x + Math.cos(a) * 6.5;
                double sz = focus.z + Math.sin(a) * 6.5;
                ThunderEffects.spawnLightning(world, sx, cy, sz, user);
                ThunderVfxPayload.broadcast(world, focus, new ThunderVfxPayload(
                        ThunderVfxPayload.TYPE_LIGHTNING_ARC,
                        cx, cy + 16.0, cz, sx, cy, sz,
                        0.26f, 14, i % 2 == 0 ? COL_VIOLET : COL_CYAN, RNG.nextLong()
                ));
            }
        });

        // === PHASE 3B (1.65s / Tick 33): 终结天罚 · 32格通天雷电光柱 + 毁天灭地大爆破! ===
        ThunderScheduler.schedule(33, () -> {
            grantBriefStormShield(user, 50);
            double fx = cx + flatFwd.x * 10.5;
            double fz = cz + flatFwd.z * 10.5;
            Vec3d groundZero = new Vec3d(fx, cy, fz);

            ThunderVfxPayload.sendShake(world, groundZero, 1.0f, 18.0f, 72.0);
            world.playSound(null, fx, cy, fz, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 2.5f, 0.65f);
            world.playSound(null, fx, cy, fz, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 2.5f, 0.65f);
            world.playSound(null, fx, cy, fz, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 2.8f, 0.7f);

            // Colossal 32-block GPU 3D Orbital Thunder Pillar!
            ThunderVfxPayload.broadcast(world, groundZero, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_ORBITAL_BEAM,
                    fx, cy - 2.0, fz, 0, 34.0, 0,
                    2.4f, 26, COL_CYAN, RNG.nextLong()
            ));
            // Dual concentric shockwave rings sweeping 18 blocks!
            ThunderVfxPayload.broadcast(world, groundZero, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_SHOCKWAVE_RING,
                    fx, cy + 0.2, fz, 0, 0, 0,
                    18.0f, 22, COL_GOLD, RNG.nextLong()
            ));
            ThunderVfxPayload.broadcast(world, groundZero, new ThunderVfxPayload(
                    ThunderVfxPayload.TYPE_SHOCKWAVE_RING,
                    fx, cy + 0.6, fz, 0, 0, 0,
                    13.0f, 20, COL_VIOLET, RNG.nextLong()
            ));

            // 5 simultaneous real bolts + massive crater explosion + flying boulders!
            for (int k = 0; k < 5; k++) {
                ThunderEffects.spawnLightning(world, fx + (RNG.nextDouble() - 0.5) * 3.2, cy, fz + (RNG.nextDouble() - 0.5) * 3.2, user);
            }
            ThunderEffects.launchFlyingDebris(world, groundZero, 6, 16);
            world.createExplosion(user, fx, cy, fz, 5.6f, true, World.ExplosionSourceType.TNT);
            world.spawnParticles(ParticleTypes.FLASH, fx, cy + 3.0, fz, 5, 2.5, 2.5, 2.5, 0.0);
            world.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, fx, cy + 1.5, fz, 3, 1.5, 1.5, 1.5, 0.0);
            world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, fx, cy + 2.5, fz, 120, 5.5, 4.0, 5.5, 0.35);

            // Annihilate & launch enemies within 18 blocks!
            Box stormBox = new Box(fx - 18.0, cy - 6.0, fz - 18.0, fx + 18.0, cy + 14.0, fz + 18.0);
            for (LivingEntity victim : world.getEntitiesByClass(LivingEntity.class, stormBox, e -> e != user && e.isAlive())) {
                victim.damage(world.getDamageSources().lightningBolt(), 36.0f);
                Vec3d away = victim.getPos().subtract(fx, cy, fz);
                if (away.lengthSquared() < 0.05) away = new Vec3d(1, 0, 0);
                Vec3d push = away.normalize().multiply(2.2).add(0, 1.3, 0);
                victim.addVelocity(push.x, push.y, push.z);
                victim.velocityModified = true;
            }
        });
    }

    private void carveCanyonCell(ServerWorld world, Vec3d center, int radius) {
        BlockPos origin = BlockPos.ofFloored(center);
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -2; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (dx * dx + dy * dy + dz * dz > radius * radius + 1) continue;
                    BlockPos pos = origin.add(dx, dy, dz);
                    BlockState state = world.getBlockState(pos);
                    if (state.isAir() || !state.getFluidState().isEmpty() || state.hasBlockEntity()) continue;
                    float hardness = state.getHardness(world, pos);
                    if (hardness >= 0.0f && hardness < 50.0f) {
                        world.breakBlock(pos, false);
                    }
                }
            }
        }
    }

    private void grantBriefStormShield(LivingEntity entity, int ticks) {
        entity.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, ticks, 4, true, false, false));
        entity.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, ticks + 60, 0, true, false, false));
    }
}
