package net.trivo.time.main;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.UUID;

public record TimeSyncPayload(UUID playerUuid, long secondsLeft) implements CustomPacketPayload {

    public static final Type<TimeSyncPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("time", "sync"));

    public static final StreamCodec<FriendlyByteBuf, TimeSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeUUID(payload.playerUuid());
                buf.writeLong(payload.secondsLeft());
            },
            buf -> new TimeSyncPayload(buf.readUUID(), buf.readLong())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}