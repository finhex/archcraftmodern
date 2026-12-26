package com.archcraftmodern.datagen;

import com.archcraftmodern.ArchCraftModern;
import com.archcraftmodern.registry.ArchShapeRegistry;
import com.archcraftmodern.registry.ModelType;
import com.google.gson.JsonObject;
import net.minecraft.data.PackOutput;
import net.neoforged.neoforge.client.model.generators.BlockStateProvider;
import net.neoforged.neoforge.client.model.generators.CustomLoaderBuilder;
import net.neoforged.neoforge.client.model.generators.ModelFile;
import net.neoforged.neoforge.common.data.ExistingFileHelper;

public class ArchBlockStateProvider extends BlockStateProvider {
    public ArchBlockStateProvider(PackOutput output, ExistingFileHelper helper) {
        super(output, ArchCraftModern.MOD_ID, helper);
    }

    @Override
    protected void registerStatesAndModels() {
        // 1. Architect's Sawbench & Tool Workbench horizontal rotations + matching BlockItem models
        ModelFile sawbenchModel = models().getExistingFile(modLoc("block/architects_sawbench"));
        horizontalBlock(ArchShapeRegistry.ARCHITECTS_SAWBENCH.get(), sawbenchModel);
        simpleBlockItem(ArchShapeRegistry.ARCHITECTS_SAWBENCH.get(), sawbenchModel);

        ModelFile toolWorkbenchModel = models().getExistingFile(modLoc("block/architects_tool_workbench"));
        horizontalBlock(ArchShapeRegistry.ARCHITECTS_TOOL_WORKBENCH.get(), toolWorkbenchModel);
        simpleBlockItem(ArchShapeRegistry.ARCHITECTS_TOOL_WORKBENCH.get(), toolWorkbenchModel);

        // 2. Loop over every shape in ArchShapeRegistry automatically (single compact blockstate;
        //    DynamicArchModel applies exact 24-orientation ArchOrientation transforms matching VoxelShape 1:1!)
        for (var entry : ArchShapeRegistry.all()) {
            var def = entry.definition();
            String modelLoc = def.modelType() == ModelType.OBJ
                ? def.modelPath().toString()
                : ArchCraftModern.rl("models/block/shapes/" + def.id() + ".obj").toString();

            ModelFile model = models().getBuilder("block/" + def.id())
                // Inherit standard Minecraft block/block display transforms (3D isometric GUI, hand scale, ground)
                .parent(models().getExistingFile(mcLoc("block/block")))
                .customLoader((builder, existingFileHelper) ->
                    new CustomLoaderBuilder<>(ArchCraftModern.rl("dynamic_obj"), builder, existingFileHelper, false) {
                        @Override
                        public JsonObject toJson(JsonObject json) {
                            JsonObject out = super.toJson(json);
                            out.addProperty("shape_id", def.id());
                            out.addProperty("model", modelLoc);
                            out.addProperty("flip_v", true);
                            out.addProperty("automatic_culling", false);
                            out.addProperty("shade_quads", true);
                            // Prevent non-emissive OBJ blocks from glowing fullbright at night!
                            out.addProperty("emissive_ambient", def.emissive());
                            return out;
                        }
                    })
                .end();

            simpleBlock(entry.block().get(), model);
            simpleBlockItem(entry.block().get(), model);
        }
    }
}
