package com.archcraftmodern.datagen;

import com.archcraftmodern.ArchCraftModern;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.tags.ItemTagsProvider;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.data.ExistingFileHelper;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

public class ArchItemTagsProvider extends ItemTagsProvider {
    public static final TagKey<Item> GLOW_REAGENTS =
        TagKey.create(Registries.ITEM, ArchCraftModern.rl("glow_reagents"));

    public ArchItemTagsProvider(
        PackOutput output,
        CompletableFuture<HolderLookup.Provider> lookup,
        CompletableFuture<TagLookup<Block>> blockTags,
        @Nullable ExistingFileHelper helper
    ) {
        super(output, lookup, blockTags, ArchCraftModern.MOD_ID, helper);
    }

    @Override
    protected void addTags(HolderLookup.Provider provider) {
        tag(GLOW_REAGENTS).add(
            Items.GLOWSTONE_DUST
        );
    }
}
