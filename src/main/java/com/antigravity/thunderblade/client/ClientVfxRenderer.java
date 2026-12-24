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
 * v4.0 adds colossal 72-block Domain Expansion Dome, 16-block Orbital Plasma Sun,
 * and 90-block Sky-to-Earth Extinction Nuke Beam & 44-block Shockwave Dome.
 */
public final class ClientVfxRenderer {
    private static final int MAX_ACTIVE_EFFECTS = 110;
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
        WindThunderWingsRenderer.tick();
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
        WindThunderWingsRenderer.clear();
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

        // 1. Local GPU 3D passive aura for held Thunder Sword
        for (PlayerEntity player : client.world.getPlayers()) {
            boolean holding = player.getMainHandStack().isOf(ThunderbladeMod.THUNDER_SWORD)
                    || player.getOffHandStack().isOf(ThunderbladeMod.THUNDER_SWORD);
            if (!holding) continue;
            if (player.getPos().squaredDistanceTo(cam) > 64 * 64) continue;

            double px = MathHelper.lerp(tickDelta, player.prevX, player.getX());
            double py = MathHelper.lerp(tickDelta, player.prevY, player.getY());
            double pz = MathHelper.lerp(tickDelta, player.prevZ, player.getZ());
            renderPassiveAura(vc, mat, cam, px, py, pz, time, player.getId());
        }

        // 1.5. Render sculpted 3D Wind-Thunder Wings (风雷翅) & twin sky-ribbons on any wearing player!
        WindThunderWingsRenderer.renderAllPlayers(vc, mat, cam, tickDelta, time);

        // 2. Render active 3D meshes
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
                    render3DCrescentSlash(vc, mat, cam, ef.p1, ef.p2, ef.radius, progress, ef.seed, r, g, b);
                }
                case ThunderVfxPayload.TYPE_SHOCKWAVE_RING -> {
                    float curR = MathHelper.lerp((float) Math.pow(progress, 0.52), 1.0f, ef.radius);
                    float band = Math.max(0.3f, ef.radius * 0.14f * (1.0f - progress * 0.55f));
                    renderFlatRing(vc, mat, ef.p1.x, ef.p1.y + 0.18, ef.p1.z, curR, band, 56, r, g, b, fade * 0.85f);
                    renderFlatRing(vc, mat, ef.p1.x, ef.p1.y + 0.24, ef.p1.z, curR, band * 0.36f, 56, 0.96f, 0.99f, 1.0f, fade);
                    renderVerticalRingWall(vc, mat, ef.p1.x, ef.p1.y + 0.1, ef.p1.z, curR, Math.min(6.0f, ef.radius * 0.22f) * (1.0f - progress * 0.35f), 44, r, g, b, fade * 0.55f);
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
                case ThunderVfxPayload.TYPE_DOMAIN_DOME -> {
                    render3DDomainExpansionDome(vc, mat, cam, ef.p1.x, ef.p1.y, ef.p1.z, ef.radius, progress, time, ef.seed);
                }
                case ThunderVfxPayload.TYPE_ORBITAL_METEOR_CHARGE -> {
                    render3DOrbitalMeteorCharge(vc, mat, cam, ef.p1.x, ef.p1.y, ef.p1.z, ef.p2.y, ef.radius, progress, time, ef.seed);
                }
                case ThunderVfxPayload.TYPE_NUKE_SPHERE_DETONATION -> {
                    render3DNukeSphereDetonation(vc, mat, cam, ef.p1.x, ef.p1.y, ef.p1.z, ef.radius, progress, time, ef.seed);
                }
                case ThunderVfxPayload.TYPE_SONIC_RING -> {
                    WindThunderWingsRenderer.renderSonicBoomRing(vc, mat, cam, ef.p1, ef.p2, ef.radius, progress, r, g, b);
                }
            }
        }

        matrices.pop();
    }

    /**
     * COLOSSAL 72-BLOCK (radius=36) DOMAIN EXPANSION BARRIER DOME!
     * Sweeps outward like Jujutsu Kaisen Domain Expansion, enclosing the entire sky in a glowing
     * violet-cyan energy hemisphere, 12 sky-piercing 55-block sanctuary pillars, a giant 36-block
     * rotating ground hexagram, overhead celestial halo, and ceiling-crawling 3D lightning arcs!
     */
    private static void render3DDomainExpansionDome(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                                    double cx, double cy, double cz, float maxRadius,
                                                    float progress, float time, long seed) {
        // Fast dramatic expansion over first 8% of duration (~1.2s), hold, graceful shatter on last 10%
        float expand = MathHelper.clamp(progress / 0.08f, 0.0f, 1.0f);
        float easeExpand = 1.0f - (float) Math.pow(1.0f - expand, 3.0);
        float closeFade = progress > 0.90f ? (1.0f - (progress - 0.90f) / 0.10f) : 1.0f;
        float alpha = MathHelper.clamp(easeExpand * closeFade, 0.0f, 1.0f);
        float R = Math.max(1.5f, maxRadius * easeExpand);
        float rot = time * 0.018f;

        // 1. Translucent Glowing 3D Hemispherical Barrier Shell (18 longitude x 7 latitude bands)
        int lonSteps = 20;
        int latSteps = 7;
        for (int lat = 0; lat < latSteps; lat++) {
            double phi0 = (Math.PI * 0.52 * lat) / latSteps - 0.08;
            double phi1 = (Math.PI * 0.52 * (lat + 1)) / latSteps - 0.08;
            float y0 = (float) (cy + Math.sin(phi0) * R);
            float y1 = (float) (cy + Math.sin(phi1) * R);
            float r0 = (float) (Math.cos(phi0) * R);
            float r1 = (float) (Math.cos(phi1) * R);

            // Gradient from deep domain purple at horizon to electric cyan/indigo at zenith
            float latFrac = (float) lat / latSteps;
            float panelA = alpha * (0.14f + 0.07f * (float) Math.sin(time * 0.12 + lat));
            float pr = MathHelper.lerp(latFrac, 0.42f, 0.08f);
            float pg = MathHelper.lerp(latFrac, 0.10f, 0.72f);
            float pb = 1.0f;

            for (int lon = 0; lon < lonSteps; lon++) {
                double a0 = rot * 0.3 + (Math.PI * 2.0 * lon) / lonSteps;
                double a1 = rot * 0.3 + (Math.PI * 2.0 * (lon + 1)) / lonSteps;

                Vec3d v00 = new Vec3d(cx + Math.cos(a0) * r0, y0, cz + Math.sin(a0) * r0);
                Vec3d v10 = new Vec3d(cx + Math.cos(a1) * r0, y0, cz + Math.sin(a1) * r0);
                Vec3d v11 = new Vec3d(cx + Math.cos(a1) * r1, y1, cz + Math.sin(a1) * r1);
                Vec3d v01 = new Vec3d(cx + Math.cos(a0) * r1, y1, cz + Math.sin(a0) * r1);

                addDoubleSidedQuad(vc, mat, v00, v10, v11, v01,
                        pr, pg, pb, panelA,
                        pr * 0.8f, Math.min(1f, pg + 0.12f), pb, panelA * 0.85f);

                // Crisp glowing meridian & latitude energy lattice ribs
                if (lat == 0 || lat == 2 || lat == 4 || lat == 6) {
                    addBillboardSegment(vc, mat, cam, v00, v10, 0.22f, 0.12f, 0.88f, 1.0f, alpha * 0.52f);
                }
                if (lon % 2 == 0) {
                    addBillboardSegment(vc, mat, cam, v00, v01, 0.20f, 0.65f, 0.24f, 1.0f, alpha * 0.48f);
                }
            }
        }

        // 2. Giant Rotating Ground Rune Matrix & 6-Pointed Star spanning the entire 72-block Domain!
        double gy = cy + 0.22;
        renderFlatRing(vc, mat, cx, gy, cz, R, 1.2f, 64, 0.1f, 0.90f, 1.0f, alpha * 0.85f);
        renderFlatRing(vc, mat, cx, gy + 0.08, cz, R * 0.92f, 0.55f, 64, 1.0f, 0.86f, 0.25f, alpha * 0.88f);
        renderFlatRing(vc, mat, cx, gy + 0.10, cz, R * 0.52f, 0.45f, 48, 0.68f, 0.22f, 1.0f, alpha * 0.72f);

        for (int tri = 0; tri < 2; tri++) {
            double base = rot + tri * (Math.PI / 3.0);
            Vec3d[] v = new Vec3d[3];
            for (int i = 0; i < 3; i++) {
                double a = base + i * (Math.PI * 2.0 / 3.0);
                v[i] = new Vec3d(cx + Math.cos(a) * R * 0.92, gy + 0.15, cz + Math.sin(a) * R * 0.92);
            }
            for (int i = 0; i < 3; i++) {
                float lr = tri == 0 ? 1.0f : 0.08f;
                float lg = tri == 0 ? 0.85f : 0.92f;
                float lb = tri == 0 ? 0.25f : 1.0f;
                addBillboardSegment(vc, mat, cam, v[i], v[(i + 1) % 3], 0.42f, lr, lg, lb, alpha * 0.82f);
                addBillboardSegment(vc, mat, cam, v[i], v[(i + 1) % 3], 0.16f, 0.98f, 0.99f, 1.0f, alpha * 0.95f);
            }
        }

        // 3. 12 Towering 55-Block Perimeter Sanctuary Thunder Pillars!
        for (int i = 0; i < 12; i++) {
            double a = rot * 0.2 + (Math.PI * 2.0 * i) / 12.0;
            double px = cx + Math.cos(a) * R;
            double pz = cz + Math.sin(a) * R;
            float pr = (i % 2 == 0) ? 0.12f : 0.68f;
            float pg = (i % 2 == 0) ? 0.90f : 0.22f;
            renderGlowCylinder(vc, mat, px, cy - 2.0, pz, 0.95f, 52.0f * easeExpand, 8, pr, pg, 1.0f, alpha * 0.48f);
            renderGlowCylinder(vc, mat, px, cy - 2.0, pz, 0.38f, 52.0f * easeExpand, 6, 0.98f, 0.99f, 1.0f, alpha * 0.78f);
        }

        // 4. Overhead Giant Glowing Halo Crown at the top of the dome (Y + R*0.88)
        double topY = cy + R * 0.88;
        renderFlatRing(vc, mat, cx, topY, cz, R * 0.42f, 1.4f, 44, 1.0f, 0.86f, 0.28f, alpha * 0.85f);
        renderFlatRing(vc, mat, cx, topY - 0.5, cz, R * 0.26f, 0.9f, 36, 0.65f, 0.22f, 1.0f, alpha * 0.90f);

        // 5. 12 COLOSSAL HOVERING 3D GLOWING THUNDER SWORDS (万剑归宗 · 十二天雷巨剑阵!) orbiting inside the dome!
        for (int s = 0; s < 12; s++) {
            double ang = -rot * 1.4 + (Math.PI * 2.0 * s) / 12.0;
            double orbitR = R * 0.56;
            double sx = cx + Math.cos(ang) * orbitR;
            double sz = cz + Math.sin(ang) * orbitR;
            double bob = Math.sin(time * 0.08 + s * 1.1) * 1.6;
            double sy = cy + 18.0 + (s % 3) * 3.0 + bob;
            float swordLen = 7.5f * easeExpand;
            boolean goldSword = (s % 2 == 0);
            float sr = goldSword ? 1.0f : 0.10f;
            float sg = goldSword ? 0.86f : 0.92f;
            float sb = goldSword ? 0.24f : 1.0f;

            Vec3d tip = new Vec3d(sx, sy - swordLen, sz);
            Vec3d guard = new Vec3d(sx, sy - swordLen * 0.20, sz);
            Vec3d pommel = new Vec3d(sx, sy, sz);
            Vec3d tang = new Vec3d(-Math.sin(ang), 0, Math.cos(ang));

            // Glowing outer blade aura + pure white inner blade + golden crossguard + hilt!
            addBillboardSegment(vc, mat, cam, tip, guard, 0.58f, sr, sg, sb, alpha * 0.55f);
            addBillboardSegment(vc, mat, cam, tip, guard, 0.24f, 0.98f, 0.99f, 1.0f, alpha * 0.96f);
            addBillboardSegment(vc, mat, cam, guard.subtract(tang.multiply(1.35)), guard.add(tang.multiply(1.35)),
                    0.26f, 1.0f, 0.86f, 0.24f, alpha * 0.92f);
            addBillboardSegment(vc, mat, cam, guard, pommel, 0.16f, 0.65f, 0.24f, 1.0f, alpha * 0.88f);
        }

        // 6. Wild 3D Lightning Arcs crawling across the dome sky continuously!
        long arcStep = seed + ((long) (time / 3.0f)) * 71L;
        Random rng = new Random(arcStep);
        for (int k = 0; k < 6; k++) {
            double a1 = rng.nextDouble() * Math.PI * 2.0;
            double a2 = a1 + 0.6 + rng.nextDouble() * 1.4;
            double h1 = cy + R * (0.28 + rng.nextDouble() * 0.55);
            double h2 = cy + R * (0.28 + rng.nextDouble() * 0.55);
            double rad1 = Math.sqrt(Math.max(1.0, R * R - (h1 - cy) * (h1 - cy)));
            double rad2 = Math.sqrt(Math.max(1.0, R * R - (h2 - cy) * (h2 - cy)));
            Vec3d pA = new Vec3d(cx + Math.cos(a1) * rad1, h1, cz + Math.sin(a1) * rad1);
            Vec3d pB = new Vec3d(cx + Math.cos(a2) * rad2, h2, cz + Math.sin(a2) * rad2);
            render3DBranchingLightning(vc, mat, cam, pA, pB, 0.34f, 6, arcStep + k * 43L,
                    k % 3 == 0 ? 1.0f : (k % 3 == 1 ? 0.1f : 0.68f),
                    k % 3 == 0 ? 0.86f : (k % 3 == 1 ? 0.92f : 0.24f),
                    k % 3 == 0 ? 0.22f : 1.0f,
                    alpha * 0.88f, false);
        }
    }

    /**
     * SKY-HIGH 16-BLOCK ROTATING PLASMA SUN CORE (天基雷核蓄能)!
     * Gathers 12 huge inward-sucking lightning arcs from the clouds + 3 tilted orbiting rings + ground target lock-on!
     */
    private static void render3DOrbitalMeteorCharge(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                                    double gx, double gy, double gz, double skyHeight, float orbMaxR,
                                                    float progress, float time, long seed) {
        float grow = (float) Math.pow(Math.min(1.0f, progress * 1.15f), 0.7);
        float orbR = Math.max(0.8f, orbMaxR * grow);
        double sy = gy + skyHeight * (1.0 - progress * 0.12); // Slowly descends with immense dread!

        // 1. Multi-layer glowing 3D Plasma Sphere in the sky!
        renderGlowSphere(vc, mat, gx, sy, gz, orbR * 1.22f, 16, 10, 0.58f, 0.16f, 1.0f, 0.38f * grow);
        renderGlowSphere(vc, mat, gx, sy, gz, orbR * 0.88f, 14, 9, 0.08f, 0.90f, 1.0f, 0.65f * grow);
        renderGlowSphere(vc, mat, gx, sy, gz, orbR * 0.52f, 12, 8, 0.98f, 0.99f, 1.0f, 0.95f * grow);

        // 2. Three massive tilted gyroscope energy rings spinning rapidly around the thunder sun!
        for (int ring = 0; ring < 3; ring++) {
            float rr = orbR * (1.65f + ring * 0.38f);
            float spin = time * (0.14f + ring * 0.05f) * (ring % 2 == 0 ? 1 : -1);
            double tiltX = (ring == 0) ? 0.55 : (ring == 1 ? -0.75 : 1.2);
            double tiltZ = (ring == 0) ? 0.35 : (ring == 1 ? 0.85 : -0.45);
            Vec3d prev = null;
            for (int i = 0; i <= 32; i++) {
                double a = spin + (Math.PI * 2.0 * i) / 32.0;
                double lx = Math.cos(a) * rr;
                double lz = Math.sin(a) * rr;
                double ly = 0.0;
                // Rotate X then Z
                double y1 = ly * Math.cos(tiltX) - lz * Math.sin(tiltX);
                double z1 = ly * Math.sin(tiltX) + lz * Math.cos(tiltX);
                double x2 = lx * Math.cos(tiltZ) - y1 * Math.sin(tiltZ);
                double y2 = lx * Math.sin(tiltZ) + y1 * Math.cos(tiltZ);
                Vec3d cur = new Vec3d(gx + x2, sy + y2, gz + z1);
                if (prev != null) {
                    float cr = ring == 2 ? 1.0f : (ring == 1 ? 0.65f : 0.1f);
                    float cg = ring == 2 ? 0.86f : (ring == 1 ? 0.24f : 0.92f);
                    float cb = ring == 2 ? 0.24f : 1.0f;
                    addBillboardSegment(vc, mat, cam, prev, cur, 0.42f * grow, cr, cg, cb, 0.88f);
                }
                prev = cur;
            }
        }

        // 3. Targeting laser sight + shrinking crimson-gold ground lock-on circle!
        addBillboardSegment(vc, mat, cam, new Vec3d(gx, sy, gz), new Vec3d(gx, gy, gz), 0.35f + progress * 0.8f, 0.95f, 0.99f, 1.0f, 0.75f);
        float lockR = MathHelper.lerp(progress, 26.0f, 18.0f);
        renderFlatRing(vc, mat, gx, gy + 0.25, gz, lockR, 1.0f, 56, 1.0f, 0.32f, 0.22f, 0.85f);
        renderFlatRing(vc, mat, gx, gy + 0.30, gz, lockR * 0.65f, 0.6f, 48, 1.0f, 0.88f, 0.25f, 0.90f);

        // 4. 10 massive 35-block lightning arcs feeding energy into the sky sun!
        long jSeed = seed + ((long) (time / 2.0f)) * 59L;
        Random rng = new Random(jSeed);
        for (int k = 0; k < 10; k++) {
            Vec3d dir = new Vec3d(rng.nextDouble() - 0.5, (rng.nextDouble() - 0.35) * 0.8, rng.nextDouble() - 0.5).normalize();
            Vec3d outer = new Vec3d(gx, sy, gz).add(dir.multiply(28.0 + rng.nextDouble() * 14.0));
            render3DBranchingLightning(vc, mat, cam, outer, new Vec3d(gx, sy, gz), 0.36f, 6, jSeed + k * 23L,
                    k % 2 == 0 ? 0.1f : 0.68f, k % 2 == 0 ? 0.92f : 0.22f, 1.0f, 0.90f, false);
        }
    }

    /**
     * APOCALYPTIC 44-BLOCK 3D NUKE SHOCKWAVE DOME + 90-BLOCK EXTINCTION BEAM!
     */
    private static void render3DNukeSphereDetonation(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                                     double cx, double cy, double cz, float maxRadius,
                                                     float progress, float time, long seed) {
        float expand = (float) Math.pow(progress, 0.45);
        float alpha = MathHelper.clamp((1.0f - progress) * 1.45f, 0.0f, 1.0f);
        float R = Math.max(2.0f, maxRadius * expand);

        // 1. Colossal 90-block-tall, 12-block-wide 4-layer Extinction Orbital Beam!
        float beamEnv = progress < 0.2f ? 1.0f : MathHelper.clamp(1.0f - (progress - 0.2f) / 0.8f, 0.0f, 1.0f);
        float beamR = 6.2f * (0.25f + 0.75f * beamEnv);
        renderGlowCylinder(vc, mat, cx, cy - 12.0, cz, beamR * 1.55f, 96.0f, 22, 0.58f, 0.16f, 1.0f, beamEnv * 0.45f);
        renderGlowCylinder(vc, mat, cx, cy - 12.0, cz, beamR * 1.05f, 96.0f, 20, 0.08f, 0.92f, 1.0f, beamEnv * 0.72f);
        renderGlowCylinder(vc, mat, cx, cy - 12.0, cz, beamR * 0.56f, 96.0f, 16, 0.98f, 0.99f, 1.0f, beamEnv * 0.98f);

        // Twin giant golden shockwave rings racing UP and DOWN the 90-block beam!
        double ringY1 = cy + progress * 65.0;
        double ringY2 = cy + (1.0 - progress) * 55.0;
        renderFlatRing(vc, mat, cx, ringY1, cz, beamR * 2.8f, 2.4f, 44, 1.0f, 0.88f, 0.25f, alpha * 0.92f);
        renderFlatRing(vc, mat, cx, ringY2, cz, beamR * 2.4f, 2.0f, 44, 0.1f, 0.94f, 1.0f, alpha * 0.88f);

        // 1.5. Three Counter-Rotating Stacked Runic Hexagram Arrays + Twin Spiraling Plasma Dragon Helices!
        for (int tier = 0; tier < 3; tier++) {
            double ty = cy + 4.0 + tier * 20.0;
            float tr = (14.5f - tier * 2.4f) * (0.7f + 0.3f * beamEnv);
            float tRot = time * (tier % 2 == 0 ? 0.08f : -0.09f);
            renderFlatRing(vc, mat, cx, ty, cz, tr, 0.85f, 40, tier == 1 ? 0.1f : 1.0f, tier == 1 ? 0.92f : 0.86f, tier == 1 ? 1.0f : 0.24f, beamEnv * 0.85f);
            for (int tri = 0; tri < 2; tri++) {
                double base = tRot + tri * (Math.PI / 3.0);
                Vec3d[] v = new Vec3d[3];
                for (int i = 0; i < 3; i++) {
                    double a = base + i * (Math.PI * 2.0 / 3.0);
                    v[i] = new Vec3d(cx + Math.cos(a) * tr * 0.92, ty, cz + Math.sin(a) * tr * 0.92);
                }
                for (int i = 0; i < 3; i++) {
                    addBillboardSegment(vc, mat, cam, v[i], v[(i + 1) % 3], 0.34f, 1.0f, 0.90f, 0.30f, beamEnv * 0.88f);
                }
            }
        }
        for (int helix = 0; helix < 2; helix++) {
            float hr = helix == 0 ? 1.0f : 0.65f;
            float hg = helix == 0 ? 0.86f : 0.24f;
            float hb = helix == 0 ? 0.22f : 1.0f;
            Vec3d prevH = null;
            for (int step = 0; step <= 26; step++) {
                double hy = cy - 6.0 + step * 3.2;
                double ang = step * 0.52 - time * 0.36 + helix * Math.PI;
                double sr = beamR * 1.95;
                Vec3d curH = new Vec3d(cx + Math.cos(ang) * sr, hy, cz + Math.sin(ang) * sr);
                if (prevH != null) {
                    addBillboardSegment(vc, mat, cam, prevH, curH, 0.72f * beamEnv, hr, hg, hb, beamEnv * 0.85f);
                    addBillboardSegment(vc, mat, cam, prevH, curH, 0.28f * beamEnv, 0.98f, 1.0f, 1.0f, beamEnv);
                }
                prevH = curH;
            }
        }

        // 2. Massive Expanding 3D Spherical Nuke Shockwave Shells (3 nested blinding shells!)
        renderGlowSphere(vc, mat, cx, cy + 2.0, cz, R, 20, 12, 0.58f, 0.18f, 1.0f, alpha * 0.26f);
        renderGlowSphere(vc, mat, cx, cy + 2.0, cz, R * 0.78f, 18, 10, 0.08f, 0.92f, 1.0f, alpha * 0.34f);
        renderGlowSphere(vc, mat, cx, cy + 2.0, cz, R * 0.48f, 14, 8, 0.98f, 0.99f, 1.0f, alpha * 0.52f);

        // 3. Three giant sweeping ground shockwave walls!
        renderFlatRing(vc, mat, cx, cy + 0.35, cz, R * 1.08f, 3.2f * alpha, 64, 1.0f, 0.86f, 0.25f, alpha * 0.90f);
        renderVerticalRingWall(vc, mat, cx, cy + 0.2, cz, R * 1.05f, 8.5f * alpha, 48, 0.1f, 0.92f, 1.0f, alpha * 0.62f);

        // 4. 8 gigantic wild branching lightning arcs exploding outward from ground zero!
        long jSeed = seed + ((long) (time / 2.0f)) * 47L;
        Random rng = new Random(jSeed);
        for (int k = 0; k < 8; k++) {
            double a = (Math.PI * 2.0 * k) / 8.0 + rng.nextDouble() * 0.35;
            double h = 6.0 + rng.nextDouble() * 28.0;
            Vec3d from = new Vec3d(cx, cy + h * 0.6, cz);
            Vec3d to = new Vec3d(cx + Math.cos(a) * R * 1.15, cy + 1.0, cz + Math.sin(a) * R * 1.15);
            render3DBranchingLightning(vc, mat, cam, from, to, 0.45f * alpha, 6, jSeed + k * 31L,
                    k % 2 == 0 ? 1.0f : 0.1f, k % 2 == 0 ? 0.86f : 0.92f, k % 2 == 0 ? 0.24f : 1.0f, alpha * 0.95f, false);
        }
    }

    private static void renderPassiveAura(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                          double px, double py, double pz, float time, int entityId) {
        float rot = time * 0.055f;
        renderFlatRing(vc, mat, px, py + 0.08, pz, 1.25f, 0.09f, 32, 0.05f, 0.88f, 1.0f, 0.52f);
        renderFlatRing(vc, mat, px, py + 0.09, pz, 0.95f, 0.05f, 24, 1.0f, 0.85f, 0.25f, 0.45f);

        Vec3d[] pts = new Vec3d[3];
        for (int i = 0; i < 3; i++) {
            double a = rot + i * (Math.PI * 2.0 / 3.0);
            pts[i] = new Vec3d(px + Math.cos(a) * 1.18, py + 0.09, pz + Math.sin(a) * 1.18);
        }
        for (int i = 0; i < 3; i++) {
            addBillboardSegment(vc, mat, cam, pts[i], pts[(i + 1) % 3], 0.035f, 0.1f, 0.92f, 1.0f, 0.45f);
        }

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

    private static void render3DBranchingLightning(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                                   Vec3d start, Vec3d end, float thickness, int segments,
                                                   long seed, float r, float g, float b, float alpha, boolean branches) {
        Random rng = new Random(seed);
        Vec3d diff = end.subtract(start);
        double len = diff.length();
        if (len < 0.05) return;

        double jitter = Math.min(2.2, len * 0.12);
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
            addBillboardSegment(vc, mat, cam, prev, next, thickness * 2.4f, r, g, b, alpha * 0.42f);
            addBillboardSegment(vc, mat, cam, prev, next, thickness * 1.25f,
                    Math.min(1f, r + 0.25f), Math.min(1f, g + 0.25f), Math.min(1f, b + 0.25f), alpha * 0.75f);
            addBillboardSegment(vc, mat, cam, prev, next, thickness * 0.55f, 0.96f, 0.99f, 1.0f, alpha);

            if (branches && i > 1 && i < segments && rng.nextFloat() < 0.65f) {
                Vec3d branchDir = new Vec3d(rng.nextDouble() - 0.5, rng.nextDouble() - 0.5, rng.nextDouble() - 0.5).normalize();
                Vec3d branchEnd = next.add(branchDir.multiply(len * (0.22 + rng.nextDouble() * 0.25)));
                render3DBranchingLightning(vc, mat, cam, next, branchEnd, thickness * 0.55f, 4, seed + i * 73L, r, g, b, alpha * 0.78f, false);
            }
            prev = next;
        }
    }

    private static void render3DCrescentSlash(VertexConsumer vc, Matrix4f mat, Vec3d cam, Vec3d origin, Vec3d dirRaw,
                                              float maxRadius, float progress, long seed, float r, float g, float b) {
        Vec3d forward = dirRaw.lengthSquared() > 0.0001 ? dirRaw.normalize() : new Vec3d(1, 0, 0);
        Vec3d right = forward.crossProduct(new Vec3d(0, 1, 0));
        if (right.lengthSquared() < 0.001) right = new Vec3d(1, 0, 0);
        else right = right.normalize();
        Vec3d up = right.crossProduct(forward).normalize();

        Random rng = new Random(seed);
        double tilt = (rng.nextDouble() - 0.5) * 1.15;
        Vec3d tRight = right.multiply(Math.cos(tilt)).add(up.multiply(Math.sin(tilt)));
        Vec3d tUp = up.multiply(Math.cos(tilt)).subtract(right.multiply(Math.sin(tilt)));

        double travel = maxRadius * 3.8 * Math.pow(progress, 0.65);
        Vec3d center = origin.add(forward.multiply(travel));
        float arcR = maxRadius * (0.75f + 0.55f * progress);
        float alpha = MathHelper.clamp((1.0f - progress) * 1.45f, 0.0f, 1.0f);

        int segs = 28;
        double startA = -Math.PI * 0.64;
        double endA = Math.PI * 0.64;

        Vec3d prevArcBolt = null;
        for (int i = 0; i < segs; i++) {
            double f0 = (double) i / segs;
            double f1 = (double) (i + 1) / segs;
            double a0 = MathHelper.lerp(f0, startA, endA);
            double a1 = MathHelper.lerp(f1, startA, endA);

            double w0 = Math.sin(f0 * Math.PI) * (arcR * 0.55);
            double w1 = Math.sin(f1 * Math.PI) * (arcR * 0.55);

            Vec3d outer0 = center.add(tRight.multiply(Math.sin(a0) * arcR)).add(forward.multiply(Math.cos(a0) * arcR * 0.68));
            Vec3d outer1 = center.add(tRight.multiply(Math.sin(a1) * arcR)).add(forward.multiply(Math.cos(a1) * arcR * 0.68));
            Vec3d inner0 = outer0.subtract(forward.multiply(w0));
            Vec3d inner1 = outer1.subtract(forward.multiply(w1));
            Vec3d mid0 = outer0.subtract(forward.multiply(w0 * 0.34));
            Vec3d mid1 = outer1.subtract(forward.multiply(w1 * 0.34));

            addDoubleSidedQuad(vc, mat, outer0, outer1, mid1, mid0,
                    0.98f, 1.0f, 1.0f, alpha, r, g, b, alpha * 0.92f);
            addDoubleSidedQuad(vc, mat, mid0, mid1, inner1, inner0,
                    r, g, b, alpha * 0.88f, 0.55f, 0.12f, 1.0f, 0.0f);

            // Secondary golden shock-edge trailing slightly behind!
            Vec3d gold0 = inner0.subtract(forward.multiply(w0 * 0.25));
            Vec3d gold1 = inner1.subtract(forward.multiply(w1 * 0.25));
            addDoubleSidedQuad(vc, mat, inner0, inner1, gold1, gold0,
                    1.0f, 0.88f, 0.24f, alpha * 0.55f, 1.0f, 0.88f, 0.24f, 0.0f);

            Vec3d top0 = outer0.add(tUp.multiply(w0 * 0.24));
            Vec3d top1 = outer1.add(tUp.multiply(w1 * 0.24));
            Vec3d bot0 = outer0.subtract(tUp.multiply(w0 * 0.24));
            Vec3d bot1 = outer1.subtract(tUp.multiply(w1 * 0.24));
            addDoubleSidedQuad(vc, mat, top0, top1, bot1, bot0,
                    r, g, b, alpha * 0.58f, 0.96f, 0.99f, 1.0f, alpha * 0.58f);

            // Crackling 3D golden lightning racing right along the crescent blade rim!
            if (i % 5 == 0) {
                if (prevArcBolt != null) {
                    render3DBranchingLightning(vc, mat, cam, prevArcBolt, outer0, 0.075f * alpha, 3,
                            seed + i * 29L + (long) (progress * 8), 1.0f, 0.88f, 0.24f, alpha * 0.88f, false);
                }
                prevArcBolt = outer0;
            }
        }
    }

    private static void render3DOrbitalBeam(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                            double x, double baseY, double z, double height, float maxRadius,
                                            float progress, float time, long seed, float r, float g, float b) {
        float envelope = progress < 0.15f ? (progress / 0.15f) : (1.0f - (progress - 0.15f) / 0.85f);
        envelope = MathHelper.clamp(envelope, 0.0f, 1.0f);
        float rad = maxRadius * (0.35f + 0.65f * envelope);

        renderGlowCylinder(vc, mat, x, baseY, z, rad * 1.45f, (float) height, 20, r, g, b, envelope * 0.42f);
        renderGlowCylinder(vc, mat, x, baseY, z, rad * 0.85f, (float) height, 18,
                Math.min(1f, r + 0.3f), Math.min(1f, g + 0.3f), 1.0f, envelope * 0.72f);
        renderGlowCylinder(vc, mat, x, baseY, z, rad * 0.42f, (float) height, 14, 0.98f, 0.99f, 1.0f, envelope * 0.95f);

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
    }

    private static void render3DHexagramAndSkyRift(VertexConsumer vc, Matrix4f mat, Vec3d cam,
                                                   double cx, double cy, double cz, float radius,
                                                   float progress, float time, long seed, float r, float g, float b) {
        float fadeIn = Math.min(1.0f, progress * 5.0f);
        float fadeOut = Math.min(1.0f, (1.0f - progress) * 3.5f);
        float alpha = MathHelper.clamp(fadeIn * fadeOut, 0.0f, 1.0f);
        float rot = time * 0.045f;

        double gy = cy + 0.16;
        renderFlatRing(vc, mat, cx, gy, cz, radius, 0.35f, 56, r, g, b, alpha * 0.82f);
        renderFlatRing(vc, mat, cx, gy + 0.04, cz, radius * 0.88f, 0.18f, 56, 1.0f, 0.88f, 0.25f, alpha * 0.9f);
        for (int tri = 0; tri < 2; tri++) {
            double base = rot + tri * (Math.PI / 3.0);
            Vec3d[] v = new Vec3d[3];
            for (int i = 0; i < 3; i++) {
                double a = base + i * (Math.PI * 2.0 / 3.0);
                v[i] = new Vec3d(cx + Math.cos(a) * radius * 0.88, gy + 0.1, cz + Math.sin(a) * radius * 0.88);
            }
            for (int i = 0; i < 3; i++) {
                addBillboardSegment(vc, mat, cam, v[i], v[(i + 1) % 3], 0.18f, tri == 0 ? 1f : 0.1f, tri == 0 ? 0.86f : 0.92f, tri == 0 ? 0.25f : 1f, alpha * 0.88f);
            }
        }
    }

    private static void render3DCrossSlashStorm(VertexConsumer vc, Matrix4f mat, Vec3d cam, Vec3d center,
                                                float radius, float progress, long seed, float r, float g, float b) {
        float alpha = MathHelper.clamp((1.0f - progress) * 1.5f, 0.0f, 1.0f);
        Random rng = new Random(seed);
        for (int i = 0; i < 16; i++) {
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

    // ---- Low-level 1.21.1 Additive Quad Primitives ----

    private static void renderGlowSphere(VertexConsumer vc, Matrix4f mat, double cx, double cy, double cz,
                                         float radius, int lonSteps, int latSteps,
                                         float r, float g, float b, float alpha) {
        for (int lat = 0; lat < latSteps; lat++) {
            double phi0 = -Math.PI * 0.5 + (Math.PI * lat) / latSteps;
            double phi1 = -Math.PI * 0.5 + (Math.PI * (lat + 1)) / latSteps;
            double y0 = cy + Math.sin(phi0) * radius;
            double y1 = cy + Math.sin(phi1) * radius;
            double r0 = Math.cos(phi0) * radius;
            double r1 = Math.cos(phi1) * radius;

            for (int lon = 0; lon < lonSteps; lon++) {
                double a0 = (Math.PI * 2.0 * lon) / lonSteps;
                double a1 = (Math.PI * 2.0 * (lon + 1)) / lonSteps;
                Vec3d v00 = new Vec3d(cx + Math.cos(a0) * r0, y0, cz + Math.sin(a0) * r0);
                Vec3d v10 = new Vec3d(cx + Math.cos(a1) * r0, y0, cz + Math.sin(a1) * r0);
                Vec3d v11 = new Vec3d(cx + Math.cos(a1) * r1, y1, cz + Math.sin(a1) * r1);
                Vec3d v01 = new Vec3d(cx + Math.cos(a0) * r1, y1, cz + Math.sin(a0) * r1);
                addDoubleSidedQuad(vc, mat, v00, v10, v11, v01, r, g, b, alpha, r, g, b, alpha);
            }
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
        vc.vertex(mat, (float) v0.x, (float) v0.y, (float) v0.z).color(r1, g1, b1, a1);
        vc.vertex(mat, (float) v1.x, (float) v1.y, (float) v1.z).color(r1, g1, b1, a1);
        vc.vertex(mat, (float) v2.x, (float) v2.y, (float) v2.z).color(r2, g2, b2, a2);
        vc.vertex(mat, (float) v3.x, (float) v3.y, (float) v3.z).color(r2, g2, b2, a2);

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
