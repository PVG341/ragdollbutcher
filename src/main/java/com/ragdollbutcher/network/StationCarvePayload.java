package com.ragdollbutcher.network;

import com.ragdollbutcher.RagdollButcher;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S payload sent by 3D Cinematic Interactions carving views to execute one server-authoritative cut.
 */
public record StationCarvePayload(
        int corpseEntityId,
        double hitX,
        double hitY,
        double hitZ
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<StationCarvePayload> TYPE =
            new CustomPacketPayload.Type<>(RagdollButcher.id("station_carve"));

    public static final StreamCodec<FriendlyByteBuf, StationCarvePayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.corpseEntityId());
                buf.writeDouble(payload.hitX());
                buf.writeDouble(payload.hitY());
                buf.writeDouble(payload.hitZ());
            },
            buf -> new StationCarvePayload(
                    buf.readVarInt(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble()
            )
    );

    @Override
    public CustomPacketPayload.Type<StationCarvePayload> type() {
        return TYPE;
    }
}
