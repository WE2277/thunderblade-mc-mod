package com.antigravity.thunderblade.client;

import com.antigravity.thunderblade.ThunderbladeMod;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

/**
 * v9.0 Authentic Minecraft Blockbench-Style 3D Voxel "左风右雷" Wind-Thunder Wings (林凡Gg同款1:1体素风雷翅)!
 * - 100% solid 3D layered voxel feather cuboids (~60 crisp pixel-art cuboids across both wings — ZERO flat paper!)
 * - Canonical asymmetrical "左风右雷" (Left Wind, Right Thunder) colors:
 *     * Both sides: Articulated burnished Imperial-Gold / Bronze 3-joint voxel wing-bone armature
 *     * Left Wing (左风): Warm copper-orange / silver-white / jade-cyan upper coverts -> cyan -> deep teal -> midnight navy-black tips
 *     * Right Wing (右雷): Blazing Imperial-Gold / amber thunder upper coverts -> bright cyan -> deep blue -> midnight navy-black tips
 * - Locked pixel-perfectly to PlayerEntityModel.body with heroic V-upstrokes & deep power downstrokes!
 */
public class WindThunderWingsFeatureRenderer extends FeatureRenderer<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> {

    private static final Identifier VOXEL_TEX = Identifier.of(ThunderbladeMod.MOD_ID, "textures/entity/fanren_voxel_wings.png");
    private static final Identifier VOXEL_GLOW = Identifier.of(ThunderbladeMod.MOD_ID, "textures/entity/fanren_voxel_wings_glow.png");

    // Crisp 64x64 pixel-art UV tile coordinates (u0, v0, u1, v1)
    private static final float[] UV_BONE        = { 0f/64f,  0f/64f, 16f/64f, 16f/64f };
    private static final float[] UV_LEFT_WIND   = {16f/64f,  0f/64f, 32f/64f, 16f/64f };
    private static final float[] UV_RIGHT_THUND = {32f/64f,  0f/64f, 48f/64f, 16f/64f };
    private static final float[] UV_MID_CYAN    = {48f/64f,  0f/64f, 64f/64f, 16f/64f };
    private static final float[] UV_PRIM_LEFT   = { 0f/64f, 16f/64f, 32f/64f, 32f/64f };
    private static final float[] UV_PRIM_RIGHT  = {32f/64f, 16f/64f, 64f/64f, 32f/64f };
    private static final float[] UV_BACK_CORE   = { 0f/64f, 32f/64f, 16f/64f, 48f/64f };

    public WindThunderWingsFeatureRenderer(FeatureRendererContext<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> context) {
        super(context);
    }

    @Override
    public void render(MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light,
                       AbstractClientPlayerEntity player, float limbAngle, float limbDistance,
                       float tickDelta, float animationProgress, float headYaw, float headPitch) {

        if (!player.getEquippedStack(EquipmentSlot.CHEST).isOf(ThunderbladeMod.WIND_THUNDER_WINGS)) {
            return;
        }
        if (player.isInvisible()) {
            return;
        }

        boolean fallFlying = player.isFallFlying();
        float speed = (float) player.getVelocity().length();
        boolean mach = fallFlying && (speed > 2.2f || player.isSprinting());
        float pitchRatio = fallFlying ? MathHelper.clamp((float) (-player.getRotationVec(tickDelta).y), -0.6f, 0.9f) : 0.0f;
        float time = animationProgress;

        float shoulderFlapDeg;
        float shoulderSweepDeg;
        float shoulderTwistDeg;
        float elbowFoldDeg;
        float elbowFlapDeg;
        float wristFoldDeg;
        float wristWhipDeg;

        if (!fallFlying) {
            // Heroic unfolded Xianxia stance (just like 林凡Gg's idle showcase!)
            float phase = time * 0.10f;
            float breathe = (float) Math.sin(phase);
            float walkSwing = MathHelper.clamp(limbDistance, 0.0f, 1.0f) * 5.0f;
            shoulderFlapDeg = -14.0f + breathe * 4.5f;
            shoulderSweepDeg = 24.0f + walkSwing + breathe * 2.5f;
            shoulderTwistDeg = 5.0f;
            elbowFoldDeg = 12.0f + breathe * 2.0f;
            elbowFlapDeg = 10.0f + (float) Math.sin(phase - 0.6f) * 3.5f;
            wristFoldDeg = 10.0f;
            wristWhipDeg = 8.0f + (float) Math.sin(phase - 1.1f) * 4.0f;
        } else if (mach) {
            // Mach 5 Supersonic Flight: heroic swept-back hawk silhouette with energetic high-speed power flutter!
            float phase = time * 0.52f;
            float diveTuck = Math.max(0.0f, pitchRatio) * 16.0f;
            shoulderFlapDeg = -10.0f + (float) Math.sin(phase) * 20.0f;
            shoulderSweepDeg = 28.0f + diveTuck + (float) Math.cos(phase) * 6.0f;
            shoulderTwistDeg = (float) Math.cos(phase) * 10.0f;
            elbowFoldDeg = 12.0f + diveTuck * 0.4f;
            elbowFlapDeg = 6.0f + (float) Math.sin(phase - 0.65f) * 16.0f;
            wristFoldDeg = 10.0f;
            wristWhipDeg = 4.0f + (float) Math.sin(phase - 1.2f) * 20.0f;
        } else {
            // True Soaring Flight: majestic V-shaped high upstrokes & deep power downstrokes!
            float climbEffort = MathHelper.clamp(0.65f - pitchRatio * 0.55f, 0.35f, 1.0f);
            float diveTuck = Math.max(0.0f, pitchRatio) * 18.0f;
            float phase = time * (0.34f + climbEffort * 0.10f);
            float amp = 24.0f + climbEffort * 14.0f; // Wide dramatic V-upstroke -> deep downstroke!

            shoulderFlapDeg = -12.0f + (float) Math.sin(phase) * amp;
            shoulderSweepDeg = 14.0f + diveTuck + (float) Math.cos(phase) * 10.0f;
            shoulderTwistDeg = (float) Math.cos(phase) * 13.0f;
            elbowFoldDeg = 8.0f + diveTuck * 0.35f + (float) Math.cos(phase - 0.5f) * 5.0f;
            elbowFlapDeg = 8.0f + (float) Math.sin(phase - 0.72f) * (amp * 0.62f);
            wristFoldDeg = 6.0f + diveTuck * 0.25f;
            wristWhipDeg = 6.0f + (float) Math.sin(phase - 1.30f) * (amp * 0.75f);
        }

        // Pass 1: Solid shaded Minecraft pixel-art 3D Voxel Wings!
        VertexConsumer baseVc = vertexConsumers.getBuffer(RenderLayer.getEntityCutoutNoCull(VOXEL_TEX));
        renderVoxelWingPair(matrices, baseVc, light,
                shoulderFlapDeg, shoulderSweepDeg, shoulderTwistDeg,
                elbowFoldDeg, elbowFlapDeg, wristFoldDeg, wristWhipDeg,
                fallFlying, mach);

        // Pass 2: Selective Emissive Glow (Right-Thunder golden glow + Cyan wind core shimmer!)
        VertexConsumer glowVc = vertexConsumers.getBuffer(RenderLayer.getEyes(VOXEL_GLOW));
        renderVoxelWingPair(matrices, glowVc, LightmapTextureManager.MAX_LIGHT_COORDINATE,
                shoulderFlapDeg, shoulderSweepDeg, shoulderTwistDeg,
                elbowFoldDeg, elbowFlapDeg, wristFoldDeg, wristWhipDeg,
                fallFlying, mach);
    }

    private void renderVoxelWingPair(MatrixStack matrices, VertexConsumer vc, int light,
                                     float shoulderFlapDeg, float shoulderSweepDeg, float shoulderTwistDeg,
                                     float elbowFoldDeg, float elbowFlapDeg, float wristFoldDeg, float wristWhipDeg,
                                     boolean fallFlying, boolean mach) {
        matrices.push();

        // Pixel-perfect attachment onto Steve's upper torso spine!
        this.getContextModel().body.rotate(matrices);
        matrices.translate(0.0f, 0.14f, 0.16f);

        // Heroic ~4.2-block wingspan (~2.0 per wing, matches 林凡Gg's scale without cluttering camera!)
        float scale = mach ? 1.10f : (fallFlying ? 1.05f : 0.96f);
        matrices.scale(scale, scale, scale);

        // Central Golden-Bronze & Cyan Spirit Core Dorsal Harness on Steve's upper back
        drawVoxelBox(matrices, vc, light, -0.10f, -0.06f, -0.02f, 0.10f, 0.14f, 0.07f, UV_BACK_CORE);
        drawVoxelBox(matrices, vc, light, -0.14f, -0.04f, -0.01f, 0.14f, 0.04f, 0.05f, UV_BONE);

        // LEFT WING (side = +1 in PlayerEntityModel = Steve's LEFT = 左风!)
        renderOneVoxelWing(matrices, vc, light, 1,
                UV_LEFT_WIND, UV_PRIM_LEFT,
                shoulderFlapDeg, shoulderSweepDeg, shoulderTwistDeg,
                elbowFoldDeg, elbowFlapDeg, wristFoldDeg, wristWhipDeg);

        // RIGHT WING (side = -1 in PlayerEntityModel = Steve's RIGHT = 右雷!)
        renderOneVoxelWing(matrices, vc, light, -1,
                UV_RIGHT_THUND, UV_PRIM_RIGHT,
                shoulderFlapDeg, shoulderSweepDeg, shoulderTwistDeg,
                elbowFoldDeg, elbowFlapDeg, wristFoldDeg, wristWhipDeg);

        matrices.pop();
    }

    /**
     * Builds ONE 30-cuboid solid 3D Voxel Wing (Shoulder -> Forearm -> Wrist Primary Fan)
     * with authentic stepped Blockbench cuboid feathers and 3D multi-tier overlapping depth!
     */
    private void renderOneVoxelWing(MatrixStack matrices, VertexConsumer vc, int light, int side,
                                    float[] upperCovertUv, float[] primaryUv,
                                    float shoulderFlapDeg, float shoulderSweepDeg, float shoulderTwistDeg,
                                    float elbowFoldDeg, float elbowFlapDeg, float wristFoldDeg, float wristWhipDeg) {
        matrices.push();
        matrices.translate(side * 0.11f, 0.02f, 0.02f);

        // === JOINT 1: SHOULDER (Inner Wing — Arching upward-outward) ===
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-side * shoulderSweepDeg));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * shoulderFlapDeg));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(shoulderTwistDeg));

        // 1A. Sculpted Golden Shoulder Joint Armor & Upper-Arm Voxel Bone
        drawVoxelBox(matrices, vc, light,
                side > 0 ? -0.02f : -0.16f, -0.09f, -0.05f,
                side > 0 ?  0.16f :  0.02f,  0.08f,  0.07f, UV_BONE);
        drawVoxelFeatherBlade(matrices, vc, light, side, 0.06f, -0.02f, 0.0f, 0.62f, 0.11f, 0.10f, -18.0f, UV_BONE);

        // 1B. Tier 1: 4 Stepped Upper Coverts (左风: Orange/White/Cyan | 右雷: Blazing Imperial Gold!)
        for (int i = 0; i < 4; i++) {
            float t = i / 3.0f;
            float ox = 0.08f + t * 0.46f;
            float oy = -0.01f - t * 0.16f;
            drawVoxelFeatherBlade(matrices, vc, light, side, ox, oy, 0.012f,
                    0.34f + t * 0.10f, 0.14f, 0.048f, 66.0f - t * 10.0f, upperCovertUv);
        }
        // 1C. Tier 2: 4 Stepped Mid Coverts (Bright Turquoise/Cyan!)
        for (int i = 0; i < 4; i++) {
            float t = i / 3.0f;
            float ox = 0.06f + t * 0.48f;
            float oy = 0.03f - t * 0.14f;
            drawVoxelFeatherBlade(matrices, vc, light, side, ox, oy, 0.046f,
                    0.48f + t * 0.14f, 0.145f, 0.042f, 70.0f - t * 10.0f, UV_MID_CYAN);
        }
        // 1D. Tier 3: 4 Inner Secondary Flight Feathers (Cyan -> Deep Teal -> Midnight Navy-Black Tips!)
        for (int i = 0; i < 4; i++) {
            float t = i / 3.0f;
            float ox = 0.04f + t * 0.50f;
            float oy = 0.05f - t * 0.12f;
            drawVoxelFeatherBlade(matrices, vc, light, side, ox, oy, 0.076f,
                    0.66f + t * 0.22f, 0.15f, 0.036f, 74.0f - t * 10.0f, primaryUv);
        }

        // === JOINT 2: ELBOW / FOREARM (Mid Wing — Hinged at top of Shoulder Bone!) ===
        matrices.translate(side * 0.58f, -0.19f, 0.015f);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-side * elbowFoldDeg));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * elbowFlapDeg));

        // 2A. Golden Elbow Crest & Forearm Bone Strut
        drawVoxelBox(matrices, vc, light,
                side > 0 ? -0.04f : -0.10f, -0.08f, -0.05f,
                side > 0 ?  0.10f :  0.04f,  0.06f,  0.06f, UV_BONE);
        drawVoxelFeatherBlade(matrices, vc, light, side, 0.02f, -0.01f, 0.0f, 0.64f, 0.095f, 0.088f, -6.0f, UV_BONE);

        // 2B. Tier 1: 4 Forearm Upper Coverts
        for (int i = 0; i < 4; i++) {
            float t = i / 3.0f;
            float ox = 0.06f + t * 0.48f;
            float oy = -0.01f - t * 0.05f;
            drawVoxelFeatherBlade(matrices, vc, light, side, ox, oy, 0.010f,
                    0.42f + t * 0.06f, 0.145f, 0.045f, 58.0f - t * 12.0f, upperCovertUv);
        }
        // 2C. Tier 2: 4 Forearm Mid Coverts
        for (int i = 0; i < 4; i++) {
            float t = i / 3.0f;
            float ox = 0.05f + t * 0.50f;
            float oy = 0.02f - t * 0.04f;
            drawVoxelFeatherBlade(matrices, vc, light, side, ox, oy, 0.042f,
                    0.62f + t * 0.12f, 0.15f, 0.040f, 62.0f - t * 12.0f, UV_MID_CYAN);
        }
        // 2D. Tier 3: 5 Long Stepped Secondary Flight Feathers!
        for (int i = 0; i < 5; i++) {
            float t = i / 4.0f;
            float ox = 0.04f + t * 0.52f;
            float oy = 0.04f - t * 0.03f;
            drawVoxelFeatherBlade(matrices, vc, light, side, ox, oy, 0.072f + i * 0.004f,
                    0.88f + t * 0.24f, 0.155f, 0.034f, 64.0f - t * 16.0f, primaryUv);
        }

        // === JOINT 3: WRIST / OUTER PRIMARY FLIGHT FEATHER FAN! ===
        matrices.translate(side * 0.62f, -0.06f, 0.015f);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-side * wristFoldDeg));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * wristWhipDeg));

        // 3A. Tapered Golden Wrist Bone Spur & Talon Crest
        drawVoxelFeatherBlade(matrices, vc, light, side, -0.02f, -0.01f, 0.0f, 0.48f, 0.075f, 0.072f, 4.0f, UV_BONE);

        // 3B. 3 Outer Wrist Covert Voxel Blades
        for (int i = 0; i < 3; i++) {
            float t = i / 2.0f;
            drawVoxelFeatherBlade(matrices, vc, light, side, 0.04f + t * 0.26f, 0.01f + t * 0.03f, 0.012f,
                    0.46f - t * 0.06f, 0.135f, 0.040f, 38.0f - t * 14.0f, upperCovertUv);
        }

        // 3C. 7 ICONIC LONG STEPPED 3D VOXEL PRIMARY FLIGHT FEATHER BLADES fanning in a razor eagle arc!
        float[] primLens   = { 1.18f, 1.36f, 1.44f, 1.40f, 1.28f, 1.14f, 0.98f };
        float[] primAngles = { -10.0f,  2.0f, 13.0f, 24.0f, 35.0f, 46.0f, 56.0f };
        float[] primOx     = {  0.24f, 0.20f, 0.16f, 0.12f, 0.08f, 0.04f, 0.00f };
        float[] primOy     = { -0.02f, 0.00f, 0.02f, 0.04f, 0.06f, 0.08f, 0.10f };

        for (int i = 0; i < primLens.length; i++) {
            // Subtle stepped Z layering so every single voxel primary blade has crisp 3D depth separation!
            float oz = 0.024f + i * 0.010f;
            drawVoxelFeatherBlade(matrices, vc, light, side,
                    primOx[i], primOy[i], oz,
                    primLens[i], 0.155f, 0.034f,
                    primAngles[i], primaryUv);
        }

        matrices.pop();
    }

    /**
     * Draws one solid 3D Minecraft Voxel Feather Blade cuboid starting at (side*ox, oy, oz) and extending
     * along local +X (for side=+1) or -X (for side=-1) rotated by zAngleDeg.
     * UV maps u0 cleanly at the root and u1 cleanly at the outer razor tip on BOTH Left and Right wings!
     */
    private void drawVoxelFeatherBlade(MatrixStack matrices, VertexConsumer vc, int light, int side,
                                       float ox, float oy, float oz,
                                       float length, float width, float thickness,
                                       float zAngleDeg, float[] uv) {
        matrices.push();
        matrices.translate(side * ox, oy, oz);
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * zAngleDeg));

        float halfW = width * 0.5f;
        float halfT = thickness * 0.5f;
        float xStart = 0.0f;
        float xEnd = side * length;

        drawOrientedVoxelBox(matrices, vc, light, xStart, xEnd, -halfW, halfW, -halfT, halfT, uv);
        matrices.pop();
    }

    /**
     * Draws a solid 6-face voxel cuboid where xRoot maps to u0 and xTip maps to u1 regardless of side sign!
     */
    private void drawOrientedVoxelBox(MatrixStack matrices, VertexConsumer vc, int light,
                                      float xRoot, float xTip,
                                      float y0, float y1, float z0, float z1,
                                      float[] uv) {
        MatrixStack.Entry entry = matrices.peek();
        float u0 = uv[0], v0 = uv[1], u1 = uv[2], v1 = uv[3];
        float uTip = u1 - (u1 - u0) * 0.12f;

        // Back face (+Z)
        emitQuad(vc, entry, light, xRoot, y0, z1, u0, v0, xTip, y0, z1, u1, v0, xTip, y1, z1, u1, v1, xRoot, y1, z1, u0, v1, 0, 0, 1);
        // Front face (-Z)
        emitQuad(vc, entry, light, xTip, y0, z0, u1, v0, xRoot, y0, z0, u0, v0, xRoot, y1, z0, u0, v1, xTip, y1, z0, u1, v1, 0, 0, -1);
        // Top edge (-Y)
        emitQuad(vc, entry, light, xRoot, y0, z0, u0, v0, xTip, y0, z0, u1, v0, xTip, y0, z1, u1, v0 + 0.02f, xRoot, y0, z1, u0, v0 + 0.02f, 0, -1, 0);
        // Bottom edge (+Y)
        emitQuad(vc, entry, light, xRoot, y1, z1, u0, v1 - 0.02f, xTip, y1, z1, u1, v1 - 0.02f, xTip, y1, z0, u1, v1, xRoot, y1, z0, u0, v1, 0, 1, 0);
        // Tip cap (at xTip)
        float nxTip = xTip >= xRoot ? 1.0f : -1.0f;
        emitQuad(vc, entry, light, xTip, y0, z1, uTip, v0, xTip, y0, z0, u1, v0, xTip, y1, z0, u1, v1, xTip, y1, z1, uTip, v1, nxTip, 0, 0);
        // Root cap (at xRoot)
        emitQuad(vc, entry, light, xRoot, y0, z0, u0, v0, xRoot, y0, z1, u0 + 0.03f, v0, xRoot, y1, z1, u0 + 0.03f, v1, xRoot, y1, z0, u0, v1, -nxTip, 0, 0);
    }

    private void drawVoxelBox(MatrixStack matrices, VertexConsumer vc, int light,
                              float x0, float y0, float z0, float x1, float y1, float z1,
                              float[] uv) {
        drawOrientedVoxelBox(matrices, vc, light, x0, x1, y0, y1, z0, z1, uv);
    }

    private void emitQuad(VertexConsumer vc, MatrixStack.Entry entry, int light,
                          float x0, float y0, float z0, float u0, float v0,
                          float x1, float y1, float z1, float u1, float v1,
                          float x2, float y2, float z2, float u2, float v2,
                          float x3, float y3, float z3, float u3, float v3,
                          float nx, float ny, float nz) {
        vc.vertex(entry, x0, y0, z0).color(255, 255, 255, 255).texture(u0, v0).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
        vc.vertex(entry, x1, y1, z1).color(255, 255, 255, 255).texture(u1, v1).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
        vc.vertex(entry, x2, y2, z2).color(255, 255, 255, 255).texture(u2, v2).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
        vc.vertex(entry, x3, y3, z3).color(255, 255, 255, 255).texture(u3, v3).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
    }
}
