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
 * v7.0 Sleek, Crystal-Clear GPU 3D Renderer for Han Li's Wind-Thunder Wings (《凡人修仙传》风雷翅):
 * - Proportional ~3.2-block wingspan with TRUE hinged 3D shoulder flapping & organic feather-tip whip!
 * - Sweeps back dynamically like a diving falcon during steep high-speed dives!
 * - CRYSTAL-CLEAR visibility: ZERO opaque cones or blinding blobs in front of the player's face!
 * - Sleek, razor-sharp twin wingtip ribbons + subtle golden-violet Qi double-helix behind the player!
 * - Crisp, hollow 3D Mach Sonic Boom Rings spawning cleanly BEHIND the player!
 */
public final class WindThunderWingsRenderer {
    private static final int MAX_TRAIL_POINTS = 36;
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
                             float scale, float flapRad, float tipLagRad, float sweepBack,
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
            // Offset trail center slightly behind the player so it never overlaps their body/camera
            Vec3d tailCenter = frame.anchor.subtract(frame.fwd.multiply(1.05));
            Deque<TrailSample> deque = WING_TRAILS.computeIfAbsent(player.getId(), k -> new ArrayDeque<>());
            if (!deque.isEmpty()) {
                TrailSample last = deque.peekFirst();
                if (last.center.squaredDistanceTo(tailCenter) > 18.0 * 18.0) {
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
            if (player.getPos().squaredDistanceTo(cam) > 160.0 * 160.0) {
                continue;
            }

            boolean isSelfFirstPerson = (player == client.player && client.options.getPerspective().isFirstPerson());
            WingFrame frame = computeFrame(player, tickDelta, time);

            if (!isSelfFirstPerson) {
                renderSleekFlappingWings(vc, mat, cam, player, frame, time);
                // Sleek hollow translucent Mach shock ring behind shoulders (NEVER blocks vision!)
                if (frame.fallFlying && frame.speed > 1.75f) {
                    renderSubtleMachHalo(vc, mat, frame, time);
                }
            } else if (frame.fallFlying && frame.speed > 1.65f) {
                // Ultra-clean far-peripheral wind lines ONLY at the very outer screen edges!
                renderCleanPeripheralStreaks(vc, mat, cam, player, tickDelta, time, frame.mach);
            }

            renderSleekCometTrail(vc, mat, cam, player.getId(), time, isSelfFirstPerson);
        }
    }

    private static WingFrame computeFrame(PlayerEntity player, float tickDelta, float time) {
        double px = MathHelper.lerp(tickDelta, player.prevX, player.getX());
        double py = MathHelper.lerp(tickDelta, player.prevY, player.getY());
        double pz = MathHelper.lerp(tickDelta, player.prevZ, player.getZ());

        boolean fallFlying = player.isFallFlying();
        Vec3d vel = player.getVelocity();
        float speed = (float) vel.length();
        boolean mach = fallFlying && (speed > 1.80f || player.isSprinting());

        Vec3d fwd;
        Vec3d right;
        Vec3d up;
        Vec3d anchor;

        if (fallFlying) {
            Vec3d look = player.getRotationVec(tickDelta).normalize();
            fwd = vel.lengthSquared() > 0.04 ? vel.normalize().lerp(look, 0.45).normalize() : look;
            Vec3d worldUp = new Vec3d(0, 1, 0);
            right = fwd.crossProduct(worldUp);
            if (right.lengthSquared() < 0.002) {
                float yawRad = (float) Math.toRadians(MathHelper.lerpAngleDegrees(tickDelta, player.prevYaw, player.getYaw()));
                right = new Vec3d(-Math.cos(yawRad), 0, -Math.sin(yawRad));
            } else {
                right = right.normalize();
            }
            up = right.crossProduct(fwd).normalize();
            anchor = new Vec3d(px, py + 0.52, pz).add(up.multiply(0.24)).subtract(fwd.multiply(0.20));
        } else {
            float yawRad = (float) Math.toRadians(MathHelper.lerpAngleDegrees(tickDelta, player.prevBodyYaw, player.bodyYaw));
            fwd = new Vec3d(-Math.sin(yawRad), 0, Math.cos(yawRad));
            right = new Vec3d(-Math.cos(yawRad), 0, -Math.sin(yawRad));
            up = new Vec3d(0, 1, 0);
            anchor = new Vec3d(px, py + 1.32, pz).subtract(fwd.multiply(0.22));
        }

        // Sleek, proportional wing scale (~3.0 - 3.6 blocks total wingspan — stylish & never blocks screen!)
        float scale = mach ? 1.12f : (fallFlying ? 1.0f : 0.86f);

        // TRUE HINGED 3D WING FLAPPING ANIMATION!
        // Climbing or accelerating -> big energetic wingbeats; steep dive -> falcon tuck; idle -> calm breathing!
        float flapSpeed;
        float flapAmp;
        if (!fallFlying) {
            flapSpeed = 0.14f;
            flapAmp = 0.24f; // ~14 deg gentle breathing
        } else if (mach) {
            flapSpeed = 0.62f;
            flapAmp = 0.48f; // Rapid powerful ~28 deg supersonic wingbeats!
        } else {
            // Even bigger graceful strokes when climbing upward!
            float climbFactor = (float) MathHelper.clamp(fwd.y * 0.5 + 0.5, 0.35, 1.0);
            flapSpeed = 0.38f + climbFactor * 0.14f;
            flapAmp = 0.42f + climbFactor * 0.28f; // Dramatic ~25° to ~40° real bird/angel wingbeats!
        }

        float phase = time * flapSpeed;
        float flapRad = (float) Math.sin(phase) * flapAmp;
        // Outer wingtip bends with a 0.85-radian phase lag behind the shoulder for fluid organic whipping!
        float tipLagRad = (float) Math.sin(phase - 0.85f) * (flapAmp * 0.55f);

        // Dynamic aerodynamic sweep-back when diving fast or boosting
        float diveTuck = fallFlying ? MathHelper.clamp((float) (-fwd.y) * 0.55f, 0.0f, 0.55f) : 0.0f;
        float sweepBack = (mach ? 0.82f : (fallFlying ? 0.52f : 0.28f)) + diveTuck;

        Vec3d leftTip = computeWingPoint(anchor, fwd, right, up, -1, scale, flapRad, tipLagRad, sweepBack, 1.0f);
        Vec3d rightTip = computeWingPoint(anchor, fwd, right, up, 1, scale, flapRad, tipLagRad, sweepBack, 1.0f);

        return new WingFrame(anchor, fwd, right, up, leftTip, rightTip, scale, flapRad, tipLagRad, sweepBack, speed, fallFlying, mach);
    }

    /**
     * Computes a point along the 3D articulated wing bone (t in [0, 1]) using real shoulder-hinge rotation
     * plus elbow/wingtip flex lag so the wings visibly beat and bend in 3D space!
     */
    private static Vec3d computeWingPoint(Vec3d anchor, Vec3d fwd, Vec3d right, Vec3d up,
                                          int side, float scale, float flapRad, float tipLagRad,
                                          float sweepBack, float t) {
        // Local wing-plane coordinates (out = spanwise along wing, lift = arch height, aft = backward sweep)
        float out = (0.16f + t * 1.52f) * scale;
        float arch = (float) Math.sin(t * Math.PI * 0.82) * 0.48f * scale;
        float aft = (0.12f + t * t * (0.45f + sweepBack)) * scale;

        // Hinged rotation angle increases from shoulder (flapRad) to outer tip (flapRad + tipLagRad)!
        float localAngle = flapRad + tipLagRad * (t * t);
        // Add subtle natural dihedral upward tilt
        float totalAngle = localAngle + 0.18f;

        double rotOut = out * Math.cos(totalAngle) - arch * Math.sin(totalAngle);
        double rotUp = out * Math.sin(totalAngle) + arch * Math.cos(totalAngle);

        // When standing upright on ground, wings fold slightly back and angle gracefully outward
        Vec3d back = fwd.multiply(-1.0);
        if (Math.abs(up.y) > 0.9 && sweepBack < 0.35f) {
            return anchor
                    .add(right.multiply(side * rotOut))
                    .add(up.multiply(rotUp + t * 0.22 * scale))
                    .add(back.multiply(aft + Math.sin(localAngle) * 0.25 * t));
        }

        // In true horizontal flight, wing beats sweep dramatically UP and DOWN around the dorsal axis!
        return anchor
                .add(right.multiply(side * rotOut))
                .add(up.multiply(rotUp))
                .add(back.multiply(aft));
    }

    /**
     * Renders sleek, sculpted, truly flapping 3.2-block Wind-Thunder Wings!
     * Clean, razor-sharp Xianxia silhouette — zero clutter, zero screen-smearing!
     */
    private static void renderSleekFlappingWings(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                                 PlayerEntity player, WingFrame f, float time) {
        Vec3d back = f.fwd.multiply(-1.0);
        float scale = f.scale;

        float wR = f.mach ? 0.12f : 0.02f;
        float wG = 0.96f;
        float wB = f.mach ? 0.92f : 0.80f;

        float tipR = f.mach ? 1.0f : 0.64f;
        float tipG = f.mach ? 0.86f : 0.28f;
        float tipB = f.mach ? 0.22f : 1.0f;

        // Compact glowing cultivator core ring between shoulder blades
        renderOrientedRing(vc, mat, f.anchor.add(back.multiply(0.06)), back,
                0.22f * scale, 0.045f * scale, 18, 1.0f, 0.88f, 0.25f, 0.72f);

        for (int side : new int[]{-1, 1}) {
            // Sample 5 articulated points along the flapping wing spar
            Vec3d[] bones = new Vec3d[5];
            for (int i = 0; i < 5; i++) {
                bones[i] = computeWingPoint(f.anchor, f.fwd, f.right, f.up,
                        side, scale, f.flapRad, f.tipLagRad, f.sweepBack, i / 4.0f);
            }

            // Crisp glowing leading-edge spar
            for (int i = 0; i < 4; i++) {
                float w = (0.075f - i * 0.012f) * scale;
                addBillboardSegment(vc, mat, cam, bones[i], bones[i + 1], w * 1.9f, wR, wG, wB, 0.55f);
                addBillboardSegment(vc, mat, cam, bones[i], bones[i + 1], w * 0.75f, 0.96f, 1.0f, 0.98f, 0.92f);
            }

            // 8 sleek articulated energy feathers per wing (16 total) flexing dynamically with the wingbeat!
            int featherCount = 8;
            for (int p = 0; p < featherCount; p++) {
                float t = (float) p / (featherCount - 1);
                float boneT = 0.14f + t * 0.84f;
                Vec3d root = computeWingPoint(f.anchor, f.fwd, f.right, f.up,
                        side, scale, f.flapRad, f.tipLagRad, f.sweepBack, boneT);

                float fLen = (0.58f + 0.68f * (float) Math.sin(t * Math.PI * 0.78 + 0.25)) * scale;
                float fWidth = (0.14f + 0.05f * (1.0f - t)) * scale;

                // Feather tip whips opposite to wing motion (organic air-resistance flex!)
                float whipAngle = f.flapRad * 0.65f + f.tipLagRad * 1.15f;
                Vec3d fDir;
                if (f.fallFlying) {
                    fDir = back.multiply(0.86 + (1.0 - t) * 0.18)
                            .add(f.right.multiply(side * (0.24 + t * 0.48)))
                            .add(f.up.multiply(Math.sin(whipAngle) * 0.65 - 0.08))
                            .normalize();
                } else {
                    fDir = f.up.multiply(-0.85 + t * 0.55 + Math.sin(whipAngle) * 0.35)
                            .add(f.right.multiply(side * (0.30 + t * 0.72)))
                            .add(back.multiply(0.32 + f.sweepBack * 0.35))
                            .normalize();
                }

                Vec3d bladeSide = fDir.crossProduct(f.fallFlying ? f.up : back);
                if (bladeSide.lengthSquared() < 0.01) bladeSide = f.right;
                else bladeSide = bladeSide.normalize();

                Vec3d midC = root.add(fDir.multiply(fLen * 0.50));
                Vec3d tip = root.add(fDir.multiply(fLen));
                Vec3d midL = midC.add(bladeSide.multiply(fWidth));
                Vec3d midR = midC.subtract(bladeSide.multiply(fWidth));
                Vec3d rootL = root.add(bladeSide.multiply(fWidth * 0.42));
                Vec3d rootR = root.subtract(bladeSide.multiply(fWidth * 0.42));

                addDoubleSidedQuad(vc, mat, rootL, rootR, midR, midL,
                        0.92f, 1.0f, 0.96f, 0.58f,
                        wR, wG, wB, 0.48f);
                addDoubleSidedQuad(vc, mat, midL, midR, tip, tip,
                        wR, wG, wB, 0.52f,
                        tipR, tipG, tipB, 0.78f);
                addBillboardSegment(vc, mat, cam, root, tip, 0.022f * scale, 0.96f, 1.0f, 0.98f, 0.78f);
            }

            // 1 crisp crackling lightning arc dancing cleanly along the wing edge!
            long arcSeed = (long) (time / 2.5f) * 43L + player.getId() * 29L + (side > 0 ? 111L : 222L);
            renderMiniLightning(vc, mat, cam, bones[0], bones[4], 0.045f * scale, 4, arcSeed,
                    f.mach ? 1.0f : 0.08f, f.mach ? 0.88f : 0.96f, f.mach ? 0.22f : 1.0f, 0.75f);
        }
    }

    /**
     * Subtle, hollow translucent supersonic halo ring behind the shoulders (NEVER smears the center view!).
     */
    private static void renderSubtleMachHalo(VertexConsumer vc, Matrix4f mat, WingFrame f, float time) {
        float intensity = MathHelper.clamp((f.speed - 1.75f) / 1.15f, 0.15f, 0.75f);
        Vec3d ringPos = f.anchor.subtract(f.fwd.multiply(1.35));
        renderOrientedRing(vc, mat, ringPos, f.fwd, 1.75f, 0.14f, 28, 0.92f, 1.0f, 1.0f, 0.42f * intensity);
        renderOrientedRing(vc, mat, ringPos.subtract(f.fwd.multiply(0.65)), f.fwd, 2.25f, 0.12f, 28,
                1.0f, 0.88f, 0.25f, 0.30f * intensity);
    }

    /**
     * Sleek, razor-sharp Xianxia Comet Wake Trail (帅气清晰、绝不糊屏!):
     * - Crisp twin glowing wingtip contrail ribbons
     * - Tight golden-violet Qi double-helix spiraling behind the cultivator
     * - Clean, translucent central plasma streak (NO giant opaque screen-blocking sheet!)
     */
    private static void renderSleekCometTrail(VertexConsumer vc, Matrix4f mat, Vec3d cam,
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
            float alpha = MathHelper.clamp((float) Math.pow(frac, 1.35) * 0.68f, 0.0f, 0.68f);

            double helixAng = idx * 0.65 - time * 0.45;
            double helixR = 0.68 + (1.0 - frac) * 0.75;
            Vec3d h1 = cur.center
                    .add(cur.rightAxis.multiply(Math.cos(helixAng) * helixR))
                    .add(cur.upAxis.multiply(Math.sin(helixAng) * helixR));
            Vec3d h2 = cur.center
                    .add(cur.rightAxis.multiply(Math.cos(helixAng + Math.PI) * helixR))
                    .add(cur.upAxis.multiply(Math.sin(helixAng + Math.PI) * helixR));

            if (prev != null) {
                // Keep the immediate region behind camera 100% clean so first-person & third-person view is crystal clear!
                int skipCount = isSelfFirstPerson ? 4 : 1;
                if (idx <= skipCount) {
                    prev = cur;
                    prevHelix1 = h1;
                    prevHelix2 = h2;
                    idx++;
                    continue;
                }

                float cr = cur.mach ? 1.0f : 0.04f;
                float cg = cur.mach ? 0.88f : 0.96f;
                float cb = cur.mach ? 0.24f : 0.86f;

                // 1. Sleek central plasma streak (thin & transparent, never blobs up the camera!)
                float coreW = (cur.mach ? 0.24f : 0.14f) * frac;
                addBillboardSegment(vc, mat, cam, prev.center, cur.center, coreW, cr, cg, cb, alpha * 0.42f);
                addBillboardSegment(vc, mat, cam, prev.center, cur.center, coreW * 0.42f, 0.96f, 1.0f, 1.0f, alpha * 0.72f);

                // 2. Crisp twin glowing wingtip contrail ribbons!
                float tipW = (cur.mach ? 0.22f : 0.14f) * frac;
                addBillboardSegment(vc, mat, cam, prev.leftTip, cur.leftTip, tipW, cr, cg, cb, alpha * 0.62f);
                addBillboardSegment(vc, mat, cam, prev.leftTip, cur.leftTip, tipW * 0.40f, 0.96f, 1.0f, 1.0f, alpha * 0.85f);

                addBillboardSegment(vc, mat, cam, prev.rightTip, cur.rightTip, tipW, cr, cg, cb, alpha * 0.62f);
                addBillboardSegment(vc, mat, cam, prev.rightTip, cur.rightTip, tipW * 0.40f, 0.96f, 1.0f, 1.0f, alpha * 0.85f);

                // 3. Sleek Double-Helix Gold & Violet Wind-Thunder Qi threads spiraling behind!
                if (prevHelix1 != null && prevHelix2 != null) {
                    float hW = (cur.mach ? 0.12f : 0.08f) * frac;
                    addBillboardSegment(vc, mat, cam, prevHelix1, h1, hW, 1.0f, 0.86f, 0.24f, alpha * 0.65f);
                    addBillboardSegment(vc, mat, cam, prevHelix2, h2, hW, 0.65f, 0.26f, 1.0f, alpha * 0.65f);
                }

                // 4. Occasional crisp spark arc across the wake (only during Mach boost, far enough back!)
                if (cur.mach && idx >= 4 && idx % 6 == 0 && alpha > 0.2f) {
                    long seed = (long) (time / 2.5f) * 61L + idx * 23L + playerId;
                    renderMiniLightning(vc, mat, cam, cur.leftTip, cur.rightTip, 0.055f * frac, 4, seed,
                            0.08f, 0.96f, 1.0f, alpha * 0.62f);
                }
            }

            prev = cur;
            prevHelix1 = h1;
            prevHelix2 = h2;
            idx++;
        }
    }

    /**
     * Ultra-clean far-peripheral wind lines in First-Person (strictly kept outside the center 80% of the screen!).
     */
    private static void renderCleanPeripheralStreaks(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                                     PlayerEntity player, float tickDelta, float time, boolean mach) {
        Vec3d look = player.getRotationVec(tickDelta).normalize();
        Vec3d right = look.crossProduct(new Vec3d(0, 1, 0));
        if (right.lengthSquared() < 0.01) right = new Vec3d(1, 0, 0);
        else right = right.normalize();
        Vec3d up = right.crossProduct(look).normalize();

        int count = mach ? 10 : 5;
        float speedAlpha = mach ? 0.42f : 0.24f;
        Random rng = new Random((long) (time / 1.5f) * 97L + player.getId());

        for (int i = 0; i < count; i++) {
            double ang = (Math.PI * 2.0 * i) / count + rng.nextDouble() * 0.35;
            double radial = 2.65 + rng.nextDouble() * 1.45; // Wide peripheral ring — center view 100% untouched!
            double zFront = 2.4 + rng.nextDouble() * 4.5;
            double len = 1.6 + rng.nextDouble() * 1.8;

            Vec3d offset = right.multiply(Math.cos(ang) * radial).add(up.multiply(Math.sin(ang) * radial * 0.72));
            Vec3d a = cam.add(look.multiply(zFront)).add(offset);
            Vec3d b = a.subtract(look.multiply(len));

            boolean gold = mach && (i % 3 == 0);
            addBillboardSegment(vc, mat, cam, a, b, 0.025f,
                    gold ? 1.0f : 0.08f, gold ? 0.88f : 0.96f, gold ? 0.24f : 0.92f, speedAlpha);
        }
    }

    /**
     * Crisp, Hollow 3D Sonic Boom Ring (清透帅气音爆环 — never a giant blinding blob!).
     * Thin blazing shock ring + subtle translucent Mach cone rim + 6 crisp outward spark arcs.
     */
    public static void renderSonicBoomRing(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                           Vec3d center, Vec3d flightDirRaw, float maxRadius,
                                           float progress, float r, float g, float b) {
        Vec3d fwd = flightDirRaw.lengthSquared() > 1e-4 ? flightDirRaw.normalize() : new Vec3d(0, 0, 1);
        float expand = (float) Math.pow(progress, 0.46);
        float rad = MathHelper.lerp(expand, 1.3f, maxRadius);
        float alpha = MathHelper.clamp((1.0f - progress) * 1.25f, 0.0f, 0.82f);
        float band = Math.max(0.18f, maxRadius * 0.085f * (1.0f - progress * 0.45f));

        // 1. Razor-sharp glowing hollow Mach ring (thin band so you always see straight through the middle!)
        renderOrientedRing(vc, mat, center, fwd, rad, band, 40, r, g, b, alpha * 0.78f);
        renderOrientedRing(vc, mat, center.add(fwd.multiply(0.10)), fwd, rad * 0.95f, band * 0.42f, 40,
                0.98f, 1.0f, 1.0f, alpha * 0.90f);

        // 2. Subtle short translucent Mach vapour rim behind the ring
        Vec3d right = fwd.crossProduct(new Vec3d(0, 1, 0));
        if (right.lengthSquared() < 0.001) right = new Vec3d(1, 0, 0);
        else right = right.normalize();
        Vec3d up = right.crossProduct(fwd).normalize();

        int segs = 28;
        float coneLen = Math.min(3.2f, maxRadius * 0.42f) * (1.0f - progress * 0.4f);
        float backR = rad * 1.22f;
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

        // 3. 6 crisp thin lightning arcs snapping outward around the outer rim (never across the middle!)
        if (progress < 0.65f) {
            long seed = Double.doubleToLongBits(center.x + center.z) + (long) (progress * 10.0f) * 31L;
            for (int k = 0; k < 6; k++) {
                double a = (Math.PI * 2.0 * k) / 6.0;
                Vec3d radial = right.multiply(Math.cos(a)).add(up.multiply(Math.sin(a)));
                Vec3d p0 = center.add(radial.multiply(rad * 0.92));
                Vec3d p1 = center.add(radial.multiply(rad * 1.32)).subtract(fwd.multiply(coneLen * 0.35));
                renderMiniLightning(vc, mat, cam, p0, p1, 0.07f * alpha, 4, seed + k * 23L,
                        k % 2 == 0 ? 1.0f : 0.08f, k % 2 == 0 ? 0.88f : 0.96f, k % 2 == 0 ? 0.22f : 1.0f, alpha * 0.78f);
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
