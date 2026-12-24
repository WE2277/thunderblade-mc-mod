package com.antigravity.thunderblade.client;

import com.antigravity.thunderblade.network.ThunderVfxPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.render.entity.PlayerEntityRenderer;

public class ThunderbladeClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(ThunderVfxPayload.ID, (payload, context) ->
                context.client().execute(() -> ClientVfxRenderer.spawn(payload))
        );

        // Attach our sculpted 3-joint articulated textured Fanren Wind-Thunder Wings directly onto PlayerEntityRenderer!
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((entityType, entityRenderer, registrationHelper, context) -> {
            if (entityRenderer instanceof PlayerEntityRenderer playerRenderer) {
                registrationHelper.register(new WindThunderWingsFeatureRenderer(playerRenderer));
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (!client.isPaused() && client.world != null) {
                ClientWingsController.tick();
                ClientVfxRenderer.tick();
            }
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ClientWingsController.reset();
            ClientVfxRenderer.clear();
        });

        WorldRenderEvents.AFTER_ENTITIES.register(ClientVfxRenderer::render);
    }
}
