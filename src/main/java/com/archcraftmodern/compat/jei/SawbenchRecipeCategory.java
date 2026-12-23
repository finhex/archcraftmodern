package com.archcraftmodern.compat.jei;

import com.archcraftmodern.ArchCraftModern;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;

public class SawbenchRecipeCategory implements IRecipeCategory<SawbenchRecipeCategory.SawbenchOverviewRecipe> {
    public record SawbenchOverviewRecipe(List<Block> sampleMaterials, List<String> sampleShapeIds) {}

    public static final RecipeType<SawbenchOverviewRecipe> RECIPE_TYPE =
        RecipeType.create(ArchCraftModern.MOD_ID, "sawbench", SawbenchOverviewRecipe.class);

    private final IDrawable icon;
    private final ItemStack sawbenchStack;

    public SawbenchRecipeCategory(IGuiHelper guiHelper) {
        this.sawbenchStack = new ItemStack(ArchShapeRegistry.ARCHITECTS_SAWBENCH_ITEM.get());
        this.icon = guiHelper.createDrawableItemStack(sawbenchStack);
    }

    @Override
    public RecipeType<SawbenchOverviewRecipe> getRecipeType() {
        return RECIPE_TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("container.archcraftmodern.architects_sawbench");
    }

    @Override
    public int getWidth() {
        return 156;
    }

    @Override
    public int getHeight() {
        return 52;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, SawbenchOverviewRecipe recipe, IFocusGroup focuses) {
        List<ItemStack> inputs = new ArrayList<>();
        List<ItemStack> outputs = new ArrayList<>();

        for (int i = 0; i < recipe.sampleMaterials().size(); i++) {
            Block mat = recipe.sampleMaterials().get(i);
            inputs.add(new ItemStack(mat));
            String shapeId = recipe.sampleShapeIds().get(i % recipe.sampleShapeIds().size());
            var entry = ArchShapeRegistry.get(shapeId);
            if (entry != null) {
                ItemStack out = new ItemStack(entry.item().get(), entry.definition().outputCount());
                out.set(ArchDataComponents.MIMIC_STATE.get(), mat.defaultBlockState());
                outputs.add(out);
            }
        }
        if (inputs.isEmpty()) {
            inputs.add(new ItemStack(Blocks.OAK_PLANKS));
        }

        builder.addSlot(RecipeIngredientRole.INPUT, 15, 13).addItemStacks(inputs);
        builder.addSlot(RecipeIngredientRole.OUTPUT, 125, 13).addItemStacks(outputs);
    }

    @Override
    public void draw(SawbenchOverviewRecipe recipe, IRecipeSlotsView recipeSlotsView, GuiGraphics gfx, double mouseX, double mouseY) {
        // Dark-mode workstation card with crisp slate border
        gfx.fill(0, 0, getWidth(), getHeight(), 0xFF1A1F29);
        gfx.renderOutline(0, 0, getWidth(), getHeight(), 0xFF333D4E);

        // Input & Output recessed slot frames
        drawSlotFrame(gfx, 14, 12, false);
        drawSlotFrame(gfx, 124, 12, true);

        // Glowing arrows into & out of centered Sawbench workstation icon
        drawArrow(gfx, 44, 17);
        gfx.renderItem(sawbenchStack, 70, 13);
        drawArrow(gfx, 98, 17);

        // Clean centered caption
        var font = Minecraft.getInstance().font;
        String caption = "Any Full Block -> 129 Shapes";
        int w = font.width(caption);
        gfx.drawString(font, caption, (getWidth() - w) / 2, 39, 0xFF94A3B8, false);
    }

    private static void drawSlotFrame(GuiGraphics gfx, int x, int y, boolean accent) {
        gfx.fill(x - 2, y - 2, x + 20, y + 20, 0xFF131822);
        gfx.renderOutline(x - 2, y - 2, 22, 22, accent ? 0xFF3B82F6 : 0xFF2D3748);
        gfx.fill(x, y, x + 18, y + 18, 0xFF10141C);
    }

    private static void drawArrow(GuiGraphics gfx, int x, int y) {
        int color = 0xFF60A5FA;
        gfx.fill(x, y + 3, x + 9, y + 5, color);
        gfx.fill(x + 8, y + 1, x + 10, y + 7, color);
        gfx.fill(x + 10, y + 2, x + 11, y + 6, color);
        gfx.fill(x + 11, y + 3, x + 12, y + 5, color);
    }
}
