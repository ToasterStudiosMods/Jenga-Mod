package com.ToasterStudios.jenga.neoforge;

import com.ToasterStudios.jenga.JengaDragHandler;
import com.ToasterStudios.jenga.JengaGameRules;
import com.ToasterStudios.jenga.JengaMod;
import com.ToasterStudios.jenga.client.HeldPieceRenderer;
import com.ToasterStudios.jenga.neoforge.client.JengaModNeoForgeClient;
import com.ToasterStudios.jenga.network.HeldPiecePayload;
import com.ToasterStudios.jenga.network.ModifierKeyPayload;
import com.ToasterStudios.jenga.network.RightHoldPayload;
import com.ToasterStudios.jenga.platform.JengaPlatform;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.world.GameRules;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.nio.file.Path;

/**
 * NeoForge entry point. Wires NeoForge events to the same shared code the
 * Fabric build uses, so behaviour is identical on both loaders.
 */
@Mod(JengaMod.MOD_ID)
public final class JengaModNeoForge {

    public JengaModNeoForge(IEventBus modBus, Dist dist) {
        JengaPlatform.set(new JengaPlatform() {
            @Override public Path configDir() { return FMLPaths.CONFIGDIR.get(); }
            @Override public String loaderName() { return "NeoForge"; }
            @Override public void sendToPlayer(ServerPlayerEntity player, CustomPayload payload) {
                if (NetworkRegistry.hasChannel(player.networkHandler.getConnection(), null, payload.getId().id())) {
                    PacketDistributor.sendToPlayer(player, payload);
                }
            }
        });

        JengaMod.init();

        // NeoForge makes GameRules.register and IntRule.create public with its
        // access transformer, so no Fabric-style helper is needed.
        JengaGameRules.JENGA_MAX_LAYERS = GameRules.register(
            JengaGameRules.JENGA_MAX_LAYERS_NAME,
            GameRules.Category.MISC,
            GameRules.IntRule.create(JengaGameRules.JENGA_MAX_LAYERS_DEFAULT)
        );

        modBus.addListener(JengaModNeoForge::onRegisterPayloads);

        NeoForge.EVENT_BUS.addListener(JengaModNeoForge::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(JengaModNeoForge::onServerTickEnd);
        NeoForge.EVENT_BUS.addListener(JengaModNeoForge::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(JengaModNeoForge::onRightClickItem);
        NeoForge.EVENT_BUS.addListener(JengaModNeoForge::onPlayerLoggedOut);

        if (dist.isClient()) {
            JengaModNeoForgeClient.init(modBus);
        }

        JengaMod.logLoaded();
    }

    private static void onRegisterCommands(RegisterCommandsEvent event) {
        JengaMod.registerCommands(event.getDispatcher());
    }

    private static void onServerTickEnd(ServerTickEvent.Post event) {
        JengaMod.onServerTickEnd(event.getServer());
    }

    /** Same as Fabric's UseBlockCallback: anything but PASS stops vanilla. */
    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        ActionResult result = JengaDragHandler.onUseBlock(
            event.getEntity(), event.getLevel(), event.getHand(), event.getHitVec());
        if (result != ActionResult.PASS) {
            event.setCanceled(true);
            event.setCancellationResult(result);
        }
    }

    /** Same as Fabric's UseItemCallback: anything but PASS stops vanilla. */
    private static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        ActionResult result = JengaDragHandler.onUseItem(
            event.getEntity(), event.getLevel(), event.getHand());
        if (result != ActionResult.PASS) {
            event.setCanceled(true);
            event.setCancellationResult(result);
        }
    }

    private static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        JengaMod.onPlayerDisconnect(event.getEntity().getUuid());
    }

    private static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        // optional(): players without Jenga Mod (or servers without it) can
        // still connect, like on Fabric. Handlers run on the server thread,
        // which is NeoForge's default and matches Fabric.
        PayloadRegistrar registrar = event.registrar("1").optional();

        // ── Custom packet: drag-distance modifier-key held state (client → server) ──
        registrar.playToServer(ModifierKeyPayload.ID, ModifierKeyPayload.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayerEntity player) {
                JengaMod.onModifierKeyPacket(player, payload.held());
            }
        });

        // ── Custom packet: right-mouse-button held state (drives hold-to-drag mode) ──
        registrar.playToServer(RightHoldPayload.ID, RightHoldPayload.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayerEntity player) {
                JengaMod.onRightHoldPacket(player, payload.held());
            }
        });

        // ── Custom packet: which piece you are holding (server → client) ──
        registrar.playToClient(HeldPiecePayload.ID, HeldPiecePayload.CODEC, (payload, context) ->
            HeldPieceRenderer.onPayload(payload));
    }
}
