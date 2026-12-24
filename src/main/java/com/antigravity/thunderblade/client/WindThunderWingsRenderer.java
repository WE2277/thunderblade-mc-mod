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
 * v9.0 "左风右雷" (Left Wind, Right Thunder) World-Space VFX companion to our 3D Voxel Wing Model:
 * - Left Wingtip (左风): Luminous Cyan-Green Wind Contrail Ribbon + subtle emerald-cyan wind sparks
 * - Right Wingtip (右雷): Blazing Imperial-Gold Thunder Contrail Ribbon + crisp golden lightning sparks
 * - Vibrant Hollow Cyan-Green & Gold Expanding Sonic Boom Rings behind the player on Mach 1 / 3 / 5!
 * - Crystal-clear visibility in both First-Person (outer-edge Mach speed streaks ONLY) and Third-Person!
 */
public final class WindThunderWingsRenderer {
    private static final int MAX_TRAIL_POINTS = 38;
    private static final Map<Integer, Deque<TrailSample>> WING_TRAILS = new HashMap<>();

    private WindThunderWingsRenderer() {}

    private static final class TrailSample {
        final Vec3d center;
        final Vec3d leftTip;
        final Vec3d rightTip;
        final Vec3d rightAxis;
        final Vec3d upAxis;
        final boolean mach;
        int age;

        TrailSample(Vec3d center, Vec3d leftTip, Vec3d rightTip, Vec3d rightAxis, Vec3d upAxis, boolean mach) {
            this.center = center;
            this.leftTip = leftTip;
            this.rightTip = rightTip;
            this.rightAxis = rightAxis;
            this.upAxis = upAxis;
            this.mach = mach;
            this.age = 0;
        }
    }

    private record WingFrame(Vec3d anchor, Vec3d fwd, Vec3d right, Vec3d up, Vec3d leftTip, Vec3d rightTip,
                             float speed, boolean fallFlying, boolean mach) {}

    public static void tick() {
        Iterator<Map.Entry<Integer, Deque<TrailSample>>> mapIt = WING_TRAILS.entrySet().iterator();
        while (mapIt.hasNext()) {
            Deque<TrailSample> deque = mapIt.next().getValue();
            Iterator<TrailSample> it = deque.iterator();
            while (it.hasNext()) {
                TrailSample s = it.next();
                s.age++;
                if (s.age > 26) {
                    it.remove();
                }
            }
            if (deque.isEmpty()) {
                mapIt.remove();
            }
        }

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return;

        for (PlayerEntity player : client.world.getPlayers()) {
            if (!player.getEquippedStack(EquipmentSlot.CHEST).isOf(ThunderbladeMod.WIND_THUNDER_WINGS)) {
                continue;
            }
            boolean fallFlying = player.isFallFlying();
            double spd = player.getVelocity().length();
            if (!fallFlying && spd < 0.25) {
                continue;
            }

            WingFrame frame = computeFrame(player, 1.0f, (float) player.age);
            Vec3d tailCenter = frame.anchor.subtract(frame.fwd.multiply(1.15));
            Deque<TrailSample> deque = WING_TRAILS.computeIfAbsent(player.getId(), k -> new ArrayDeque<>());
            if (!deque.isEmpty()) {
                TrailSample last = deque.peekFirst();
                if (last.center.squaredDistanceTo(tailCenter) > 22.0 * 22.0) {
                    deque.clear();
                }
            }
            deque.addFirst(new TrailSample(
                    tailCenter, frame.leftTip, frame.rightTip,
                    frame.right, frame.up, frame.mach
            ));
            while (deque.size() > MAX_TRAIL_POINTS) {
                deque.removeLast();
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
            if (player.getPos().squaredDistanceTo(cam) > 180.0 * 180.0) {
                continue;
            }

            boolean isSelfFirstPerson = (player == client.player && client.options.getPerspective().isFirstPerson());
            WingFrame frame = computeFrame(player, tickDelta, time);

            if (!isSelfFirstPerson) {
                // Iconic Left-Wind (Cyan) / Right-Thunder (Gold) subtle wing edge lightning accents!
                renderAsymmetricWingAura(vc, mat, cam, player, frame, time);
                if (frame.fallFlying && frame.speed > 2.2f) {
                    renderSubtleMachHalo(vc, mat, frame);
                }
            } else if (frame.fallFlying && frame.speed > 1.85f) {
                // Clean outer-edge Mach 5 viewport speed-warp streaks (center 80% 100% clear!)
                renderCleanPeripheralStreaks(vc, mat, cam, player, tickDelta, time, frame.mach);
            }

            renderDualToneWindThunderTrail(vc, mat, cam, player.getId(), time, isSelfFirstPerson);
        }
    }

    private static WingFrame computeFrame(PlayerEntity player, float tickDelta, float time) {
        double px = MathHelper.lerp(tickDelta, player.prevX, player.getX());
        double py = MathHelper.lerp(tickDelta, player.prevY, player.getY());
        double pz = MathHelper.lerp(tickDelta, player.prevZ, player.getZ());

        boolean fallFlying = player.isFallFlying();
        Vec3d vel = player.getVelocity();
        float speed = (float) vel.length();
        boolean mach = fallFlying && (speed > 2.2f || player.isSprinting());

        Vec3d fwd;
        Vec3d right;
        Vec3d up;
        Vec3d anchor;

        if (fallFlying) {
            Vec3d look = player.getRotationVec(tickDelta).normalize();
            fwd = vel.lengthSquared() > 0.04 ? vel.normalize().lerp(look, 0.45).normalize() : look;
            right = fwd.crossProduct(new Vec3d(0, 1, 0));
            if (right.lengthSquared() < 0.002) {
                float yawRad = (float) Math.toRadians(MathHelper.lerpAngleDegrees(tickDelta, player.prevYaw, player.getYaw()));
                right = new Vec3d(-Math.cos(yawRad), 0, -Math.sin(yawRad));
            } else {
                right = right.normalize();
            }
            up = right.crossProduct(fwd).normalize();
            anchor = new Vec3d(px, py + 0.50, pz).add(up.multiply(0.24)).subtract(fwd.multiply(0.25));
        } else {
            float yawRad = (float) Math.toRadians(MathHelper.lerpAngleDegrees(tickDelta, player.prevBodyYaw, player.bodyYaw));
            fwd = new Vec3d(-Math.sin(yawRad), 0, Math.cos(yawRad));
            right = new Vec3d(-Math.cos(yawRad), 0, -Math.sin(yawRad));
            up = new Vec3d(0, 1, 0);
            anchor = new Vec3d(px, py + 1.30, pz).subtract(fwd.multiply(0.24));
        }

        // Match our ~2.05-block per-wing 3D Voxel wingtip coordinates!
        float phase = time * (mach ? 0.52f : (fallFlying ? 0.36f : 0.10f));
        float flapY = (float) Math.sin(phase) * (fallFlying ? 0.72f : 0.14f);
        float span = mach ? 1.95f : (fallFlying ? 2.02f : 1.55f);
        float backDist = mach ? 1.35f : (fallFlying ? 0.85f : 0.90f);

        Vec3d back = fwd.multiply(-1.0);
        // Note: right vector points to Steve's RIGHT (右雷); -right points to Steve's LEFT (左风)!
        Vec3d leftTip = anchor.add(right.multiply(-span)).add(up.multiply(0.22 + flapY)).add(back.multiply(backDist));
        Vec3d rightTip = anchor.add(right.multiply(span)).add(up.multiply(0.22 + flapY)).add(back.multiply(backDist));

        return new WingFrame(anchor, fwd, right, up, leftTip, rightTip, speed, fallFlying, mach);
    }

    /**
     * Asymmetrical "左风右雷" wing accents:
     * - Left Wing (左风): crisp turquoise-cyan wind filament
     * - Right Wing (右雷): blazing Imperial-Gold thunder lightning arc!
     */
    private static void renderAsymmetricWingAura(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                                 PlayerEntity player, WingFrame f, float time) {
        long step = (long) (time / 3.0f) * 43L + player.getId() * 19L;
        float alpha = f.mach ? 0.85f : (f.fallFlying ? 0.62f : 0.42f);
        float thick = f.mach ? 0.045f : 0.028f;

        // Left Wing (左风): Cyan-Turquoise wind arc
        renderMiniLightning(vc, mat, cam, f.anchor.add(f.right.multiply(-0.25)), f.leftTip,
                thick, 4, step + 11L, 0.15f, 0.96f, 0.92f, alpha);
        // Right Wing (右雷): Blazing Imperial-Gold lightning arc!
        renderMiniLightning(vc, mat, cam, f.anchor.add(f.right.multiply(0.25)), f.rightTip,
                thick * 1.15f, 4, step + 29L, 1.0f, 0.84f, 0.22f, Math.min(1.0f, alpha * 1.15f));
    }

    private static void renderSubtleMachHalo(VertexConsumer vc, Matrix4f mat, WingFrame f) {
        float intensity = MathHelper.clamp((f.speed - 2.2f) / 2.2f, 0.20f, 0.78f);
        Vec3d ringPos = f.anchor.subtract(f.fwd.multiply(1.65));
        renderOrientedRing(vc, mat, ringPos, f.fwd, 1.85f, 0.14f, 30, 0.22f, 0.98f, 0.88f, 0.42f * intensity);
        renderOrientedRing(vc, mat, ringPos.subtract(f.fwd.multiply(0.65)), f.fwd, 2.45f, 0.12f, 30,
                1.0f, 0.86f, 0.24f, 0.34f * intensity);
    }

    /**
     * Iconic Dual-Tone "左风右雷" Sky Trail:
     * - Left Wingtip -> Luminous Cyan-Green Wind Ribbon
     * - Right Wingtip -> Blazing Imperial-Gold Thunder Ribbon
     * - Twin Spiraling Gold & Cyan Qi Threads trailing cleanly behind the player!
     */
    private static void renderDualToneWindThunderTrail(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                                       int playerId, float time, boolean isSelfFirstPerson) {
        Deque<TrailSample> deque = WING_TRAILS.get(playerId);
        if (deque == null || deque.size() < 2) return;

        TrailSample prev = null;
        int idx = 0;
        int total = deque.size();

        Vec3d prevHelix1 = null;
        Vec3d prevHelix2 = null;

        for (TrailSample cur : deque) {
            float frac = 1.0f - ((float) idx / total);
            float alpha = MathHelper.clamp((float) Math.pow(frac, 1.30) * 0.72f, 0.0f, 0.72f);

            double helixAng = idx * 0.62 - time * 0.44;
            double helixR = 0.72 + (1.0 - frac) * 0.75;
            Vec3d h1 = cur.center
                    .add(cur.rightAxis.multiply(Math.cos(helixAng) * helixR))
                    .add(cur.upAxis.multiply(Math.sin(helixAng) * helixR));
            Vec3d h2 = cur.center
                    .add(cur.rightAxis.multiply(Math.cos(helixAng + Math.PI) * helixR))
                    .add(cur.upAxis.multiply(Math.sin(helixAng + Math.PI) * helixR));

            if (prev != null) {
                int skipCount = isSelfFirstPerson ? 4 : 1;
                if (idx <= skipCount) {
                    prev = cur;
                    prevHelix1 = h1;
                    prevHelix2 = h2;
                    idx++;
                    continue;
                }

                // Left Wind Cyan-Green & Right Thunder Imperial Gold!
                float wr = 0.12f, wg = 0.96f, wb = 0.88f;
                float gr = 1.0f,  gg = 0.84f, gb = 0.22f;

                // 1. Sleek central white-cyan wind slipstream
                float coreW = (cur.mach ? 0.22f : 0.12f) * frac;
                addBillboardSegment(vc, mat, cam, prev.center, cur.center, coreW, wr, wg, wb, alpha * 0.34f);
                addBillboardSegment(vc, mat, cam, prev.center, cur.center, coreW * 0.40f, 0.96f, 1.0f, 1.0f, alpha * 0.62f);

                // 2. LEFT WINGTIP (左风): Vibrant Cyan-Green Wind Ribbon!
                float tipW = (cur.mach ? 0.24f : 0.15f) * frac;
                addBillboardSegment(vc, mat, cam, prev.leftTip, cur.leftTip, tipW, wr, wg, wb, alpha * 0.68f);
                addBillboardSegment(vc, mat, cam, prev.leftTip, cur.leftTip, tipW * 0.38f, 0.92f, 1.0f, 0.98f, alpha * 0.86f);

                // 3. RIGHT WINGTIP (右雷): Blazing Imperial-Gold Thunder Ribbon!
                addBillboardSegment(vc, mat, cam, prev.rightTip, cur.rightTip, tipW, gr, gg, gb, alpha * 0.72f);
                addBillboardSegment(vc, mat, cam, prev.rightTip, cur.rightTip, tipW * 0.38f, 1.0f, 0.98f, 0.88f, alpha * 0.88f);

                // 4. Twin Gold & Cyan Qi Spiral Threads!
                if (prevHelix1 != null && prevHelix2 != null) {
                    float hW = (cur.mach ? 0.11f : 0.07f) * frac;
                    addBillboardSegment(vc, mat, cam, prevHelix1, h1, hW, gr, gg, gb, alpha * 0.65f);
                    addBillboardSegment(vc, mat, cam, prevHelix2, h2, hW, wr, wg, wb, alpha * 0.60f);
                }

                // 5. Crisp golden lightning sparks snapping across the Mach 5 wake!
                if (cur.mach && idx >= 4 && idx % 6 == 0 && alpha > 0.22f) {
                    long seed = (long) (time / 2.5f) * 61L + idx * 23L + playerId;
                    renderMiniLightning(vc, mat, cam, cur.leftTip, cur.rightTip, 0.048f * frac, 4, seed,
                            gr, gg, gb, alpha * 0.68f);
                }
            }

            prev = cur;
            prevHelix1 = h1;
            prevHelix2 = h2;
            idx++;
        }
    }

    private static void renderCleanPeripheralStreaks(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                                     PlayerEntity player, float tickDelta, float time, boolean mach) {
        Vec3d look = player.getRotationVec(tickDelta).normalize();
        Vec3d right = look.crossProduct(new Vec3d(0, 1, 0));
        if (right.lengthSquared() < 0.01) right = new Vec3d(1, 0, 0);
        else right = right.normalize();
        Vec3d up = right.crossProduct(look).normalize();

        int count = mach ? 12 : 6;
        float speedAlpha = mach ? 0.44f : 0.24f;
        Random rng = new Random((long) (time / 1.5f) * 97L + player.getId());

        for (int i = 0; i < count; i++) {
            double ang = (Math.PI * 2.0 * i) / count + rng.nextDouble() * 0.35;
            double radial = 2.75 + rng.nextDouble() * 1.45; // Far edges only — center 80% 100% clear!
            double zFront = 2.4 + rng.nextDouble() * 4.5;
            double len = (mach ? 2.2 : 1.4) + rng.nextDouble() * 1.8;

            Vec3d offset = right.multiply(Math.cos(ang) * radial).add(up.multiply(Math.sin(ang) * radial * 0.72));
            Vec3d a = cam.add(look.multiply(zFront)).add(offset);
            Vec3d b = a.subtract(look.multiply(len));

            boolean gold = mach && (i % 3 == 0);
            addBillboardSegment(vc, mat, cam, a, b, 0.025f,
                    gold ? 1.0f : 0.16f, gold ? 0.86f : 0.96f, gold ? 0.22f : 0.90f, speedAlpha);
        }
    }

    /**
     * Vibrant Hollow Cyan-Green & Gold Expanding 3D Sonic Boom Ring (like 林凡Gg's Mach 5 shockwave!).
     */
    public static void renderSonicBoomRing(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                           Vec3d center, Vec3d flightDirRaw, float maxRadius,
                                           float progress, float r, float g, float b) {
        Vec3d fwd = flightDirRaw.lengthSquared() > 1e-4 ? flightDirRaw.normalize() : new Vec3d(0, 0, 1);
        float expand = (float) Math.pow(progress, 0.45);
        float rad = MathHelper.lerp(expand, 1.35f, maxRadius);
        float alpha = MathHelper.clamp((1.0f - progress) * 1.30f, 0.0f, 0.84f);
        float band = Math.max(0.18f, maxRadius * 0.085f * (1.0f - progress * 0.42f));

        renderOrientedRing(vc, mat, center, fwd, rad, band, 42, r, g, b, alpha * 0.82f);
        renderOrientedRing(vc, mat, center.add(fwd.multiply(0.10)), fwd, rad * 0.95f, band * 0.42f, 42,
                0.98f, 1.0f, 1.0f, alpha * 0.92f);

        Vec3d right = fwd.crossProduct(new Vec3d(0, 1, 0));
        if (right.lengthSquared() < 0.001) right = new Vec3d(1, 0, 0);
        else right = right.normalize();
        Vec3d up = right.crossProduct(fwd).normalize();

        int segs = 28;
        float coneLen = Math.min(3.2f, maxRadius * 0.40f) * (1.0f - progress * 0.4f);
        float backR = rad * 1.24f;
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
                    0.96f, 1.0f, 1.0f, alpha * 0.24f,
                    r, g, b, 0.0f);
        }

        if (progress < 0.65f) {
            long seed = Double.doubleToLongBits(center.x + center.z) + (long) (progress * 10.0f) * 31L;
            for (int k = 0; k < 6; k++) {
                double a = (Math.PI * 2.0 * k) / 6.0;
                Vec3d radial = right.multiply(Math.cos(a)).add(up.multiply(Math.sin(a)));
                Vec3d p0 = center.add(radial.multiply(rad * 0.92));
                Vec3d p1 = center.add(radial.multiply(rad * 1.34)).subtract(fwd.multiply(coneLen * 0.35));
                renderMiniLightning(vc, mat, cam, p0, p1, 0.068f * alpha, 4, seed + k * 23L,
                        k % 2 == 0 ? 1.0f : 0.14f, k % 2 == 0 ? 0.86f : 0.96f, k % 2 == 0 ? 0.22f : 0.90f, alpha * 0.82f);
            }
        }
    }

    // ---- Low-level Geometry Helpers ----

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
                    r, g, b, alpha, r, g, b, alpha * 0.22f);
        }
    }

    private static void renderMiniLightning(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                            Vec3d start, Vec3d end, float thickness, int segments,
                                            long seed, float r, float g, float b, float alpha) {
        Random rng = new Random(seed);
        Vec3d diff = end.subtract(start);
        double len = diff.length();
        if (len < 0.05) return;
        double jitter = Math.min(0.38, len * 0.14);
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
            addBillboardSegment(vc, mat, cam, prev, next, thickness * 0.65f, 0.98f, 1.0f, 1.0f, alpha);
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
