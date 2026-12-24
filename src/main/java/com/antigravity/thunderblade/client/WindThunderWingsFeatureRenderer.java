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
 * v10.0 True Asymmetrical "左风右雷" 3D Voxel Wind-Thunder Wings with FIXED Dual-Side Emissive Glow!
 * - Fixed winding order (xMin/xMax normalized) + RenderLayer.getEntityTranslucentEmissive so BOTH wings glow equally vividly!
 * - LEFT WING (左风): Silver-Jade bone + Snow-White / Emerald-Jade / Turquoise wind-scythe voxel blades!
 * - RIGHT WING (右雷): Imperial-Gold bone + Blazing Gold / Electric-Violet / Deep-Indigo thunder-peng voxel blades!
 */
public class WindThunderWingsFeatureRenderer extends FeatureRenderer<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> {

    private static final Identifier VOXEL_TEX = Identifier.of(ThunderbladeMod.MOD_ID, "textures/entity/fanren_voxel_wings.png");
    private static final Identifier VOXEL_GLOW = Identifier.of(ThunderbladeMod.MOD_ID, "textures/entity/fanren_voxel_wings_glow.png");

    // 64x64 high-contrast asymmetrical UV tiles (u0, v0, u1, v1)
    private static final float[] UV_BONE_WIND    = { 0f/64f,  0f/64f, 16f/64f, 16f/64f };
    private static final float[] UV_BONE_THUND   = {16f/64f,  0f/64f, 32f/64f, 16f/64f };
    private static final float[] UV_COVERT_WIND  = {32f/64f,  0f/64f, 48f/64f, 16f/64f };
    private static final float[] UV_COVERT_THUND = {48f/64f,  0f/64f, 64f/64f, 16f/64f };
    private static final float[] UV_PRIM_WIND    = { 0f/64f, 16f/64f, 32f/64f, 32f/64f };
    private static final float[] UV_PRIM_THUND   = {32f/64f, 16f/64f, 64f/64f, 32f/64f };
    private static final float[] UV_BACK_CORE    = { 0f/64f, 32f/64f, 16f/64f, 48f/64f };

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
            float climbEffort = MathHelper.clamp(0.65f - pitchRatio * 0.55f, 0.35f, 1.0f);
            float diveTuck = Math.max(0.0f, pitchRatio) * 18.0f;
            float phase = time * (0.34f + climbEffort * 0.10f);
            float amp = 24.0f + climbEffort * 14.0f;

            shoulderFlapDeg = -12.0f + (float) Math.sin(phase) * amp;
            shoulderSweepDeg = 14.0f + diveTuck + (float) Math.cos(phase) * 10.0f;
            shoulderTwistDeg = (float) Math.cos(phase) * 13.0f;
            elbowFoldDeg = 8.0f + diveTuck * 0.35f + (float) Math.cos(phase - 0.5f) * 5.0f;
            elbowFlapDeg = 8.0f + (float) Math.sin(phase - 0.72f) * (amp * 0.62f);
            wristFoldDeg = 6.0f + diveTuck * 0.25f;
            wristWhipDeg = 6.0f + (float) Math.sin(phase - 1.30f) * (amp * 0.75f);
        }

        // Pass 1: Solid shaded Minecraft 3D Voxel Wings (BOTH Left Wind & Right Thunder!)
        VertexConsumer baseVc = vertexConsumers.getBuffer(RenderLayer.getEntityCutoutNoCull(VOXEL_TEX));
        renderVoxelWingPair(matrices, baseVc, light,
                shoulderFlapDeg, shoulderSweepDeg, shoulderTwistDeg,
                elbowFoldDeg, elbowFlapDeg, wristFoldDeg, wristWhipDeg,
                fallFlying, mach);

        // Pass 2: Dual-Side Emissive Glow (getEntityTranslucentEmissive is NoCull + works on BOTH wings!)
        VertexConsumer glowVc = vertexConsumers.getBuffer(RenderLayer.getEntityTranslucentEmissive(VOXEL_GLOW));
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

        this.getContextModel().body.rotate(matrices);
        matrices.translate(0.0f, 0.14f, 0.16f);

        float scale = mach ? 1.10f : (fallFlying ? 1.05f : 0.96f);
        matrices.scale(scale, scale, scale);

        // Yin-Yang Split Emerald-Left / Gold-Right Spirit Core Clasp on Steve's back!
        drawNormalizedBox(matrices, vc, light, -0.10f, -0.06f, -0.02f, 0.10f, 0.14f, 0.07f, UV_BACK_CORE, false);

        // LEFT WING (side = +1 = Steve's LEFT = 左风 · 翠玉碧青裂风翼!)
        renderOneVoxelWing(matrices, vc, light, 1,
                UV_BONE_WIND, UV_COVERT_WIND, UV_PRIM_WIND, false,
                shoulderFlapDeg, shoulderSweepDeg, shoulderTwistDeg,
                elbowFoldDeg, elbowFlapDeg, wristFoldDeg, wristWhipDeg);

        // RIGHT WING (side = -1 = Steve's RIGHT = 右雷 · 炽金紫电雷鹏翼!)
        renderOneVoxelWing(matrices, vc, light, -1,
                UV_BONE_THUND, UV_COVERT_THUND, UV_PRIM_THUND, true,
                shoulderFlapDeg, shoulderSweepDeg, shoulderTwistDeg,
                elbowFoldDeg, elbowFlapDeg, wristFoldDeg, wristWhipDeg);

        matrices.pop();
    }

    private void renderOneVoxelWing(MatrixStack matrices, VertexConsumer vc, int light, int side,
                                    float[] boneUv, float[] covertUv, float[] primaryUv, boolean thunderStyle,
                                    float shoulderFlapDeg, float shoulderSweepDeg, float shoulderTwistDeg,
                                    float elbowFoldDeg, float elbowFlapDeg, float wristFoldDeg, float wristWhipDeg) {
        matrices.push();
        matrices.translate(side * 0.11f, 0.02f, 0.02f);

        // === JOINT 1: SHOULDER ===
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-side * shoulderSweepDeg));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * shoulderFlapDeg));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(shoulderTwistDeg));

        drawNormalizedBox(matrices, vc, light,
                side > 0 ? -0.02f : -0.16f, -0.09f, -0.05f,
                side > 0 ?  0.16f :  0.02f,  0.08f,  0.07f, boneUv, side < 0);
        drawVoxelFeatherBlade(matrices, vc, light, side, 0.06f, -0.02f, 0.0f, 0.62f, 0.11f, 0.10f, -18.0f, boneUv);

        // Tier 1: Upper Coverts
        for (int i = 0; i < 4; i++) {
            float t = i / 3.0f;
            float ox = 0.08f + t * 0.46f;
            float oy = -0.01f - t * 0.16f;
            drawVoxelFeatherBlade(matrices, vc, light, side, ox, oy, 0.012f,
                    0.36f + t * 0.10f, 0.145f, 0.048f, 66.0f - t * 10.0f, covertUv);
        }
        // Tier 2: Mid Coverts
        for (int i = 0; i < 4; i++) {
            float t = i / 3.0f;
            float ox = 0.06f + t * 0.48f;
            float oy = 0.03f - t * 0.14f;
            drawVoxelFeatherBlade(matrices, vc, light, side, ox, oy, 0.046f,
                    0.50f + t * 0.14f, 0.15f, 0.042f, 70.0f - t * 10.0f, covertUv);
        }
        // Tier 3: Inner Secondary Flight Feathers
        for (int i = 0; i < 4; i++) {
            float t = i / 3.0f;
            float ox = 0.04f + t * 0.50f;
            float oy = 0.05f - t * 0.12f;
            drawVoxelFeatherBlade(matrices, vc, light, side, ox, oy, 0.076f,
                    0.68f + t * 0.22f, 0.155f, 0.036f, 74.0f - t * 10.0f, primaryUv);
        }

        // === JOINT 2: ELBOW / FOREARM ===
        matrices.translate(side * 0.58f, -0.19f, 0.015f);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-side * elbowFoldDeg));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * elbowFlapDeg));

        drawNormalizedBox(matrices, vc, light,
                side > 0 ? -0.04f : -0.10f, -0.08f, -0.05f,
                side > 0 ?  0.10f :  0.04f,  0.06f,  0.06f, boneUv, side < 0);
        drawVoxelFeatherBlade(matrices, vc, light, side, 0.02f, -0.01f, 0.0f, 0.64f, 0.095f, 0.088f, -6.0f, boneUv);

        for (int i = 0; i < 4; i++) {
            float t = i / 3.0f;
            drawVoxelFeatherBlade(matrices, vc, light, side, 0.06f + t * 0.48f, -0.01f - t * 0.05f, 0.010f,
                    0.44f + t * 0.06f, 0.145f, 0.045f, 58.0f - t * 12.0f, covertUv);
        }
        for (int i = 0; i < 4; i++) {
            float t = i / 3.0f;
            drawVoxelFeatherBlade(matrices, vc, light, side, 0.05f + t * 0.50f, 0.02f - t * 0.04f, 0.042f,
                    0.64f + t * 0.12f, 0.15f, 0.040f, 62.0f - t * 12.0f, covertUv);
        }
        for (int i = 0; i < 5; i++) {
            float t = i / 4.0f;
            drawVoxelFeatherBlade(matrices, vc, light, side, 0.04f + t * 0.52f, 0.04f - t * 0.03f, 0.072f + i * 0.004f,
                    0.90f + t * 0.24f, 0.155f, 0.034f, 64.0f - t * 16.0f, primaryUv);
        }

        // === JOINT 3: WRIST / PRIMARY FAN ===
        matrices.translate(side * 0.62f, -0.06f, 0.015f);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-side * wristFoldDeg));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * wristWhipDeg));

        drawVoxelFeatherBlade(matrices, vc, light, side, -0.02f, -0.01f, 0.0f, 0.48f, 0.075f, 0.072f, 4.0f, boneUv);

        for (int i = 0; i < 3; i++) {
            float t = i / 2.0f;
            drawVoxelFeatherBlade(matrices, vc, light, side, 0.04f + t * 0.26f, 0.01f + t * 0.03f, 0.012f,
                    0.46f - t * 0.06f, 0.135f, 0.040f, 38.0f - t * 14.0f, covertUv);
        }

        // Subtle silhouette flair: Left Wind sweeps gracefully like wind-scythes; Right Thunder flares sharp like lightning pinions!
        float[] primLens   = thunderStyle
                ? new float[]{ 1.24f, 1.44f, 1.50f, 1.42f, 1.32f, 1.16f, 1.00f }
                : new float[]{ 1.20f, 1.38f, 1.46f, 1.42f, 1.30f, 1.16f, 1.00f };
        float[] primAngles = thunderStyle
                ? new float[]{ -14.0f, -1.0f, 12.0f, 25.0f, 37.0f, 48.0f, 58.0f }
                : new float[]{  -8.0f,  4.0f, 15.0f, 26.0f, 36.0f, 46.0f, 55.0f };
        float[] primOx     = {  0.24f, 0.20f, 0.16f, 0.12f, 0.08f, 0.04f, 0.00f };
        float[] primOy     = { -0.02f, 0.00f, 0.02f, 0.04f, 0.06f, 0.08f, 0.10f };

        for (int i = 0; i < primLens.length; i++) {
            float oz = 0.024f + i * 0.010f;
            drawVoxelFeatherBlade(matrices, vc, light, side,
                    primOx[i], primOy[i], oz,
                    primLens[i], 0.155f, 0.034f,
                    primAngles[i], primaryUv);
        }

        matrices.pop();
    }

    private void drawVoxelFeatherBlade(MatrixStack matrices, VertexConsumer vc, int light, int side,
                                       float ox, float oy, float oz,
                                       float length, float width, float thickness,
                                       float zAngleDeg, float[] uv) {
        matrices.push();
        matrices.translate(side * ox, oy, oz);
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * zAngleDeg));

        float halfW = width * 0.5f;
        float halfT = thickness * 0.5f;
        if (side > 0) {
            drawNormalizedBox(matrices, vc, light, 0.0f, -halfW, -halfT, length, halfW, halfT, uv, false);
        } else {
            drawNormalizedBox(matrices, vc, light, -length, -halfW, -halfT, 0.0f, halfW, halfT, uv, true);
        }
        matrices.pop();
    }

    /**
     * ALWAYS emits strictly outward-facing CCW quads (x0 < x1, y0 < y1, z0 < z1) so backface culling
     * NEVER drops faces on the mirrored Right Wing! When flipU is true, u0 maps to x1 (root) and u1 to x0 (tip).
     */
    private void drawNormalizedBox(MatrixStack matrices, VertexConsumer vc, int light,
                                   float x0, float y0, float z0, float x1, float y1, float z1,
                                   float[] uv, boolean flipU) {
        MatrixStack.Entry entry = matrices.peek();
        float uLeft  = flipU ? uv[2] : uv[0];
        float uRight = flipU ? uv[0] : uv[2];
        float v0 = uv[1], v1 = uv[3];
        float uEdge = flipU ? (uv[0] + (uv[2] - uv[0]) * 0.12f) : (uv[2] - (uv[2] - uv[0]) * 0.12f);

        // +Z (Back face, outward normal +Z)
        emitQuad(vc, entry, light, x0, y0, z1, uLeft, v0, x1, y0, z1, uRight, v0, x1, y1, z1, uRight, v1, x0, y1, z1, uLeft, v1, 0, 0, 1);
        // -Z (Front face, outward normal -Z)
        emitQuad(vc, entry, light, x1, y0, z0, uRight, v0, x0, y0, z0, uLeft, v0, x0, y1, z0, uLeft, v1, x1, y1, z0, uRight, v1, 0, 0, -1);
        // -Y (Top face, outward normal -Y)
        emitQuad(vc, entry, light, x0, y0, z0, uLeft, v0, x1, y0, z0, uRight, v0, x1, y0, z1, uRight, v0 + 0.02f, x0, y0, z1, uLeft, v0 + 0.02f, 0, -1, 0);
        // +Y (Bottom face, outward normal +Y)
        emitQuad(vc, entry, light, x0, y1, z1, uLeft, v1 - 0.02f, x1, y1, z1, uRight, v1 - 0.02f, x1, y1, z0, uRight, v1, x0, y1, z0, uLeft, v1, 0, 1, 0);
        // +X (Outward normal +X)
        emitQuad(vc, entry, light, x1, y0, z1, uEdge, v0, x1, y0, z0, uRight, v0, x1, y1, z0, uRight, v1, x1, y1, z1, uEdge, v1, 1, 0, 0);
        // -X (Outward normal -X)
        emitQuad(vc, entry, light, x0, y0, z0, uLeft, v0, x0, y0, z1, uEdge, v0, x0, y1, z1, uEdge, v1, x0, y1, z0, uLeft, v1, -1, 0, 0);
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
