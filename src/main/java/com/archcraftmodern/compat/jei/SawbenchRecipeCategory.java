package com.archcraftmodern.compat.jei;

import com.archcraftmodern.ArchCraftModern;
import com.archcraftmodern.client.screen.SawbenchScreen;
import com.archcraftmodern.registry.ArchDataComponents;
import com.archcraftmodern.registry.ArchShapeRegistry;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;

public class SawbenchRecipeCategory implements IRecipeCategory<SawbenchRecipeCategory.SawbenchShapeRecipe> {
    public record SawbenchShapeRecipe(String shapeId, String displayName, ItemStack[] glowStacks, int glowCost, int yield) {}

    public static final RecipeType<SawbenchShapeRecipe> RECIPE_TYPE =
        RecipeType.create(ArchCraftModern.MOD_ID, "sawbench", SawbenchShapeRecipe.class);

    private static final ResourceLocation SLOT_SPRITE =
        ResourceLocation.withDefaultNamespace("container/slot");

    private static final List<Block> SAMPLE_MATERIALS = List.of(
        Blocks.WHITE_CONCRETE,
        Blocks.OAK_PLANKS,
        Blocks.STONE_BRICKS,
        Blocks.QUARTZ_BLOCK,
        Blocks.DEEPSLATE_BRICKS,
        Blocks.GLASS,
        Blocks.COPPER_BLOCK,
        Blocks.SANDSTONE,
        Blocks.BRICKS,
        Blocks.DARK_OAK_PLANKS
    );

    private final IDrawable icon;
    private final ItemStack sawbenchStack;

    public SawbenchRecipeCategory(IGuiHelper guiHelper) {
        this.sawbenchStack = new ItemStack(ArchShapeRegistry.ARCHITECTS_SAWBENCH_ITEM.get());
        this.icon = guiHelper.createDrawableItemStack(sawbenchStack);
    }

    @Override
    public RecipeType<SawbenchShapeRecipe> getRecipeType() {
        return RECIPE_TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("container.archcraftmodern.architects_sawbench");
    }

    @Override
    public int getWidth() {
        return 160;
    }

    @Override
    public int getHeight() {
        return 54;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, SawbenchShapeRecipe recipe, IFocusGroup focuses) {
        var entry = ArchShapeRegistry.get(recipe.shapeId());
        if (entry == null) return;

        List<ItemStack> materials = new ArrayList<>();
        List<ItemStack> outputs = new ArrayList<>();
        int count = Math.max(1, recipe.yield());

        for (Block mat : SAMPLE_MATERIALS) {
            materials.add(new ItemStack(mat));
            ItemStack out = new ItemStack(entry.item().get(), count);
            out.set(ArchDataComponents.MIMIC_STATE.get(), mat.defaultBlockState());
            outputs.add(out);
        }

        if (recipe.glowCost() > 0) {
            List<ItemStack> glowInputs = List.of(new ItemStack(Items.GLOWSTONE_DUST, recipe.glowCost()));
            builder.addSlot(RecipeIngredientRole.INPUT, 11, 13).addItemStacks(materials);
            builder.addSlot(RecipeIngredientRole.INPUT, 41, 13).addItemStacks(glowInputs);
        } else {
            builder.addSlot(RecipeIngredientRole.INPUT, 24, 13).addItemStacks(materials);
        }
        builder.addSlot(RecipeIngredientRole.OUTPUT, 127, 13).addItemStacks(outputs);
    }

    @Override
    public void draw(SawbenchShapeRecipe recipe, IRecipeSlotsView recipeSlotsView, GuiGraphics gfx, double mouseX, double mouseY) {
        if (recipe.glowCost() > 0) {
            gfx.blitSprite(SLOT_SPRITE, 10, 12, 18, 18);
            SawbenchScreen.drawPlusSign(gfx, 31, 18, 0xFFB87800);
            gfx.blitSprite(SLOT_SPRITE, 40, 12, 18, 18);
            SawbenchScreen.drawVanillaArrow(gfx, 63, 16, true);
            gfx.renderItem(sawbenchStack, 81, 13);
            SawbenchScreen.drawVanillaArrow(gfx, 102, 16, true);
        } else {
            gfx.blitSprite(SLOT_SPRITE, 23, 12, 18, 18);
            SawbenchScreen.drawVanillaArrow(gfx, 48, 16, true);
            gfx.renderItem(sawbenchStack, 72, 13);
            SawbenchScreen.drawVanillaArrow(gfx, 96, 16, true);
        }
        SawbenchScreen.drawVanillaRecessedBox(gfx, 122, 8, 26, 26);

        var font = Minecraft.getInstance().font;
        String suffix = recipe.glowCost() > 0
            ? (" (" + recipe.yield() + "x • " + recipe.glowCost() + " Glow)")
            : (" (" + recipe.yield() + "x)");
        String caption = recipe.displayName() + suffix;
        if (font.width(caption) > getWidth() - 4) {
            caption = font.plainSubstrByWidth(recipe.displayName(), Math.max(24, getWidth() - font.width(suffix) - 10)) + "..." + suffix;
        }
        int w = font.width(caption);
        gfx.drawString(font, caption, (getWidth() - w) / 2, 41, 0xFF404040, false);
    }
}
