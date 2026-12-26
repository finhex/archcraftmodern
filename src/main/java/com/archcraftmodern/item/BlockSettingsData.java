package com.archcraftmodern.item;

import com.archcraftmodern.block.ArchBlockEntity;
import com.archcraftmodern.block.ArchPlacement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Baked architectural settings applied via the Architect's Tool Workbench (or saved onto Wrench/Brush tools):
 * - lockOrientation: when true, placing the block locks its attachFace & spin to this preset.
 * - attachFace: target attached surface (DOWN = Floor, UP = Ceiling, NORTH/SOUTH/EAST/WEST).
 * - spin: 0..3 (0°/90°/180°/270°).
 * - textureTransform: bits 0-1 = rotation (0..3), bits 2-3 = flip (0=Normal, 1=Flip V, 2=Flip H).
 */
public record BlockSettingsData(
    boolean lockOrientation,
    Direction attachFace,
    int spin,
    int textureTransform
) {
    public static final BlockSettingsData DEFAULT = new BlockSettingsData(false, Direction.DOWN, 0, 0);

    public BlockSettingsData {
        attachFace = attachFace != null ? attachFace : Direction.DOWN;
        spin = spin & 3;
        int rot = textureTransform & 3;
        int flip = (textureTransform >> 2) & 3;
        if (flip > 2) flip = 0;
        textureTransform = rot | (flip << 2);
    }

    public static final Codec<BlockSettingsData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
        Codec.BOOL.optionalFieldOf("lock_orientation", false).forGetter(BlockSettingsData::lockOrientation),
        Direction.CODEC.optionalFieldOf("attach_face", Direction.DOWN).forGetter(BlockSettingsData::attachFace),
        Codec.INT.optionalFieldOf("spin", 0).forGetter(BlockSettingsData::spin),
        Codec.INT.optionalFieldOf("texture_transform", 0).forGetter(BlockSettingsData::textureTransform)
    ).apply(instance, BlockSettingsData::new));

    public static final StreamCodec<ByteBuf, BlockSettingsData> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.BOOL, BlockSettingsData::lockOrientation,
        Direction.STREAM_CODEC, BlockSettingsData::attachFace,
        ByteBufCodecs.VAR_INT, BlockSettingsData::spin,
        ByteBufCodecs.VAR_INT, BlockSettingsData::textureTransform,
        BlockSettingsData::new
    );

    public boolean isDefault() {
        return !lockOrientation && (spin & 3) == 0 && textureTransform == 0;
    }

    public String orientationDisplay() {
        if (lockOrientation) {
            return ArchPlacement.formatDirectionShort(attachFace) + " / " + ((spin & 3) * 90) + "°";
        }
        if ((spin & 3) != 0) {
            return "Auto / +" + ((spin & 3) * 90) + "°";
        }
        return "Auto";
    }

    public String textureDisplay() {
        return ArchBlockEntity.formatTextureTransform(textureTransform);
    }
}
