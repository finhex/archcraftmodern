package com.archcraftmodern.network;

import com.archcraftmodern.ArchCraftModern;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record CopierOrientPayload(boolean mainHand, Direction attachFace, int spin) implements CustomPacketPayload {
    public static final Type<CopierOrientPayload> TYPE = new Type<>(ArchCraftModern.rl("copier_orient"));

    public static final StreamCodec<ByteBuf, CopierOrientPayload> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.BOOL, CopierOrientPayload::mainHand,
        Direction.STREAM_CODEC, CopierOrientPayload::attachFace,
        ByteBufCodecs.VAR_INT, CopierOrientPayload::spin,
        CopierOrientPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
