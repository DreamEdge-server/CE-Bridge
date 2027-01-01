package com.ceclientmod.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** C2S request for the CraftEngine block at the position currently targeted by Jade. */
public record BlockProbePayload(int requestId, int x, int y, int z) implements CustomPacketPayload {
    public static final Type<BlockProbePayload> TYPE = new Type<>(
            Identifier.fromNamespaceAndPath("ceclientbridge", "block_probe"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BlockProbePayload> CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.requestId());
                buf.writeVarInt(payload.x());
                buf.writeVarInt(payload.y());
                buf.writeVarInt(payload.z());
            },
            buf -> new BlockProbePayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
