package com.ToasterStudios.jenga.fabric.client;

import com.ToasterStudios.jenga.client.HeldPieceRenderer;
import com.ToasterStudios.jenga.client.JengaClientNetworking;
import com.ToasterStudios.jenga.client.JengaModClient;
import com.ToasterStudios.jenga.network.HeldPiecePayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.network.packet.CustomPayload;

/** Fabric client entry point. */
@Environment(EnvType.CLIENT)
public final class JengaModFabricClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        JengaClientNetworking.setSender(new JengaClientNetworking.Sender() {
            @Override public boolean canSend(CustomPayload.Id<?> id) { return ClientPlayNetworking.canSend(id); }
            @Override public void send(CustomPayload payload) { ClientPlayNetworking.send(payload); }
        });

        JengaModClient.init();

        KeyBindingHelper.registerKeyBinding(JengaModClient.createDistanceModifierKey());

        ClientPlayNetworking.registerGlobalReceiver(HeldPiecePayload.ID, (payload, ctx) ->
            HeldPieceRenderer.onPayload(payload));

        ClientTickEvents.END_CLIENT_TICK.register(client -> JengaModClient.onClientTickEnd());
    }
}
