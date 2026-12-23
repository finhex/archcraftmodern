package com.archcraftmodern.compat.jei;

import com.archcraftmodern.ArchCraftModern;
import com.archcraftmodern.registry.ArchShapeRegistry;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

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
        // Single clean overview recipe showing how any vanilla or modded block shapes into 129 architectural forms
        var overview = new SawbenchRecipeCategory.SawbenchOverviewRecipe(
            List.of(Blocks.OAK_PLANKS, Blocks.STONE_BRICKS, Blocks.GLASS, Blocks.DEEPSLATE_BRICKS, Blocks.QUARTZ_BLOCK, Blocks.WHITE_CONCRETE),
            List.of("sloped_roof", "arch_diameter_1", "curved_glass_corner", "fluted_pillar", "slab", "detail_panel")
        );
        registration.addRecipes(SawbenchRecipeCategory.RECIPE_TYPE, List.of(overview));
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalyst(
            new ItemStack(ArchShapeRegistry.ARCHITECTS_SAWBENCH_ITEM.get()),
            SawbenchRecipeCategory.RECIPE_TYPE
        );
    }
}
