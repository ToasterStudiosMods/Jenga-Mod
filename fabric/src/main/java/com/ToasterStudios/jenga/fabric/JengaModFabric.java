package com.ToasterStudios.jenga.fabric;

import com.ToasterStudios.jenga.JengaDragHandler;
import com.ToasterStudios.jenga.JengaGameRules;
import com.ToasterStudios.jenga.JengaMod;
import com.ToasterStudios.jenga.network.HeldPiecePayload;
import com.ToasterStudios.jenga.network.ModifierKeyPayload;
import com.ToasterStudios.jenga.network.RightHoldPayload;
import com.ToasterStudios.jenga.platform.JengaPlatform;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleFactory;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleRegistry;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.GameRules;

import java.nio.file.Path;

/** Fabric entry point. Same wiring as the original Fabric-only build. */
public final class JengaModFabric implements ModInitializer {

    @Override
    public void onInitialize() {
        JengaPlatform.set(new JengaPlatform() {
            @Override public Path configDir() { return FabricLoader.getInstance().getConfigDir(); }
            @Override public String loaderName() { return "Fabric"; }
            @Override public void sendToPlayer(ServerPlayerEntity player, CustomPayload payload) {
                if (ServerPlayNetworking.canSend(player, payload.getId())) ServerPlayNetworking.send(player, payload);
            }
        });

        JengaMod.init();

        JengaGameRules.JENGA_MAX_LAYERS = GameRuleRegistry.register(
            JengaGameRules.JENGA_MAX_LAYERS_NAME,
            GameRules.Category.MISC,
            GameRuleFactory.createIntRule(JengaGameRules.JENGA_MAX_LAYERS_DEFAULT)
        );

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            JengaMod.registerCommands(dispatcher));

        // Build queue, drag, placement validation, fall detection — in that order.
        ServerTickEvents.END_SERVER_TICK.register(JengaMod::onServerTickEnd);

        // Right-click drag mechanic
        UseBlockCallback.EVENT.register(JengaDragHandler::onUseBlock);
        UseItemCallback.EVENT.register((player, world, hand) -> {
            ActionResult result = JengaDragHandler.onUseItem(player, world, hand);
            ItemStack stack = player.getStackInHand(hand);
            return result == ActionResult.SUCCESS
                ? TypedActionResult.success(stack)
                : TypedActionResult.pass(stack);
        });

        // ── Custom packet: drag-distance modifier-key held state (client → server) ──
        PayloadTypeRegistry.playC2S().register(ModifierKeyPayload.ID, ModifierKeyPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ModifierKeyPayload.ID, (payload, ctx) ->
            JengaMod.onModifierKeyPacket(ctx.player(), payload.held()));

        // ── Custom packet: right-mouse-button held state (drives hold-to-drag mode) ──
        PayloadTypeRegistry.playC2S().register(RightHoldPayload.ID, RightHoldPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(RightHoldPayload.ID, (payload, ctx) ->
            JengaMod.onRightHoldPacket(ctx.player(), payload.held()));

        // ── Custom packet: which piece you are holding (server → client) ──
        PayloadTypeRegistry.playS2C().register(HeldPiecePayload.ID, HeldPiecePayload.CODEC);

        // Clean up grabs when players disconnect
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
            JengaMod.onPlayerDisconnect(handler.player.getUuid()));

        JengaMod.logLoaded();
    }
}
