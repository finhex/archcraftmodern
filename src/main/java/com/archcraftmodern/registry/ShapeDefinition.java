package com.archcraftmodern.registry;

import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.function.Supplier;

/**
 * Plug-and-play descriptor for any architectural shape.
 * Registering one ShapeDefinition automatically wires Block, BlockItem, ArchBlockEntity membership,
 * Sawbench GUI tab placement, JEI recipes, exact 24-bit 6-face solidity profile for smart AUTO placement,
 * and all 6 NeoForge Datagen providers.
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
    boolean dualMaterial,
    int faceProfile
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
        this(id, displayName, category, modelType, modelPath, baseShape, baseShape, outputCount, symmetryMode, placementTurnOffset, banister, false, false, 0);
    }

    public ShapeDefinition(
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
        this(id, displayName, category, modelType, modelPath, baseShape, collisionShape, outputCount, symmetryMode, placementTurnOffset, banister, emissive, dualMaterial, 0);
    }

    /**
     * Quantized [0..15] flat mounting solidity on the given local face (precomputed from the 3D mesh).
     */
    public int faceSolidityNibble(Direction localDir) {
        int shift = switch (localDir) {
            case DOWN -> 0;
            case UP -> 4;
            case NORTH -> 8;
            case SOUTH -> 12;
            case WEST -> 16;
            case EAST -> 20;
        };
        return (faceProfile >>> shift) & 0xF;
    }

    /**
     * Normalized [0.0..1.0] flat mounting solidity on the given local face.
     */
    public float faceSolidity(Direction localDir) {
        return faceSolidityNibble(localDir) / 15.0f;
    }

    /**
     * Minimum quantized face solidity across all 6 local faces (used to detect near-full-cube cutouts).
     */
    public int minFaceSolidityNibble() {
        int min = 15;
        for (int s = 0; s < 24; s += 4) {
            int v = (faceProfile >>> s) & 0xF;
            if (v < min) min = v;
        }
        return min;
    }
}
