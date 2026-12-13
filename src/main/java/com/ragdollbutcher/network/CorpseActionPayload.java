package com.ragdollbutcher.network;

import com.ragdollbutcher.RagdollButcher;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S payload for M5 corpse movement actions: dragging, shoulder-carrying, tow-rope toggling, and releasing.
 */
public record CorpseActionPayload(
        Action action,
        int corpseEntityId,
        int partIndex
) implements CustomPacketPayload {
    public enum Action {
        START_DRAG,
        START_CARRY,
        RELEASE,
        TOW_TOGGLE;

        public static Action byOrdinal(int ordinal) {
            Action[] values = values();
            return ordinal >= 0 && ordinal < values.length ? values[ordinal] : RELEASE;
        }
    }

    public static final CustomPacketPayload.Type<CorpseActionPayload> TYPE =
            new CustomPacketPayload.Type<>(RagdollButcher.id("corpse_action"));

    public static final StreamCodec<FriendlyByteBuf, CorpseActionPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeByte(payload.action().ordinal());
                buf.writeVarInt(payload.corpseEntityId());
                buf.writeVarInt(payload.partIndex());
            },
            buf -> new CorpseActionPayload(
                    Action.byOrdinal(buf.readByte()),
                    buf.readVarInt(),
                    buf.readVarInt()
            )
    );

    @Override
    public CustomPacketPayload.Type<CorpseActionPayload> type() {
        return TYPE;
    }
}
