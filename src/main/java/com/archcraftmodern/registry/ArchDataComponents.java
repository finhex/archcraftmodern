package com.archcraftmodern.registry;

import com.archcraftmodern.ArchCraftModern;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Minecraft 1.21+ Data Components replacing legacy NBT for mimicked BlockStates.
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

    private ArchDataComponents() {}
}
