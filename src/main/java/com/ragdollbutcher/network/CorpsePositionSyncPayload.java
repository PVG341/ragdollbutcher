package com.ragdollbutcher.network;

import com.ragdollbutcher.RagdollButcher;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S payload syncing the client-simulated ragdoll torso position and relative part poses
 * back to the server CorpseEntity.
 */
public record CorpsePositionSyncPayload(
        int corpseEntityId,
        double x,
        double y,
        double z,
        boolean settled,
        int[] poseData
) implements CustomPacketPayload {
    public static final int MAX_POSE_INTS = 512;

    public static final CustomPacketPayload.Type<CorpsePositionSyncPayload> TYPE =
            new CustomPacketPayload.Type<>(RagdollButcher.id("corpse_pos_sync"));

    public static final StreamCodec<FriendlyByteBuf, CorpsePositionSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.corpseEntityId());
                buf.writeDouble(payload.x());
                buf.writeDouble(payload.y());
                buf.writeDouble(payload.z());
                buf.writeBoolean(payload.settled());
                buf.writeVarIntArray(payload.poseData() != null ? payload.poseData() : new int[0]);
            },
            buf -> new CorpsePositionSyncPayload(
                    buf.readVarInt(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readBoolean(),
                    buf.readVarIntArray(MAX_POSE_INTS)
            )
    );

    @Override
    public CustomPacketPayload.Type<CorpsePositionSyncPayload> type() {
        return TYPE;
    }
}
