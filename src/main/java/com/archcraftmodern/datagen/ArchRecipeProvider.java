package com.archcraftmodern.datagen;

import com.archcraftmodern.registry.ArchShapeRegistry;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.RecipeProvider;
import net.minecraft.data.recipes.ShapedRecipeBuilder;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Items;

import java.util.concurrent.CompletableFuture;

public class ArchRecipeProvider extends RecipeProvider {
    public ArchRecipeProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookup) {
        super(output, lookup);
    }

    @Override
    protected void buildRecipes(RecipeOutput output) {
        ShapedRecipeBuilder.shaped(RecipeCategory.DECORATIONS, ArchShapeRegistry.ARCHITECTS_SAWBENCH.get())
            .pattern("ISP")
            .pattern("WWW")
            .pattern("W W")
            .define('I', Items.IRON_INGOT)
            .define('S', Items.STONECUTTER)
            .define('P', Items.PAPER)
            .define('W', ItemTags.PLANKS)
            .unlockedBy("has_iron", has(Items.IRON_INGOT))
            .save(output);

        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, ArchShapeRegistry.ARCHITECTS_WRENCH.get())
            .pattern(" I ")
            .pattern(" GI")
            .pattern("S  ")
            .define('I', Items.IRON_INGOT)
            .define('G', Items.GOLD_INGOT)
            .define('S', Items.STICK)
            .unlockedBy("has_sawbench", has(ArchShapeRegistry.ARCHITECTS_SAWBENCH.get()))
            .save(output);
    }
}
