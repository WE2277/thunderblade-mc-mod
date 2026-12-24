package com.antigravity.thunderblade;

import com.antigravity.thunderblade.network.ThunderVfxPayload;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages active Jujutsu-Kaisen-style 72-block Domain Expansions (领域展开 · 终焉雷狱).
 * Grants the caster temporary domain flight + buffs, rains guaranteed-hit 3D sky lightning
 * on all enemies inside the 36-block hemisphere, and restores survival abilities cleanly on expiry.
 */
public final class DomainManager {
    private static final Random RNG = new Random();
    private static final int COL_CYAN = 0x00F0FF;
    private static final int COL_GOLD = 0xFFD93D;
    private static final int COL_VIOLET = 0x9D4EDD;

    public static final float DOMAIN_RADIUS = 36.0f;
    public static final int DOMAIN_DURATION_TICKS = 300; // 15 seconds

    private static final Map<UUID, ActiveDomain> ACTIVE_DOMAINS = new ConcurrentHashMap<>();

    private DomainManager() {}

    public static final class ActiveDomain {
        public final ServerWorld world;
        public final UUID ownerId;
        public final double cx;
        public final double cy;
        public final double cz;
        public final float radius;
        public final boolean hadAllowFlying;
        public int ticksRemaining;
        public int age;

        ActiveDomain(ServerWorld world, UUID ownerId, double cx, double cy, double cz,
                     float radius, boolean hadAllowFlying, int durationTicks) {
            this.world = world;
            this.ownerId = ownerId;
            this.cx = cx;
            this.cy = cy;
            this.cz = cz;
            this.radius = radius;
            this.hadAllowFlying = hadAllowFlying;
            this.ticksRemaining = durationTicks;
            this.age = 0;
        }
    }

    public static boolean hasActiveDomain(UUID playerId) {
        ActiveDomain domain = ACTIVE_DOMAINS.get(playerId);
        return domain != null && domain.ticksRemaining > 10;
    }

    public static ActiveDomain getActiveDomain(UUID playerId) {
        return ACTIVE_DOMAINS.get(playerId);
    }

    public static ActiveDomain activateDomain(ServerWorld world, ServerPlayerEntity player) {
        UUID id = player.getUuid();
        ActiveDomain prev = ACTIVE_DOMAINS.get(id);
        boolean hadAllowFlying = prev != null
                ? prev.hadAllowFlying
                : (player.isCreative() || player.isSpectator() || player.getAbilities().allowFlying);

        ActiveDomain domain = new ActiveDomain(
                world, id,
                player.getX(), player.getY(), player.getZ(),
                DOMAIN_RADIUS, hadAllowFlying, DOMAIN_DURATION_TICKS
        );
        ACTIVE_DOMAINS.put(id, domain);

        if (!player.isCreative() && !player.isSpectator()) {
            player.getAbilities().allowFlying = true;
            player.sendAbilitiesUpdate();
        }
        return domain;
    }

    public static void tick(MinecraftServer server) {
        if (ACTIVE_DOMAINS.isEmpty()) {
            return;
        }

        Iterator<Map.Entry<UUID, ActiveDomain>> it = ACTIVE_DOMAINS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ActiveDomain> entry = it.next();
            ActiveDomain d = entry.getValue();
            d.ticksRemaining--;
            d.age++;

            ServerPlayerEntity owner = server.getPlayerManager().getPlayer(d.ownerId);

            // End domain if expired or owner disconnected / changed dimension
            if (d.ticksRemaining <= 0 || owner == null || owner.getServerWorld() != d.world) {
                it.remove();
                if (owner != null) {
                    restoreOwnerAbilities(owner, d);
                    owner.sendMessage(
                            Text.translatable("message.thunderblade.domain_end").formatted(Formatting.DARK_PURPLE),
                            true
                    );
                }
                if (ACTIVE_DOMAINS.isEmpty()) {
                    d.world.setWeather(6000, 0, false, false);
                }
                continue;
            }

            // Keep owner empowered & airborne inside their domain
            double distSq = owner.squaredDistanceTo(d.cx, d.cy, d.cz);
            boolean inside = distSq <= (d.radius + 6.0) * (d.radius + 6.0);
            if (d.age % 10 == 0) {
                owner.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 40, 2, true, false, false));
                owner.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 40, 1, true, false, false));
                owner.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 60, 0, true, false, false));
                owner.addStatusEffect(new StatusEffectInstance(StatusEffects.NIGHT_VISION, 240, 0, true, false, false));

                if (!owner.isCreative() && !owner.isSpectator()) {
                    if (inside && !owner.getAbilities().allowFlying) {
                        owner.getAbilities().allowFlying = true;
                        owner.sendAbilitiesUpdate();
                    } else if (!inside && !d.hadAllowFlying && !WingsManager.isWearingWings(owner) && owner.getAbilities().allowFlying) {
                        owner.getAbilities().allowFlying = false;
                        owner.getAbilities().flying = false;
                        owner.sendAbilitiesUpdate();
                        owner.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 80, 0, true, false, false));
                    }
                }
            }

            // Guaranteed-Hit Domain Judgment (领域必中天雷裁决): every 6 ticks strike up to 4 enemies!
            if (d.age >= 12 && d.age % 6 == 0) {
                Box domainBox = new Box(
                        d.cx - d.radius, d.cy - 10.0, d.cz - d.radius,
                        d.cx + d.radius, d.cy + d.radius, d.cz + d.radius
                );
                List<LivingEntity> targets = d.world.getEntitiesByClass(
                        LivingEntity.class,
                        domainBox,
                        e -> e != owner && e.isAlive() && e.squaredDistanceTo(d.cx, d.cy, d.cz) <= d.radius * d.radius
                );

                if (!targets.isEmpty()) {
                    int strikes = Math.min(4, targets.size());
                    List<LivingEntity> pool = new ArrayList<>(targets);
                    for (int i = 0; i < strikes && !pool.isEmpty(); i++) {
                        LivingEntity victim = pool.remove(RNG.nextInt(pool.size()));
                        double topY = d.cy + 30.0;
                        int col = (i % 3 == 0) ? COL_VIOLET : (i % 3 == 1 ? COL_CYAN : COL_GOLD);

                        ThunderVfxPayload.broadcast(d.world, victim.getPos(), new ThunderVfxPayload(
                                ThunderVfxPayload.TYPE_LIGHTNING_ARC,
                                victim.getX() + (RNG.nextDouble() - 0.5) * 3.0, topY, victim.getZ() + (RNG.nextDouble() - 0.5) * 3.0,
                                victim.getX(), victim.getY(), victim.getZ(),
                                0.28f, 10, col, RNG.nextLong()
                        ));
                        ThunderEffects.spawnLightning(d.world, victim.getX(), victim.getY(), victim.getZ(), owner);
                        victim.damage(d.world.getDamageSources().lightningBolt(), 16.0f);
                        victim.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 3));
                        victim.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 50, 0));
                        d.world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, victim.getX(), victim.getY() + 1.0, victim.getZ(), 18, 0.8, 1.0, 0.8, 0.2);
                    }
                }
            }

            // Ambient Domain Sky-Thunder Pillars around the sanctuary every 14 ticks so the Domain always feels grand & alive!
            if (d.age >= 15 && d.age % 14 == 0) {
                double ang = RNG.nextDouble() * Math.PI * 2.0;
                double dist = 10.0 + RNG.nextDouble() * (d.radius - 12.0);
                double sx = d.cx + Math.cos(ang) * dist;
                double sz = d.cz + Math.sin(ang) * dist;
                int col = RNG.nextBoolean() ? COL_VIOLET : COL_CYAN;

                ThunderVfxPayload.broadcast(d.world, new Vec3d(sx, d.cy, sz), new ThunderVfxPayload(
                        ThunderVfxPayload.TYPE_LIGHTNING_ARC,
                        sx + (RNG.nextDouble() - 0.5) * 6.0, d.cy + 34.0, sz + (RNG.nextDouble() - 0.5) * 6.0,
                        sx, d.cy, sz,
                        0.32f, 12, col, RNG.nextLong()
                ));
                ThunderVfxPayload.broadcast(d.world, new Vec3d(sx, d.cy, sz), new ThunderVfxPayload(
                        ThunderVfxPayload.TYPE_SHOCKWAVE_RING,
                        sx, d.cy + 0.15, sz, 0, 0, 0,
                        6.5f, 12, col, RNG.nextLong()
                ));
                d.world.playSound(null, sx, d.cy, sz,
                        SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.WEATHER, 0.9f, 0.85f + RNG.nextFloat() * 0.35f);
            }
        }
    }

    private static void restoreOwnerAbilities(ServerPlayerEntity owner, ActiveDomain d) {
        if (!owner.isCreative() && !owner.isSpectator() && !d.hadAllowFlying && !WingsManager.isWearingWings(owner)) {
            owner.getAbilities().allowFlying = false;
            owner.getAbilities().flying = false;
            owner.sendAbilitiesUpdate();
            owner.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 100, 0, true, false, false));
        }
    }
}
