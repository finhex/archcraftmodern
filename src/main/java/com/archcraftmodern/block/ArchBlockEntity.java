package com.archcraftmodern.block;

import com.archcraftmodern.client.ArchClientHooks;
import com.archcraftmodern.item.BlockSettingsData;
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

import java.util.Objects;

/**
 * Lightweight, strictly NON-TICKING BlockEntity storing only the mimicked BlockState(s).
 * Zero per-tick CPU overhead even with thousands of placed architectural blocks.
 * Bridges 1.21+ Data Components <-> BlockEntity and triggers immediate Frame-0 Sodium/Vanilla rendering.
 */
public class ArchBlockEntity extends BlockEntity {
    public static final ModelProperty<BlockState> MIMIC_PROPERTY = new ModelProperty<>();
    public static final ModelProperty<BlockState> SECONDARY_MIMIC_PROPERTY = new ModelProperty<>();
    public static final ModelProperty<Integer> TEXTURE_TRANSFORM_PROPERTY = new ModelProperty<>();
    /** Present only on live world ArchBlockEntities so fake-world/ghost renderers (Building Gadgets 2, schematics) receive full curved geometry. */
    public static final ModelProperty<Boolean> WORLD_CHUNK_MESH_PROPERTY = new ModelProperty<>();

    private static final String TAG_MIMIC = "MimicState";
    private static final String TAG_SECONDARY = "SecondaryMimicState";
    private static final String TAG_TEXTURE_TRANSFORM = "TextureTransform";

    private BlockState mimicState = Blocks.WHITE_CONCRETE.defaultBlockState();
    @Nullable
    private BlockState secondaryMimicState = null;
    /** Packed UV transform: bits 0..1 = rotation (0..3 => 0/90/180/270 deg), bits 2..3 = flip (0=None, 1=Flip V, 2=Flip H). */
    private int textureTransform = 0;
    private boolean clientInitialized = false;
    /** True once hand placement, NBT load, Copier, or Building Gadgets compat explicitly populated this BlockEntity. */
    private boolean hasExplicitData = false;

    public ArchBlockEntity(BlockPos pos, BlockState state) {
        super(ArchShapeRegistry.ARCH_BLOCK_ENTITY.get(), pos, state);
    }

    public boolean hasExplicitData() {
        return hasExplicitData;
    }

    public void markExplicitData() {
        this.hasExplicitData = true;
    }

    public BlockState getMimicState() {
        return mimicState;
    }

    @Nullable
    public BlockState getSecondaryMimicState() {
        return secondaryMimicState;
    }

    public int getTextureTransform() {
        return textureTransform;
    }

    public void setMimicState(BlockState newState) {
        if (newState == null || newState.isAir()) return;
        this.hasExplicitData = true;
        if (Objects.equals(this.mimicState, newState)) return;
        this.mimicState = newState;
        syncAndRebuildChunk();
    }

    public void setSecondaryMimicState(@Nullable BlockState newState) {
        this.hasExplicitData = true;
        if (Objects.equals(this.secondaryMimicState, newState)) return;
        this.secondaryMimicState = newState;
        syncAndRebuildChunk();
    }

    public void setTextureTransform(int transform) {
        this.hasExplicitData = true;
        int rot = transform & 3;
        int flip = (transform >> 2) & 3;
        if (flip > 2) flip = 0;
        int clean = rot | (flip << 2);
        if (this.textureTransform == clean) return;
        this.textureTransform = clean;
        syncAndRebuildChunk();
    }

    /**
     * Atomic placement setter used by ArchBlockItem, ArchBlock.setPlacedBy, and ArchitectsCopierItem.
     * Avoids firing 3-5 redundant chunk rebuilds back-to-back on Sodium 0.6 during block placement!
     */
    public void applyPlacementData(@Nullable BlockState mimic, @Nullable BlockState secondary, @Nullable Integer transform) {
        applyPlacementDataInternal(mimic, secondary, transform, false);
    }

    /**
     * Atomic placement setter + single guaranteed Frame-0 immediate client refresh & curved-BER bridge.
     */
    public void applyPlacementDataImmediate(@Nullable BlockState mimic, @Nullable BlockState secondary, @Nullable Integer transform) {
        applyPlacementDataInternal(mimic, secondary, transform, true);
        if (level != null && level.isClientSide) {
            this.clientInitialized = true;
            refreshClientModel();
            ArchClientHooks.onClientArchBlockPlaced(worldPosition);
        }
    }

    private void applyPlacementDataInternal(
        @Nullable BlockState mimic,
        @Nullable BlockState secondary,
        @Nullable Integer transform,
        boolean deferClientRefresh
    ) {
        this.hasExplicitData = true;
        boolean changed = false;
        if (mimic != null && !mimic.isAir() && !Objects.equals(this.mimicState, mimic)) {
            this.mimicState = mimic;
            changed = true;
        }
        if (secondary != null && !secondary.isAir() && !Objects.equals(this.secondaryMimicState, secondary)) {
            this.secondaryMimicState = secondary;
            changed = true;
        }
        if (transform != null) {
            int rot = transform & 3;
            int flip = (transform >> 2) & 3;
            if (flip > 2) flip = 0;
            int clean = rot | (flip << 2);
            if (this.textureTransform != clean) {
                this.textureTransform = clean;
                changed = true;
            }
        }
        if (changed) {
            if (level != null && level.isClientSide && deferClientRefresh) {
                setChanged();
            } else {
                syncAndRebuildChunk();
            }
        }
    }

    public int rotateTextureClockwise() {
        int rot = ((this.textureTransform & 3) + 1) & 3;
        int flip = (this.textureTransform >> 2) & 3;
        setTextureTransform(rot | (flip << 2));
        return this.textureTransform;
    }

    public int cycleTextureFlip() {
        int rot = this.textureTransform & 3;
        int flip = (((this.textureTransform >> 2) & 3) + 1) % 3;
        setTextureTransform(rot | (flip << 2));
        return this.textureTransform;
    }

    public static String formatTextureTransform(int transform) {
        int deg = (transform & 3) * 90;
        int flip = (transform >> 2) & 3;
        return switch (flip) {
            case 1 -> deg + "° • Flip V";
            case 2 -> deg + "° • Flip H";
            default -> deg + "°";
        };
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && level.isClientSide) {
            requestModelDataUpdate();
            ArchClientHooks.onClientArchBlockPlaced(worldPosition);
        }
    }

    private void syncAndRebuildChunk() {
        setChanged();
        if (level != null) {
            if (!level.isClientSide) {
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
            } else {
                this.clientInitialized = true;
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
        ModelData.Builder builder = ModelData.builder()
            .with(MIMIC_PROPERTY, mimicState)
            .with(TEXTURE_TRANSFORM_PROPERTY, textureTransform)
            .with(WORLD_CHUNK_MESH_PROPERTY, Boolean.TRUE);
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
        tag.putInt(TAG_TEXTURE_TRANSFORM, textureTransform);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        BlockState prevMimic = this.mimicState;
        BlockState prevSecondary = this.secondaryMimicState;
        int prevTex = this.textureTransform;

        var blockLookup = registries.lookupOrThrow(Registries.BLOCK);
        if (tag.contains(TAG_MIMIC)) {
            this.hasExplicitData = true;
            BlockState loaded = NbtUtils.readBlockState(blockLookup, tag.getCompound(TAG_MIMIC));
            if (!loaded.isAir()) {
                this.mimicState = loaded;
            }
        }
        if (tag.contains(TAG_SECONDARY)) {
            this.hasExplicitData = true;
            this.secondaryMimicState = NbtUtils.readBlockState(blockLookup, tag.getCompound(TAG_SECONDARY));
        } else {
            this.secondaryMimicState = null;
        }
        if (tag.contains(TAG_TEXTURE_TRANSFORM)) {
            this.hasExplicitData = true;
        }
        int loadedTex = tag.getInt(TAG_TEXTURE_TRANSFORM);
        int rot = loadedTex & 3;
        int flip = (loadedTex >> 2) & 3;
        this.textureTransform = rot | ((flip <= 2 ? flip : 0) << 2);

        boolean changed = !Objects.equals(prevMimic, this.mimicState)
            || !Objects.equals(prevSecondary, this.secondaryMimicState)
            || prevTex != this.textureTransform;

        // Sync server-side NBT edits (Building Gadgets 2, WorldEdit, /data merge) to clients,
        // and only trigger a client chunk rebuild + Frame-0 bridge if synced data differs or on initial load.
        if (level != null) {
            if (!level.isClientSide) {
                if (changed) {
                    setChanged();
                    level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
                }
            } else if (changed || !this.clientInitialized) {
                this.clientInitialized = true;
                refreshClientModel();
                ArchClientHooks.onClientArchBlockPlaced(worldPosition);
            }
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider lookupProvider) {
        super.handleUpdateTag(tag, lookupProvider);
    }

    @Override
    public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider lookupProvider) {
        super.onDataPacket(net, pkt, lookupProvider);
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        BlockState prevMimic = this.mimicState;
        BlockState prevSecondary = this.secondaryMimicState;
        int prevTex = this.textureTransform;

        BlockState stored = input.get(ArchDataComponents.MIMIC_STATE.get());
        if (stored != null && !stored.isAir()) {
            this.hasExplicitData = true;
            this.mimicState = stored;
        }
        BlockState sec = input.get(ArchDataComponents.SECONDARY_MIMIC_STATE.get());
        if (sec != null) {
            this.hasExplicitData = true;
        }
        this.secondaryMimicState = sec;
        BlockSettingsData baked = input.get(ArchDataComponents.BLOCK_SETTINGS.get());
        if (baked != null) {
            this.hasExplicitData = true;
            int rot = baked.textureTransform() & 3;
            int flip = (baked.textureTransform() >> 2) & 3;
            if (flip > 2) flip = 0;
            this.textureTransform = rot | (flip << 2);
        }
        boolean changed = !Objects.equals(prevMimic, this.mimicState)
            || !Objects.equals(prevSecondary, this.secondaryMimicState)
            || prevTex != this.textureTransform;
        if (level != null) {
            if (!level.isClientSide) {
                if (changed) {
                    syncAndRebuildChunk();
                }
            } else if (changed || !this.clientInitialized) {
                this.clientInitialized = true;
                refreshClientModel();
            }
        }
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        components.set(ArchDataComponents.MIMIC_STATE.get(), this.mimicState);
        if (this.secondaryMimicState != null) {
            components.set(ArchDataComponents.SECONDARY_MIMIC_STATE.get(), this.secondaryMimicState);
        }
        if (getBlockState().getBlock() instanceof ArchBlock) {
            components.set(
                ArchDataComponents.BLOCK_SETTINGS.get(),
                new BlockSettingsData(
                    true,
                    getBlockState().getValue(ArchBlock.FACING),
                    getBlockState().getValue(ArchBlock.SPIN) & 3,
                    this.textureTransform
                )
            );
        }
    }
}
