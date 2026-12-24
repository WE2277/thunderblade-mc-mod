package com.antigravity.thunderblade.client;

import com.antigravity.thunderblade.network.ThunderVfxPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

public class ThunderbladeClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(ThunderVfxPayload.ID, (payload, context) ->
                context.client().execute(() -> ClientVfxRenderer.spawn(payload))
        );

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
