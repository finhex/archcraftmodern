package com.archcraftmodern.network;

import com.archcraftmodern.ArchCraftModern;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record OpenToolUiPayload(boolean mainHand) implements CustomPacketPayload {
    public static final Type<OpenToolUiPayload> TYPE = new Type<>(ArchCraftModern.rl("open_tool_ui"));

    public static final StreamCodec<ByteBuf, OpenToolUiPayload> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.BOOL, OpenToolUiPayload::mainHand,
        OpenToolUiPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
