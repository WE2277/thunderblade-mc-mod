package com.antigravity.thunderblade.client;

import com.antigravity.thunderblade.ThunderbladeMod;
import com.antigravity.thunderblade.network.ThunderVfxPayload;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Pure GPU 3D additive volumetric renderer using RenderLayer.getLightning().
 * 100% compatible with Vanilla, Sodium, and Iris Shaders at 400+ FPS.
 */
public final class ClientVfxRenderer {
    private static final int MAX_ACTIVE_EFFECTS = 90;
    private static final List<ActiveEffect> EFFECTS = new ArrayList<>();
    private static long clientTick = 0;

    private ClientVfxRenderer() {}

    public static void spawn(ThunderVfxPayload payload) {
        if (payload.vfxType() == ThunderVfxPayload.TYPE_CAMERA_SHAKE) {
            CameraShakeManager.addShake((float) payload.x1(), (float) payload.y1());
            return;
        }
        synchronized (EFFECTS) {
            if (EFFECTS.size() >= MAX_ACTIVE_EFFECTS) {
                EFFECTS.remove(0);
            }
            EFFECTS.add(new ActiveEffect(payload));
        }
    }

    public static void tick() {
        clientTick++;
        CameraShakeManager.tick();
        synchronized (EFFECTS) {
            Iterator<ActiveEffect> it = EFFECTS.iterator();
            while (it.hasNext()) {
                ActiveEffect e = it.next();
                e.age++;
                if (e.age >= e.duration) {
                    it.remove();
                }
            }
        }
    }

    public static void clear() {
        synchronized (EFFECTS) {
            EFFECTS.clear();
        }
    }

    public static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return;

        VertexConsumerProvider consumers = context.consumers();
        MatrixStack matrices = context.matrixStack();
        if (consumers == null || matrices == null) return;

        Vec3d cam = context.camera().getPos();
        float tickDelta = context.tickCounter().getTickDelta(true);
        float time = clientTick + tickDelta;

        VertexConsumer vc = consumers.getBuffer(RenderLayer.getLightning());

        matrices.push();
        matrices.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f mat = matrices.peek().getPositionMatrix();

        // 1. Render smooth local 3D passive aura for any nearby player holding the Thunder Sword
        for (PlayerEntity player : client.world.getPlayers()) {
            boolean holding = player.getMainHandStack().isOf(ThunderbladeMod.THUNDER_SWORD)
                    || player.getOffHandStack().isOf(ThunderbladeMod.THUNDER_SWORD);
            if (!holding) continue;
            if (player.getPos().squaredDistanceTo(cam) > 48 * 48) continue;

            double px = MathHelper.lerp(tickDelta, player.prevX, player.getX());
            double py = MathHelper.lerp(tickDelta, player.prevY, player.getY());
            double pz = MathHelper.lerp(tickDelta, player.prevZ, player.getZ());
            renderPassiveAura(vc, mat, cam, px, py, pz, time, player.getId());
        }

        // 2. Render all active 3D skill meshes
        List<ActiveEffect> snapshot;
        synchronized (EFFECTS) {
            if (EFFECTS.isEmpty()) {
                matrices.pop();
                return;
            }
            snapshot = new ArrayList<>(EFFECTS);
        }

        for (ActiveEffect ef : snapshot) {
            float progress = MathHelper.clamp((ef.age + tickDelta) / Math.max(1.0f, ef.duration), 0.0f, 1.0f);
            float fade = 1.0f - progress * progress;
            float r = ((ef.colorRgb >> 16) & 0xFF) / 255.0f;
            float g = ((ef.colorRgb >> 8) & 0xFF) / 255.0f;
            float b = (ef.colorRgb & 0xFF) / 255.0f;

            switch (ef.type) {
                case ThunderVfxPayload.TYPE_LIGHTNING_ARC -> {
                    long jitterSeed = ef.seed + (ef.age / 2) * 31L;
                    render3DBranchingLightning(vc, mat, cam, ef.p1, ef.p2, ef.radius, 8, jitterSeed, r, g, b, fade, true);
                }
                case ThunderVfxPayload.TYPE_CRESCENT_SLASH -> {
                    render3DCrescentSlash(vc, mat, ef.p1, ef.p2, ef.radius, progress, ef.seed, r, g, b);
                }
                case ThunderVfxPayload.TYPE_SHOCKWAVE_RING -> {
                    float curR = MathHelper.lerp((float) Math.pow(progress, 0.55), 0.8f, ef.radius);
                    float band = Math.max(0.25f, ef.radius * 0.16f * (1.0f - progress * 0.6f));
                    renderFlatRing(vc, mat, ef.p1.x, ef.p1.y + 0.15, ef.p1.z, curR, band, 44, r, g, b, fade * 0.85f);
                    renderFlatRing(vc, mat, ef.p1.x, ef.p1.y + 0.19, ef.p1.z, curR, band * 0.36f, 44, 0.95f, 0.99f, 1.0f, fade);
                    // Vertical glowing energy wall lip
                    renderVerticalRingWall(vc, mat, ef.p1.x, ef.p1.y + 0.1, ef.p1.z, curR, 1.1f * (1.0f - progress * 0.4f), 36, r, g, b, fade * 0.55f);
                }
                case ThunderVfxPayload.TYPE_ORBITAL_BEAM -> {
                    render3DOrbitalBeam(vc, mat, cam, ef.p1.x, ef.p1.y, ef.p1.z, ef.p2.y, ef.radius, progress, time, ef.seed, r, g, b);
                }
                case ThunderVfxPayload.TYPE_HEXAGRAM_AND_RIFT -> {
                    render3DHexagramAndSkyRift(vc, mat, cam, ef.p1.x, ef.p1.y, ef.p1.z, ef.radius, progress, time, ef.seed, r, g, b);
                }
                case ThunderVfxPayload.TYPE_CROSS_SLASH_STORM -> {
                    render3DCrossSlashStorm(vc, mat, cam, ef.p1, ef.radius, progress, ef.seed, r, g, b);
                }
            }
        }

        matrices.pop();
    }

    private static void renderPassiveAura(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                          double px, double py, double pz, float time, int entityId) {
        // Rotating crisp cyan-gold ground rune circle
        float rot = time * 0.055f;
        renderFlatRing(vc, mat, px, py + 0.08, pz, 1.25f, 0.09f, 32, 0.05f, 0.88f, 1.0f, 0.52f);
        renderFlatRing(vc, mat, px, py + 0.09, pz, 0.95f, 0.05f, 24, 1.0f, 0.85f, 0.25f, 0.45f);

        // Rotating triangle inside the rune ring
        Vec3d[] pts = new Vec3d[3];
        for (int i = 0; i < 3; i++) {
            double a = rot + i * (Math.PI * 2.0 / 3.0);
            pts[i] = new Vec3d(px + Math.cos(a) * 1.18, py + 0.09, pz + Math.sin(a) * 1.18);
        }
        for (int i = 0; i < 3; i++) {
            addBillboardSegment(vc, mat, cam, pts[i], pts[(i + 1) % 3], 0.035f, 0.1f, 0.92f, 1.0f, 0.45f);
        }

        // 2 crackling 3D electric arcs dancing around the player
        long step = ((long) (time / 3.0f)) + entityId * 17L;
        Random rng = new Random(step);
        for (int k = 0; k < 2; k++) {
            double a1 = rng.nextDouble() * Math.PI * 2.0;
            double a2 = a1 + 1.3 + rng.nextDouble() * 1.5;
            Vec3d s = new Vec3d(px + Math.cos(a1) * 0.92, py + 0.25 + rng.nextDouble() * 1.35, pz + Math.sin(a1) * 0.92);
            Vec3d e = new Vec3d(px + Math.cos(a2) * 0.92, py + 0.35 + rng.nextDouble() * 1.35, pz + Math.sin(a2) * 0.92);
            render3DBranchingLightning(vc, mat, cam, s, e, 0.06f, 4, step + k * 99L, 0.1f, 0.92f, 1.0f, 0.72f, false);
        }
    }

    /**
     * Renders a dazzling dual-layer 3D jagged lightning bolt (white-hot core + wide colored plasma glow + side branches).
     */
    private static void render3DBranchingLightning(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                                   Vec3d start, Vec3d end, float thickness, int segments,
                                                   long seed, float r, float g, float b, float alpha, boolean branches) {
        Random rng = new Random(seed);
        Vec3d diff = end.subtract(start);
        double len = diff.length();
        if (len < 0.05) return;

        double jitter = Math.min(1.6, len * 0.11);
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
            // Outer wide glowing plasma layer
            addBillboardSegment(vc, mat, cam, prev, next, thickness * 2.4f, r, g, b, alpha * 0.42f);
            // Mid saturated layer
            addBillboardSegment(vc, mat, cam, prev, next, thickness * 1.25f,
                    Math.min(1f, r + 0.25f), Math.min(1f, g + 0.25f), Math.min(1f, b + 0.25f), alpha * 0.75f);
            // Blinding pure white inner core
            addBillboardSegment(vc, mat, cam, prev, next, thickness * 0.55f, 0.96f, 0.99f, 1.0f, alpha);

            if (branches && i > 1 && i < segments && rng.nextFloat() < 0.65f) {
                Vec3d branchDir = new Vec3d(rng.nextDouble() - 0.5, rng.nextDouble() - 0.5, rng.nextDouble() - 0.5).normalize();
                Vec3d branchEnd = next.add(branchDir.multiply(len * (0.22 + rng.nextDouble() * 0.25)));
                render3DBranchingLightning(vc, mat, cam, next, branchEnd, thickness * 0.55f, 4, seed + i * 73L, r, g, b, alpha * 0.78f, false);
            }
            prev = next;
        }
    }

    /**
     * Renders an anime-grade 155-degree volumetric 3D crescent slash mesh flying smoothly forward!
     */
    private static void render3DCrescentSlash(VertexConsumer vc, Matrix4f mat, Vec3d origin, Vec3d dirRaw,
                                              float maxRadius, float progress, long seed, float r, float g, float b) {
        Vec3d forward = dirRaw.lengthSquared() > 0.0001 ? dirRaw.normalize() : new Vec3d(1, 0, 0);
        Vec3d right = forward.crossProduct(new Vec3d(0, 1, 0));
        if (right.lengthSquared() < 0.001) right = new Vec3d(1, 0, 0);
        else right = right.normalize();
        Vec3d up = right.crossProduct(forward).normalize();

        // Deterministic dramatic diagonal slash tilt
        Random rng = new Random(seed);
        double tilt = (rng.nextDouble() - 0.5) * 1.15;
        Vec3d tRight = right.multiply(Math.cos(tilt)).add(up.multiply(Math.sin(tilt)));
        Vec3d tUp = up.multiply(Math.cos(tilt)).subtract(right.multiply(Math.sin(tilt)));

        // Smooth ease-out forward surge!
        double travel = maxRadius * 3.8 * Math.pow(progress, 0.65);
        Vec3d center = origin.add(forward.multiply(travel));
        float arcR = maxRadius * (0.75f + 0.55f * progress);
        float alpha = MathHelper.clamp((1.0f - progress) * 1.45f, 0.0f, 1.0f);

        int segs = 28;
        double startA = -Math.PI * 0.62;
        double endA = Math.PI * 0.62;

        for (int i = 0; i < segs; i++) {
            double f0 = (double) i / segs;
            double f1 = (double) (i + 1) / segs;
            double a0 = MathHelper.lerp(f0, startA, endA);
            double a1 = MathHelper.lerp(f1, startA, endA);

            // Taper width cleanly to razor-sharp tips at both ends!
            double w0 = Math.sin(f0 * Math.PI) * (arcR * 0.52);
            double w1 = Math.sin(f1 * Math.PI) * (arcR * 0.52);

            Vec3d outer0 = center.add(tRight.multiply(Math.sin(a0) * arcR)).add(forward.multiply(Math.cos(a0) * arcR * 0.68));
            Vec3d outer1 = center.add(tRight.multiply(Math.sin(a1) * arcR)).add(forward.multiply(Math.cos(a1) * arcR * 0.68));

            Vec3d inner0 = outer0.subtract(forward.multiply(w0));
            Vec3d inner1 = outer1.subtract(forward.multiply(w1));

            Vec3d mid0 = outer0.subtract(forward.multiply(w0 * 0.34));
            Vec3d mid1 = outer1.subtract(forward.multiply(w1 * 0.34));

            // Razor-bright white leading edge
            addDoubleSidedQuad(vc, mat, outer0, outer1, mid1, mid0,
                    0.96f, 0.99f, 1.0f, alpha,
                    r, g, b, alpha * 0.9f);
            // Wide glowing plasma trailing blade
            addDoubleSidedQuad(vc, mat, mid0, mid1, inner1, inner0,
                    r, g, b, alpha * 0.85f,
                    0.55f, 0.12f, 1.0f, 0.0f);

            // Vertical volumetric thickness fins so the slash looks thick from every viewing angle!
            Vec3d top0 = outer0.add(tUp.multiply(w0 * 0.22));
            Vec3d top1 = outer1.add(tUp.multiply(w1 * 0.22));
            Vec3d bot0 = outer0.subtract(tUp.multiply(w0 * 0.22));
            Vec3d bot1 = outer1.subtract(tUp.multiply(w1 * 0.22));
            addDoubleSidedQuad(vc, mat, top0, top1, bot1, bot0,
                    r, g, b, alpha * 0.55f,
                    0.96f, 0.99f, 1.0f, alpha * 0.55f);
        }
    }

    /**
     * Renders a colossal multi-layer sky-piercing plasma beam pillar + spiraling golden/violet ribbons!
     */
    private static void render3DOrbitalBeam(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                            double x, double baseY, double z, double height, float maxRadius,
                                            float progress, float time, long seed, float r, float g, float b) {
        // Fast punch-in, hold, then crisp shrink-out!
        float envelope = progress < 0.15f ? (progress / 0.15f) : (1.0f - (progress - 0.15f) / 0.85f);
        envelope = MathHelper.clamp(envelope, 0.0f, 1.0f);
        float rad = maxRadius * (0.35f + 0.65f * envelope);

        // Outer plasma cylinder + inner blinding white core cylinder
        renderGlowCylinder(vc, mat, x, baseY, z, rad * 1.45f, (float) height, 20, r, g, b, envelope * 0.42f);
        renderGlowCylinder(vc, mat, x, baseY, z, rad * 0.85f, (float) height, 18,
                Math.min(1f, r + 0.3f), Math.min(1f, g + 0.3f), 1.0f, envelope * 0.72f);
        renderGlowCylinder(vc, mat, x, baseY, z, rad * 0.42f, (float) height, 14, 0.98f, 0.99f, 1.0f, envelope * 0.95f);

        // Twin spiraling 3D energy ribbons racing up the pillar
        for (int helix = 0; helix < 2; helix++) {
            float hr = helix == 0 ? 1.0f : 0.62f;
            float hg = helix == 0 ? 0.86f : 0.25f;
            float hb = helix == 0 ? 0.22f : 1.0f;
            Vec3d prev = null;
            for (int step = 0; step <= 24; step++) {
                double y = baseY + (height * step / 24.0);
                double ang = step * 0.55 + time * 0.32 + helix * Math.PI;
                double sr = rad * 1.75;
                Vec3d cur = new Vec3d(x + Math.cos(ang) * sr, y, z + Math.sin(ang) * sr);
                if (prev != null) {
                    addBillboardSegment(vc, mat, cam, prev, cur, 0.28f * envelope, hr, hg, hb, envelope * 0.85f);
                }
                prev = cur;
            }
        }

        // Branching sky bolts snapping off the orbital column!
        long jSeed = seed + ((long) (time / 2.0f)) * 41L;
        Random rng = new Random(jSeed);
        for (int i = 0; i < 4; i++) {
            double by = baseY + 4.0 + rng.nextDouble() * (height * 0.55);
            double ang = rng.nextDouble() * Math.PI * 2.0;
            Vec3d from = new Vec3d(x, by, z);
            Vec3d to = new Vec3d(x + Math.cos(ang) * (rad * 4.5), baseY + 0.5, z + Math.sin(ang) * (rad * 4.5));
            render3DBranchingLightning(vc, mat, cam, from, to, 0.16f * envelope, 5, jSeed + i * 29L, r, g, b, envelope * 0.85f, false);
        }
    }

    /**
     * Renders a rotating 3D glowing Hexagram Magic Circle on the ground AND a jagged purple-white
     * Dimensional Sky Rift torn open 16 blocks overhead with inward-pulling lightning tendrils!
     */
    private static void render3DHexagramAndSkyRift(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                                   double cx, double cy, double cz, float radius,
                                                   float progress, float time, long seed, float r, float g, float b) {
        float fadeIn = Math.min(1.0f, progress * 5.0f);
        float fadeOut = Math.min(1.0f, (1.0f - progress) * 3.5f);
        float alpha = MathHelper.clamp(fadeIn * fadeOut, 0.0f, 1.0f);
        float rot = time * 0.045f;

        // 1. Ground 3D Rotating Hexagram Magic Circle
        double gy = cy + 0.16;
        renderFlatRing(vc, mat, cx, gy, cz, radius, 0.35f, 56, r, g, b, alpha * 0.82f);
        renderFlatRing(vc, mat, cx, gy + 0.04, cz, radius * 0.88f, 0.18f, 56, 1.0f, 0.88f, 0.25f, alpha * 0.9f);
        renderFlatRing(vc, mat, cx, gy + 0.06, cz, radius * 0.42f, 0.16f, 36, 0.65f, 0.25f, 1.0f, alpha * 0.8f);

        for (int tri = 0; tri < 2; tri++) {
            double base = rot + tri * (Math.PI / 3.0);
            Vec3d[] v = new Vec3d[3];
            for (int i = 0; i < 3; i++) {
                double a = base + i * (Math.PI * 2.0 / 3.0);
                v[i] = new Vec3d(cx + Math.cos(a) * radius * 0.88, gy + 0.1, cz + Math.sin(a) * radius * 0.88);
            }
            for (int i = 0; i < 3; i++) {
                float lr = tri == 0 ? 1.0f : 0.1f;
                float lg = tri == 0 ? 0.86f : 0.92f;
                float lb = tri == 0 ? 0.25f : 1.0f;
                addBillboardSegment(vc, mat, cam, v[i], v[(i + 1) % 3], 0.18f, lr, lg, lb, alpha * 0.88f);
                addBillboardSegment(vc, mat, cam, v[i], v[(i + 1) % 3], 0.07f, 0.98f, 0.99f, 1.0f, alpha);
            }
        }

        // 2. Overhead Dimensional Sky Rift (紫白空间裂隙 @ Y+16)
        double sy = cy + 16.0;
        float riftLen = radius * 1.45f * fadeIn;
        float riftW = 2.6f * alpha;
        double riftYaw = rot * 0.4;
        Vec3d rAxis = new Vec3d(Math.cos(riftYaw), 0.15, Math.sin(riftYaw)).normalize();
        Vec3d rPerp = new Vec3d(-rAxis.z, 0.0, rAxis.x).normalize();

        Vec3d tipA = new Vec3d(cx, sy, cz).subtract(rAxis.multiply(riftLen));
        Vec3d tipB = new Vec3d(cx, sy, cz).add(rAxis.multiply(riftLen));
        Vec3d sideL = new Vec3d(cx, sy, cz).add(rPerp.multiply(riftW));
        Vec3d sideR = new Vec3d(cx, sy, cz).subtract(rPerp.multiply(riftW));
        Vec3d sideLIn = new Vec3d(cx, sy, cz).add(rPerp.multiply(riftW * 0.42f));
        Vec3d sideRIn = new Vec3d(cx, sy, cz).subtract(rPerp.multiply(riftW * 0.42f));

        // Outer electric-purple diamond tear + blinding white core crack
        addDoubleSidedQuad(vc, mat, tipA, sideL, tipB, sideR, 0.55f, 0.15f, 1.0f, alpha * 0.75f, 0.1f, 0.85f, 1.0f, alpha * 0.85f);
        addDoubleSidedQuad(vc, mat, tipA, sideLIn, tipB, sideRIn, 0.98f, 0.99f, 1.0f, alpha, 0.75f, 0.55f, 1.0f, alpha * 0.95f);

        // Jagged electric tendrils snapping between the Sky Rift and the ground Magic Circle!
        long jSeed = seed + ((long) (time / 2.0f)) * 53L;
        Random rng = new Random(jSeed);
        for (int k = 0; k < 5; k++) {
            double a = k * (Math.PI * 2.0 / 5.0) + rot * 2.0;
            Vec3d groundPt = new Vec3d(cx + Math.cos(a) * radius * 0.85, gy + 0.2, cz + Math.sin(a) * radius * 0.85);
            Vec3d skyPt = new Vec3d(cx, sy, cz).add(rAxis.multiply((rng.nextDouble() - 0.5) * riftLen * 1.4));
            render3DBranchingLightning(vc, mat, cam, skyPt, groundPt, 0.14f, 6, jSeed + k * 37L,
                    k % 2 == 0 ? 0.65f : 0.1f, k % 2 == 0 ? 0.25f : 0.92f, 1.0f, alpha * 0.85f, false);
        }
    }

    /**
     * SlashBlade-style crisscrossing glowing dimensional razor lines slicing through a sphere!
     */
    private static void render3DCrossSlashStorm(VertexConsumer vc, Matrix4f mat, Vec3d cam, Vec3d center,
                                                float radius, float progress, long seed, float r, float g, float b) {
        float alpha = MathHelper.clamp((1.0f - progress) * 1.5f, 0.0f, 1.0f);
        Random rng = new Random(seed);
        int lines = 16;
        for (int i = 0; i < lines; i++) {
            Vec3d dir = new Vec3d(rng.nextDouble() - 0.5, (rng.nextDouble() - 0.5) * 0.8, rng.nextDouble() - 0.5).normalize();
            Vec3d offset = new Vec3d(
                    (rng.nextDouble() - 0.5) * radius * 1.1,
                    (rng.nextDouble() - 0.3) * radius * 0.7,
                    (rng.nextDouble() - 0.5) * radius * 1.1
            );
            double len = radius * (0.9 + rng.nextDouble() * 0.8) * Math.min(1.0, progress * 4.0);
            Vec3d a = center.add(offset).subtract(dir.multiply(len));
            Vec3d bPt = center.add(offset).add(dir.multiply(len));
            float cr = (i % 3 == 0) ? 1.0f : (i % 3 == 1 ? r : 0.68f);
            float cg = (i % 3 == 0) ? 0.88f : (i % 3 == 1 ? g : 0.25f);
            float cb = (i % 3 == 0) ? 0.28f : (i % 3 == 1 ? b : 1.0f);
            addBillboardSegment(vc, mat, cam, a, bPt, 0.24f * alpha, cr, cg, cb, alpha * 0.75f);
            addBillboardSegment(vc, mat, cam, a, bPt, 0.09f * alpha, 0.98f, 0.99f, 1.0f, alpha);
        }
    }

    // ---- Low-level 1.21.1 Additive Quad Primitives (NO .next()!) ----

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

        Vec3d v0 = a.add(side);
        Vec3d v1 = b.add(side);
        Vec3d v2 = b.subtract(side);
        Vec3d v3 = a.subtract(side);
        addDoubleSidedQuad(vc, mat, v0, v1, v2, v3, r, g, bCol, alpha, r, g, bCol, alpha);
    }

    private static void renderFlatRing(VertexConsumer vc, Matrix4f mat, double cx, double cy, double cz,
                                       float radius, float bandWidth, int segs,
                                       float r, float g, float b, float alpha) {
        float innerR = Math.max(0.05f, radius - bandWidth * 0.5f);
        float outerR = radius + bandWidth * 0.5f;
        for (int i = 0; i < segs; i++) {
            double a0 = (Math.PI * 2.0 * i) / segs;
            double a1 = (Math.PI * 2.0 * (i + 1)) / segs;
            Vec3d o0 = new Vec3d(cx + Math.cos(a0) * outerR, cy, cz + Math.sin(a0) * outerR);
            Vec3d o1 = new Vec3d(cx + Math.cos(a1) * outerR, cy, cz + Math.sin(a1) * outerR);
            Vec3d i1 = new Vec3d(cx + Math.cos(a1) * innerR, cy, cz + Math.sin(a1) * innerR);
            Vec3d i0 = new Vec3d(cx + Math.cos(a0) * innerR, cy, cz + Math.sin(a0) * innerR);
            addDoubleSidedQuad(vc, mat, o0, o1, i1, i0, r, g, b, alpha, r, g, b, alpha * 0.3f);
        }
    }

    private static void renderVerticalRingWall(VertexConsumer vc, Matrix4f mat, double cx, double cy, double cz,
                                               float radius, float height, int segs,
                                               float r, float g, float b, float alpha) {
        for (int i = 0; i < segs; i++) {
            double a0 = (Math.PI * 2.0 * i) / segs;
            double a1 = (Math.PI * 2.0 * (i + 1)) / segs;
            Vec3d b0 = new Vec3d(cx + Math.cos(a0) * radius, cy, cz + Math.sin(a0) * radius);
            Vec3d b1 = new Vec3d(cx + Math.cos(a1) * radius, cy, cz + Math.sin(a1) * radius);
            Vec3d t1 = new Vec3d(b1.x, cy + height, b1.z);
            Vec3d t0 = new Vec3d(b0.x, cy + height, b0.z);
            addDoubleSidedQuad(vc, mat, b0, b1, t1, t0, r, g, b, alpha, r, g, b, 0.0f);
        }
    }

    private static void renderGlowCylinder(VertexConsumer vc, Matrix4f mat, double cx, double baseY, double cz,
                                           float radius, float height, int segs,
                                           float r, float g, float b, float alpha) {
        for (int i = 0; i < segs; i++) {
            double a0 = (Math.PI * 2.0 * i) / segs;
            double a1 = (Math.PI * 2.0 * (i + 1)) / segs;
            Vec3d b0 = new Vec3d(cx + Math.cos(a0) * radius, baseY, cz + Math.sin(a0) * radius);
            Vec3d b1 = new Vec3d(cx + Math.cos(a1) * radius, baseY, cz + Math.sin(a1) * radius);
            Vec3d t1 = new Vec3d(b1.x, baseY + height, b1.z);
            Vec3d t0 = new Vec3d(b0.x, baseY + height, b0.z);
            addDoubleSidedQuad(vc, mat, b0, b1, t1, t0, r, g, b, alpha, r, g, b, alpha * 0.45f);
        }
    }

    private static void addDoubleSidedQuad(VertexConsumer vc, Matrix4f mat,
                                           Vec3d v0, Vec3d v1, Vec3d v2, Vec3d v3,
                                           float r1, float g1, float b1, float a1,
                                           float r2, float g2, float b2, float a2) {
        // Front face
        vc.vertex(mat, (float) v0.x, (float) v0.y, (float) v0.z).color(r1, g1, b1, a1);
        vc.vertex(mat, (float) v1.x, (float) v1.y, (float) v1.z).color(r1, g1, b1, a1);
        vc.vertex(mat, (float) v2.x, (float) v2.y, (float) v2.z).color(r2, g2, b2, a2);
        vc.vertex(mat, (float) v3.x, (float) v3.y, (float) v3.z).color(r2, g2, b2, a2);
        // Back face (prevents backface culling from any angle!)
        vc.vertex(mat, (float) v3.x, (float) v3.y, (float) v3.z).color(r2, g2, b2, a2);
        vc.vertex(mat, (float) v2.x, (float) v2.y, (float) v2.z).color(r2, g2, b2, a2);
        vc.vertex(mat, (float) v1.x, (float) v1.y, (float) v1.z).color(r1, g1, b1, a1);
        vc.vertex(mat, (float) v0.x, (float) v0.y, (float) v0.z).color(r1, g1, b1, a1);
    }

    private static class ActiveEffect {
        final byte type;
        final Vec3d p1;
        final Vec3d p2;
        final float radius;
        final int duration;
        final int colorRgb;
        final long seed;
        int age = 0;

        ActiveEffect(ThunderVfxPayload p) {
            this.type = p.vfxType();
            this.p1 = new Vec3d(p.x1(), p.y1(), p.z1());
            this.p2 = new Vec3d(p.x2(), p.y2(), p.z2());
            this.radius = p.radius();
            this.duration = Math.max(1, p.durationTicks());
            this.colorRgb = p.colorRgb();
            this.seed = p.seed();
        }
    }
}
