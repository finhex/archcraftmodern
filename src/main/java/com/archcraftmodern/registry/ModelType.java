package com.archcraftmodern.registry;

/**
 * Supports both smooth triangulated Blender .obj meshes and crisp Blockbench .json models.
 * Both feed directly into DynamicArchModel for automatic UV sprite re-mapping & Iris LabPBR compliance.
 */
public enum ModelType {
    OBJ,
    BLOCKBENCH_JSON
}
