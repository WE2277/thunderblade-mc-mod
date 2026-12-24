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
 * v6.0 GPU 3D Xianxia True-Flight Renderer for Han Li's Wind-Thunder Wings (《凡人修仙传》风雷翅):
 * - Aligns seamlessly with true horizontal Elytra flight posture (pitch, dive, soar, roll!)
 * - Colossal 9-block 24-plume double-tier glowing emerald-gold-violet wings + floating energy blades
 * - Fighter-Jet Supersonic Mach Vapor Cone enveloping the wings during high-speed Mach flight
 * - MASSIVE 60-block 5-layer Comet Wake Trail (central meteor core + full wingspan slipstream sheet
 *   + twin thick wingtip vortex ribbons + double-helix gold/violet lightning spirals!)
 * - Explosive 12-block 3D Sonic Boom Shockwave Rings with radial lightning!
 */
public final class WindThunderWingsRenderer {
    private static final int MAX_TRAIL_POINTS = 44;
    private static final Map<Integer, Deque<TrailSample>> WING_TRAILS = new HashMap<>();

    private WindThunderWingsRenderer() {}

    private static final class TrailSample {
        final Vec3d center;
        final Vec3d leftTip;
        final Vec3d rightTip;
        final Vec3d rightAxis;
        final Vec3d upAxis;
        final float speed;
        final boolean mach;
        int age;

        TrailSample(Vec3d center, Vec3d leftTip, Vec3d rightTip, Vec3d rightAxis, Vec3d upAxis, float speed, boolean mach) {
            this.center = center;
            this.leftTip = leftTip;
            this.rightTip = rightTip;
            this.rightAxis = rightAxis;
            this.upAxis = upAxis;
            this.speed = speed;
            this.mach = mach;
            this.age = 0;
        }
    }

    private record WingFrame(Vec3d anchor, Vec3d fwd, Vec3d right, Vec3d up, Vec3d leftTip, Vec3d rightTip,
                             float scale, float flap, float sweep, float speed, boolean fallFlying, boolean mach) {}

    public static void tick() {
        // Age & prune colossal wake trails
        Iterator<Map.Entry<Integer, Deque<TrailSample>>> mapIt = WING_TRAILS.entrySet().iterator();
        while (mapIt.hasNext()) {
            Deque<TrailSample> deque = mapIt.next().getValue();
            Iterator<TrailSample> it = deque.iterator();
            while (it.hasNext()) {
                TrailSample s = it.next();
                s.age++;
                if (s.age > 34) {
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
            Deque<TrailSample> deque = WING_TRAILS.computeIfAbsent(player.getId(), k -> new ArrayDeque<>());
            if (!deque.isEmpty()) {
                TrailSample last = deque.peekFirst();
                // Reset trail on long-range teleport so no giant stray line stretches across chunks
                if (last.center.squaredDistanceTo(frame.anchor) > 18.0 * 18.0) {
                    deque.clear();
                }
            }
            deque.addFirst(new TrailSample(
                    frame.anchor, frame.leftTip, frame.rightTip,
                    frame.right, frame.up, frame.speed, frame.mach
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
            if (player.getPos().squaredDistanceTo(cam) > 192.0 * 192.0) {
                continue;
            }

            boolean isSelfFirstPerson = (player == client.player && client.options.getPerspective().isFirstPerson());
            WingFrame frame = computeFrame(player, tickDelta, time);

            if (!isSelfFirstPerson) {
                renderColossalWings(vc, mat, cam, player, frame, time);
                if (frame.fallFlying && frame.speed > 1.35f) {
                    renderSupersonicMachCone(vc, mat, cam, frame, time, player.getId());
                }
            } else if (frame.fallFlying) {
                // First-person thrilling Mach speed-lines & peripheral Mach vapor shimmer!
                renderFirstPersonMachStreaks(vc, mat, cam, player, tickDelta, time, frame.speed, frame.mach);
            }

            // Always render the MASSIVE 60-block 5-layer Comet Wake Trail!
            renderColossalCometTrail(vc, mat, cam, player.getId(), time, isSelfFirstPerson);
        }
    }

    private static WingFrame computeFrame(PlayerEntity player, float tickDelta, float time) {
        double px = MathHelper.lerp(tickDelta, player.prevX, player.getX());
        double py = MathHelper.lerp(tickDelta, player.prevY, player.getY());
        double pz = MathHelper.lerp(tickDelta, player.prevZ, player.getZ());

        boolean fallFlying = player.isFallFlying();
        Vec3d vel = player.getVelocity();
        float speed = (float) vel.length();
        boolean mach = fallFlying && (speed > 1.65f || player.isSprinting());

        Vec3d fwd;
        Vec3d right;
        Vec3d up;
        Vec3d anchor;

        if (fallFlying) {
            // TRUE HORIZONTAL ELYTRA ORIENTATION: aligns with 3D flight trajectory (pitch, dive, climb, bank!)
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
            // Horizontal lying body center (slightly behind shoulders along dorsal up)
            anchor = new Vec3d(px, py + 0.55, pz).add(up.multiply(0.28)).subtract(fwd.multiply(0.15));
        } else {
            float yawRad = (float) Math.toRadians(MathHelper.lerpAngleDegrees(tickDelta, player.prevBodyYaw, player.bodyYaw));
            fwd = new Vec3d(-Math.sin(yawRad), 0, Math.cos(yawRad));
            right = new Vec3d(-Math.cos(yawRad), 0, -Math.sin(yawRad));
            up = new Vec3d(0, 1, 0);
            anchor = new Vec3d(px, py + 1.32, pz).subtract(fwd.multiply(0.26));
        }

        float scale = mach ? 1.65f : (fallFlying ? 1.38f : 1.05f);
        float flap = mach
                ? (float) Math.sin(time * 0.95f) * 0.12f
                : (fallFlying ? (float) Math.sin(time * 0.36f) * 0.28f : (float) Math.sin(time * 0.10f) * 0.14f);
        float sweep = mach ? 2.25f : (fallFlying ? 1.45f : 0.72f);

        Vec3d back = fwd.multiply(-1.0);
        Vec3d leftTip = anchor
                .add(right.multiply(-3.45 * scale))
                .add(up.multiply((fallFlying ? (0.45 + flap * 1.1) : (1.30 + flap * 1.3)) * scale))
                .add(back.multiply((sweep + 0.65) * scale));
        Vec3d rightTip = anchor
                .add(right.multiply(3.45 * scale))
                .add(up.multiply((fallFlying ? (0.45 + flap * 1.1) : (1.30 + flap * 1.3)) * scale))
                .add(back.multiply((sweep + 0.65) * scale));

        return new WingFrame(anchor, fwd, right, up, leftTip, rightTip, scale, flap, sweep, speed, fallFlying, mach);
    }

    /**
     * Renders COLOSSAL 9-block 24-plume double-tier glowing Xianxia Wind-Thunder Wings!
     */
    private static void renderColossalWings(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                            PlayerEntity player, WingFrame f, float time) {
        Vec3d back = f.fwd.multiply(-1.0);
        float scale = f.scale;
        float flap = f.flap;
        float sweep = f.sweep;

        // Blazing Xianxia Wind-Jade + Gold + Electric Violet palette
        float wR = f.mach ? 0.10f : 0.02f;
        float wG = 0.98f;
        float wB = f.mach ? 0.94f : 0.78f;

        float tipR = f.mach ? 1.0f : 0.68f;
        float tipG = f.mach ? 0.88f : 0.26f;
        float tipB = f.mach ? 0.20f : 1.0f;

        // 1. Radiant Immortal Spirit Halo / Engine Core at the center of the wings!
        Vec3d corePos = f.anchor.add(back.multiply(0.12));
        renderOrientedRing(vc, mat, corePos, back, 0.52f * scale, 0.14f * scale, 24, 1.0f, 0.88f, 0.25f, 0.92f);
        renderOrientedRing(vc, mat, corePos.add(back.multiply(0.08)), back, 0.32f * scale, 0.10f * scale, 20, 0.06f, 0.98f, 0.90f, 0.98f);

        // 2. Mirror-Symmetric Left (-1) and Right (+1) Double-Tier Sculpted Wings!
        for (int side : new int[]{-1, 1}) {
            double upBias = f.fallFlying ? 0.35 : 1.0;

            Vec3d b0 = f.anchor.add(f.right.multiply(side * 0.24 * scale)).add(f.up.multiply(0.10 * scale));
            Vec3d b1 = f.anchor
                    .add(f.right.multiply(side * 1.22 * scale))
                    .add(f.up.multiply((0.82 * upBias + flap * 0.55) * scale))
                    .add(back.multiply((0.38 + sweep * 0.30) * scale));
            Vec3d b2 = f.anchor
                    .add(f.right.multiply(side * 2.48 * scale))
                    .add(f.up.multiply((1.35 * upBias + flap * 0.95) * scale))
                    .add(back.multiply((0.55 + sweep * 0.65) * scale));
            Vec3d b3 = f.anchor
                    .add(f.right.multiply(side * 3.45 * scale))
                    .add(f.up.multiply((0.95 * upBias + flap * 1.25) * scale))
                    .add(back.multiply((0.65 + sweep) * scale));

            // Thick glowing 3-layer leading-edge plasma wing bone!
            Vec3d[] bones = new Vec3d[]{b0, b1, b2, b3};
            for (int i = 0; i < bones.length - 1; i++) {
                float w = (0.20f - i * 0.03f) * scale;
                addBillboardSegment(vc, mat, cam, bones[i], bones[i + 1], w * 2.4f, tipR, tipG, tipB, 0.55f);
                addBillboardSegment(vc, mat, cam, bones[i], bones[i + 1], w * 1.35f, wR, wG, wB, 0.88f);
                addBillboardSegment(vc, mat, cam, bones[i], bones[i + 1], w * 0.65f, 0.98f, 1.0f, 1.0f, 1.0f);
            }

            // TIER 1 (Primary Massive Energy Feathers — 10 bold glowing blades per wing!)
            Vec3d prevMid = null;
            int primaryCount = 10;
            for (int p = 0; p < primaryCount; p++) {
                float t = (float) p / (primaryCount - 1);
                Vec3d root = sampleBoneChain(bones, 0.12f + t * 0.86f);
                float fLen = (1.45f + 1.55f * (float) Math.sin(t * Math.PI * 0.78 + 0.22)) * scale;
                float fWidth = (0.34f + 0.12f * (1.0f - t)) * scale;

                Vec3d fDir;
                if (f.fallFlying) {
                    // Aerodynamic swept-back jet-raptor plume fan!
                    fDir = f.right.multiply(side * (0.28 + t * 0.58))
                            .add(back.multiply(0.88 + (1.0 - t) * 0.25))
                            .add(f.up.multiply(-0.18 + t * 0.22 + flap * 0.30))
                            .normalize();
                } else {
                    fDir = f.right.multiply(side * (0.35 + t * 0.85))
                            .add(f.up.multiply(-0.92 + t * 0.58 + flap * 0.32))
                            .add(back.multiply(0.32 + sweep * 0.35))
                            .normalize();
                }

                Vec3d bladeSide = fDir.crossProduct(f.fallFlying ? f.up : back);
                if (bladeSide.lengthSquared() < 0.01) bladeSide = f.right;
                else bladeSide = bladeSide.normalize();

                Vec3d midC = root.add(fDir.multiply(fLen * 0.50));
                Vec3d tip = root.add(fDir.multiply(fLen));
                Vec3d midL = midC.add(bladeSide.multiply(fWidth));
                Vec3d midR = midC.subtract(bladeSide.multiply(fWidth));
                Vec3d rootL = root.add(bladeSide.multiply(fWidth * 0.45));
                Vec3d rootR = root.subtract(bladeSide.multiply(fWidth * 0.45));

                // Bold glowing jade-cyan upper blade
                addDoubleSidedQuad(vc, mat, rootL, rootR, midR, midL,
                        0.96f, 1.0f, 0.98f, 0.82f,
                        wR, wG, wB, 0.72f);
                // Razor golden/violet tip blade
                addDoubleSidedQuad(vc, mat, midL, midR, tip, tip,
                        wR, wG, wB, 0.76f,
                        tipR, tipG, tipB, 0.95f);
                // Bright white-hot central quill
                addBillboardSegment(vc, mat, cam, root, tip, 0.055f * scale, 0.98f, 1.0f, 1.0f, 0.96f);

                // Solid glowing inner energy wing mantle webbing!
                if (prevMid != null) {
                    addDoubleSidedQuad(vc, mat, root, prevMid, midC, root,
                            wR, wG, wB, 0.32f, tipR, tipG, tipB, 0.24f);
                }
                prevMid = midC;
            }

            // TIER 2 (Detached Floating Immortal Energy Blades hovering just off the outer wingtip — peak Xianxia!)
            for (int d = 0; d < 2; d++) {
                float hover = (float) Math.sin(time * 0.35f + d * 1.8f) * 0.14f;
                Vec3d floatRoot = b2.lerp(b3, 0.55f + d * 0.40f)
                        .add(f.right.multiply(side * (0.55 + d * 0.35) * scale))
                        .add(back.multiply((0.75 + d * 0.45) * scale))
                        .add(f.up.multiply((0.25 + hover) * scale));
                Vec3d floatTip = floatRoot.add(back.multiply(1.75 * scale)).add(f.right.multiply(side * 0.45 * scale));
                Vec3d mid = floatRoot.lerp(floatTip, 0.45);
                Vec3d perp = f.up.multiply(0.22 * scale);

                addDoubleSidedQuad(vc, mat, floatRoot, mid.add(perp), floatTip, mid.subtract(perp),
                        1.0f, 0.90f, 0.25f, 0.92f, 0.08f, 0.96f, 1.0f, 0.82f);
                addBillboardSegment(vc, mat, cam, floatRoot, floatTip, 0.06f * scale, 0.98f, 1.0f, 1.0f, 0.98f);
            }

            // TIER 3: High-voltage crackling 3D wing lightning arcs!
            long arcSeed = (long) (time / 2.0f) * 43L + player.getId() * 29L + (side > 0 ? 111L : 222L);
            renderMiniLightning(vc, mat, cam, b0, b2, 0.11f * scale, 5, arcSeed,
                    1.0f, 0.88f, 0.22f, 0.95f);
            renderMiniLightning(vc, mat, cam, b1, b3, 0.10f * scale, 5, arcSeed + 67L,
                    0.65f, 0.26f, 1.0f, 0.95f);
        }
    }

    /**
     * FIGHTER-JET SUPERSONIC MACH VAPOR CONE (破音障马赫锥) enveloping the wings during high-speed flight!
     */
    private static void renderSupersonicMachCone(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                                 WingFrame f, float time, int entityId) {
        float intensity = MathHelper.clamp((f.speed - 1.35f) / 1.25f, 0.18f, 1.0f);
        if (f.mach) intensity = Math.max(intensity, 0.78f);

        Vec3d nose = f.anchor.add(f.fwd.multiply(1.45));
        float coneLen = 5.8f + intensity * 3.4f;
        float coneBaseR = 3.2f + intensity * 2.4f;
        int segs = 28;
        float spin = time * 0.22f;

        // Outer translucent jade-white Mach vapor shockwave shell
        Vec3d baseCenter = nose.subtract(f.fwd.multiply(coneLen));
        for (int i = 0; i < segs; i++) {
            double a0 = spin + (Math.PI * 2.0 * i) / segs;
            double a1 = spin + (Math.PI * 2.0 * (i + 1)) / segs;
            Vec3d d0 = f.right.multiply(Math.cos(a0)).add(f.up.multiply(Math.sin(a0)));
            Vec3d d1 = f.right.multiply(Math.cos(a1)).add(f.up.multiply(Math.sin(a1)));

            Vec3d rim0 = baseCenter.add(d0.multiply(coneBaseR));
            Vec3d rim1 = baseCenter.add(d1.multiply(coneBaseR));
            Vec3d mid0 = nose.lerp(rim0, 0.42);
            Vec3d mid1 = nose.lerp(rim1, 0.42);

            // Front half of Mach cone: bright crisp white-cyan compression shock!
            addDoubleSidedQuad(vc, mat, nose, nose, mid1, mid0,
                    0.96f, 1.0f, 1.0f, 0.42f * intensity,
                    0.08f, 0.95f, 1.0f, 0.28f * intensity);
            // Rear half of Mach cone: fades into golden-violet ionized plasma wake!
            addDoubleSidedQuad(vc, mat, mid0, mid1, rim1, rim0,
                    0.08f, 0.95f, 1.0f, 0.26f * intensity,
                    0.64f, 0.22f, 1.0f, 0.0f);
        }

        // Twin glowing compression rings around the Mach cone!
        renderOrientedRing(vc, mat, nose.subtract(f.fwd.multiply(coneLen * 0.45)), f.fwd,
                coneBaseR * 0.46f, 0.35f * intensity, 32, 0.96f, 1.0f, 1.0f, 0.72f * intensity);
        renderOrientedRing(vc, mat, nose.subtract(f.fwd.multiply(coneLen * 0.78)), f.fwd,
                coneBaseR * 0.80f, 0.45f * intensity, 32, 1.0f, 0.88f, 0.25f, 0.58f * intensity);

        // 4 lightning arcs crackling down the Mach cone surface!
        long seed = (long) (time / 2.0f) * 53L + entityId * 13L;
        for (int k = 0; k < 4; k++) {
            double a = spin * 1.5 + (Math.PI * 2.0 * k) / 4.0;
            Vec3d rim = baseCenter.add(f.right.multiply(Math.cos(a) * coneBaseR)).add(f.up.multiply(Math.sin(a) * coneBaseR));
            renderMiniLightning(vc, mat, cam, nose, rim, 0.09f * intensity, 5, seed + k * 31L,
                    k % 2 == 0 ? 1.0f : 0.08f, k % 2 == 0 ? 0.88f : 0.96f, k % 2 == 0 ? 0.22f : 1.0f, 0.82f * intensity);
        }
    }

    /**
     * COLOSSAL 60-BLOCK 5-LAYER COMET WAKE TRAIL ("巨大的拖尾")!
     * 1. Massive crossed volumetric Central Meteor Plasma Core (2-3 blocks wide!)
     * 2. Full-Wingspan Aerodynamic Slipstream Sheet (5-8 blocks wide!)
     * 3. Twin thick blazing Wingtip Vortex Contrail Ribbons
     * 4. Twin Spiraling Gold & Electric-Violet Double-Helix Qi Ribbons
     * 5. Live 3D wake-tunnel lightning arcs!
     */
    private static void renderColossalCometTrail(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                                 int playerId, float time, boolean isSelfFirstPerson) {
        Deque<TrailSample> deque = WING_TRAILS.get(playerId);
        if (deque == null || deque.size() < 2) return;

        TrailSample prev = null;
        int idx = 0;
        int total = deque.size();

        Vec3d prevHelix1 = null;
        Vec3d prevHelix2 = null;

        for (TrailSample cur : deque) {
            float frac = 1.0f - ((float) idx / total); // 1.0 near player -> 0.0 at tail tip
            float alpha = MathHelper.clamp((float) Math.pow(frac, 1.25) * 0.92f, 0.0f, 0.92f);
            float machBoost = cur.mach ? 1.45f : 1.0f;

            // Compute double-helix points spiraling around the entire comet wake!
            double helixAng = idx * 0.62 - time * 0.45;
            double helixR = (1.55 + (1.0 - frac) * 1.85) * machBoost;
            Vec3d h1 = cur.center
                    .add(cur.rightAxis.multiply(Math.cos(helixAng) * helixR))
                    .add(cur.upAxis.multiply(Math.sin(helixAng) * helixR));
            Vec3d h2 = cur.center
                    .add(cur.rightAxis.multiply(Math.cos(helixAng + Math.PI) * helixR))
                    .add(cur.upAxis.multiply(Math.sin(helixAng + Math.PI) * helixR));

            if (prev != null) {
                // Skip very first 2 segments right behind eyes in First-Person so view stays crisp
                if (isSelfFirstPerson && idx <= 2) {
                    prev = cur;
                    prevHelix1 = h1;
                    prevHelix2 = h2;
                    idx++;
                    continue;
                }

                float prevFrac = 1.0f - ((float) (idx - 1) / total);
                float prevAlpha = MathHelper.clamp((float) Math.pow(prevFrac, 1.25) * 0.92f, 0.0f, 0.92f);

                // LAYER 1: MASSIVE CENTRAL METEOR PLASMA CORE (crossed horizontal + vertical volumetric jet!)
                float coreW0 = (0.95f + 0.55f * prevFrac) * prevFrac * machBoost;
                float coreW1 = (0.95f + 0.55f * frac) * frac * machBoost;
                float cr = cur.mach ? 1.0f : 0.05f;
                float cg = cur.mach ? 0.90f : 0.96f;
                float cb = cur.mach ? 0.25f : 0.88f;

                // Outer luminous plasma core
                addCrossedRibbonSegment(vc, mat, prev.center, cur.center,
                        prev.rightAxis, prev.upAxis, cur.rightAxis, cur.upAxis,
                        coreW0, coreW1, cr, cg, cb, prevAlpha * 0.58f, 0.60f, 0.22f, 1.0f, alpha * 0.52f);
                // Blazing pure white-cyan inner comet spine
                addCrossedRibbonSegment(vc, mat, prev.center, cur.center,
                        prev.rightAxis, prev.upAxis, cur.rightAxis, cur.upAxis,
                        coreW0 * 0.45f, coreW1 * 0.45f, 0.98f, 1.0f, 1.0f, prevAlpha * 0.95f, 0.85f, 0.98f, 1.0f, alpha * 0.85f);

                // LAYER 2: COLOSSAL FULL-WINGSPAN SLIPSTREAM WAKE SHEET (spans left wingtip to right wingtip!)
                addDoubleSidedQuad(vc, mat,
                        prev.leftTip, prev.rightTip, cur.rightTip, cur.leftTip,
                        0.04f, 0.95f, 0.84f, prevAlpha * 0.24f,
                        0.60f, 0.22f, 1.0f, alpha * 0.18f);

                // LAYER 3: TWIN THICK BLAZING WINGTIP VORTEX RIBBONS (0.6-0.95 blocks wide!)
                float tipW = (cur.mach ? 0.62f : 0.38f) * frac;
                addBillboardSegment(vc, mat, cam, prev.leftTip, cur.leftTip, tipW, cr, cg, cb, alpha * 0.78f);
                addBillboardSegment(vc, mat, cam, prev.leftTip, cur.leftTip, tipW * 0.42f, 0.98f, 1.0f, 1.0f, alpha);

                addBillboardSegment(vc, mat, cam, prev.rightTip, cur.rightTip, tipW, cr, cg, cb, alpha * 0.78f);
                addBillboardSegment(vc, mat, cam, prev.rightTip, cur.rightTip, tipW * 0.42f, 0.98f, 1.0f, 1.0f, alpha);

                // LAYER 4: DOUBLE-HELIX IMPERIAL GOLD & ELECTRIC VIOLET QI SPIRALS!
                if (prevHelix1 != null && prevHelix2 != null) {
                    float hW = (cur.mach ? 0.34f : 0.22f) * frac;
                    addBillboardSegment(vc, mat, cam, prevHelix1, h1, hW, 1.0f, 0.86f, 0.22f, alpha * 0.85f);
                    addBillboardSegment(vc, mat, cam, prevHelix1, h1, hW * 0.4f, 1.0f, 0.98f, 0.85f, alpha);

                    addBillboardSegment(vc, mat, cam, prevHelix2, h2, hW, 0.66f, 0.24f, 1.0f, alpha * 0.85f);
                    addBillboardSegment(vc, mat, cam, prevHelix2, h2, hW * 0.4f, 0.92f, 0.88f, 1.0f, alpha);
                }

                // LAYER 5: Crackling 3D Lightning Arcs snapping across the giant wake!
                if (idx % 5 == 2 && alpha > 0.2f) {
                    long seed = (long) (time / 2.0f) * 61L + idx * 23L + playerId;
                    renderMiniLightning(vc, mat, cam, cur.leftTip, cur.rightTip, 0.14f * frac * machBoost, 5, seed,
                            cur.mach ? 1.0f : 0.08f, cur.mach ? 0.88f : 0.96f, cur.mach ? 0.22f : 1.0f, alpha * 0.85f);
                }
            }

            prev = cur;
            prevHelix1 = h1;
            prevHelix2 = h2;
            idx++;
        }
    }

    /**
     * First-Person Anime Speed Streaks & Mach Shimmer rushing past your peripheral view!
     */
    private static void renderFirstPersonMachStreaks(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                                     PlayerEntity player, float tickDelta, float time,
                                                     float speed, boolean mach) {
        Vec3d look = player.getRotationVec(tickDelta).normalize();
        Vec3d right = look.crossProduct(new Vec3d(0, 1, 0));
        if (right.lengthSquared() < 0.01) right = new Vec3d(1, 0, 0);
        else right = right.normalize();
        Vec3d up = right.crossProduct(look).normalize();

        int count = mach ? 20 : 10;
        float speedAlpha = mach ? 0.82f : 0.45f;
        Random rng = new Random((long) (time / 1.5f) * 97L + player.getId());

        for (int i = 0; i < count; i++) {
            double ang = (Math.PI * 2.0 * i) / count + rng.nextDouble() * 0.4;
            double radial = 1.65 + rng.nextDouble() * 1.65;
            double zFront = 1.8 + rng.nextDouble() * 5.0;
            double len = (mach ? 3.2 : 1.6) + rng.nextDouble() * 2.8;

            Vec3d offset = right.multiply(Math.cos(ang) * radial).add(up.multiply(Math.sin(ang) * radial * 0.72));
            Vec3d a = cam.add(look.multiply(zFront)).add(offset);
            Vec3d b = a.subtract(look.multiply(len));

            boolean gold = mach && (i % 3 == 0);
            boolean violet = (i % 3 == 1);
            float r = gold ? 1.0f : (violet ? 0.65f : 0.05f);
            float g = gold ? 0.88f : (violet ? 0.25f : 0.96f);
            float bl = gold ? 0.22f : 1.0f;
            addBillboardSegment(vc, mat, cam, a, b, mach ? 0.06f : 0.035f, r, g, bl, speedAlpha);
        }
    }

    /**
     * COLOSSAL 12-BLOCK EXPLOSIVE 3D SONIC BOOM SHOCKWAVE RING (超震撼破音障音爆环)!
     * Double shock torus + 7-block conical vapor blast sleeve + 8 radial branching lightning bolts!
     */
    public static void renderSonicBoomRing(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                           Vec3d center, Vec3d flightDirRaw, float maxRadius,
                                           float progress, float r, float g, float b) {
        Vec3d fwd = flightDirRaw.lengthSquared() > 1e-4 ? flightDirRaw.normalize() : new Vec3d(0, 0, 1);
        float expand = (float) Math.pow(progress, 0.44);
        float rad = MathHelper.lerp(expand, 1.2f, maxRadius);
        float alpha = MathHelper.clamp((1.0f - progress) * 1.45f, 0.0f, 1.0f);
        float band = Math.max(0.35f, maxRadius * 0.18f * (1.0f - progress * 0.40f));

        // 1. Massive blazing outer shockwave torus + inner white-hot sonic front!
        renderOrientedRing(vc, mat, center, fwd, rad, band, 44, r, g, b, alpha * 0.90f);
        renderOrientedRing(vc, mat, center.add(fwd.multiply(0.18)), fwd, rad * 0.92f, band * 0.48f, 44,
                0.98f, 1.0f, 1.0f, alpha);
        renderOrientedRing(vc, mat, center.subtract(fwd.multiply(0.45)), fwd, rad * 1.14f, band * 0.35f, 40,
                1.0f, 0.88f, 0.24f, alpha * 0.72f);

        // 2. Huge 7-block-long glowing conical Mach vapor blast sleeve!
        Vec3d right = fwd.crossProduct(new Vec3d(0, 1, 0));
        if (right.lengthSquared() < 0.001) right = new Vec3d(1, 0, 0);
        else right = right.normalize();
        Vec3d up = right.crossProduct(fwd).normalize();

        int segs = 32;
        float coneLen = Math.min(7.5f, maxRadius * 0.72f) * (1.0f - progress * 0.35f);
        float backR = rad * 1.42f;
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
                    0.96f, 1.0f, 1.0f, alpha * 0.50f,
                    r, g, b, 0.0f);
        }

        // 3. 8 jagged radial lightning arcs snapping outward around the Sonic Boom!
        if (progress < 0.75f) {
            long seed = Double.doubleToLongBits(center.x + center.z) + (long) (progress * 10.0f) * 31L;
            for (int k = 0; k < 8; k++) {
                double a = (Math.PI * 2.0 * k) / 8.0;
                Vec3d radial = right.multiply(Math.cos(a)).add(up.multiply(Math.sin(a)));
                Vec3d p0 = center.add(radial.multiply(rad * 0.55));
                Vec3d p1 = center.add(radial.multiply(rad * 1.25)).subtract(fwd.multiply(coneLen * 0.35));
                renderMiniLightning(vc, mat, cam, p0, p1, 0.16f * alpha, 4, seed + k * 23L,
                        k % 2 == 0 ? 1.0f : 0.08f, k % 2 == 0 ? 0.88f : 0.96f, k % 2 == 0 ? 0.22f : 1.0f, alpha * 0.90f);
            }
        }
    }

    // ---- Low-level Geometry Helpers ----

    private static void addCrossedRibbonSegment(VertexConsumer vc, Matrix4f mat,
                                                Vec3d a, Vec3d b,
                                                Vec3d ra, Vec3d ua, Vec3d rb, Vec3d ub,
                                                float wA, float wB,
                                                float r1, float g1, float b1, float a1,
                                                float r2, float g2, float b2, float a2) {
        // Horizontal ribbon plane
        addDoubleSidedQuad(vc, mat,
                a.add(ra.multiply(wA)), a.subtract(ra.multiply(wA)),
                b.subtract(rb.multiply(wB)), b.add(rb.multiply(wB)),
                r1, g1, b1, a1, r2, g2, b2, a2);
        // Vertical ribbon plane (crossed 3D volumetric jet!)
        addDoubleSidedQuad(vc, mat,
                a.add(ua.multiply(wA)), a.subtract(ua.multiply(wA)),
                b.subtract(ub.multiply(wB)), b.add(ub.multiply(wB)),
                r1, g1, b1, a1, r2, g2, b2, a2);
    }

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
        double jitter = Math.min(0.65, len * 0.14);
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
            addBillboardSegment(vc, mat, cam, prev, next, thickness * 2.0f, r, g, b, alpha * 0.55f);
            addBillboardSegment(vc, mat, cam, prev, next, thickness * 0.7f, 0.98f, 1.0f, 1.0f, alpha);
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
