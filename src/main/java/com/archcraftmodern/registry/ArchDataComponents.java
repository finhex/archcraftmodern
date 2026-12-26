package com.archcraftmodern.registry;

import com.archcraftmodern.ArchCraftModern;
import com.archcraftmodern.item.BlockSettingsData;
import com.archcraftmodern.item.CopiedBlockData;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Minecraft 1.21+ Data Components replacing legacy NBT for mimicked BlockStates,
 * 1-stack tool internal storage, Architect's Copier snapshots, and Tool Workbench baked block settings.
 */
public final class ArchDataComponents {
    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
        DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ArchCraftModern.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BlockState>> MIMIC_STATE =
        DATA_COMPONENTS.registerComponentType("mimic_state", builder -> builder
            .persistent(BlockState.CODEC)
            .networkSynchronized(ByteBufCodecs.fromCodec(BlockState.CODEC)));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BlockState>> SECONDARY_MIMIC_STATE =
        DATA_COMPONENTS.registerComponentType("secondary_mimic_state", builder -> builder
            .persistent(BlockState.CODEC)
            .networkSynchronized(ByteBufCodecs.fromCodec(BlockState.CODEC)));

    /** 1-stack internal pouch slot shared by all Architect tools (acts as 2nd hand; falls back to Off-Hand when empty). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> TOOL_INVENTORY =
        DATA_COMPONENTS.registerComponentType("tool_inventory", builder -> builder
            .persistent(ItemContainerContents.CODEC)
            .networkSynchronized(ItemContainerContents.STREAM_CODEC));

    /** Copied ArchBlock snapshot stored on the Architect's Copier tool. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CopiedBlockData>> COPIED_BLOCK_DATA =
        DATA_COMPONENTS.registerComponentType("copied_block_data", builder -> builder
            .persistent(CopiedBlockData.CODEC)
            .networkSynchronized(CopiedBlockData.STREAM_CODEC));

    /** Baked Orientation + Texture Transform settings applied by the Architect's Tool Workbench (and saved on tools). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BlockSettingsData>> BLOCK_SETTINGS =
        DATA_COMPONENTS.registerComponentType("block_settings", builder -> builder
            .persistent(BlockSettingsData.CODEC)
            .networkSynchronized(BlockSettingsData.STREAM_CODEC));

    private ArchDataComponents() {}
}
