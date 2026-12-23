package com.archcraftmodern.client.model;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.util.GsonHelper;
import net.neoforged.neoforge.client.model.geometry.IGeometryBakingContext;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.client.model.geometry.IUnbakedGeometry;
import net.neoforged.neoforge.client.model.obj.ObjLoader;
import net.neoforged.neoforge.client.model.obj.ObjModel;

import java.util.function.Function;

/**
 * Custom NeoForge IGeometryLoader ("archcraftmodern:dynamic_obj") wrapping ObjLoader
 * so every registered .obj shape automatically bakes into a DynamicArchModel.
 */
public final class ArchObjGeometryLoader implements IGeometryLoader<ArchObjGeometryLoader.DynamicObjGeometry> {
    public static final ArchObjGeometryLoader INSTANCE = new ArchObjGeometryLoader();

    @Override
    public DynamicObjGeometry read(JsonObject json, JsonDeserializationContext ctx) {
        String shapeId = GsonHelper.getAsString(json, "shape_id");
        // Delegate parsing directly to NeoForge ObjLoader so all standard OBJ properties
        // (model, flip_v, automatic_culling, shade_quads, emissive_ambient) are handled natively.
        ObjModel objModel = ObjLoader.INSTANCE.read(json, ctx);
        return new DynamicObjGeometry(shapeId, objModel);
    }

    public record DynamicObjGeometry(String shapeId, ObjModel objModel) implements IUnbakedGeometry<DynamicObjGeometry> {
        @Override
        public BakedModel bake(
            IGeometryBakingContext context,
            ModelBaker baker,
            Function<Material, TextureAtlasSprite> spriteGetter,
            ModelState modelState,
            ItemOverrides overrides
        ) {
            BakedModel bakedBase = objModel.bake(context, baker, spriteGetter, modelState, overrides);
            return new DynamicArchModel(shapeId, bakedBase);
        }
    }
}
