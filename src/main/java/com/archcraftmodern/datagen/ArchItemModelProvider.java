package com.archcraftmodern.datagen;

import com.archcraftmodern.ArchCraftModern;
import com.archcraftmodern.registry.ArchShapeRegistry;
import net.minecraft.data.PackOutput;
import net.neoforged.neoforge.client.model.generators.ItemModelProvider;
import net.neoforged.neoforge.common.data.ExistingFileHelper;

public class ArchItemModelProvider extends ItemModelProvider {
    public ArchItemModelProvider(PackOutput output, ExistingFileHelper helper) {
        super(output, ArchCraftModern.MOD_ID, helper);
    }

    @Override
    protected void registerModels() {
        // BlockItem models for the Sawbench and all 129 shapes are emitted directly by ArchBlockStateProvider.
        basicItem(ArchShapeRegistry.ARCHITECTS_WRENCH.get());
        basicItem(ArchShapeRegistry.ARCHITECTS_BRUSH.get());
        basicItem(ArchShapeRegistry.ARCHITECTS_COPIER.get());
    }
}
