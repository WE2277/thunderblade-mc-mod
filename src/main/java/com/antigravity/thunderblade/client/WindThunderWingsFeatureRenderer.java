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
 * Canonical 《凡人修仙传》 Han Li Wind-Thunder Wings (风雷翅) Native 3D Entity FeatureRenderer!
 * - Attached directly to PlayerEntityModel.body (pixel-perfect spine lock in idle, crouch, run, and horizontal Elytra flight!)
 * - Sculpted 3-joint articulated Great Roc / Thunder Peng skeleton (Shoulder -> Elbow -> Wrist)
 * - Authentic multi-phase avian wingbeats with realistic aerodynamic pitch twist & falcon dive tuck
 * - Dual-pass rendering: shaded snowy-white/azure/gold feathered body + selective glowing golden lightning runes & tips!
 */
public class WindThunderWingsFeatureRenderer extends FeatureRenderer<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> {

    private static final Identifier BASE_TEXTURE = Identifier.of(ThunderbladeMod.MOD_ID, "textures/entity/fanren_wind_thunder_wings.png");
    private static final Identifier GLOW_TEXTURE = Identifier.of(ThunderbladeMod.MOD_ID, "textures/entity/fanren_wind_thunder_wings_glow.png");

    // Region A (Full 3-tier sculpted wing sheet): y 0..176 of 256 -> v 0.0..0.6875
    private static final float WING_V0 = 0.0f;
    private static final float WING_V1 = 176.0f / 256.0f;

    // Region B (Individual sculpted 3D primary feather blade): x 0..128, y 184..255
    private static final float FEATHER_U0 = 0.0f;
    private static final float FEATHER_U1 = 128.0f / 256.0f;
    private static final float FEATHER_V0 = 184.0f / 256.0f;
    private static final float FEATHER_V1 = 255.0f / 256.0f;

    // Region C (Imperial-Gold carved wing-bone armor): x 136..255, y 184..255
    private static final float ARMOR_U0 = 136.0f / 256.0f;
    private static final float ARMOR_U1 = 255.0f / 256.0f;
    private static final float ARMOR_V0 = 184.0f / 256.0f;
    private static final float ARMOR_V1 = 255.0f / 256.0f;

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
        boolean mach = fallFlying && (speed > 1.75f || player.isSprinting());
        float pitchRatio = fallFlying ? MathHelper.clamp((float) (-player.getRotationVec(tickDelta).y), -0.6f, 0.9f) : 0.0f;

        // Smooth continuous time in ticks
        float time = animationProgress;

        // Compute realistic 3-joint avian wing kinematics (Shoulder -> Elbow -> Wrist)
        float phase;
        float shoulderFlapDeg;
        float shoulderSweepDeg;
        float shoulderTwistDeg;
        float elbowFoldDeg;
        float elbowFlapDeg;
        float wristWhipDeg;
        float wristFoldDeg;

        if (!fallFlying) {
            // Noble Xianxia cultivator idle stance (gracefully folded V-arch behind Han Li's back!)
            phase = time * 0.11f;
            float breathe = (float) Math.sin(phase);
            float walkSwing = MathHelper.clamp(limbDistance, 0.0f, 1.0f) * 6.0f;
            shoulderFlapDeg = -18.0f + breathe * 4.5f;
            shoulderSweepDeg = 34.0f + walkSwing + breathe * 3.0f;
            shoulderTwistDeg = 6.0f;
            elbowFoldDeg = 18.0f + breathe * 2.5f;
            elbowFlapDeg = 8.0f + (float) Math.sin(phase - 0.6f) * 4.0f;
            wristFoldDeg = 12.0f;
            wristWhipDeg = 6.0f + (float) Math.sin(phase - 1.1f) * 4.5f;
        } else if (mach) {
            // Supersonic Wind-Thunder Surge (高速破音障 — powerful rapid raptor beats + swept-back jet posture!)
            phase = time * 0.56f;
            float diveTuck = Math.max(0.0f, pitchRatio) * 18.0f;
            shoulderFlapDeg = -6.0f + (float) Math.sin(phase) * 20.0f;
            shoulderSweepDeg = 34.0f + diveTuck + (float) Math.cos(phase) * 6.0f;
            shoulderTwistDeg = (float) Math.cos(phase) * 10.0f;
            elbowFoldDeg = 14.0f + diveTuck * 0.4f;
            elbowFlapDeg = (float) Math.sin(phase - 0.7f) * 16.0f;
            wristFoldDeg = 10.0f;
            wristWhipDeg = (float) Math.sin(phase - 1.25f) * 22.0f;
        } else {
            // True Soaring Flight (大鹏展翅 — broad, majestic, deeply articulated 3-joint eagle wingbeats!)
            float climbEffort = MathHelper.clamp(0.65f - pitchRatio * 0.55f, 0.30f, 1.0f);
            float diveTuck = Math.max(0.0f, pitchRatio) * 22.0f;
            phase = time * (0.34f + climbEffort * 0.10f);
            float amp = 22.0f + climbEffort * 14.0f; // 26° to 36° full graceful wing strokes!

            shoulderFlapDeg = -8.0f + (float) Math.sin(phase) * amp;
            shoulderSweepDeg = 16.0f + diveTuck + (float) Math.cos(phase) * 10.0f;
            // Aerodynamic pitch twist: flat on downstroke, feathered edge on upstroke!
            shoulderTwistDeg = (float) Math.cos(phase) * 14.0f;
            elbowFoldDeg = 8.0f + diveTuck * 0.45f + (float) Math.cos(phase - 0.5f) * 6.0f;
            elbowFlapDeg = (float) Math.sin(phase - 0.75f) * (amp * 0.65f);
            wristFoldDeg = 6.0f + diveTuck * 0.3f;
            wristWhipDeg = (float) Math.sin(phase - 1.35f) * (amp * 0.80f);
        }

        // Render Pass 1: Solid shaded snowy-white / azure / gilded-gold sculpted Roc wings!
        VertexConsumer baseVc = vertexConsumers.getBuffer(RenderLayer.getEntityCutoutNoCull(BASE_TEXTURE));
        renderPair(matrices, baseVc, light,
                shoulderFlapDeg, shoulderSweepDeg, shoulderTwistDeg,
                elbowFoldDeg, elbowFlapDeg, wristFoldDeg, wristWhipDeg,
                fallFlying, mach);

        // Render Pass 2: Selective Emissive Glow (ONLY golden tips, armor thunder-runes & azure wind edges!)
        VertexConsumer glowVc = vertexConsumers.getBuffer(RenderLayer.getEyes(GLOW_TEXTURE));
        renderPair(matrices, glowVc, LightmapTextureManager.MAX_LIGHT_COORDINATE,
                shoulderFlapDeg, shoulderSweepDeg, shoulderTwistDeg,
                elbowFoldDeg, elbowFlapDeg, wristFoldDeg, wristWhipDeg,
                fallFlying, mach);
    }

    private void renderPair(MatrixStack matrices, VertexConsumer vc, int light,
                            float shoulderFlapDeg, float shoulderSweepDeg, float shoulderTwistDeg,
                            float elbowFoldDeg, float elbowFlapDeg, float wristFoldDeg, float wristWhipDeg,
                            boolean fallFlying, boolean mach) {
        matrices.push();

        // Lock PIXEL-PERFECTLY onto Steve's torso bone (follows crouch, walk, and horizontal Elytra pitch!)
        this.getContextModel().body.rotate(matrices);

        // Position cleanly on upper back shoulder blades (+Z is behind back, +Y is down from neck)
        matrices.translate(0.0f, 0.14f, 0.155f);

        // Sleek proportional scale (~3.1 - 3.4 blocks total wingspan: grand yet never blocks camera!)
        float scale = mach ? 1.08f : (fallFlying ? 1.02f : 0.90f);
        matrices.scale(scale, scale, scale);

        // Small sculpted Golden Spine Medallion uniting both wings on the upper back
        drawGoldBox(matrices, vc, light, -0.07f, -0.04f, -0.01f, 0.07f, 0.12f, 0.05f);

        // Render Left Wing (side = +1) and Right Wing (side = -1) mirror-symmetrically!
        renderArticulatedWing(matrices, vc, light, 1,
                shoulderFlapDeg, shoulderSweepDeg, shoulderTwistDeg,
                elbowFoldDeg, elbowFlapDeg, wristFoldDeg, wristWhipDeg);
        renderArticulatedWing(matrices, vc, light, -1,
                shoulderFlapDeg, shoulderSweepDeg, shoulderTwistDeg,
                elbowFoldDeg, elbowFlapDeg, wristFoldDeg, wristWhipDeg);

        matrices.pop();
    }

    /**
     * Renders one 3-joint articulated Great Roc / Thunder Peng wing (Shoulder -> Forearm -> Primary Fan)
     * with real 3D golden bone armor and stepped 3D outer primary feather blades!
     */
    private void renderArticulatedWing(MatrixStack matrices, VertexConsumer vc, int light, int side,
                                       float shoulderFlapDeg, float shoulderSweepDeg, float shoulderTwistDeg,
                                       float elbowFoldDeg, float elbowFlapDeg, float wristFoldDeg, float wristWhipDeg) {
        matrices.push();

        // Attach at left (+0.11) or right (-0.11) shoulder blade
        matrices.translate(side * 0.10f, 0.02f, 0.01f);

        // === JOINT 1: SHOULDER (Inner Wing / Upper Coverts & Inner Secondaries) ===
        // Positive Y-rotation for left wing (+1) folds it toward +Z (behind back); mirror for right (-1)!
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-side * shoulderSweepDeg));
        // Positive Z-rotation for left wing (+1) lowers it (+Y down); negative lifts it (-Y up)!
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * shoulderFlapDeg));
        // Aerodynamic angle-of-attack twist around X
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(shoulderTwistDeg));

        float seg1Len = 0.56f;
        float wingHeight = 1.06f;

        // 3D Sculpted Golden Shoulder Bone Armor Bar along top leading edge
        drawGoldBox(matrices, vc, light,
                side > 0 ? 0.0f : -seg1Len, -0.14f, -0.025f,
                side > 0 ? seg1Len : 0.0f, -0.05f, 0.035f);

        // Inner Wing Sculpted Textured Panel (u: 0.00 -> 0.34) with subtle convex 3D camber!
        drawWingPanel(matrices, vc, light, side, 0.0f, seg1Len, -0.18f, -0.18f + wingHeight,
                0.00f, 0.34f, WING_V0, WING_V1, 0.0f, 0.03f);

        // === JOINT 2: ELBOW (Mid Wing / Arching Forearm & Secondaries) ===
        matrices.translate(side * (seg1Len - 0.02f), 0.0f, 0.025f);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-side * elbowFoldDeg));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * elbowFlapDeg));

        float seg2Len = 0.54f;

        // 3D Sculpted Golden Forearm Bone Crest
        drawGoldBox(matrices, vc, light,
                side > 0 ? 0.0f : -seg2Len, -0.15f, -0.020f,
                side > 0 ? seg2Len : 0.0f, -0.07f, 0.028f);

        // Mid Wing Sculpted Textured Panel (u: 0.34 -> 0.66)
        drawWingPanel(matrices, vc, light, side, 0.0f, seg2Len, -0.18f, -0.18f + wingHeight,
                0.34f, 0.66f, WING_V0, WING_V1, 0.0f, 0.025f);

        // === JOINT 3: WRIST (Outer Primary Flight Feather Fan + 3D Stepped Feather Blades!) ===
        matrices.translate(side * (seg2Len - 0.02f), 0.0f, 0.020f);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-side * wristFoldDeg));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * wristWhipDeg));

        float seg3Len = 0.56f;

        // Outer Primary Wing Sheet (u: 0.66 -> 1.00)
        drawWingPanel(matrices, vc, light, side, 0.0f, seg3Len, -0.18f, -0.18f + wingHeight,
                0.66f, 1.00f, WING_V0, WING_V1, 0.0f, 0.02f);

        // 3 Layered 3D Stepped Outer Primary Feather-Blades (adds true multi-layered 3D depth from EVERY angle!)
        draw3DLayeredFeather(matrices, vc, light, side, 0.08f, -0.08f, 0.035f, 0.72f, 0.24f, -12.0f, -5.0f);
        draw3DLayeredFeather(matrices, vc, light, side, 0.06f, 0.04f, 0.055f, 0.76f, 0.25f, 10.0f, -8.0f);
        draw3DLayeredFeather(matrices, vc, light, side, 0.04f, 0.16f, 0.075f, 0.68f, 0.24f, 30.0f, -10.0f);

        matrices.pop();
    }

    /**
     * Draws a gently cambered (2-subdivision) wing panel mapped cleanly to our 256x256 canonical wing atlas.
     */
    private void drawWingPanel(MatrixStack matrices, VertexConsumer vc, int light, int side,
                               float x0, float x1, float yTop, float yBot,
                               float u0, float u1, float v0, float v1,
                               float z0, float z1) {
        MatrixStack.Entry entry = matrices.peek();
        float xMid = (x0 + x1) * 0.5f;
        float uMid = (u0 + u1) * 0.5f;
        float zMid = (z0 + z1) * 0.5f + 0.018f; // Gentle convex airfoil camber!

        float sx0 = side * x0;
        float sxM = side * xMid;
        float sx1 = side * x1;

        // First half of curved panel
        emitTexturedQuad(vc, entry, light,
                sx0, yTop, z0, u0, v0,
                sxM, yTop, zMid, uMid, v0,
                sxM, yBot, zMid + 0.02f, uMid, v1,
                sx0, yBot, z0 + 0.02f, u0, v1,
                0.0f, 0.0f, 1.0f);
        // Second half of curved panel
        emitTexturedQuad(vc, entry, light,
                sxM, yTop, zMid, uMid, v0,
                sx1, yTop, z1, u1, v0,
                sx1, yBot, z1 + 0.02f, u1, v1,
                sxM, yBot, zMid + 0.02f, uMid, v1,
                0.0f, 0.0f, 1.0f);
    }

    /**
     * Draws an individual sculpted 3D stepped Primary Feather Blade off the outer wrist for true 3D layered plumage!
     */
    private void draw3DLayeredFeather(MatrixStack matrices, VertexConsumer vc, int light, int side,
                                      float ox, float oy, float oz, float length, float width,
                                      float zAngleDeg, float yAngleDeg) {
        matrices.push();
        matrices.translate(side * ox, oy, oz);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-side * yAngleDeg));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * zAngleDeg));

        MatrixStack.Entry entry = matrices.peek();
        float halfW = width * 0.5f;
        float xEnd = side * length;

        emitTexturedQuad(vc, entry, light,
                0.0f, -halfW, 0.0f, FEATHER_U0, FEATHER_V0,
                xEnd, -halfW, 0.02f, FEATHER_U1, FEATHER_V0,
                xEnd, halfW, 0.02f, FEATHER_U1, FEATHER_V1,
                0.0f, halfW, 0.0f, FEATHER_U0, FEATHER_V1,
                0.0f, 0.0f, 1.0f);

        matrices.pop();
    }

    /**
     * Draws a solid 3D Imperial-Gold Wing Bone Armor cuboid (all 6 faces shaded properly!).
     */
    private void drawGoldBox(MatrixStack matrices, VertexConsumer vc, int light,
                             float x0, float y0, float z0, float x1, float y1, float z1) {
        MatrixStack.Entry entry = matrices.peek();
        // Back (+Z)
        emitTexturedQuad(vc, entry, light, x0, y0, z1, ARMOR_U0, ARMOR_V0, x1, y0, z1, ARMOR_U1, ARMOR_V0, x1, y1, z1, ARMOR_U1, ARMOR_V1, x0, y1, z1, ARMOR_U0, ARMOR_V1, 0, 0, 1);
        // Front (-Z)
        emitTexturedQuad(vc, entry, light, x1, y0, z0, ARMOR_U0, ARMOR_V0, x0, y0, z0, ARMOR_U1, ARMOR_V0, x0, y1, z0, ARMOR_U1, ARMOR_V1, x1, y1, z0, ARMOR_U0, ARMOR_V1, 0, 0, -1);
        // Top (-Y)
        emitTexturedQuad(vc, entry, light, x0, y0, z0, ARMOR_U0, ARMOR_V0, x1, y0, z0, ARMOR_U1, ARMOR_V0, x1, y0, z1, ARMOR_U1, ARMOR_V1, x0, y0, z1, ARMOR_U0, ARMOR_V1, 0, -1, 0);
        // Bottom (+Y)
        emitTexturedQuad(vc, entry, light, x0, y1, z1, ARMOR_U0, ARMOR_V0, x1, y1, z1, ARMOR_U1, ARMOR_V0, x1, y1, z0, ARMOR_U1, ARMOR_V1, x0, y1, z0, ARMOR_U0, ARMOR_V1, 0, 1, 0);
        // Right (+X)
        emitTexturedQuad(vc, entry, light, x1, y0, z1, ARMOR_U0, ARMOR_V0, x1, y0, z0, ARMOR_U1, ARMOR_V0, x1, y1, z0, ARMOR_U1, ARMOR_V1, x1, y1, z1, ARMOR_U0, ARMOR_V1, 1, 0, 0);
        // Left (-X)
        emitTexturedQuad(vc, entry, light, x0, y0, z0, ARMOR_U0, ARMOR_V0, x0, y0, z1, ARMOR_U1, ARMOR_V0, x0, y1, z1, ARMOR_U1, ARMOR_V1, x0, y1, z0, ARMOR_U0, ARMOR_V1, -1, 0, 0);
    }

    private void emitTexturedQuad(VertexConsumer vc, MatrixStack.Entry entry, int light,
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
