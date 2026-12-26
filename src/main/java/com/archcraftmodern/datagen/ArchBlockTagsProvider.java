package com.archcraftmodern.datagen;

import com.archcraftmodern.ArchCraftModern;
import com.archcraftmodern.registry.ArchShapeRegistry;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.data.BlockTagsProvider;
import net.neoforged.neoforge.common.data.ExistingFileHelper;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

public class ArchBlockTagsProvider extends BlockTagsProvider {
    public static final TagKey<Block> VALID_MATERIALS =
        BlockTags.create(ArchCraftModern.rl("valid_materials"));

    public ArchBlockTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookup, @Nullable ExistingFileHelper helper) {
        super(output, lookup, ArchCraftModern.MOD_ID, helper);
    }

    @Override
    protected void addTags(HolderLookup.Provider provider) {
        tag(VALID_MATERIALS)
            .addTag(BlockTags.PLANKS)
            .addTag(BlockTags.LOGS)
            .addTag(BlockTags.TERRACOTTA)
            .addTag(BlockTags.WOOL)
            .addTag(BlockTags.STONE_BRICKS)
            .addTag(Tags.Blocks.CONCRETES)
            .addTag(Tags.Blocks.GLASS_BLOCKS)
            .addTag(Tags.Blocks.STONES)
            .add(Blocks.QUARTZ_BLOCK, Blocks.SMOOTH_QUARTZ, Blocks.SEA_LANTERN, Blocks.GLOWSTONE, Blocks.DEEPSLATE_TILES);

        tag(BlockTags.MINEABLE_WITH_AXE).add(
            ArchShapeRegistry.ARCHITECTS_SAWBENCH.get(),
            ArchShapeRegistry.ARCHITECTS_TOOL_WORKBENCH.get()
        );

        var pickaxe = tag(BlockTags.MINEABLE_WITH_PICKAXE);
        var axe = tag(BlockTags.MINEABLE_WITH_AXE);
        for (var entry : ArchShapeRegistry.all()) {
            pickaxe.add(entry.block().get());
            axe.add(entry.block().get());
        }
    }
}
