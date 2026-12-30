package com.ToasterStudios.jenga.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.network.packet.CustomPayload;

/**
 * Client → server packet sending, provided by each loader's client entry
 * point. Mirrors Fabric's {@code ClientPlayNetworking.canSend/send}: when the
 * server doesn't have Jenga Mod, {@link #canSend} is false and nothing is sent.
 */
@Environment(EnvType.CLIENT)
public final class JengaClientNetworking {

    public interface Sender {
        boolean canSend(CustomPayload.Id<?> id);
        void send(CustomPayload payload);
    }

    private static Sender sender;

    public static void setSender(Sender s) {
        sender = s;
    }

    public static boolean canSend(CustomPayload.Id<?> id) {
        return sender != null && sender.canSend(id);
    }

    public static void send(CustomPayload payload) {
        if (sender != null) sender.send(payload);
    }

    private JengaClientNetworking() {}
}
