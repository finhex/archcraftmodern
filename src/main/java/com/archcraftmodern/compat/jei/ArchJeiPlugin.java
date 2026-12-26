package com.archcraftmodern.compat.jei;

import com.archcraftmodern.ArchCraftModern;
import com.archcraftmodern.recipe.SawbenchRecipe;
import com.archcraftmodern.registry.ArchShapeRegistry;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

@JeiPlugin
public final class ArchJeiPlugin implements IModPlugin {
    @Override
    public ResourceLocation getPluginUid() {
        return ArchCraftModern.rl("jei_plugin");
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        registration.addRecipeCategories(new SawbenchRecipeCategory(registration.getJeiHelpers().getGuiHelper()));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        // Load live data-driven JSON Sawbench recipes (automatically reflects datapack edits to output_count/glow_ingredient/glow_count!)
        var level = Minecraft.getInstance().level;
        List<SawbenchRecipeCategory.SawbenchShapeRecipe> recipes = new ArrayList<>();
        for (SawbenchRecipe recipe : SawbenchRecipe.getAllRecipes(level)) {
            var entry = ArchShapeRegistry.get(recipe.shapeId());
            if (entry == null) continue;
            recipes.add(new SawbenchRecipeCategory.SawbenchShapeRecipe(
                recipe.shapeId(),
                entry.definition().displayName(),
                recipe.getGlowDisplayStacks(),
                recipe.glowCount(),
                recipe.outputCount()
            ));
        }
        registration.addRecipes(SawbenchRecipeCategory.RECIPE_TYPE, recipes);
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalyst(
            new ItemStack(ArchShapeRegistry.ARCHITECTS_SAWBENCH_ITEM.get()),
            SawbenchRecipeCategory.RECIPE_TYPE
        );
    }
}
