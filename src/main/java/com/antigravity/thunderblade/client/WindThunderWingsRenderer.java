package com.antigravity.thunderblade.client;

import com.antigravity.thunderblade.ThunderbladeMod;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Random;

/**
 * Pure GPU 3D renderer for Han Li's Wind-Thunder Wings (《凡人修仙传》风雷翅):
 * - Sculpted 16-feather emerald-cyan wind & violet-gold thunder energy wings on the player's back
 * - Dynamic idle breathing, graceful aerial wingbeats, and swept-back Supersonic Overdrive wings
 * - Persistent twin glowing 3D wingtip sky-ribbons carving behind the cultivator in flight
 * - First-person peripheral wind-blade speed streaks + Tilted 3D Mach Sonic Boom Rings!
 */
public final class WindThunderWingsRenderer {
    private static final int MAX_TRAIL_POINTS = 26;
    private static final Map<Integer, Deque<TrailSample>> WING_TRAILS = new HashMap<>();

    private WindThunderWingsRenderer() {}

    private static final class TrailSample {
        final Vec3d leftTip;
        final Vec3d rightTip;
        final boolean overdrive;
        int age;

        TrailSample(Vec3d leftTip, Vec3d rightTip, boolean overdrive) {
            this.leftTip = leftTip;
            this.rightTip = rightTip;
            this.overdrive = overdrive;
            this.age = 0;
        }
    }

    public static void tick() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) {
            boolean wearing = client.player.getEquippedStack(EquipmentSlot.CHEST).isOf(ThunderbladeMod.WIND_THUNDER_WINGS);
            boolean flying = client.player.getAbilities().flying;
            boolean overdrive = wearing && flying && client.player.isSprinting();
            if (overdrive) {
                CameraShakeManager.setSpeedFovTarget(16.0f);
            } else if (wearing && flying) {
                CameraShakeManager.setSpeedFovTarget(6.5f);
            } else {
                CameraShakeManager.setSpeedFovTarget(0.0f);
            }
        } else {
            CameraShakeManager.setSpeedFovTarget(0.0f);
        }

        // Age & prune wingtip trails
        Iterator<Map.Entry<Integer, Deque<TrailSample>>> mapIt = WING_TRAILS.entrySet().iterator();
        while (mapIt.hasNext()) {
            Deque<TrailSample> deque = mapIt.next().getValue();
            Iterator<TrailSample> it = deque.iterator();
            while (it.hasNext()) {
                TrailSample s = it.next();
                s.age++;
                if (s.age > 18) {
                    it.remove();
                }
            }
            if (deque.isEmpty()) {
                mapIt.remove();
            }
        }

        // Record new trail sample once per tick for every player wearing Wind-Thunder Wings
        if (client.world != null) {
            for (PlayerEntity player : client.world.getPlayers()) {
                if (!player.getEquippedStack(EquipmentSlot.CHEST).isOf(ThunderbladeMod.WIND_THUNDER_WINGS)) {
                    continue;
                }
                boolean flying = player.getAbilities().flying || !player.isOnGround();
                double speedSq = player.getVelocity().lengthSquared();
                if (!flying && speedSq < 0.025) {
                    continue;
                }
                boolean overdrive = player.getAbilities().flying && player.isSprinting();
                Vec3d[] tips = computeWingtips(player, 1.0f, (float) (player.age), flying, overdrive);
                Deque<TrailSample> deque = WING_TRAILS.computeIfAbsent(player.getId(), k -> new ArrayDeque<>());
                if (!deque.isEmpty()) {
                    TrailSample last = deque.peekFirst();
                    // Avoid stretched ribbon line after instant teleportation!
                    if (last.leftTip.squaredDistanceTo(tips[0]) > 14.0 * 14.0) {
                        deque.clear();
                    }
                }
                deque.addFirst(new TrailSample(tips[0], tips[1], overdrive));
                while (deque.size() > MAX_TRAIL_POINTS) {
                    deque.removeLast();
                }
            }
        }
    }

    public static void clear() {
        WING_TRAILS.clear();
    }

    public static void renderAllPlayers(VertexConsumer vc, Matrix4f mat, Vec3d cam, float tickDelta, float time) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return;

        for (PlayerEntity player : client.world.getPlayers()) {
            if (!player.getEquippedStack(EquipmentSlot.CHEST).isOf(ThunderbladeMod.WIND_THUNDER_WINGS)) {
                continue;
            }
            if (player.getPos().squaredDistanceTo(cam) > 128.0 * 128.0) {
                continue;
            }

            boolean isSelfFirstPerson = (player == client.player && client.options.getPerspective().isFirstPerson());
            boolean flying = player.getAbilities().flying || !player.isOnGround();
            boolean overdrive = player.getAbilities().flying && player.isSprinting();

            if (!isSelfFirstPerson) {
                renderSculpted3DWings(vc, mat, cam, player, tickDelta, time, flying, overdrive);
            } else if (flying) {
                // In First-Person: render thrilling peripheral anime wind-blade speed streaks & wingtip shimmer without blocking center view!
                renderFirstPersonSpeedStreaks(vc, mat, cam, player, tickDelta, time, overdrive);
            }

            // Always render the twin glowing sky-ribbon trails behind the player!
            renderWingtipTrails(vc, mat, cam, player.getId(), time, isSelfFirstPerson);
        }
    }

    private static Vec3d[] computeWingtips(PlayerEntity player, float tickDelta, float time, boolean flying, boolean overdrive) {
        double px = MathHelper.lerp(tickDelta, player.prevX, player.getX());
        double py = MathHelper.lerp(tickDelta, player.prevY, player.getY());
        double pz = MathHelper.lerp(tickDelta, player.prevZ, player.getZ());
        float yawRad = (float) Math.toRadians(MathHelper.lerpAngleDegrees(tickDelta, player.prevBodyYaw, player.bodyYaw));

        Vec3d back = new Vec3d(Math.sin(yawRad), 0, -Math.cos(yawRad));
        Vec3d right = new Vec3d(-Math.cos(yawRad), 0, -Math.sin(yawRad));
        Vec3d up = new Vec3d(0, 1, 0);
        Vec3d anchor = new Vec3d(px, py + 1.32, pz).add(back.multiply(0.24));

        float scale = overdrive ? 1.48f : (flying ? 1.22f : 0.96f);
        float flap = overdrive
                ? (float) Math.sin(time * 0.85f) * 0.14f
                : (flying ? (float) Math.sin(time * 0.34f) * 0.34f : (float) Math.sin(time * 0.10f) * 0.12f);
        float sweep = overdrive ? 1.55f : (flying ? 1.05f : 0.72f);

        Vec3d leftTip = anchor
                .add(right.multiply(-3.35 * scale))
                .add(up.multiply((1.25 + flap * 1.4) * scale))
                .add(back.multiply((sweep + 0.55 + flap * 0.4) * scale));
        Vec3d rightTip = anchor
                .add(right.multiply(3.35 * scale))
                .add(up.multiply((1.25 + flap * 1.4) * scale))
                .add(back.multiply((sweep + 0.55 + flap * 0.4) * scale));

        return new Vec3d[]{leftTip, rightTip};
    }

    private static void renderSculpted3DWings(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                              PlayerEntity player, float tickDelta, float time,
                                              boolean flying, boolean overdrive) {
        double px = MathHelper.lerp(tickDelta, player.prevX, player.getX());
        double py = MathHelper.lerp(tickDelta, player.prevY, player.getY());
        double pz = MathHelper.lerp(tickDelta, player.prevZ, player.getZ());
        float yawRad = (float) Math.toRadians(MathHelper.lerpAngleDegrees(tickDelta, player.prevBodyYaw, player.bodyYaw));

        Vec3d back = new Vec3d(Math.sin(yawRad), 0, -Math.cos(yawRad));
        Vec3d right = new Vec3d(-Math.cos(yawRad), 0, -Math.sin(yawRad));
        Vec3d up = new Vec3d(0, 1, 0);
        Vec3d anchor = new Vec3d(px, py + 1.32, pz).add(back.multiply(0.26));

        float scale = overdrive ? 1.48f : (flying ? 1.22f : 0.96f);
        float flap = overdrive
                ? (float) Math.sin(time * 0.85f) * 0.14f
                : (flying ? (float) Math.sin(time * 0.34f) * 0.34f : (float) Math.sin(time * 0.10f) * 0.12f);
        float sweep = overdrive ? 1.55f : (flying ? 1.05f : 0.72f);

        // Wind-jade vs Gold-overdrive color palette (authentic Han Li 风雷翅!)
        float wR = overdrive ? 0.15f : 0.02f;
        float wG = overdrive ? 0.98f : 0.96f;
        float wB = overdrive ? 0.88f : 0.76f;

        float tipR = overdrive ? 1.0f : 0.62f;
        float tipG = overdrive ? 0.88f : 0.28f;
        float tipB = overdrive ? 0.22f : 1.0f;

        // 1. Central Xianxia Spirit Crest glowing between shoulder blades
        renderOrientedRing(vc, mat, anchor.add(back.multiply(0.08)), back, 0.36f * scale, 0.08f, 20,
                1.0f, 0.88f, 0.26f, 0.82f);
        renderOrientedRing(vc, mat, anchor.add(back.multiply(0.10)), back, 0.22f * scale, 0.06f, 16,
                0.08f, 0.98f, 0.86f, 0.92f);

        // 2. Render Mirror-Symmetric Left (-1) and Right (+1) Sculpted Multi-Feather Wings
        for (int side : new int[]{-1, 1}) {
            // 4-point sweeping curved wing spar (shoulder -> arch -> outer elbow -> razor wingtip)
            Vec3d b0 = anchor.add(right.multiply(side * 0.22 * scale)).add(up.multiply(0.08 * scale));
            Vec3d b1 = anchor
                    .add(right.multiply(side * 1.15 * scale))
                    .add(up.multiply((0.95 + flap * 0.55) * scale))
                    .add(back.multiply((0.35 + sweep * 0.32) * scale));
            Vec3d b2 = anchor
                    .add(right.multiply(side * 2.35 * scale))
                    .add(up.multiply((1.55 + flap * 1.05) * scale))
                    .add(back.multiply((0.55 + sweep * 0.65) * scale));
            Vec3d b3 = anchor
                    .add(right.multiply(side * 3.35 * scale))
                    .add(up.multiply((1.25 + flap * 1.40) * scale))
                    .add(back.multiply((0.55 + sweep) * scale));

            // Luminous 3-layer leading-edge wing spar
            Vec3d[] bones = new Vec3d[]{b0, b1, b2, b3};
            for (int i = 0; i < bones.length - 1; i++) {
                float w = (0.14f - i * 0.025f) * scale;
                addBillboardSegment(vc, mat, cam, bones[i], bones[i + 1], w * 2.2f, tipR, tipG, tipB, 0.45f);
                addBillboardSegment(vc, mat, cam, bones[i], bones[i + 1], w * 1.25f, wR, wG, wB, 0.82f);
                addBillboardSegment(vc, mat, cam, bones[i], bones[i + 1], w * 0.55f, 0.96f, 1.0f, 0.98f, 0.98f);
            }

            // 8 sculpted overlapping translucent Energy Feathers (光羽) fanning gracefully down & out!
            Vec3d prevMid = null;
            int featherCount = 8;
            for (int f = 0; f < featherCount; f++) {
                float t = (float) f / (featherCount - 1); // 0 = inner secondary, 1 = outer primary tip
                Vec3d root = sampleBoneChain(bones, 0.14f + t * 0.84f);

                // Feather length peaks dramatically on outer primary feathers!
                float fLen = (1.15f + 1.25f * (float) Math.sin(t * Math.PI * 0.78 + 0.25)) * scale;
                float fWidth = (0.24f + 0.08f * (1.0f - t)) * scale;

                // Fan direction: sweeps outward, downward, and slightly trailing backward
                Vec3d fDir = right.multiply(side * (0.35 + t * 0.85))
                        .add(up.multiply(-0.92 + t * 0.62 + flap * 0.35))
                        .add(back.multiply(0.32 + sweep * 0.38 + (1.0 - t) * 0.12))
                        .normalize();

                // Blade width axis perpendicular to feather direction
                Vec3d bladeSide = fDir.crossProduct(back);
                if (bladeSide.lengthSquared() < 0.01) bladeSide = right;
                else bladeSide = bladeSide.normalize();

                Vec3d midCenter = root.add(fDir.multiply(fLen * 0.52));
                Vec3d tip = root.add(fDir.multiply(fLen));
                Vec3d midL = midCenter.add(bladeSide.multiply(fWidth));
                Vec3d midR = midCenter.subtract(bladeSide.multiply(fWidth));
                Vec3d rootL = root.add(bladeSide.multiply(fWidth * 0.42));
                Vec3d rootR = root.subtract(bladeSide.multiply(fWidth * 0.42));

                // Upper half of glowing feather blade (root -> wide mid): bright emerald-cyan wind blade
                addDoubleSidedQuad(vc, mat, rootL, rootR, midR, midL,
                        0.92f, 1.0f, 0.96f, 0.62f,
                        wR, wG, wB, 0.52f);

                // Lower half of feather blade (wide mid -> razor tip): fades into gold/violet thunder edge!
                addDoubleSidedQuad(vc, mat, midL, midR, tip, tip,
                        wR, wG, wB, 0.55f,
                        tipR, tipG, tipB, 0.88f);

                // Glowing white-jade central feather quill (羽轴)
                addBillboardSegment(vc, mat, cam, root, tip, 0.038f * scale, 0.95f, 1.0f, 0.98f, 0.88f);

                // Subtle translucent inner wind-energy webbing connecting adjacent feathers
                if (prevMid != null) {
                    addDoubleSidedQuad(vc, mat, root, prevMid, midCenter, root,
                            wR, wG, wB, 0.16f, tipR, tipG, tipB, 0.12f);
                }
                prevMid = midCenter;
            }

            // Live crackling 3D thunder arcs racing along the wing!
            long arcSeed = (long) (time / 2.5f) * 37L + player.getId() * 19L + (side > 0 ? 101L : 202L);
            renderMiniLightning(vc, mat, cam, b0, b2, 0.08f * scale, 4, arcSeed,
                    overdrive ? 1.0f : 0.65f, overdrive ? 0.88f : 0.28f, overdrive ? 0.22f : 1.0f, 0.88f);
            renderMiniLightning(vc, mat, cam, b1, b3, 0.07f * scale, 4, arcSeed + 53L,
                    0.08f, 0.96f, 1.0f, 0.92f);
        }
    }

    /**
     * Renders twin luminous 3D sky-ribbons streaming behind BOTH wingtips as the cultivator flies!
     */
    private static void renderWingtipTrails(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                            int playerId, float time, boolean isSelfFirstPerson) {
        Deque<TrailSample> deque = WING_TRAILS.get(playerId);
        if (deque == null || deque.size() < 2) return;

        TrailSample prev = null;
        int idx = 0;
        int total = deque.size();
        for (TrailSample cur : deque) {
            if (prev != null) {
                // Skip very first segment right near the camera in first-person
                if (isSelfFirstPerson && idx <= 1) {
                    prev = cur;
                    idx++;
                    continue;
                }
                float frac = 1.0f - ((float) idx / total);
                float alpha = MathHelper.clamp(frac * frac * 0.85f, 0.0f, 0.85f);
                float halfW = (prev.overdrive ? 0.34f : 0.20f) * frac;

                float r = prev.overdrive ? 1.0f : 0.04f;
                float g = prev.overdrive ? 0.88f : 0.96f;
                float b = prev.overdrive ? 0.24f : 0.82f;

                // Left wingtip glowing ribbon + white-hot core
                addBillboardSegment(vc, mat, cam, prev.leftTip, cur.leftTip, halfW, r, g, b, alpha * 0.65f);
                addBillboardSegment(vc, mat, cam, prev.leftTip, cur.leftTip, halfW * 0.38f, 0.96f, 1.0f, 0.98f, alpha);

                // Right wingtip glowing ribbon + white-hot core
                addBillboardSegment(vc, mat, cam, prev.rightTip, cur.rightTip, halfW, r, g, b, alpha * 0.65f);
                addBillboardSegment(vc, mat, cam, prev.rightTip, cur.rightTip, halfW * 0.38f, 0.96f, 1.0f, 0.98f, alpha);

                // During Overdrive, snap electric violet-cyan lightning arcs across the trail!
                if (prev.overdrive && idx % 4 == 2) {
                    long seed = (long) (time / 2.0f) * 41L + idx * 17L + playerId;
                    renderMiniLightning(vc, mat, cam, cur.leftTip, cur.rightTip, 0.07f * frac, 4, seed,
                            0.62f, 0.24f, 1.0f, alpha * 0.72f);
                }
            }
            prev = cur;
            idx++;
        }
    }

    /**
     * First-Person Anime Speed Streaks (peripheral rushing cyan-gold wind lines when flying at supersonic speed!)
     */
    private static void renderFirstPersonSpeedStreaks(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                                      PlayerEntity player, float tickDelta, float time, boolean overdrive) {
        Vec3d look = player.getRotationVec(tickDelta).normalize();
        Vec3d right = look.crossProduct(new Vec3d(0, 1, 0));
        if (right.lengthSquared() < 0.01) right = new Vec3d(1, 0, 0);
        else right = right.normalize();
        Vec3d up = right.crossProduct(look).normalize();

        int count = overdrive ? 14 : 6;
        float speedAlpha = overdrive ? 0.72f : 0.35f;
        Random rng = new Random((long) (time / 1.5f) * 97L + player.getId());

        for (int i = 0; i < count; i++) {
            double ang = (Math.PI * 2.0 * i) / count + rng.nextDouble() * 0.45;
            double radial = 1.65 + rng.nextDouble() * 1.45; // Kept safely in peripheral vision!
            double zFront = 2.0 + rng.nextDouble() * 4.5;
            double len = overdrive ? (2.2 + rng.nextDouble() * 2.5) : (1.1 + rng.nextDouble() * 1.0);

            Vec3d offset = right.multiply(Math.cos(ang) * radial).add(up.multiply(Math.sin(ang) * radial * 0.72));
            Vec3d a = cam.add(look.multiply(zFront)).add(offset);
            Vec3d b = a.subtract(look.multiply(len));

            boolean gold = overdrive && (i % 3 == 0);
            addBillboardSegment(vc, mat, cam, a, b, overdrive ? 0.045f : 0.025f,
                    gold ? 1.0f : 0.05f, gold ? 0.88f : 0.96f, gold ? 0.24f : 0.88f, speedAlpha);
        }
    }

    /**
     * Tilted 3D Supersonic Mach Boom Ring + Conical Shockwave Sleeve perpendicular to the flight direction!
     */
    public static void renderSonicBoomRing(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                           Vec3d center, Vec3d flightDirRaw, float maxRadius,
                                           float progress, float r, float g, float b) {
        Vec3d fwd = flightDirRaw.lengthSquared() > 1e-4 ? flightDirRaw.normalize() : new Vec3d(0, 0, 1);
        float expand = (float) Math.pow(progress, 0.50);
        float rad = MathHelper.lerp(expand, 0.85f, maxRadius);
        float alpha = MathHelper.clamp((1.0f - progress) * 1.35f, 0.0f, 1.0f);
        float band = Math.max(0.18f, maxRadius * 0.16f * (1.0f - progress * 0.45f));

        // Main outer glowing jade-cyan Mach ring
        renderOrientedRing(vc, mat, center, fwd, rad, band, 36, r, g, b, alpha * 0.82f);
        // Blazing white-gold inner shock edge
        renderOrientedRing(vc, mat, center.add(fwd.multiply(0.12)), fwd, rad * 0.92f, band * 0.42f, 36,
                0.98f, 0.99f, 1.0f, alpha * 0.95f);

        // Conical Mach vapour sleeve trailing backward from the shock ring!
        Vec3d right = fwd.crossProduct(new Vec3d(0, 1, 0));
        if (right.lengthSquared() < 0.001) right = new Vec3d(1, 0, 0);
        else right = right.normalize();
        Vec3d up = right.crossProduct(fwd).normalize();

        int segs = 28;
        float coneLen = 2.4f * (1.0f - progress * 0.4f);
        float backR = rad * 1.35f;
        for (int i = 0; i < segs; i++) {
            double a0 = (Math.PI * 2.0 * i) / segs;
            double a1 = (Math.PI * 2.0 * (i + 1)) / segs;
            Vec3d dir0 = right.multiply(Math.cos(a0)).add(up.multiply(Math.sin(a0)));
            Vec3d dir1 = right.multiply(Math.cos(a1)).add(up.multiply(Math.sin(a1)));

            Vec3d f0 = center.add(dir0.multiply(rad));
            Vec3d f1 = center.add(dir1.multiply(rad));
            Vec3d b1 = center.subtract(fwd.multiply(coneLen)).add(dir1.multiply(backR));
            Vec3d b0 = center.subtract(fwd.multiply(coneLen)).add(dir0.multiply(backR));

            addDoubleSidedQuad(vc, mat, f0, f1, b1, b0,
                    r, g, b, alpha * 0.42f,
                    0.62f, 0.24f, 1.0f, 0.0f);
        }
    }

    // ---- Low-level Geometry Helpers ----

    private static Vec3d sampleBoneChain(Vec3d[] bones, float t) {
        float scaled = MathHelper.clamp(t, 0.0f, 1.0f) * (bones.length - 1);
        int idx = Math.min(bones.length - 2, (int) scaled);
        float local = scaled - idx;
        return bones[idx].lerp(bones[idx + 1], local);
    }

    private static void renderOrientedRing(VertexConsumer vc, Matrix4f mat, Vec3d center, Vec3d normal,
                                           float radius, float bandWidth, int segs,
                                           float r, float g, float b, float alpha) {
        Vec3d n = normal.lengthSquared() > 1e-4 ? normal.normalize() : new Vec3d(0, 1, 0);
        Vec3d right = n.crossProduct(new Vec3d(0, 1, 0));
        if (right.lengthSquared() < 0.001) right = new Vec3d(1, 0, 0);
        else right = right.normalize();
        Vec3d up = right.crossProduct(n).normalize();

        float innerR = Math.max(0.03f, radius - bandWidth * 0.5f);
        float outerR = radius + bandWidth * 0.5f;
        for (int i = 0; i < segs; i++) {
            double a0 = (Math.PI * 2.0 * i) / segs;
            double a1 = (Math.PI * 2.0 * (i + 1)) / segs;
            Vec3d d0 = right.multiply(Math.cos(a0)).add(up.multiply(Math.sin(a0)));
            Vec3d d1 = right.multiply(Math.cos(a1)).add(up.multiply(Math.sin(a1)));
            addDoubleSidedQuad(vc, mat,
                    center.add(d0.multiply(outerR)),
                    center.add(d1.multiply(outerR)),
                    center.add(d1.multiply(innerR)),
                    center.add(d0.multiply(innerR)),
                    r, g, b, alpha, r, g, b, alpha * 0.25f);
        }
    }

    private static void renderMiniLightning(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                            Vec3d start, Vec3d end, float thickness, int segments,
                                            long seed, float r, float g, float b, float alpha) {
        Random rng = new Random(seed);
        Vec3d diff = end.subtract(start);
        double len = diff.length();
        if (len < 0.05) return;
        double jitter = Math.min(0.45, len * 0.14);
        Vec3d prev = start;
        for (int i = 1; i <= segments; i++) {
            double frac = (double) i / segments;
            Vec3d next = start.add(diff.multiply(frac));
            if (i < segments) {
                next = next.add(
                        (rng.nextDouble() - 0.5) * 2.0 * jitter,
                        (rng.nextDouble() - 0.5) * 2.0 * jitter,
                        (rng.nextDouble() - 0.5) * 2.0 * jitter
                );
            }
            addBillboardSegment(vc, mat, cam, prev, next, thickness * 1.8f, r, g, b, alpha * 0.5f);
            addBillboardSegment(vc, mat, cam, prev, next, thickness * 0.65f, 0.96f, 0.99f, 1.0f, alpha);
            prev = next;
        }
    }

    private static void addBillboardSegment(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                            Vec3d a, Vec3d b, float halfWidth,
                                            float r, float g, float bCol, float alpha) {
        Vec3d seg = b.subtract(a);
        if (seg.lengthSquared() < 1e-6) return;
        Vec3d mid = a.add(b).multiply(0.5);
        Vec3d view = cam.subtract(mid);
        Vec3d side = seg.crossProduct(view);
        if (side.lengthSquared() < 1e-6) {
            side = seg.crossProduct(new Vec3d(0, 1, 0));
            if (side.lengthSquared() < 1e-6) side = new Vec3d(1, 0, 0);
        }
        side = side.normalize().multiply(halfWidth);

        addDoubleSidedQuad(vc, mat, a.add(side), b.add(side), b.subtract(side), a.subtract(side),
                r, g, bCol, alpha, r, g, bCol, alpha);
    }

    private static void addDoubleSidedQuad(VertexConsumer vc, Matrix4f mat,
                                           Vec3d p0, Vec3d p1, Vec3d p2, Vec3d p3,
                                           float r1, float g1, float b1, float a1,
                                           float r2, float g2, float b2, float a2) {
        int ir1 = clampByte(r1), ig1 = clampByte(g1), ib1 = clampByte(b1), ia1 = clampByte(a1);
        int ir2 = clampByte(r2), ig2 = clampByte(g2), ib2 = clampByte(b2), ia2 = clampByte(a2);

        vc.vertex(mat, (float) p0.x, (float) p0.y, (float) p0.z).color(ir1, ig1, ib1, ia1);
        vc.vertex(mat, (float) p1.x, (float) p1.y, (float) p1.z).color(ir1, ig1, ib1, ia1);
        vc.vertex(mat, (float) p2.x, (float) p2.y, (float) p2.z).color(ir2, ig2, ib2, ia2);
        vc.vertex(mat, (float) p3.x, (float) p3.y, (float) p3.z).color(ir2, ig2, ib2, ia2);

        vc.vertex(mat, (float) p3.x, (float) p3.y, (float) p3.z).color(ir2, ig2, ib2, ia2);
        vc.vertex(mat, (float) p2.x, (float) p2.y, (float) p2.z).color(ir2, ig2, ib2, ia2);
        vc.vertex(mat, (float) p1.x, (float) p1.y, (float) p1.z).color(ir1, ig1, ib1, ia1);
        vc.vertex(mat, (float) p0.x, (float) p0.y, (float) p0.z).color(ir1, ig1, ib1, ia1);
    }

    private static int clampByte(float v) {
        return MathHelper.clamp((int) (v * 255.0f), 0, 255);
    }
}
