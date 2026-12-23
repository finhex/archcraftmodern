package com.archcraftmodern.network;

import com.archcraftmodern.ArchCraftModern;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record SelectShapePayload(String shapeId) implements CustomPacketPayload {
    public static final Type<SelectShapePayload> TYPE = new Type<>(ArchCraftModern.rl("select_shape"));

    public static final StreamCodec<ByteBuf, SelectShapePayload> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.STRING_UTF8, SelectShapePayload::shapeId,
        SelectShapePayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
