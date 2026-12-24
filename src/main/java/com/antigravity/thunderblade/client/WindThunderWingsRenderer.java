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
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * v10.0 Upgraded "左风右雷" (Left Wind Emerald, Right Thunder Gold-Violet) World-Space VFX:
 * - Real 3D tumbling glowing Wind Feathers (emerald-jade) & Thunder Feathers (gold-violet) shedding off both wings in flight!
 * - Dual-tone wingtip ribbons (Emerald-Green Left Wind / Imperial-Gold & Violet Right Thunder)
 * - Double-concentric layered Mach Sonic Boom Rings with spinning wind-blade petals & radial lightning!
 * - Crystal-clear forward visibility in both First-Person and Third-Person!
 */
public final class WindThunderWingsRenderer {
    private static final int MAX_TRAIL_POINTS = 40;
    private static final int MAX_FEATHERS = 90;
    private static final Random RNG = new Random();

    private static final Map<Integer, Deque<TrailSample>> WING_TRAILS = new HashMap<>();
    private static final List<FloatingFeather> FLOATING_FEATHERS = new ArrayList<>();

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

    private static final class FloatingFeather {
        Vec3d pos;
        Vec3d vel;
        float yaw;
        float pitch;
        float spinYaw;
        float spinPitch;
        final boolean isThunder; // false = Left Wind (Emerald-Jade), true = Right Thunder (Gold-Violet)
        int age;
        final int maxAge;

        FloatingFeather(Vec3d pos, Vec3d vel, boolean isThunder) {
            this.pos = pos;
            this.vel = vel;
            this.isThunder = isThunder;
            this.yaw = RNG.nextFloat() * 6.28f;
            this.pitch = (RNG.nextFloat() - 0.5f) * 2.5f;
            this.spinYaw = (RNG.nextFloat() - 0.5f) * 0.28f;
            this.spinPitch = (RNG.nextFloat() - 0.5f) * 0.22f;
            this.age = 0;
            this.maxAge = 20 + RNG.nextInt(14);
        }
    }

    private record WingFrame(Vec3d anchor, Vec3d fwd, Vec3d right, Vec3d up, Vec3d leftTip, Vec3d rightTip,
                             float speed, boolean fallFlying, boolean mach) {}

    public static void tick() {
        // Age trails
        Iterator<Map.Entry<Integer, Deque<TrailSample>>> mapIt = WING_TRAILS.entrySet().iterator();
        while (mapIt.hasNext()) {
            Deque<TrailSample> deque = mapIt.next().getValue();
            Iterator<TrailSample> it = deque.iterator();
            while (it.hasNext()) {
                TrailSample s = it.next();
                s.age++;
                if (s.age > 26) it.remove();
            }
            if (deque.isEmpty()) mapIt.remove();
        }

        // Update tumbling 3D glowing feathers
        Iterator<FloatingFeather> fit = FLOATING_FEATHERS.iterator();
        while (fit.hasNext()) {
            FloatingFeather f = fit.next();
            f.age++;
            if (f.age >= f.maxAge) {
                fit.remove();
                continue;
            }
            f.pos = f.pos.add(f.vel);
            f.vel = f.vel.multiply(0.92).add(0, -0.008, 0);
            f.yaw += f.spinYaw;
            f.pitch += f.spinPitch;
        }

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return;

        for (PlayerEntity player : client.world.getPlayers()) {
            if (!player.getEquippedStack(EquipmentSlot.CHEST).isOf(ThunderbladeMod.WIND_THUNDER_WINGS)) {
                continue;
            }
            boolean fallFlying = player.isFallFlying();
            double spd = player.getVelocity().length();
            if (!fallFlying && spd < 0.25) continue;

            WingFrame frame = computeFrame(player, 1.0f, (float) player.age);
            Vec3d tailCenter = frame.anchor.subtract(frame.fwd.multiply(1.15));
            Deque<TrailSample> deque = WING_TRAILS.computeIfAbsent(player.getId(), k -> new ArrayDeque<>());
            if (!deque.isEmpty()) {
                TrailSample last = deque.peekFirst();
                if (last.center.squaredDistanceTo(tailCenter) > 22.0 * 22.0) deque.clear();
            }
            deque.addFirst(new TrailSample(
                    tailCenter, frame.leftTip, frame.rightTip,
                    frame.right, frame.up, frame.mach
            ));
            while (deque.size() > MAX_TRAIL_POINTS) deque.removeLast();

            // Shed gorgeous 3D tumbling Emerald-Wind & Gold-Thunder feathers off BOTH wingtips!
            if (fallFlying && FLOATING_FEATHERS.size() < MAX_FEATHERS && (frame.mach || player.age % 2 == 0)) {
                Vec3d backDrift = frame.fwd.multiply(-0.18);
                // Left Wind Feather (Emerald-Jade)
                Vec3d lv = backDrift.add(frame.right.multiply(-0.08 - RNG.nextDouble() * 0.10))
                        .add(0, (RNG.nextDouble() - 0.4) * 0.12, 0);
                FLOATING_FEATHERS.add(new FloatingFeather(frame.leftTip.subtract(frame.fwd.multiply(0.6)), lv, false));

                // Right Thunder Feather (Imperial Gold & Violet)
                Vec3d rv = backDrift.add(frame.right.multiply(0.08 + RNG.nextDouble() * 0.10))
                        .add(0, (RNG.nextDouble() - 0.4) * 0.12, 0);
                FLOATING_FEATHERS.add(new FloatingFeather(frame.rightTip.subtract(frame.fwd.multiply(0.6)), rv, true));
            }
        }
    }

    public static void clear() {
        WING_TRAILS.clear();
        FLOATING_FEATHERS.clear();
    }

    public static void renderAllPlayers(VertexConsumer vc, Matrix4f mat, Vec3d cam, float tickDelta, float time) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return;

        // Render all tumbling 3D glowing Wind & Thunder Feathers in the sky!
        renderFloatingFeathers(vc, mat, cam, tickDelta);

        for (PlayerEntity player : client.world.getPlayers()) {
            if (!player.getEquippedStack(EquipmentSlot.CHEST).isOf(ThunderbladeMod.WIND_THUNDER_WINGS)) {
                continue;
            }
            if (player.getPos().squaredDistanceTo(cam) > 180.0 * 180.0) continue;

            boolean isSelfFirstPerson = (player == client.player && client.options.getPerspective().isFirstPerson());
            WingFrame frame = computeFrame(player, tickDelta, time);

            if (!isSelfFirstPerson) {
                renderAsymmetricWingAura(vc, mat, cam, player, frame, time);
                if (frame.fallFlying && frame.speed > 2.2f) {
                    renderSubtleMachHalo(vc, mat, frame);
                }
            } else if (frame.fallFlying && frame.speed > 1.85f) {
                renderCleanPeripheralStreaks(vc, mat, cam, player, tickDelta, time, frame.mach);
            }

            renderDualToneWindThunderTrail(vc, mat, cam, player.getId(), time, isSelfFirstPerson);
        }
    }

    private static void renderFloatingFeathers(VertexConsumer vc, Matrix4f mat, Vec3d cam, float tickDelta) {
        for (FloatingFeather f : FLOATING_FEATHERS) {
            // Skip any feather right inside the camera lens
            if (f.pos.squaredDistanceTo(cam) < 2.2 * 2.2) continue;

            float prog = (f.age + tickDelta) / f.maxAge;
            float alpha = MathHelper.clamp((1.0f - prog) * 1.4f, 0.0f, 0.90f);
            Vec3d p = f.pos.add(f.vel.multiply(tickDelta));

            float cy = MathHelper.cos(f.yaw), sy = MathHelper.sin(f.yaw);
            float cp = MathHelper.cos(f.pitch), sp = MathHelper.sin(f.pitch);
            Vec3d dir = new Vec3d(cy * cp, sp, sy * cp);
            Vec3d side = new Vec3d(-sy, 0, cy).multiply(0.11);

            Vec3d root = p.subtract(dir.multiply(0.28));
            Vec3d tip = p.add(dir.multiply(0.32));
            Vec3d midL = p.add(side);
            Vec3d midR = p.subtract(side);

            if (!f.isThunder) {
                // Emerald-Jade Wind Feather
                addDoubleSidedQuad(vc, mat, root, midL, tip, midR,
                        0.88f, 1.0f, 0.95f, alpha,
                        0.08f, 0.96f, 0.68f, alpha * 0.92f);
            } else {
                // Imperial-Gold & Electric-Violet Thunder Feather
                addDoubleSidedQuad(vc, mat, root, midL, tip, midR,
                        1.0f, 0.90f, 0.25f, alpha,
                        0.68f, 0.28f, 1.0f, alpha * 0.92f);
            }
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

        Vec3d fwd, right, up, anchor;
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

        float phase = time * (mach ? 0.52f : (fallFlying ? 0.36f : 0.10f));
        float flapY = (float) Math.sin(phase) * (fallFlying ? 0.72f : 0.14f);
        float span = mach ? 1.95f : (fallFlying ? 2.02f : 1.55f);
        float backDist = mach ? 1.35f : (fallFlying ? 0.85f : 0.90f);

        Vec3d back = fwd.multiply(-1.0);
        // -right = Steve's LEFT (左风 Emerald), +right = Steve's RIGHT (右雷 Gold-Violet)!
        Vec3d leftTip = anchor.add(right.multiply(-span)).add(up.multiply(0.22 + flapY)).add(back.multiply(backDist));
        Vec3d rightTip = anchor.add(right.multiply(span)).add(up.multiply(0.22 + flapY)).add(back.multiply(backDist));

        return new WingFrame(anchor, fwd, right, up, leftTip, rightTip, speed, fallFlying, mach);
    }

    private static void renderAsymmetricWingAura(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                                 PlayerEntity player, WingFrame f, float time) {
        long step = (long) (time / 2.5f) * 43L + player.getId() * 19L;
        float alpha = f.mach ? 0.88f : (f.fallFlying ? 0.66f : 0.45f);
        float thick = f.mach ? 0.048f : 0.030f;

        // Left Wing (左风): Emerald-Jade wind arc
        renderMiniLightning(vc, mat, cam, f.anchor.add(f.right.multiply(-0.25)), f.leftTip,
                thick, 5, step + 11L, 0.08f, 0.96f, 0.68f, alpha);
        // Right Wing (右雷): Blazing Imperial-Gold & Violet lightning arcs!
        renderMiniLightning(vc, mat, cam, f.anchor.add(f.right.multiply(0.25)), f.rightTip,
                thick * 1.15f, 5, step + 29L, 1.0f, 0.84f, 0.22f, Math.min(1.0f, alpha * 1.15f));
        renderMiniLightning(vc, mat, cam, f.anchor.add(f.right.multiply(0.35)), f.rightTip.subtract(f.up.multiply(0.2)),
                thick * 0.85f, 4, step + 71L, 0.68f, 0.28f, 1.0f, alpha * 0.85f);
    }

    private static void renderSubtleMachHalo(VertexConsumer vc, Matrix4f mat, WingFrame f) {
        float intensity = MathHelper.clamp((f.speed - 2.2f) / 2.2f, 0.20f, 0.78f);
        Vec3d ringPos = f.anchor.subtract(f.fwd.multiply(1.65));
        renderOrientedRing(vc, mat, ringPos, f.fwd, 1.85f, 0.14f, 30, 0.08f, 0.96f, 0.68f, 0.44f * intensity);
        renderOrientedRing(vc, mat, ringPos.subtract(f.fwd.multiply(0.65)), f.fwd, 2.45f, 0.12f, 30,
                1.0f, 0.86f, 0.24f, 0.38f * intensity);
    }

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
            float alpha = MathHelper.clamp((float) Math.pow(frac, 1.25) * 0.76f, 0.0f, 0.76f);

            double helixAng = idx * 0.62 - time * 0.46;
            double helixR = 0.75 + (1.0 - frac) * 0.85;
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

                // Emerald-Jade Wind (Left) vs Imperial Gold & Violet Thunder (Right)!
                float wr = 0.06f, wg = 0.96f, wb = 0.68f;
                float gr = 1.0f,  gg = 0.84f, gb = 0.22f;
                float vr = 0.66f, vg = 0.26f, vb = 1.0f;

                // 1. Sleek central slipstream spine
                float coreW = (cur.mach ? 0.22f : 0.12f) * frac;
                addBillboardSegment(vc, mat, cam, prev.center, cur.center, coreW, wr, wg, wb, alpha * 0.34f);
                addBillboardSegment(vc, mat, cam, prev.center, cur.center, coreW * 0.40f, 0.96f, 1.0f, 1.0f, alpha * 0.62f);

                // 2. LEFT WINGTIP (左风): Vivid Emerald-Jade Wind Ribbon!
                float tipW = (cur.mach ? 0.26f : 0.16f) * frac;
                addBillboardSegment(vc, mat, cam, prev.leftTip, cur.leftTip, tipW, wr, wg, wb, alpha * 0.74f);
                addBillboardSegment(vc, mat, cam, prev.leftTip, cur.leftTip, tipW * 0.38f, 0.90f, 1.0f, 0.96f, alpha * 0.90f);

                // 3. RIGHT WINGTIP (右雷): Blazing Imperial-Gold & Violet Thunder Ribbon!
                addBillboardSegment(vc, mat, cam, prev.rightTip, cur.rightTip, tipW, gr, gg, gb, alpha * 0.78f);
                addBillboardSegment(vc, mat, cam, prev.rightTip, cur.rightTip, tipW * 0.38f, 1.0f, 0.98f, 0.88f, alpha * 0.92f);

                // 4. Intertwining Wind-Emerald & Thunder-Violet/Gold Qi Spirals!
                if (prevHelix1 != null && prevHelix2 != null) {
                    float hW = (cur.mach ? 0.13f : 0.08f) * frac;
                    addBillboardSegment(vc, mat, cam, prevHelix1, h1, hW, gr, gg, gb, alpha * 0.72f);
                    addBillboardSegment(vc, mat, cam, prevHelix2, h2, hW, wr, wg, wb, alpha * 0.70f);
                }

                // 5. Jagged Gold-Violet Lightning Bolts jumping across the Mach wake!
                if (cur.mach && idx >= 4 && idx % 5 == 0 && alpha > 0.22f) {
                    long seed = (long) (time / 2.2f) * 61L + idx * 23L + playerId;
                    boolean useV = (idx % 10 == 0);
                    renderMiniLightning(vc, mat, cam, cur.leftTip, cur.rightTip, 0.052f * frac, 5, seed,
                            useV ? vr : gr, useV ? vg : gg, useV ? vb : gb, alpha * 0.75f);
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
            double radial = 2.75 + rng.nextDouble() * 1.45;
            double zFront = 2.4 + rng.nextDouble() * 4.5;
            double len = (mach ? 2.2 : 1.4) + rng.nextDouble() * 1.8;

            Vec3d offset = right.multiply(Math.cos(ang) * radial).add(up.multiply(Math.sin(ang) * radial * 0.72));
            Vec3d a = cam.add(look.multiply(zFront)).add(offset);
            Vec3d b = a.subtract(look.multiply(len));

            boolean gold = mach && (i % 3 == 0);
            addBillboardSegment(vc, mat, cam, a, b, 0.025f,
                    gold ? 1.0f : 0.08f, gold ? 0.86f : 0.96f, gold ? 0.22f : 0.72f, speedAlpha);
        }
    }

    /**
     * Double-Concentric Layered 3D Mach Sonic Boom Ring (Emerald-Wind outer + Gold-Thunder inner + spinning petals + lightning)!
     */
    public static void renderSonicBoomRing(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                           Vec3d center, Vec3d flightDirRaw, float maxRadius,
                                           float progress, float r, float g, float b) {
        Vec3d fwd = flightDirRaw.lengthSquared() > 1e-4 ? flightDirRaw.normalize() : new Vec3d(0, 0, 1);
        float expand = (float) Math.pow(progress, 0.45);
        float rad = MathHelper.lerp(expand, 1.35f, maxRadius);
        float alpha = MathHelper.clamp((1.0f - progress) * 1.32f, 0.0f, 0.86f);
        float band = Math.max(0.20f, maxRadius * 0.088f * (1.0f - progress * 0.42f));

        // 1. Outer Emerald-Cyan Wind Shock Ring + White-Hot Inner Edge + Secondary Golden Thunder Ring!
        renderOrientedRing(vc, mat, center, fwd, rad, band, 44, 0.08f, 0.96f, 0.74f, alpha * 0.84f);
        renderOrientedRing(vc, mat, center.add(fwd.multiply(0.10)), fwd, rad * 0.94f, band * 0.42f, 44,
                0.98f, 1.0f, 1.0f, alpha * 0.94f);
        renderOrientedRing(vc, mat, center.subtract(fwd.multiply(0.65)), fwd, rad * 0.76f, band * 0.55f, 36,
                1.0f, 0.85f, 0.22f, alpha * 0.74f);

        Vec3d right = fwd.crossProduct(new Vec3d(0, 1, 0));
        if (right.lengthSquared() < 0.001) right = new Vec3d(1, 0, 0);
        else right = right.normalize();
        Vec3d up = right.crossProduct(fwd).normalize();

        // 2. Translucent conical Mach vapor skirt
        int segs = 28;
        float coneLen = Math.min(3.4f, maxRadius * 0.42f) * (1.0f - progress * 0.4f);
        float backR = rad * 1.24f;
        for (int i = 0; i < segs; i++) {
            double a0 = (Math.PI * 2.0 * i) / segs;
            double a1 = (Math.PI * 2.0 * (i + 1)) / segs;
            Vec3d dir0 = right.multiply(Math.cos(a0)).add(up.multiply(Math.sin(a0)));
            Vec3d dir1 = right.multiply(Math.cos(a1)).add(up.multiply(Math.sin(a1)));
            addDoubleSidedQuad(vc, mat,
                    center.add(dir0.multiply(rad)), center.add(dir1.multiply(rad)),
                    center.subtract(fwd.multiply(coneLen)).add(dir1.multiply(backR)),
                    center.subtract(fwd.multiply(coneLen)).add(dir0.multiply(backR)),
                    0.96f, 1.0f, 1.0f, alpha * 0.24f, r, g, b, 0.0f);
        }

        // 3. 8 Spinning Glowing Wind-Blade Petals + 8 Radial Lightning Bolts around the outer rim!
        if (progress < 0.75f) {
            long seed = Double.doubleToLongBits(center.x + center.z) + (long) (progress * 10.0f) * 31L;
            double spin = progress * 2.6;
            for (int k = 0; k < 8; k++) {
                double a = spin + (Math.PI * 2.0 * k) / 8.0;
                Vec3d radial = right.multiply(Math.cos(a)).add(up.multiply(Math.sin(a)));
                Vec3d tang = right.multiply(-Math.sin(a)).add(up.multiply(Math.cos(a)));

                // Spinning diamond wind-petal
                Vec3d petalBase = center.add(radial.multiply(rad * 0.88));
                Vec3d petalTip = center.add(radial.multiply(rad * 1.18)).subtract(fwd.multiply(0.4));
                Vec3d pL = petalBase.add(tang.multiply(0.24));
                Vec3d pR = petalBase.subtract(tang.multiply(0.24));
                boolean gold = (k % 2 == 0);
                addDoubleSidedQuad(vc, mat, petalBase, pL, petalTip, pR,
                        gold ? 1.0f : 0.08f, gold ? 0.88f : 0.96f, gold ? 0.24f : 0.72f, alpha * 0.85f,
                        0.98f, 1.0f, 1.0f, alpha * 0.92f);

                // Radial golden/emerald spark arc
                Vec3d p1 = center.add(radial.multiply(rad * 1.38)).subtract(fwd.multiply(coneLen * 0.35));
                renderMiniLightning(vc, mat, cam, petalBase, p1, 0.072f * alpha, 4, seed + k * 23L,
                        gold ? 1.0f : 0.08f, gold ? 0.86f : 0.96f, gold ? 0.22f : 0.72f, alpha * 0.82f);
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
                    center.add(d0.multiply(outerR)), center.add(d1.multiply(outerR)),
                    center.add(d1.multiply(innerR)), center.add(d0.multiply(innerR)),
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
        double jitter = Math.min(0.40, len * 0.14);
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
            addBillboardSegment(vc, mat, cam, prev, next, thickness * 1.8f, r, g, b, alpha * 0.52f);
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
