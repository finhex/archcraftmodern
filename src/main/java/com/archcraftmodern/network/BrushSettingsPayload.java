package com.archcraftmodern.network;

import com.archcraftmodern.ArchCraftModern;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record BrushSettingsPayload(int textureTransform) implements CustomPacketPayload {
    public static final Type<BrushSettingsPayload> TYPE = new Type<>(ArchCraftModern.rl("brush_settings"));

    public static final StreamCodec<ByteBuf, BrushSettingsPayload> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, BrushSettingsPayload::textureTransform,
        BrushSettingsPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
