package com.archcraftmodern.network;

import com.archcraftmodern.ArchCraftModern;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record BlockPresetOrientPayload(
    boolean mainHand,
    boolean lockOrientation,
    Direction attachFace,
    int spin
) implements CustomPacketPayload {
    public static final Type<BlockPresetOrientPayload> TYPE = new Type<>(ArchCraftModern.rl("block_preset_orient"));

    public static final StreamCodec<ByteBuf, BlockPresetOrientPayload> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.BOOL, BlockPresetOrientPayload::mainHand,
        ByteBufCodecs.BOOL, BlockPresetOrientPayload::lockOrientation,
        Direction.STREAM_CODEC, BlockPresetOrientPayload::attachFace,
        ByteBufCodecs.VAR_INT, BlockPresetOrientPayload::spin,
        BlockPresetOrientPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
