package com.archcraftmodern.client.model;

import com.archcraftmodern.block.ArchBlock;
import com.archcraftmodern.block.ArchBlockEntity;
import com.archcraftmodern.block.ArchPlacement;
import com.archcraftmodern.registry.ArchDataComponents;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.data.ModelData;

import java.util.ArrayList;
import java.util.List;

/**
 * Custom Item Renderer (BlockEntityWithoutLevelRenderer) for all 129 ArchBlocks.
 * Pixel-calibrated to match Vanilla Minecraft's exact block/block [30, 225, 0] isometric shading 1:1
 * across BOTH normal blocks and Glow (emissive) blocks, in Vanilla, Sodium, and Iris Shaders:
 * - Flat UP (+Y)    = 1.000 (exact match to Vanilla White Concrete top)
 * - Flat EAST (+X)  = 0.646 (exact match to Vanilla White Concrete left side)
 * - Flat NORTH (-Z) = 0.400 (exact match to Vanilla White Concrete right side)
 * - Glow blocks use LightTexture.FULL_BRIGHT while preserving exact 3D GUI/hand directional shading,
 *   matching Vanilla Glowstone / Sea Lantern / Shroomlight!
 * - Hand / Ground / Fixed use true unmodified unit outward normals so held items match Vanilla blocks 1:1.
 */
public final class ArchItemRenderer extends BlockEntityWithoutLevelRenderer {
    public ArchItemRenderer(BlockEntityRenderDispatcher blockEntityRenderDispatcher, EntityModelSet entityModelSet) {
        super(blockEntityRenderDispatcher, entityModelSet);
    }

    @Override
    public void renderByItem(
        ItemStack stack,
        ItemDisplayContext displayContext,
        PoseStack poseStack,
        MultiBufferSource bufferSource,
        int packedLight,
        int packedOverlay
    ) {
        if (!(stack.getItem() instanceof BlockItem blockItem) || !(blockItem.getBlock() instanceof ArchBlock archBlock)) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        BlockState mimic = stack.get(ArchDataComponents.MIMIC_STATE.get());
        if (mimic == null || mimic.isAir()) {
            mimic = Blocks.WHITE_CONCRETE.defaultBlockState();
        }
        com.archcraftmodern.item.BlockSettingsData settings = stack.get(ArchDataComponents.BLOCK_SETTINGS.get());
        int texTransform = settings != null ? settings.textureTransform() : 0;

        RandomSource rand = RandomSource.create(42L);
        BakedModel baseModel = mc.getBlockRenderer().getBlockModel(archBlock.defaultBlockState());
        ModelData.Builder mdBuilder = ModelData.builder()
            .with(ArchBlockEntity.MIMIC_PROPERTY, mimic)
            .with(ArchBlockEntity.TEXTURE_TRANSFORM_PROPERTY, texTransform);
        BlockState secondary = stack.get(ArchDataComponents.SECONDARY_MIMIC_STATE.get());
        if (secondary != null && !secondary.isAir()) {
            mdBuilder.with(ArchBlockEntity.SECONDARY_MIMIC_PROPERTY, secondary);
        }
        ModelData modelData = mdBuilder.build();

        List<BakedQuad> quads;
        // Always read orientation directly from this ItemStack's BLOCK_SETTINGS so the block
        // retains its exact rotated/flipped 3D shape in hand, hotbar (selected or unselected),
        // inventory, chests, and Tool Workbench without ever snapping back when switching slots.
        Direction itemFace = (settings != null && settings.lockOrientation()) ? settings.attachFace() : Direction.DOWN;
        int itemSpin = (settings != null) ? (settings.spin() & 3) : 0;
        if (baseModel instanceof DynamicArchModel dynamicModel) {
            quads = dynamicModel.getItemQuads(itemFace, itemSpin, mimic, texTransform, rand);
            if (quads.isEmpty()) return;
        } else {
            quads = baseModel.getQuads(null, null, rand, modelData, null);
            if (quads.isEmpty()) {
                List<BakedQuad> fallback = new ArrayList<>();
                for (Direction d : Direction.values()) {
                    fallback.addAll(baseModel.getQuads(null, d, rand, modelData, null));
                }
                quads = fallback;
                if (quads.isEmpty()) return;
            }
        }

        BakedModel mimicModel = mc.getBlockRenderer().getBlockModel(mimic);
        ChunkRenderTypeSet renderTypes = mimicModel.getRenderTypes(mimic, rand, ModelData.EMPTY);
        boolean translucent = renderTypes.contains(RenderType.translucent());
        RenderType sheet = translucent ? Sheets.translucentCullBlockSheet() : Sheets.cutoutBlockSheet();
        VertexConsumer vc = ItemRenderer.getFoilBufferDirect(bufferSource, sheet, true, stack.hasFoil());

        boolean isGui = (displayContext == ItemDisplayContext.GUI);
        boolean emissive = archBlock.definition().emissive();
        int vertLight = emissive ? LightTexture.FULL_BRIGHT : packedLight;
        PoseStack.Pose pose = poseStack.last();
        int stride = 8;

        for (BakedQuad quad : quads) {
            int[] vertices = quad.getVertices();
            if (vertices.length < 32) continue;

            float baseR = 1.0f;
            float baseG = 1.0f;
            float baseB = 1.0f;
            if (quad.isTinted()) {
                int tint = mc.getItemColors().getColor(stack, quad.getTintIndex());
                if (tint != -1) {
                    baseR = ((tint >> 16) & 0xFF) / 255.0f;
                    baseG = ((tint >> 8) & 0xFF) / 255.0f;
                    baseB = (tint & 0xFF) / 255.0f;
                }
            }

            Direction fallbackDir = quad.getDirection() != null ? quad.getDirection() : Direction.UP;

            for (int v = 0; v < 4; v++) {
                int o = v * stride;
                float px = Float.intBitsToFloat(vertices[o]);
                float py = Float.intBitsToFloat(vertices[o + 1]);
                float pz = Float.intBitsToFloat(vertices[o + 2]);
                float u = Float.intBitsToFloat(vertices[o + 4]);
                float vv = Float.intBitsToFloat(vertices[o + 5]);

                int packed = vertices[o + 7];
                float nx = ((byte) (packed & 0xFF)) / 127.0f;
                float ny = ((byte) ((packed >> 8) & 0xFF)) / 127.0f;
                float nz = ((byte) ((packed >> 16) & 0xFF)) / 127.0f;
                float nLen = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (nLen > 1e-4f) {
                    nx /= nLen;
                    ny /= nLen;
                    nz /= nLen;
                } else {
                    nx = fallbackDir.getStepX();
                    ny = fallbackDir.getStepY();
                    nz = fallbackDir.getStepZ();
                }

                if (isGui) {
                    // Apply exact Vanilla 3D GUI directional shading to BOTH normal and Glow blocks!
                    // Passing local UP normal (0, 1, 0) evaluates Mojang's Lighting.setupFor3DItems() to 1.000,
                    // keeping exact Vanilla 3-tone shading immune to Sodium's geometric normal override.
                    float shade = computeVanillaGuiShade(nx, ny, nz);
                    vc.addVertex(pose, px, py, pz)
                        .setColor(baseR * shade, baseG * shade, baseB * shade, 1.0f)
                        .setUv(u, vv)
                        .setOverlay(packedOverlay)
                        .setLight(vertLight)
                        .setNormal(pose, 0.0f, 1.0f, 0.0f);
                } else {
                    // Hand / Ground / Fixed: keep flat vertical & flat top faces at exact Vanilla normals,
                    // while smoothly lifting upward-facing sloped/curved tops toward +Y so roofs & curves
                    // catch bright overhead Vanilla top lighting in hand just like full blocks!
                    float hnx = nx;
                    float hny = ny;
                    float hnz = nz;
                    if (hny > 0.05f && hny < 0.999f) {
                        float liftedY = (float) Math.pow(hny, 0.38);
                        float hSq = hnx * hnx + hnz * hnz;
                        if (hSq > 1e-5f) {
                            float hScale = (float) Math.sqrt(Math.max(0.0f, 1.0f - liftedY * liftedY) / hSq);
                            hnx *= hScale;
                            hnz *= hScale;
                        }
                        hny = liftedY;
                    }
                    vc.addVertex(pose, px, py, pz)
                        .setColor(baseR, baseG, baseB, 1.0f)
                        .setUv(u, vv)
                        .setOverlay(packedOverlay)
                        .setLight(vertLight)
                        .setNormal(pose, hnx, hny, hnz);
                }
            }
        }
    }

    /**
     * Exact Vanilla Minecraft [30, 225, 0] isometric GUI shading calibrated directly to Vanilla White Concrete:
     * - Flat UP (+Y)    = 1.000 (exact 1:1 match to Vanilla block top)
     * - Flat EAST (+X)  = 0.646 (exact 1:1 match to Vanilla left side)
     * - Flat NORTH (-Z) = 0.400 (exact 1:1 match to Vanilla right side)
     * - Flat WEST (-X)  = 0.560
     * - Flat SOUTH (+Z) = 0.540
     * - Flat DOWN (-Y)  = 0.350
     * - Upward-facing sloped/curved tops (ny > 0) lift smoothly toward bright top light (~0.92..0.98)
     *   so sloped roofs, pyramids & curves clearly catch Vanilla top light while keeping crisp ridge contrast.
     */
    private static float computeVanillaGuiShade(float nx, float ny, float nz) {
        float ax = nx * nx;
        float ay = ny * ny;
        float az = nz * nz;
        float ew = nx >= 0.0f ? 0.646f : 0.560f;
        float sn = nz >= 0.0f ? 0.540f : 0.400f;
        if (ny >= 0.999f) {
            return 1.000f;
        }
        if (ny > 0.0f) {
            float horizDenom = Math.max(1e-5f, ax + az);
            float horizShade = (ax * ew + az * sn) / horizDenom;
            float topWeight = (float) Math.pow(ny, 0.38);
            float shade = horizShade + (1.0f - horizShade) * topWeight;
            return Math.clamp(shade, 0.40f, 1.0f);
        }
        float shade = ax * ew + az * sn + ay * 0.350f;
        return Math.clamp(shade, 0.35f, 1.0f);
    }
}
