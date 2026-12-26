package com.archcraftmodern.datagen;

import com.archcraftmodern.registry.ArchDataComponents;
import com.archcraftmodern.registry.ArchShapeRegistry;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.data.loot.BlockLootSubProvider;
import net.minecraft.data.loot.LootTableProvider;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.CopyComponentsFunction;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Generates block loot tables using CopyComponentsFunction (MIMIC_STATE & SECONDARY_MIMIC_STATE)
 * so breaking any architectural block preserves its exact mimicked material.
 */
public class ArchLootTableProvider extends LootTableProvider {
    public ArchLootTableProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookup) {
        super(output, Set.of(), List.of(new SubProviderEntry(ArchBlockLoot::new, LootContextParamSets.BLOCK)), lookup);
    }

    private static final class ArchBlockLoot extends BlockLootSubProvider {
        ArchBlockLoot(HolderLookup.Provider registries) {
            super(Set.of(), FeatureFlags.REGISTRY.allFlags(), registries);
        }

        @Override
        protected void generate() {
            dropSelf(ArchShapeRegistry.ARCHITECTS_SAWBENCH.get());
            dropSelf(ArchShapeRegistry.ARCHITECTS_TOOL_WORKBENCH.get());

            for (var entry : ArchShapeRegistry.all()) {
                Block block = entry.block().get();
                add(block, LootTable.lootTable().withPool(
                    applyExplosionCondition(block, LootPool.lootPool()
                        .setRolls(ConstantValue.exactly(1))
                        .add(LootItem.lootTableItem(block)
                            .apply(CopyComponentsFunction.copyComponents(CopyComponentsFunction.Source.BLOCK_ENTITY)
                                .include(ArchDataComponents.MIMIC_STATE.get())
                                .include(ArchDataComponents.SECONDARY_MIMIC_STATE.get())
                                .include(ArchDataComponents.BLOCK_SETTINGS.get()))))
                ));
            }
        }

        @Override
        protected Iterable<Block> getKnownBlocks() {
            List<Block> list = new ArrayList<>();
            list.add(ArchShapeRegistry.ARCHITECTS_SAWBENCH.get());
            list.add(ArchShapeRegistry.ARCHITECTS_TOOL_WORKBENCH.get());
            ArchShapeRegistry.all().forEach(s -> list.add(s.block().get()));
            return list;
        }
    }
}
