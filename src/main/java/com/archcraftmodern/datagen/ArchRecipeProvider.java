package com.archcraftmodern.datagen;

import com.archcraftmodern.ArchCraftModern;
import com.archcraftmodern.recipe.SawbenchRecipe;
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

        ShapedRecipeBuilder.shaped(RecipeCategory.DECORATIONS, ArchShapeRegistry.ARCHITECTS_TOOL_WORKBENCH.get())
            .pattern("GPG")
            .pattern("ICI")
            .pattern("W W")
            .define('G', Items.GOLD_INGOT)
            .define('P', Items.PAPER)
            .define('I', Items.IRON_INGOT)
            .define('C', Items.CRAFTING_TABLE)
            .define('W', ItemTags.PLANKS)
            .unlockedBy("has_sawbench", has(ArchShapeRegistry.ARCHITECTS_SAWBENCH.get()))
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

        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, ArchShapeRegistry.ARCHITECTS_BRUSH.get())
            .pattern(" WW")
            .pattern(" GW")
            .pattern("S  ")
            .define('W', ItemTags.WOOL)
            .define('G', Items.GOLD_INGOT)
            .define('S', Items.STICK)
            .unlockedBy("has_sawbench", has(ArchShapeRegistry.ARCHITECTS_SAWBENCH.get()))
            .save(output);

        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, ArchShapeRegistry.ARCHITECTS_COPIER.get())
            .pattern(" PL")
            .pattern(" GI")
            .pattern("S  ")
            .define('P', Items.PAPER)
            .define('L', Items.LAPIS_LAZULI)
            .define('G', Items.GOLD_INGOT)
            .define('I', Items.IRON_INGOT)
            .define('S', Items.STICK)
            .unlockedBy("has_sawbench", has(ArchShapeRegistry.ARCHITECTS_SAWBENCH.get()))
            .save(output);

        // Emit data-driven JSON Sawbench recipes for ALL 129 architectural shapes
        // Generated to data/archcraftmodern/recipe/sawbench/<shape_id>.json so datapacks can edit yield, glow_ingredient, and glow_count!
        for (var entry : ArchShapeRegistry.all()) {
            var def = entry.definition();
            SawbenchRecipe recipe = SawbenchRecipe.defaultFor(def);
            output.accept(ArchCraftModern.rl("sawbench/" + def.id()), recipe, null);
        }
    }
}
