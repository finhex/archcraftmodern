package com.archcraftmodern.network;

import com.archcraftmodern.ArchCraftModern;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record ToolWorkbenchActionPayload(int action) implements CustomPacketPayload {
    public static final Type<ToolWorkbenchActionPayload> TYPE = new Type<>(ArchCraftModern.rl("tool_workbench_action"));

    public static final StreamCodec<ByteBuf, ToolWorkbenchActionPayload> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_INT, ToolWorkbenchActionPayload::action,
        ToolWorkbenchActionPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
