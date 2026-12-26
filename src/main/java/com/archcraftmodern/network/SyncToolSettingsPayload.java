package com.archcraftmodern.network;

import com.archcraftmodern.ArchCraftModern;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record SyncToolSettingsPayload(
    boolean syncRotation,
    int spinOffset,
    int faceMode,
    boolean syncBrush,
    int brushTransform
) implements CustomPacketPayload {
    public static final Type<SyncToolSettingsPayload> TYPE = new Type<>(ArchCraftModern.rl("sync_tool_settings"));

    public static final StreamCodec<ByteBuf, SyncToolSettingsPayload> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.BOOL, SyncToolSettingsPayload::syncRotation,
        ByteBufCodecs.VAR_INT, SyncToolSettingsPayload::spinOffset,
        ByteBufCodecs.VAR_INT, SyncToolSettingsPayload::faceMode,
        ByteBufCodecs.BOOL, SyncToolSettingsPayload::syncBrush,
        ByteBufCodecs.VAR_INT, SyncToolSettingsPayload::brushTransform,
        SyncToolSettingsPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
