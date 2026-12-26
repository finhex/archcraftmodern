package com.archcraftmodern.item;

import com.archcraftmodern.block.ArchBlockEntity;
import com.archcraftmodern.block.ArchPlacement;
import com.archcraftmodern.registry.ArchShapeRegistry;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Optional;

/**
 * Persistent, network-synced snapshot of a copied ArchBlock:
 * shape ID, mimicked material(s), attached face, cardinal spin, and texture UV transform.
 */
public record CopiedBlockData(
    String shapeId,
    BlockState mimicState,
    Optional<BlockState> secondaryMimicState,
    Direction attachFace,
    int spin,
    int textureTransform
) {
    public static final Codec<CopiedBlockData> CODEC = RecordCodecBuilder.create(inst -> inst.group(
        Codec.STRING.fieldOf("shape_id").forGetter(CopiedBlockData::shapeId),
        BlockState.CODEC.fieldOf("mimic_state").forGetter(CopiedBlockData::mimicState),
        BlockState.CODEC.optionalFieldOf("secondary_mimic_state").forGetter(CopiedBlockData::secondaryMimicState),
        Direction.CODEC.fieldOf("attach_face").forGetter(CopiedBlockData::attachFace),
        Codec.INT.fieldOf("spin").forGetter(CopiedBlockData::spin),
        Codec.INT.optionalFieldOf("texture_transform", 0).forGetter(CopiedBlockData::textureTransform)
    ).apply(inst, CopiedBlockData::new));

    public static final StreamCodec<ByteBuf, CopiedBlockData> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

    public boolean isValid() {
        return shapeId != null
            && !shapeId.isEmpty()
            && ArchShapeRegistry.get(shapeId) != null
            && mimicState != null
            && !mimicState.isAir();
    }

    public String shapeDisplayName() {
        var reg = ArchShapeRegistry.get(shapeId);
        return reg != null ? reg.definition().displayName() : shapeId;
    }

    public String materialDisplayName() {
        return mimicState != null ? mimicState.getBlock().getName().getString() : "Unknown";
    }

    public String orientationDisplay() {
        return ArchPlacement.formatDirectionShort(attachFace) + " / " + ((spin & 3) * 90) + "°";
    }

    public String textureDisplay() {
        return ArchBlockEntity.formatTextureTransform(textureTransform);
    }
}
