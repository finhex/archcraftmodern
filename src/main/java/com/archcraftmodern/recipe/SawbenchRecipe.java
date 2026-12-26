package com.archcraftmodern.recipe;

import com.archcraftmodern.menu.SawbenchMenu;
import com.archcraftmodern.registry.ArchDataComponents;
import com.archcraftmodern.registry.ArchShapeRegistry;
import com.archcraftmodern.registry.ShapeDefinition;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Data-driven JSON recipe for the Architect's Sawbench (type: "archcraftmodern:sawbench").
 * Modpacks and datapacks can customize output_count, glow_ingredient, and glow_count per shape
 * under data/archcraftmodern/recipe/sawbench/<shape_id>.json.
 */
public record SawbenchRecipe(
    String shapeId,
    int outputCount,
    Ingredient glowIngredient,
    int glowCount
) implements Recipe<SawbenchRecipe.SawbenchRecipeInput> {

    public record SawbenchRecipeInput(ItemStack material, ItemStack glow) implements RecipeInput {
        @Override
        public ItemStack getItem(int index) {
            return switch (index) {
                case 0 -> material;
                case 1 -> glow;
                default -> ItemStack.EMPTY;
            };
        }

        @Override
        public int size() {
            return 2;
        }
    }

    public SawbenchRecipe {
        outputCount = Math.max(1, outputCount);
        glowCount = Math.max(0, glowCount);
        glowIngredient = glowCount > 0 ? Ingredient.of(Items.GLOWSTONE_DUST) : Ingredient.EMPTY;
    }

    public boolean requiresGlow() {
        return glowCount > 0;
    }

    public boolean matchesGlow(ItemStack stack) {
        if (stack.isEmpty() || glowCount <= 0) return false;
        return stack.is(Items.GLOWSTONE_DUST);
    }

    public ItemStack[] getGlowDisplayStacks() {
        if (glowCount <= 0) return new ItemStack[0];
        return defaultGlowStacks();
    }

    @Override
    public boolean matches(SawbenchRecipeInput input, Level level) {
        if (input.material().isEmpty() || !SawbenchMenu.isValidMaterial(input.material())) {
            return false;
        }
        if (glowCount <= 0) {
            return true;
        }
        return matchesGlow(input.glow()) && input.glow().getCount() >= glowCount;
    }

    @Override
    public ItemStack assemble(SawbenchRecipeInput input, HolderLookup.Provider registries) {
        return createResult(input.material());
    }

    public ItemStack createResult(ItemStack material) {
        var entry = ArchShapeRegistry.get(shapeId);
        if (entry == null || material.isEmpty() || !(material.getItem() instanceof BlockItem bi)) {
            return ItemStack.EMPTY;
        }
        ItemStack out = new ItemStack(entry.item().get(), Math.max(1, outputCount));
        out.set(ArchDataComponents.MIMIC_STATE.get(), bi.getBlock().defaultBlockState());
        return out;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return true;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        var entry = ArchShapeRegistry.get(shapeId);
        return entry != null ? new ItemStack(entry.item().get(), Math.max(1, outputCount)) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack getToastSymbol() {
        return new ItemStack(ArchShapeRegistry.ARCHITECTS_SAWBENCH_ITEM.get());
    }

    @Override
    public boolean isSpecial() {
        return true;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ArchShapeRegistry.SAWBENCH_RECIPE_SERIALIZER.get();
    }

    @Override
    public RecipeType<?> getType() {
        return ArchShapeRegistry.SAWBENCH_RECIPE_TYPE.get();
    }

    public static int defaultGlowCost(ShapeDefinition def) {
        if (def == null || !def.emissive()) return 0;
        return switch (def.id()) {
            case "glow_square", "glow_slope_b_start", "glow_slope_c_1" -> 4;
            case "glow_slope_a_start", "glow_slope_c_2" -> 3;
            case "glow_roof_tile", "glow_slab", "glow_slope_b_middle", "glow_slope_c_3" -> 2;
            case "glow_slope_a_end", "glow_slope_b_end", "glow_slope_c_4" -> 1;
            default -> {
                int out = Math.max(1, def.outputCount());
                if (out >= 4) yield 1;
                if (out >= 2) yield 2;
                yield def.minFaceSolidityNibble() >= 14 ? 4 : 3;
            }
        };
    }

    public static SawbenchRecipe defaultFor(ShapeDefinition def) {
        int gc = defaultGlowCost(def);
        Ingredient ing = gc > 0 ? Ingredient.of(Items.GLOWSTONE_DUST) : Ingredient.EMPTY;
        return new SawbenchRecipe(def.id(), Math.max(1, def.outputCount()), ing, gc);
    }

    public static boolean isDefaultGlowReagent(ItemStack stack) {
        return !stack.isEmpty() && stack.is(Items.GLOWSTONE_DUST);
    }

    public static ItemStack[] defaultGlowStacks() {
        return new ItemStack[] {
            new ItemStack(Items.GLOWSTONE_DUST)
        };
    }

    public static SawbenchRecipe findForShape(@Nullable Level level, String shapeId) {
        if (level != null) {
            for (RecipeHolder<SawbenchRecipe> holder : level.getRecipeManager().getAllRecipesFor(ArchShapeRegistry.SAWBENCH_RECIPE_TYPE.get())) {
                SawbenchRecipe recipe = holder.value();
                if (recipe.shapeId().equals(shapeId)) {
                    return recipe;
                }
            }
        }
        var entry = ArchShapeRegistry.get(shapeId);
        if (entry != null) {
            return defaultFor(entry.definition());
        }
        return new SawbenchRecipe(shapeId, 1, Ingredient.EMPTY, 0);
    }

    public static List<SawbenchRecipe> getAllRecipes(@Nullable Level level) {
        Map<String, SawbenchRecipe> byShape = new LinkedHashMap<>();
        for (var entry : ArchShapeRegistry.all()) {
            byShape.put(entry.definition().id(), defaultFor(entry.definition()));
        }
        if (level != null) {
            for (RecipeHolder<SawbenchRecipe> holder : level.getRecipeManager().getAllRecipesFor(ArchShapeRegistry.SAWBENCH_RECIPE_TYPE.get())) {
                SawbenchRecipe recipe = holder.value();
                if (ArchShapeRegistry.get(recipe.shapeId()) != null) {
                    byShape.put(recipe.shapeId(), recipe);
                }
            }
        }
        return new ArrayList<>(byShape.values());
    }

    public static boolean isAnyGlowReagent(@Nullable Level level, ItemStack stack) {
        return isDefaultGlowReagent(stack);
    }

    public static final class Serializer implements RecipeSerializer<SawbenchRecipe> {
        public static final MapCodec<SawbenchRecipe> CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
            Codec.STRING.fieldOf("shape").forGetter(SawbenchRecipe::shapeId),
            Codec.INT.optionalFieldOf("output_count", 1).forGetter(SawbenchRecipe::outputCount),
            Ingredient.CODEC.optionalFieldOf("glow_ingredient", Ingredient.EMPTY).forGetter(SawbenchRecipe::glowIngredient),
            Codec.INT.optionalFieldOf("glow_count", 0).forGetter(SawbenchRecipe::glowCount)
        ).apply(inst, SawbenchRecipe::new));

        public static final StreamCodec<RegistryFriendlyByteBuf, SawbenchRecipe> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, SawbenchRecipe::shapeId,
            ByteBufCodecs.VAR_INT, SawbenchRecipe::outputCount,
            Ingredient.CONTENTS_STREAM_CODEC, SawbenchRecipe::glowIngredient,
            ByteBufCodecs.VAR_INT, SawbenchRecipe::glowCount,
            SawbenchRecipe::new
        );

        @Override
        public MapCodec<SawbenchRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, SawbenchRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
