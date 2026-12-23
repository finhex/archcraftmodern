package com.archcraftmodern.registry;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.function.Supplier;

/**
 * Plug-and-play descriptor for any architectural shape.
 * Registering one ShapeDefinition automatically wires Block, BlockItem, ArchBlockEntity membership,
 * Sawbench GUI tab placement, JEI recipes, and all 6 NeoForge Datagen providers.
 */
public record ShapeDefinition(
    String id,
    String displayName,
    ShapeCategory category,
    ModelType modelType,
    ResourceLocation modelPath,
    Supplier<VoxelShape> baseShape,
    Supplier<VoxelShape> collisionShape,
    int outputCount,
    SymmetryMode symmetryMode,
    int placementTurnOffset,
    boolean banister,
    boolean emissive,
    boolean dualMaterial
) {
    public ShapeDefinition(
        String id,
        String displayName,
        ShapeCategory category,
        ModelType modelType,
        ResourceLocation modelPath,
        Supplier<VoxelShape> baseShape,
        int outputCount,
        SymmetryMode symmetryMode,
        int placementTurnOffset,
        boolean banister
    ) {
        this(id, displayName, category, modelType, modelPath, baseShape, baseShape, outputCount, symmetryMode, placementTurnOffset, banister, false, false);
    }
}
