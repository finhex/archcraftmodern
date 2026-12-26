package com.archcraftmodern.network;

import com.archcraftmodern.ArchCraftModern;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record ClearCopierPayload(boolean mainHand) implements CustomPacketPayload {
    public static final Type<ClearCopierPayload> TYPE = new Type<>(ArchCraftModern.rl("clear_copier"));

    public static final StreamCodec<ByteBuf, ClearCopierPayload> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.BOOL, ClearCopierPayload::mainHand,
        ClearCopierPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
