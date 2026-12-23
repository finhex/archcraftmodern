package com.archcraftmodern.block;

import com.archcraftmodern.registry.ArchDataComponents;
import com.archcraftmodern.registry.ArchShapeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;

/**
 * Lightweight, strictly NON-TICKING BlockEntity storing only the mimicked BlockState(s).
 * Zero per-tick CPU overhead even with thousands of placed architectural blocks.
 * Bridges 1.21+ Data Components <-> BlockEntity and triggers immediate Sodium chunk re-meshing.
 */
public class ArchBlockEntity extends BlockEntity {
    public static final ModelProperty<BlockState> MIMIC_PROPERTY = new ModelProperty<>();
    public static final ModelProperty<BlockState> SECONDARY_MIMIC_PROPERTY = new ModelProperty<>();

    private static final String TAG_MIMIC = "MimicState";
    private static final String TAG_SECONDARY = "SecondaryMimicState";

    private BlockState mimicState = Blocks.WHITE_CONCRETE.defaultBlockState();
    @Nullable
    private BlockState secondaryMimicState = null;

    public ArchBlockEntity(BlockPos pos, BlockState state) {
        super(ArchShapeRegistry.ARCH_BLOCK_ENTITY.get(), pos, state);
    }

    public BlockState getMimicState() {
        return mimicState;
    }

    @Nullable
    public BlockState getSecondaryMimicState() {
        return secondaryMimicState;
    }

    public void setMimicState(BlockState newState) {
        if (newState == null || newState.isAir()) return;
        this.mimicState = newState;
        syncAndRebuildChunk();
    }

    public void setSecondaryMimicState(@Nullable BlockState newState) {
        this.secondaryMimicState = newState;
        syncAndRebuildChunk();
    }

    private void syncAndRebuildChunk() {
        setChanged();
        if (level != null) {
            if (!level.isClientSide) {
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
            } else {
                refreshClientModel();
            }
        }
    }

    private void refreshClientModel() {
        requestModelDataUpdate();
        if (level != null && level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL_IMMEDIATE);
        }
    }

    @Override
    public ModelData getModelData() {
        ModelData.Builder builder = ModelData.builder().with(MIMIC_PROPERTY, mimicState);
        if (secondaryMimicState != null) {
            builder.with(SECONDARY_MIMIC_PROPERTY, secondaryMimicState);
        }
        return builder.build();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put(TAG_MIMIC, NbtUtils.writeBlockState(mimicState));
        if (secondaryMimicState != null) {
            tag.put(TAG_SECONDARY, NbtUtils.writeBlockState(secondaryMimicState));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        var blockLookup = registries.lookupOrThrow(Registries.BLOCK);
        if (tag.contains(TAG_MIMIC)) {
            BlockState loaded = NbtUtils.readBlockState(blockLookup, tag.getCompound(TAG_MIMIC));
            if (!loaded.isAir()) {
                this.mimicState = loaded;
            }
        }
        if (tag.contains(TAG_SECONDARY)) {
            this.secondaryMimicState = NbtUtils.readBlockState(blockLookup, tag.getCompound(TAG_SECONDARY));
        }
        if (level != null && level.isClientSide) {
            refreshClientModel();
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider lookupProvider) {
        super.handleUpdateTag(tag, lookupProvider);
        refreshClientModel();
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider lookupProvider) {
        super.onDataPacket(net, pkt, lookupProvider);
        refreshClientModel();
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        BlockState stored = input.get(ArchDataComponents.MIMIC_STATE.get());
        if (stored != null && !stored.isAir()) {
            this.mimicState = stored;
        }
        this.secondaryMimicState = input.get(ArchDataComponents.SECONDARY_MIMIC_STATE.get());
        if (level != null && level.isClientSide) {
            refreshClientModel();
        }
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        components.set(ArchDataComponents.MIMIC_STATE.get(), this.mimicState);
        if (this.secondaryMimicState != null) {
            components.set(ArchDataComponents.SECONDARY_MIMIC_STATE.get(), this.secondaryMimicState);
        }
    }
}
