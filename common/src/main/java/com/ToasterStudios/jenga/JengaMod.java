package com.ToasterStudios.jenga;

import com.ToasterStudios.jenga.command.JengaCommand;
import com.ToasterStudios.jenga.command.StackCommand;
import com.ToasterStudios.jenga.config.JengaConfig;
import com.ToasterStudios.jenga.placement.JengaFallDetector;
import com.ToasterStudios.jenga.placement.JengaPlacementValidator;
import com.ToasterStudios.jenga.platform.JengaPlatform;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;

/**
 * Loader-independent entry points. The Fabric and NeoForge entry classes wire
 * their own events to these methods; everything they do lives here so both
 * loaders behave the same.
 */
public final class JengaMod {

    public static final String MOD_ID = "jengamod";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    /** Call once from the loader's main entry point, after {@link JengaPlatform#set}. */
    public static void init() {
        JengaConfig.load();
    }

    /** Call after all events are registered. */
    public static void logLoaded() {
        LOGGER.info("[Jenga Mod] Loaded on {}. /stack <N> to spawn a Jenga tower (cap = jengaMaxLayers gamerule).",
            JengaPlatform.get().loaderName());
        LOGGER.info("[Jenga Mod] Right-click a piece to grab; scroll to rotate; hold modifier key (default Ctrl) + scroll to change distance.");
    }

    public static void registerCommands(CommandDispatcher<ServerCommandSource> dispatcher) {
        StackCommand.register(dispatcher);
        JengaCommand.register(dispatcher);
    }

    /**
     * End of every server tick, in the same order the Fabric build has always
     * registered them: build queue, drag, placement validation, fall detection.
     */
    public static void onServerTickEnd(MinecraftServer server) {
        // Async tower build queue
        JengaBuildQueue.tick(server);
        // Right-click drag mechanic
        JengaDragHandler.tick(server);
        // Settle-and-validate every released piece for "good placement" detection.
        JengaPlacementValidator.tick(server);
        // Watch for tower collapse during /jenga games.
        JengaFallDetector.tick(server);
    }

    /** Custom packet: drag-distance modifier-key held state (client → server). */
    public static void onModifierKeyPacket(ServerPlayerEntity player, boolean held) {
        JengaDragHandler.setModifierHeld(player.getUuid(), held);
    }

    /** Custom packet: right-mouse-button held state (drives hold-to-drag mode). */
    public static void onRightHoldPacket(ServerPlayerEntity player, boolean held) {
        // We only care about the release edge: when the button comes up
        // and the player has a grab open in hold-mode, release it.
        if (!held) {
            JengaDragHandler.releaseIfGrabbing(player);
        }
    }

    /** Clean up grabs when players disconnect. */
    public static void onPlayerDisconnect(UUID playerUuid) {
        JengaDragHandler.onPlayerLeave(playerUuid);
    }

    private JengaMod() {}
}
