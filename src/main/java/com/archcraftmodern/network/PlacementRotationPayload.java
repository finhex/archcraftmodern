package com.archcraftmodern.network;

import com.archcraftmodern.ArchCraftModern;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record PlacementRotationPayload(int spinOffset) implements CustomPacketPayload {
    public static final Type<PlacementRotationPayload> TYPE = new Type<>(ArchCraftModern.rl("placement_rotation"));

    public static final StreamCodec<ByteBuf, PlacementRotationPayload> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, PlacementRotationPayload::spinOffset,
        PlacementRotationPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
