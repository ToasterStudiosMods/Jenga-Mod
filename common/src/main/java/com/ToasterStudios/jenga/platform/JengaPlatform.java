package com.ToasterStudios.jenga.platform;

import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;

import java.nio.file.Path;

/**
 * The few things shared code needs from the mod loader. Each loader's entry
 * point (Fabric {@code JengaModFabric}, NeoForge {@code JengaModNeoForge})
 * calls {@link #set} before anything else touches shared code.
 */
public abstract class JengaPlatform {

    private static JengaPlatform instance;

    public static JengaPlatform get() {
        if (instance == null) {
            throw new IllegalStateException("[Jenga Mod] Platform not set yet. The loader entry point must call JengaPlatform.set() first.");
        }
        return instance;
    }

    public static void set(JengaPlatform platform) {
        instance = platform;
    }

    /** The game's {@code config/} folder. */
    public abstract Path configDir();

    /** "Fabric" or "NeoForge", for log lines. */
    public abstract String loaderName();

    /** Sends a packet to a player, or does nothing if their game can't receive it. */
    public abstract void sendToPlayer(ServerPlayerEntity player, CustomPayload payload);
}
