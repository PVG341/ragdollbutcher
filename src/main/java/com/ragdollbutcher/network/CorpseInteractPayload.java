package com.ragdollbutcher.network;

import com.ragdollbutcher.RagdollButcher;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S payload sent when a player right-clicks an articulated Ragdollified limb or CorpseEntity,
 * carrying the exact hit coordinate for particle & item pop placement.
 */
public record CorpseInteractPayload(
        int corpseEntityId,
        boolean mainHand,
        boolean hasHitPos,
        double hitX,
        double hitY,
        double hitZ
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<CorpseInteractPayload> TYPE =
            new CustomPacketPayload.Type<>(RagdollButcher.id("corpse_interact"));

    public static final StreamCodec<FriendlyByteBuf, CorpseInteractPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.corpseEntityId());
                buf.writeBoolean(payload.mainHand());
                buf.writeBoolean(payload.hasHitPos());
                if (payload.hasHitPos()) {
                    buf.writeDouble(payload.hitX());
                    buf.writeDouble(payload.hitY());
                    buf.writeDouble(payload.hitZ());
                }
            },
            buf -> {
                int id = buf.readVarInt();
                boolean mainHand = buf.readBoolean();
                boolean hasHitPos = buf.readBoolean();
                double x = hasHitPos ? buf.readDouble() : 0.0;
                double y = hasHitPos ? buf.readDouble() : 0.0;
                double z = hasHitPos ? buf.readDouble() : 0.0;
                return new CorpseInteractPayload(id, mainHand, hasHitPos, x, y, z);
            }
    );

    @Override
    public CustomPacketPayload.Type<CorpseInteractPayload> type() {
        return TYPE;
    }
}
