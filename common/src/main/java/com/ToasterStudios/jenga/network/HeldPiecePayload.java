package com.ToasterStudios.jenga.network;

import com.ToasterStudios.jenga.JengaMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.Uuids;

import java.util.UUID;

/**
 * Server → client packet telling a player which piece they are holding, and at
 * what distance and rotation. Sent only to the holder, on grab, on every
 * scroll adjustment, and on release ({@code held = false}).
 *
 * <p>With this the client can draw the piece at the crosshair every frame
 * instead of waiting for the server's 20-per-second position updates. See
 * {@code HeldPieceRenderer}.
 */
public record HeldPiecePayload(UUID pieceId, boolean held, double distance, double rotationDeg)
        implements CustomPayload {

    public static final CustomPayload.Id<HeldPiecePayload> ID =
        new CustomPayload.Id<>(Identifier.of(JengaMod.MOD_ID, "held_piece"));

    public static final PacketCodec<RegistryByteBuf, HeldPiecePayload> CODEC =
        PacketCodec.tuple(
            Uuids.PACKET_CODEC, HeldPiecePayload::pieceId,
            PacketCodecs.BOOL, HeldPiecePayload::held,
            PacketCodecs.DOUBLE, HeldPiecePayload::distance,
            PacketCodecs.DOUBLE, HeldPiecePayload::rotationDeg,
            HeldPiecePayload::new
        );

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
