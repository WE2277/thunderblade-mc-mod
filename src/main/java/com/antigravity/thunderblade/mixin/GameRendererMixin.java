package com.antigravity.thunderblade.mixin;

import com.antigravity.thunderblade.client.CameraShakeManager;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public class GameRendererMixin {

    @Inject(method = "bobView", at = @At("TAIL"))
    private void thunderblade$applyCameraShake(MatrixStack matrices, float tickDelta, CallbackInfo ci) {
        float strength = CameraShakeManager.getShakeStrength();
        if (strength > 0.001f) {
            matrices.translate(
                    CameraShakeManager.getOffsetX(tickDelta),
                    CameraShakeManager.getOffsetY(tickDelta),
                    0.0f
            );
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(CameraShakeManager.getRollDegrees(tickDelta)));
        }
    }

    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void thunderblade$applyFovPunch(Camera camera, float tickDelta, boolean changingFov, CallbackInfoReturnable<Double> cir) {
        if (!changingFov) {
            return;
        }
        double delta = CameraShakeManager.getFovOffset(tickDelta);
        if (Math.abs(delta) > 0.01) {
            double result = Math.max(30.0, Math.min(135.0, cir.getReturnValue() + delta));
            cir.setReturnValue(result);
        }
    }
}
