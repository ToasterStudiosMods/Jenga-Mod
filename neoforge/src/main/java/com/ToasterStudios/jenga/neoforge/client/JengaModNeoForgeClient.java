package com.ToasterStudios.jenga.neoforge.client;

import com.ToasterStudios.jenga.client.JengaClientNetworking;
import com.ToasterStudios.jenga.client.JengaModClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.CustomPayload;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** NeoForge client wiring. Only called on the physical client. */
@OnlyIn(Dist.CLIENT)
public final class JengaModNeoForgeClient {

    public static void init(IEventBus modBus) {
        JengaClientNetworking.setSender(new JengaClientNetworking.Sender() {
            @Override
            public boolean canSend(CustomPayload.Id<?> id) {
                ClientPlayNetworkHandler handler = MinecraftClient.getInstance().getNetworkHandler();
                // null protocol = "can this connection carry it at all", same
                // check Fabric's ClientPlayNetworking.canSend does.
                return handler != null && NetworkRegistry.hasChannel(handler.getConnection(), null, id.id());
            }

            @Override
            public void send(CustomPayload payload) {
                PacketDistributor.sendToServer(payload);
            }
        });

        JengaModClient.init();

        modBus.addListener(JengaModNeoForgeClient::onRegisterKeyMappings);
        NeoForge.EVENT_BUS.addListener(JengaModNeoForgeClient::onClientTickEnd);
    }

    private static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(JengaModClient.createDistanceModifierKey());
    }

    private static void onClientTickEnd(ClientTickEvent.Post event) {
        JengaModClient.onClientTickEnd();
    }

    private JengaModNeoForgeClient() {}
}
