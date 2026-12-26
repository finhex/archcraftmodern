package com.archcraftmodern.datagen;

import com.archcraftmodern.ArchCraftModern;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.DataGenerator;
import net.minecraft.data.PackOutput;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.data.ExistingFileHelper;
import net.neoforged.neoforge.data.event.GatherDataEvent;

import java.util.concurrent.CompletableFuture;

@EventBusSubscriber(modid = ArchCraftModern.MOD_ID)
public final class DataGenerators {
    @SubscribeEvent
    public static void gatherData(GatherDataEvent event) {
        DataGenerator gen = event.getGenerator();
        PackOutput output = gen.getPackOutput();
        ExistingFileHelper helper = event.getExistingFileHelper();
        CompletableFuture<HolderLookup.Provider> lookup = event.getLookupProvider();

        // Client Providers
        gen.addProvider(event.includeClient(), new ArchBlockStateProvider(output, helper));
        gen.addProvider(event.includeClient(), new ArchItemModelProvider(output, helper));
        gen.addProvider(event.includeClient(), new ArchLanguageProvider(output));

        // Server Providers
        gen.addProvider(event.includeServer(), new ArchLootTableProvider(output, lookup));
        ArchBlockTagsProvider blockTags = gen.addProvider(event.includeServer(), new ArchBlockTagsProvider(output, lookup, helper));
        gen.addProvider(event.includeServer(), new ArchItemTagsProvider(output, lookup, blockTags.contentsGetter(), helper));
        gen.addProvider(event.includeServer(), new ArchRecipeProvider(output, lookup));
    }
}
