package com.antigravity.thunderblade;

import net.minecraft.block.BlockState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;

import java.util.Random;

/**
 * High-impact visual particle geometry & physics debris helper for Thunderblade v2.0.
 */
public final class ThunderEffects {
    private static final Random RNG = new Random();

    public static final DustParticleEffect CYAN_BIG = new DustParticleEffect(new Vector3f(0.0f, 0.94f, 1.0f), 2.1f);
    public static final DustParticleEffect CYAN_MED = new DustParticleEffect(new Vector3f(0.08f, 0.85f, 1.0f), 1.4f);
    public static final DustParticleEffect WHITE_CORE = new DustParticleEffect(new Vector3f(0.95f, 0.99f, 1.0f), 1.6f);
    public static final DustParticleEffect GOLD_SPARK = new DustParticleEffect(new Vector3f(1.0f, 0.86f, 0.22f), 1.8f);
    public static final DustParticleEffect VIOLET_ARC = new DustParticleEffect(new Vector3f(0.62f, 0.30f, 1.0f), 1.7f);

    private ThunderEffects() {}

    /**
     * Draws a jagged, fractal-like 3D lightning bolt between two points, plus optional forked side branches.
     */
    public static void drawJaggedBolt(ServerWorld world, Vec3d start, Vec3d end, int segments, double jitter, boolean withBranches) {
        Vec3d prev = start;
        Vec3d diff = end.subtract(start);
        for (int i = 1; i <= segments; i++) {
            double frac = (double) i / segments;
            Vec3d next = start.add(diff.multiply(frac));
            if (i < segments) {
                next = next.add(
                        (RNG.nextDouble() - 0.5) * 2.0 * jitter,
                        (RNG.nextDouble() - 0.5) * 2.0 * jitter,
                        (RNG.nextDouble() - 0.5) * 2.0 * jitter
                );
            }
            drawParticleLine(world, prev, next, 0.32, CYAN_BIG, WHITE_CORE);

            if (withBranches && i > 1 && i < segments && RNG.nextFloat() < 0.55f) {
                Vec3d branchEnd = next.add(
                        (RNG.nextDouble() - 0.5) * 5.2,
                        (RNG.nextDouble() - 0.5) * 4.2,
                        (RNG.nextDouble() - 0.5) * 5.2
                );
                drawJaggedBolt(world, next, branchEnd, 3, jitter * 0.6, false);
            }
            prev = next;
        }
    }

    /**
     * Draws a crisp straight glowing line of dual-color dust + electric sparks.
     */
    public static void drawParticleLine(ServerWorld world, Vec3d a, Vec3d b, double step,
                                        DustParticleEffect outer, DustParticleEffect core) {
        double dist = a.distanceTo(b);
        int count = Math.max(2, (int) Math.ceil(dist / step));
        Vec3d delta = b.subtract(a);
        for (int i = 0; i <= count; i++) {
            double t = (double) i / count;
            double x = a.x + delta.x * t;
            double y = a.y + delta.y * t;
            double z = a.z + delta.z * t;
            world.spawnParticles(outer, x, y, z, 1, 0.04, 0.04, 0.04, 0.0);
            if (i % 2 == 0) {
                world.spawnParticles(core, x, y, z, 1, 0.02, 0.02, 0.02, 0.0);
            }
            if (i % 3 == 0) {
                world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, x, y, z, 1, 0.06, 0.06, 0.06, 0.02);
            }
        }
    }

    /**
     * Renders a dramatic glowing crescent sword-slash wave oriented along forward/right/up axes.
     */
    public static void drawCrescentWave(ServerWorld world, Vec3d center, Vec3d forward, Vec3d right, Vec3d up,
                                        double widthRadius, double tiltRad) {
        int pts = 26;
        for (int i = 0; i <= pts; i++) {
            double angle = -Math.PI * 0.58 + (Math.PI * 1.16 * i / pts);
            double localR = Math.sin(angle) * widthRadius;
            double localFwd = Math.cos(angle) * (widthRadius * 0.52);

            Vec3d tiltedRight = right.multiply(Math.cos(tiltRad)).add(up.multiply(Math.sin(tiltRad)));
            Vec3d tiltedUp = up.multiply(Math.cos(tiltRad)).subtract(right.multiply(Math.sin(tiltRad)));

            Vec3d pos = center
                    .add(tiltedRight.multiply(localR))
                    .add(forward.multiply(localFwd));

            // Thick glowing blade edge: bright white core + cyan rim + violet/gold trail
            world.spawnParticles(WHITE_CORE, pos.x, pos.y, pos.z, 1, 0.05, 0.05, 0.05, 0.0);
            world.spawnParticles(CYAN_BIG, pos.x, pos.y, pos.z, 2, 0.14, 0.14, 0.14, 0.0);

            Vec3d trail = pos.subtract(forward.multiply(0.75));
            world.spawnParticles(i % 2 == 0 ? VIOLET_ARC : GOLD_SPARK, trail.x, trail.y, trail.z, 1, 0.12, 0.12, 0.12, 0.0);

            if (i % 2 == 0) {
                world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, pos.x, pos.y, pos.z, 2, 0.18, 0.18, 0.18, 0.08);
                world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, trail.x, trail.y, trail.z, 1, 0.08, 0.08, 0.08, 0.03);
            }
            // Upper & lower energy edge for 3D volumetric look
            if (i % 3 == 0) {
                Vec3d hi = pos.add(tiltedUp.multiply(0.55));
                Vec3d lo = pos.subtract(tiltedUp.multiply(0.55));
                world.spawnParticles(CYAN_MED, hi.x, hi.y, hi.z, 1, 0.05, 0.05, 0.05, 0.0);
                world.spawnParticles(CYAN_MED, lo.x, lo.y, lo.z, 1, 0.05, 0.05, 0.05, 0.0);
            }
        }
    }

    /**
     * Draws a glowing ring on the horizontal plane.
     */
    public static void drawRing(ServerWorld world, double cx, double cy, double cz, double radius, int points,
                                DustParticleEffect dust, boolean sparks) {
        for (int i = 0; i < points; i++) {
            double ang = (2.0 * Math.PI * i) / points;
            double x = cx + Math.cos(ang) * radius;
            double z = cz + Math.sin(ang) * radius;
            world.spawnParticles(dust, x, cy, z, 1, 0.04, 0.04, 0.04, 0.0);
            if (sparks && i % 2 == 0) {
                world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, x, cy + 0.15, z, 1, 0.06, 0.12, 0.06, 0.04);
            }
        }
    }

    /**
     * Draws a rotating 6-pointed Hexagram Thunder Magic Circle (六芒星雷电大阵) on the ground!
     */
    public static void drawHexagramCircle(ServerWorld world, double cx, double cy, double cz, double radius, double rotOffset) {
        drawRing(world, cx, cy, cz, radius, 64, CYAN_BIG, true);
        drawRing(world, cx, cy + 0.1, cz, radius * 0.86, 48, GOLD_SPARK, false);
        drawRing(world, cx, cy + 0.15, cz, radius * 0.35, 24, VIOLET_ARC, false);

        // Two interlocking equilateral triangles
        for (int tri = 0; tri < 2; tri++) {
            double base = rotOffset + tri * (Math.PI / 3.0);
            Vec3d[] v = new Vec3d[3];
            for (int i = 0; i < 3; i++) {
                double a = base + i * (2.0 * Math.PI / 3.0);
                v[i] = new Vec3d(cx + Math.cos(a) * radius * 0.86, cy + 0.18, cz + Math.sin(a) * radius * 0.86);
            }
            for (int i = 0; i < 3; i++) {
                drawParticleLine(world, v[i], v[(i + 1) % 3], 0.55, tri == 0 ? GOLD_SPARK : CYAN_MED, WHITE_CORE);
            }
        }
    }

    /**
     * Renders a dramatic 3D spherical shockwave burst of multicolored thunder particles.
     */
    public static void drawThunderSphereBurst(ServerWorld world, double cx, double cy, double cz, double radius, int count) {
        for (int i = 0; i < count; i++) {
            double u = RNG.nextDouble();
            double v = RNG.nextDouble();
            double theta = 2.0 * Math.PI * u;
            double phi = Math.acos(2.0 * v - 1.0);
            double x = cx + radius * Math.sin(phi) * Math.cos(theta);
            double y = cy + radius * Math.cos(phi);
            double z = cz + radius * Math.sin(phi) * Math.sin(theta);

            DustParticleEffect dust = (i % 3 == 0) ? GOLD_SPARK : (i % 3 == 1 ? CYAN_BIG : VIOLET_ARC);
            world.spawnParticles(dust, x, y, z, 1, 0.12, 0.12, 0.12, 0.0);
            if (i % 2 == 0) {
                world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, x, y, z, 2, 0.18, 0.18, 0.18, 0.16);
            }
            if (i % 4 == 0) {
                world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, x, y, z, 1, 0.1, 0.1, 0.1, 0.08);
            }
        }
    }

    /**
     * Draws a colossal orbital pillar of lightning reaching 26 blocks into the sky!
     */
    public static void drawOrbitalThunderPillar(ServerWorld world, double x, double baseY, double z, double height) {
        // Central white-cyan core column + spiraling gold/violet vortex
        for (double h = 0; h <= height; h += 0.7) {
            double y = baseY + h;
            world.spawnParticles(WHITE_CORE, x, y, z, 3, 0.32, 0.18, 0.32, 0.0);
            world.spawnParticles(CYAN_BIG, x, y, z, 4, 0.65, 0.25, 0.65, 0.0);
            world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, x, y, z, 4, 0.75, 0.25, 0.75, 0.12);
            if (((int) h) % 2 == 0) {
                world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, x, y, z, 3, 0.55, 0.2, 0.55, 0.04);
                world.spawnParticles(ParticleTypes.END_ROD, x, y, z, 2, 0.8, 0.2, 0.8, 0.06);
            }
            double spin = h * 0.85;
            double rx = x + Math.cos(spin) * 1.9;
            double rz = z + Math.sin(spin) * 1.9;
            world.spawnParticles(GOLD_SPARK, rx, y, rz, 2, 0.12, 0.12, 0.12, 0.0);

            double rx2 = x + Math.cos(spin + Math.PI) * 1.9;
            double rz2 = z + Math.sin(spin + Math.PI) * 1.9;
            world.spawnParticles(VIOLET_ARC, rx2, y, rz2, 2, 0.12, 0.12, 0.12, 0.0);
        }
        // Branching sky bolts snapping outward from the pillar
        for (int b = 0; b < 5; b++) {
            double by = baseY + 3.0 + RNG.nextDouble() * (height * 0.6);
            double ang = RNG.nextDouble() * Math.PI * 2.0;
            Vec3d from = new Vec3d(x, by, z);
            Vec3d to = new Vec3d(x + Math.cos(ang) * 7.5, baseY + 0.5, z + Math.sin(ang) * 7.5);
            drawJaggedBolt(world, from, to, 5, 0.9, false);
        }
    }

    /**
     * Launches real terrain blocks flying dramatically into the sky around a blast site!
     */
    public static void launchFlyingDebris(ServerWorld world, Vec3d center, int radius, int maxBlocks) {
        int launched = 0;
        BlockPos origin = BlockPos.ofFloored(center);
        for (int attempt = 0; attempt < maxBlocks * 5 && launched < maxBlocks; attempt++) {
            int dx = RNG.nextInt(radius * 2 + 1) - radius;
            int dy = RNG.nextInt(radius + 2) - 2;
            int dz = RNG.nextInt(radius * 2 + 1) - radius;
            if (dx * dx + dy * dy + dz * dz > radius * radius) {
                continue;
            }
            BlockPos pos = origin.add(dx, dy, dz);
            BlockState state = world.getBlockState(pos);
            if (state.isAir() || !state.getFluidState().isEmpty() || state.hasBlockEntity()) {
                continue;
            }
            float hardness = state.getHardness(world, pos);
            if (hardness < 0.0f || hardness >= 50.0f) {
                continue; // Never break bedrock or obsidian
            }

            FallingBlockEntity debris = FallingBlockEntity.spawnFromBlock(world, pos, state);
            if (debris != null) {
                debris.dropItem = false;
                Vec3d out = Vec3d.ofCenter(pos).subtract(center);
                if (out.lengthSquared() < 0.05) {
                    out = new Vec3d(RNG.nextDouble() - 0.5, 0.5, RNG.nextDouble() - 0.5);
                }
                Vec3d vel = out.normalize().multiply(0.55 + RNG.nextDouble() * 0.65);
                debris.setVelocity(vel.x, 0.72 + RNG.nextDouble() * 0.65, vel.z);
                debris.velocityModified = true;
                launched++;
            }
        }
    }

    /**
     * Spawns a real Minecraft LightningEntity attributed to the wielder.
     */
    public static void spawnLightning(ServerWorld world, double x, double y, double z, LivingEntity channeler) {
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
}
