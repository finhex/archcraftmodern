package com.archcraftmodern.client.model;

import com.archcraftmodern.block.ArchBlock;
import com.archcraftmodern.block.ArchBlockEntity;
import com.archcraftmodern.block.ArchOrientation;
import com.archcraftmodern.registry.ArchDataComponents;
import com.archcraftmodern.registry.ArchShapeRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FaceInfo;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.IDynamicBakedModel;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.common.util.TriState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Dynamic Texture Baking BakedModel:
 * - Applies unified 24-orientation ArchOrientation rotation (exact 1:1 match with VoxelShape collision).
 * - Disables broken Sodium smooth-AO triangulation smudges on custom OBJ geometry while preserving real skylight/blocklight.
 * - Keeps flat axis-aligned faces 100% identical to vanilla blocks (shade=true) and computes exact directional
 *   diffuse lighting on sloped/curved surfaces so slopes & curves respond cleanly to light direction.
 */
public class DynamicArchModel extends BakedModelWrapper<BakedModel> implements IDynamicBakedModel {
    private final String shapeId;
    private final boolean hasNonFlatGeometry;
    private final boolean modelWithinUnitBounds;
    private final ItemOverrides dynamicOverrides;

    private record FaceTexture(TextureAtlasSprite sprite, int tintIndex) {}

    public DynamicArchModel(String shapeId, BakedModel originalModel) {
        super(originalModel);
        this.shapeId = shapeId;
        this.hasNonFlatGeometry = detectNonFlatGeometry(originalModel);
        this.modelWithinUnitBounds = detectModelWithinUnitBounds(originalModel);
        this.dynamicOverrides = new ItemOverrides() {
            @Nullable
            @Override
            public BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity entity, int seed) {
                BlockState mimic = stack.get(ArchDataComponents.MIMIC_STATE.get());
                if (mimic == null || mimic.isAir()) {
                    return model;
                }
                return new ItemMimicWrapper(DynamicArchModel.this, mimic);
            }
        };
    }

    private static boolean detectModelWithinUnitBounds(BakedModel model) {
        RandomSource rand = RandomSource.create(42L);
        List<BakedQuad> quads = new ArrayList<>(model.getQuads(null, null, rand, ModelData.EMPTY, null));
        for (Direction d : Direction.values()) {
            quads.addAll(model.getQuads(null, d, rand, ModelData.EMPTY, null));
        }
        final float eps = 1e-4f;
        for (BakedQuad quad : quads) {
            int[] vertices = quad.getVertices();
            for (int v = 0; v < 4; v++) {
                int o = v * 8;
                float px = Float.intBitsToFloat(vertices[o]);
                float py = Float.intBitsToFloat(vertices[o + 1]);
                float pz = Float.intBitsToFloat(vertices[o + 2]);
                if (px < -eps || px > 1.0f + eps || py < -eps || py > 1.0f + eps || pz < -eps || pz > 1.0f + eps) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean detectNonFlatGeometry(BakedModel model) {
        RandomSource rand = RandomSource.create(42L);
        List<BakedQuad> quads = new ArrayList<>(model.getQuads(null, null, rand, ModelData.EMPTY, null));
        for (Direction d : Direction.values()) {
            quads.addAll(model.getQuads(null, d, rand, ModelData.EMPTY, null));
        }
        float[] pxArr = new float[4];
        float[] pyArr = new float[4];
        float[] pzArr = new float[4];
        float[] nxArr = new float[4];
        float[] nyArr = new float[4];
        float[] nzArr = new float[4];
        for (BakedQuad quad : quads) {
            int[] vertices = quad.getVertices();
            Direction fallbackDir = quad.getDirection() != null ? quad.getDirection() : Direction.NORTH;
            float avgNx = 0.0f, avgNy = 0.0f, avgNz = 0.0f;
            for (int v = 0; v < 4; v++) {
                int o = v * 8;
                pxArr[v] = snapUnit(Float.intBitsToFloat(vertices[o]));
                pyArr[v] = snapUnit(Float.intBitsToFloat(vertices[o + 1]));
                pzArr[v] = snapUnit(Float.intBitsToFloat(vertices[o + 2]));
                int packed = vertices[o + 7];
                float nx = ((byte) (packed & 0xFF)) / 127.0f;
                float ny = ((byte) ((packed >> 8) & 0xFF)) / 127.0f;
                float nz = ((byte) ((packed >> 16) & 0xFF)) / 127.0f;
                float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (len > 1e-4f) {
                    nx /= len;
                    ny /= len;
                    nz /= len;
                } else {
                    nx = fallbackDir.getStepX();
                    ny = fallbackDir.getStepY();
                    nz = fallbackDir.getStepZ();
                }
                nxArr[v] = nx;
                nyArr[v] = ny;
                nzArr[v] = nz;
                avgNx += nx;
                avgNy += ny;
                avgNz += nz;
            }
            float avgLen = (float) Math.sqrt(avgNx * avgNx + avgNy * avgNy + avgNz * avgNz);
            float aNx = avgLen > 1e-5f ? avgNx / avgLen : fallbackDir.getStepX();
            float aNy = avgLen > 1e-5f ? avgNy / avgLen : fallbackDir.getStepY();
            float aNz = avgLen > 1e-5f ? avgNz / avgLen : fallbackDir.getStepZ();
            Direction finalDir = chooseLightDirection(aNx, aNy, aNz);
            if (!isFlatAxisAlignedQuad(pxArr, pyArr, pzArr, nxArr, nyArr, nzArr, finalDir)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean useAmbientOcclusion() {
        // Keep Vanilla/Sodium Smooth Lighting enabled so flat faces match vanilla blocks 100% seamlessly
        return true;
    }

    @Override
    public TriState useAmbientOcclusion(BlockState state, ModelData data, RenderType renderType) {
        return TriState.TRUE;
    }

    @Override
    public boolean isGui3d() {
        return true;
    }

    @Override
    public boolean usesBlockLight() {
        return true;
    }

    @Override
    public boolean isCustomRenderer() {
        // Routes all ArchBlock items (Sawbench UI, Inventory, Hotbar, Creative Tab, JEI, 1st/3rd-person Hand)
        // through ArchItemRenderer so top-lit slopes/curves render brightly across Vanilla, Sodium 0.6, and Iris Shaders!
        return true;
    }

    @Override
    public ItemOverrides getOverrides() {
        return dynamicOverrides;
    }

    @Override
    public BakedModel applyTransform(ItemDisplayContext transformType, PoseStack poseStack, boolean applyLeftHandTransform) {
        super.applyTransform(transformType, poseStack, applyLeftHandTransform);
        return this;
    }

    @Override
    public List<BakedModel> getRenderPasses(ItemStack itemStack, boolean fabulous) {
        // Critical for NeoForge 1.21.1 ItemRenderer: prevents BakedModelWrapper from unwrapping to raw OBJ SimpleBakedModel
        return List.of(this);
    }

    @Override
    public TextureAtlasSprite getParticleIcon(@NotNull ModelData data) {
        BlockState mimic = data.get(ArchBlockEntity.MIMIC_PROPERTY);
        if (mimic != null && !mimic.isAir()) {
            return Minecraft.getInstance().getBlockRenderer().getBlockModel(mimic).getParticleIcon(ModelData.EMPTY);
        }
        return super.getParticleIcon(data);
    }

    @Override
    public @NotNull ChunkRenderTypeSet getRenderTypes(@NotNull BlockState state, @NotNull RandomSource rand, @NotNull ModelData data) {
        BlockState mimic = data.get(ArchBlockEntity.MIMIC_PROPERTY);
        if (mimic != null && !mimic.isAir()) {
            BakedModel mimicModel = Minecraft.getInstance().getBlockRenderer().getBlockModel(mimic);
            return mimicModel.getRenderTypes(mimic, rand, ModelData.EMPTY);
        }
        return ChunkRenderTypeSet.of(RenderType.solid());
    }

    @Override
    public @NotNull List<BakedQuad> getQuads(
        @Nullable BlockState state,
        @Nullable Direction side,
        @NotNull RandomSource rand,
        @NotNull ModelData extraData,
        @Nullable RenderType renderType
    ) {
        BlockState mimic = extraData.get(ArchBlockEntity.MIMIC_PROPERTY);
        if (mimic == null || mimic.isAir()) {
            mimic = Blocks.WHITE_CONCRETE.defaultBlockState();
        }
        if (renderType != null) {
            BakedModel mimicModel = Minecraft.getInstance().getBlockRenderer().getBlockModel(mimic);
            ChunkRenderTypeSet allowed = mimicModel.getRenderTypes(mimic, rand, ModelData.EMPTY);
            if (!allowed.contains(renderType)) {
                return List.of();
            }
        }
        final BlockState targetMimic = mimic;
        Direction attachFace = Direction.DOWN;
        int spin = 0;
        if (state != null && state.hasProperty(ArchBlock.FACING) && state.hasProperty(ArchBlock.SPIN)) {
            attachFace = state.getValue(ArchBlock.FACING);
            spin = state.getValue(ArchBlock.SPIN);
        }
        int orientHash = attachFace.get3DDataValue() * 4 + spin;
        boolean shadersActive = ArchIrisCompat.isShaderPackInUse();
        // When Sodium/Vanilla compiles a real world terrain chunk (state != null && renderType != null && live
        // ArchBlockEntity ModelData) on ANY curved/sloped shape, render 100% of that block's faces (curved + flat caps
        // + outer walls) together in ArchSmoothShaderRenderer so curved-to-cap rims share bit-identical float32 vertices
        // and full 32-bit float UVs (zero Sodium-vs-BER edge cracks, zero 15-bit UV quantization artifacts!).
        // Flat-only shapes (hasNonFlatGeometry == false) stay 100% in Sodium chunks, and external preview/item renderers
        // (Building Gadgets 2, Create, Litematica, Sawbench GUI, Hotbar, Hand) receive 100% of quads via getQuads().
        boolean hasWorldBer = Boolean.TRUE.equals(extraData.get(ArchBlockEntity.WORLD_CHUNK_MESH_PROPERTY));
        boolean omitCurvedForBer = hasNonFlatGeometry && state != null && renderType != null && hasWorldBer;
        if (omitCurvedForBer) {
            return List.of();
        }
        boolean isItemRender = (state == null);
        Integer texTransformBoxed = extraData.get(ArchBlockEntity.TEXTURE_TRANSFORM_PROPERTY);
        int texTransform = texTransformBoxed != null ? texTransformBoxed : 0;
        var key = new ArchQuadCache.CacheKey(shapeId, orientHash, targetMimic, renderType, shadersActive, omitCurvedForBer, isItemRender, texTransform);

        final Direction fAttach = attachFace;
        final int fSpin = spin;
        final boolean fShaders = shadersActive;
        final boolean fOmitCurved = omitCurvedForBer;
        final boolean fItemRender = isItemRender;
        final int fTexTransform = texTransform;
        ArchQuadCache.QuadBuckets buckets = ArchQuadCache.getOrCompute(
            key,
            () -> bakeRemappedQuads(fAttach, fSpin, rand, targetMimic, fShaders, fOmitCurved, fItemRender, fTexTransform)
        );
        return buckets.forSide(side);
    }

    /**
     * Bright item-renderer quad lookup supporting preset-oriented ArchBlocks (attachFace + spin + textureTransform)
     * with isItemRender = true so GUI/hand/Jade/workbench icons never receive dark world hemisphere vertex shading.
     */
    public List<BakedQuad> getItemQuads(
        Direction attachFace,
        int spin,
        BlockState mimic,
        int texTransform,
        RandomSource rand
    ) {
        BlockState targetMimic = (mimic == null || mimic.isAir()) ? Blocks.WHITE_CONCRETE.defaultBlockState() : mimic;
        int cleanSpin = spin & 3;
        int orientHash = attachFace.get3DDataValue() * 4 + cleanSpin;
        boolean shadersActive = ArchIrisCompat.isShaderPackInUse();
        var key = new ArchQuadCache.CacheKey(shapeId, orientHash, targetMimic, null, shadersActive, false, true, texTransform);
        ArchQuadCache.QuadBuckets buckets = ArchQuadCache.getOrCompute(
            key,
            () -> bakeRemappedQuads(attachFace, cleanSpin, rand, targetMimic, shadersActive, false, true, texTransform)
        );
        List<BakedQuad> out = new ArrayList<>(buckets.forSide(null));
        for (Direction d : Direction.values()) {
            out.addAll(buckets.forSide(d));
        }
        return out;
    }

    /**
     * Returns a cached, pre-unpacked curved/sloped mesh for ArchSmoothShaderRenderer (both shaders OFF and ON).
     * Purely axis-aligned shapes (slabs, stairs, beams, posts) return CurvedShaderMesh.EMPTY in O(1) with zero overhead.
     */
    public ArchQuadCache.CurvedShaderMesh getOrBuildCurvedShaderMesh(Direction attachFace, int spin, BlockState mimic, int texTransform) {
        if (!hasNonFlatGeometry) {
            return ArchQuadCache.CurvedShaderMesh.EMPTY;
        }
        BlockState targetMimic = (mimic == null || mimic.isAir()) ? Blocks.WHITE_CONCRETE.defaultBlockState() : mimic;
        int orientHash = attachFace.get3DDataValue() * 4 + spin;
        var key = new ArchQuadCache.CurvedKey(shapeId, orientHash, targetMimic, texTransform);
        return ArchQuadCache.getOrComputeCurved(key, () -> bakeCurvedShaderMesh(attachFace, spin, targetMimic, texTransform));
    }

    private ArchQuadCache.CurvedShaderMesh bakeCurvedShaderMesh(Direction attachFace, int spin, BlockState mimic, int texTransform) {
        RandomSource rand = RandomSource.create(42L);
        BakedModel mimicModel = Minecraft.getInstance().getBlockRenderer().getBlockModel(mimic);
        TextureAtlasSprite fallbackSprite = mimicModel.getParticleIcon(ModelData.EMPTY);
        Map<Direction, FaceTexture> faceCache = new EnumMap<>(Direction.class);
        var reg = ArchShapeRegistry.get(shapeId);
        boolean emissive = reg != null && reg.definition().emissive();

        ChunkRenderTypeSet allowed = mimicModel.getRenderTypes(mimic, rand, ModelData.EMPTY);
        ArchQuadCache.CurvedRenderKind renderKind;
        if (allowed.contains(RenderType.translucent())) {
            renderKind = ArchQuadCache.CurvedRenderKind.TRANSLUCENT;
        } else if (allowed.contains(RenderType.cutout()) || allowed.contains(RenderType.cutoutMipped())) {
            renderKind = ArchQuadCache.CurvedRenderKind.CUTOUT;
        } else {
            renderKind = ArchQuadCache.CurvedRenderKind.SOLID;
        }

        List<BakedQuad> baseQuads = new ArrayList<>(originalModel.getQuads(null, null, rand, ModelData.EMPTY, null));
        for (Direction d : Direction.values()) {
            baseQuads.addAll(originalModel.getQuads(null, d, rand, ModelData.EMPTY, null));
        }

        List<float[]> meshVerts = new ArrayList<>();
        List<float[]> meshFaceNormals = new ArrayList<>();
        List<Integer> meshTints = new ArrayList<>();
        List<Direction> meshDirs = new ArrayList<>();
        List<Byte> meshCullDirs = new ArrayList<>();
        List<Boolean> meshIsCurved = new ArrayList<>();
        boolean rotate = attachFace != Direction.DOWN || (spin & 3) != 0;
        float[] tmp = new float[3];

        for (BakedQuad quad : baseQuads) {
            Direction localDir = quad.getDirection() != null ? quad.getDirection() : Direction.NORTH;
            Direction worldDir = ArchOrientation.transformDirection(attachFace, spin, localDir);
            FaceTexture target = faceCache.computeIfAbsent(worldDir, d -> resolveMimicFace(mimicModel, mimic, d, rand, fallbackSprite));
            extractUnifiedBerQuad(quad, attachFace, spin, rotate, worldDir, target.sprite(), target.tintIndex(), texTransform, tmp, meshVerts, meshFaceNormals, meshTints, meshDirs, meshCullDirs, meshIsCurved);
        }

        int count = meshVerts.size();
        if (count == 0) {
            return ArchQuadCache.CurvedShaderMesh.EMPTY;
        }

        float[] flat = new float[count * 32];
        float[] fNormals = new float[count * 3];
        int[] tints = new int[count];
        Direction[] dirs = new Direction[count];
        byte[] cullDirs = new byte[count];
        for (int i = 0; i < count; i++) {
            System.arraycopy(meshVerts.get(i), 0, flat, i * 32, 32);
            System.arraycopy(meshFaceNormals.get(i), 0, fNormals, i * 3, 3);
            tints[i] = meshTints.get(i);
            dirs[i] = meshDirs.get(i);
            cullDirs[i] = meshCullDirs.get(i);
        }

        int symmetricFaceMask = computeSymmetricFaceMask(count, meshVerts, cullDirs);

        // Pre-bake recessed tangent seam-seal ribbons ONLY for opaque SOLID curved faces touching an opaque
        // neighbor (e.g. stacked top/bottom arches or solid adjacent blocks — never into Air, Water, or Glass!).
        // Curved-to-flat-cap rims inside the same block are already 100% watertight via shared float32 vertices!
        if (renderKind != ArchQuadCache.CurvedRenderKind.SOLID) {
            return new ArchQuadCache.CurvedShaderMesh(
                count, flat, fNormals, tints, dirs, cullDirs, symmetricFaceMask, emissive, renderKind,
                0, new byte[0], new float[0], new float[0], new int[0]
            );
        }

        List<Byte> seamDirsList = new ArrayList<>();
        List<float[]> seamVertsList = new ArrayList<>();
        List<float[]> seamFaceNormalsList = new ArrayList<>();
        List<Integer> seamTintsList = new ArrayList<>();

        final float edgeEps = 1.5e-4f;
        final float recessedIn = 0.0016f;
        final float overlapBack = 0.0020f;
        final float overlapExt = 0.0025f;

        for (int i = 0; i < count; i++) {
            if (!meshIsCurved.get(i)) {
                continue;
            }
            float[] qd = meshVerts.get(i);
            float[] fn = meshFaceNormals.get(i);
            float fx = fn[0];
            float fy = fn[1];
            float fz = fn[2];
            int qTint = tints[i];

            for (int a = 0; a < 4; a++) {
                int b = (a + 1) & 3;
                int oa = a * 8;
                int ob = b * 8;
                float ax = qd[oa], ay = qd[oa + 1], az = qd[oa + 2];
                float bx = qd[ob], by = qd[ob + 1], bz = qd[ob + 2];
                float ex = bx - ax, ey = by - ay, ez = bz - az;
                if (ex * ex + ey * ey + ez * ez < 1e-8f) {
                    continue;
                }

                for (Direction bd : Direction.values()) {
                    boolean onPlane = switch (bd) {
                        case WEST  -> ax <= edgeEps && bx <= edgeEps;
                        case EAST  -> ax >= 1.0f - edgeEps && bx >= 1.0f - edgeEps;
                        case DOWN  -> ay <= edgeEps && by <= edgeEps;
                        case UP    -> ay >= 1.0f - edgeEps && by >= 1.0f - edgeEps;
                        case NORTH -> az <= edgeEps && bz <= edgeEps;
                        case SOUTH -> az >= 1.0f - edgeEps && bz >= 1.0f - edgeEps;
                    };
                    if (!onPlane) {
                        continue;
                    }
                    float dx = bd.getStepX();
                    float dy = bd.getStepY();
                    float dz = bd.getStepZ();
                    float dn = dx * fx + dy * fy + dz * fz;
                    float tx = dx - dn * fx;
                    float ty = dy - dn * fy;
                    float tz = dz - dn * fz;
                    float tLen = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
                    if (tLen < 0.35f) {
                        continue;
                    }
                    tx /= tLen;
                    ty /= tLen;
                    tz /= tLen;
                    if (tx * dx + ty * dy + tz * dz < 0.25f) {
                        continue;
                    }

                    // Recessed backing vertices strictly behind the curved quad along -faceNormal
                    float aInX = ax - recessedIn * fx;
                    float aInY = ay - recessedIn * fy;
                    float aInZ = az - recessedIn * fz;
                    float bInX = bx - recessedIn * fx;
                    float bInY = by - recessedIn * fy;
                    float bInZ = bz - recessedIn * fz;

                    float a0x = aInX - overlapBack * tx, a0y = aInY - overlapBack * ty, a0z = aInZ - overlapBack * tz;
                    float b0x = bInX - overlapBack * tx, b0y = bInY - overlapBack * ty, b0z = bInZ - overlapBack * tz;
                    float b1x = bInX + overlapExt * tx,  b1y = bInY + overlapExt * ty,  b1z = bInZ + overlapExt * tz;
                    float a1x = aInX + overlapExt * tx,  a1y = aInY + overlapExt * ty,  a1z = aInZ + overlapExt * tz;

                    // Choose winding strictly matching +faceNormal so GL_CULL_FACE culls from behind
                    float cx = ey * tz - ez * ty;
                    float cy = ez * tx - ex * tz;
                    float cz = ex * ty - ey * tx;
                    boolean posWind = (cx * fx + cy * fy + cz * fz) >= 0.0f;

                    float[] sq = new float[32];
                    if (posWind) {
                        writeSeamVertex(sq, 0, a0x, a0y, a0z, qd, oa);
                        writeSeamVertex(sq, 1, b0x, b0y, b0z, qd, ob);
                        writeSeamVertex(sq, 2, b1x, b1y, b1z, qd, ob);
                        writeSeamVertex(sq, 3, a1x, a1y, a1z, qd, oa);
                    } else {
                        writeSeamVertex(sq, 0, a0x, a0y, a0z, qd, oa);
                        writeSeamVertex(sq, 1, a1x, a1y, a1z, qd, oa);
                        writeSeamVertex(sq, 2, b1x, b1y, b1z, qd, ob);
                        writeSeamVertex(sq, 3, b0x, b0y, b0z, qd, ob);
                    }
                    seamDirsList.add((byte) bd.get3DDataValue());
                    seamVertsList.add(sq);
                    seamFaceNormalsList.add(fn);
                    seamTintsList.add(qTint);
                }
            }
        }

        int seamCount = seamVertsList.size();
        byte[] seamDirs = new byte[seamCount];
        float[] seamFlat = new float[seamCount * 32];
        float[] seamFNormals = new float[seamCount * 3];
        int[] seamTints = new int[seamCount];
        for (int i = 0; i < seamCount; i++) {
            seamDirs[i] = seamDirsList.get(i);
            System.arraycopy(seamVertsList.get(i), 0, seamFlat, i * 32, 32);
            System.arraycopy(seamFaceNormalsList.get(i), 0, seamFNormals, i * 3, 3);
            seamTints[i] = seamTintsList.get(i);
        }
        return new ArchQuadCache.CurvedShaderMesh(
            count, flat, fNormals, tints, dirs, cullDirs, symmetricFaceMask, emissive, renderKind,
            seamCount, seamDirs, seamFlat, seamFNormals, seamTints
        );
    }

    /**
     * Detects which opposite boundary face pairs (e.g. NORTH<->SOUTH Z-caps on extruded arches, or UP<->DOWN caps
     * on vertical round columns/corners) have bit-identical 2D footprints so internal hidden caps between adjacent
     * identical ArchBlocks can be cleanly culled with zero sunlit seam poke-through!
     */
    private static int computeSymmetricFaceMask(int count, List<float[]> meshVerts, byte[] cullDirs) {
        @SuppressWarnings("unchecked")
        Map<String, Integer>[] faceMaps = new HashMap[6];
        for (int d = 0; d < 6; d++) {
            faceMaps[d] = new HashMap<>();
        }
        long[] pts = new long[4];
        for (int i = 0; i < count; i++) {
            byte cd = cullDirs[i];
            if (cd < 0 || cd >= 6) {
                continue;
            }
            Direction dir = Direction.from3DDataValue(cd);
            Direction.Axis axis = dir.getAxis();
            float[] q = meshVerts.get(i);
            for (int v = 0; v < 4; v++) {
                int o = v * 8;
                float u;
                float vv;
                if (axis == Direction.Axis.X) {
                    u = q[o + 1];
                    vv = q[o + 2];
                } else if (axis == Direction.Axis.Y) {
                    u = q[o];
                    vv = q[o + 2];
                } else {
                    u = q[o];
                    vv = q[o + 1];
                }
                long iu = Math.round(u * 2000.0f) + 4096L;
                long iv = Math.round(vv * 2000.0f) + 4096L;
                pts[v] = (iu << 20) | iv;
            }
            Arrays.sort(pts);
            String key = pts[0] + ":" + pts[1] + ":" + pts[2] + ":" + pts[3];
            faceMaps[cd].merge(key, 1, Integer::sum);
        }
        int mask = 0;
        for (Direction d : Direction.values()) {
            int di = d.get3DDataValue();
            int oi = d.getOpposite().get3DDataValue();
            if (!faceMaps[di].isEmpty() && faceMaps[di].equals(faceMaps[oi])) {
                mask |= (1 << di);
            }
        }
        return mask;
    }

    private static void writeSeamVertex(float[] dst, int slot, float x, float y, float z, float[] src, int srcOff) {
        int o = slot * 8;
        dst[o] = x;
        dst[o + 1] = y;
        dst[o + 2] = z;
        dst[o + 3] = src[srcOff + 3];
        dst[o + 4] = src[srcOff + 4];
        dst[o + 5] = src[srcOff + 5];
        dst[o + 6] = src[srcOff + 6];
        dst[o + 7] = src[srcOff + 7];
    }

    private static void extractUnifiedBerQuad(
        BakedQuad quad,
        Direction attachFace,
        int spin,
        boolean rotate,
        Direction worldDir,
        TextureAtlasSprite newSprite,
        int tintIndex,
        int texTransform,
        float[] tmp,
        List<float[]> outVerts,
        List<float[]> outFaceNormals,
        List<Integer> outTints,
        List<Direction> outDirs,
        List<Byte> outCullDirs,
        List<Boolean> outIsCurved
    ) {
        TextureAtlasSprite oldSprite = quad.getSprite();
        int[] vertices = quad.getVertices();
        int stride = 8;

        float oldU0 = oldSprite.getU0();
        float oldV0 = oldSprite.getV0();
        float oldUSpan = Math.max(1e-6f, oldSprite.getU1() - oldU0);
        float oldVSpan = Math.max(1e-6f, oldSprite.getV1() - oldV0);
        float newU0 = newSprite.getU0();
        float newV0 = newSprite.getV0();
        float newUSpan = newSprite.getU1() - newU0;
        float newVSpan = newSprite.getV1() - newV0;

        float[] qData = new float[32];
        float[] uvTmp = new float[2];
        float[] pxArr = new float[4];
        float[] pyArr = new float[4];
        float[] pzArr = new float[4];
        float[] nxArr = new float[4];
        float[] nyArr = new float[4];
        float[] nzArr = new float[4];
        float avgNx = 0.0f, avgNy = 0.0f, avgNz = 0.0f;

        for (int v = 0; v < 4; v++) {
            int offset = v * stride;
            float px = Float.intBitsToFloat(vertices[offset]);
            float py = Float.intBitsToFloat(vertices[offset + 1]);
            float pz = Float.intBitsToFloat(vertices[offset + 2]);
            if (rotate) {
                ArchOrientation.transformPoint(attachFace, spin, px, py, pz, tmp);
                px = tmp[0];
                py = tmp[1];
                pz = tmp[2];
            }
            px = snapUnit(px);
            py = snapUnit(py);
            pz = snapUnit(pz);
            pxArr[v] = px;
            pyArr[v] = py;
            pzArr[v] = pz;

            float u = Float.intBitsToFloat(vertices[offset + 4]);
            float vv = Float.intBitsToFloat(vertices[offset + 5]);
            float normU = Math.clamp((u - oldU0) / oldUSpan, 0.0f, 1.0f);
            float normV = Math.clamp((vv - oldV0) / oldVSpan, 0.0f, 1.0f);
            applyTextureTransform(normU, normV, texTransform, uvTmp);
            float mappedU = newU0 + Math.clamp(uvTmp[0], 1e-4f, 1.0f - 1e-4f) * newUSpan;
            float mappedV = newV0 + Math.clamp(uvTmp[1], 1e-4f, 1.0f - 1e-4f) * newVSpan;

            int packed = vertices[offset + 7];
            float nx = ((byte) (packed & 0xFF)) / 127.0f;
            float ny = ((byte) ((packed >> 8) & 0xFF)) / 127.0f;
            float nz = ((byte) ((packed >> 16) & 0xFF)) / 127.0f;
            float nLen = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (nLen > 1e-4f) {
                nx /= nLen;
                ny /= nLen;
                nz /= nLen;
                if (rotate) {
                    ArchOrientation.transformVector(attachFace, spin, nx, ny, nz, tmp);
                    nx = tmp[0];
                    ny = tmp[1];
                    nz = tmp[2];
                }
            } else {
                nx = worldDir.getStepX();
                ny = worldDir.getStepY();
                nz = worldDir.getStepZ();
            }

            nxArr[v] = nx;
            nyArr[v] = ny;
            nzArr[v] = nz;
            avgNx += nx;
            avgNy += ny;
            avgNz += nz;

            int b = v * 8;
            qData[b] = px;
            qData[b + 1] = py;
            qData[b + 2] = pz;
            qData[b + 3] = mappedU;
            qData[b + 4] = mappedV;
            qData[b + 5] = nx;
            qData[b + 6] = ny;
            qData[b + 7] = nz;
        }

        float avgLen = (float) Math.sqrt(avgNx * avgNx + avgNy * avgNy + avgNz * avgNz);
        float aNx = avgLen > 1e-5f ? avgNx / avgLen : worldDir.getStepX();
        float aNy = avgLen > 1e-5f ? avgNy / avgLen : worldDir.getStepY();
        float aNz = avgLen > 1e-5f ? avgNz / avgLen : worldDir.getStepZ();
        Direction finalDir = chooseLightDirection(aNx, aNy, aNz);
        boolean isFlat = isFlatAxisAlignedQuad(pxArr, pyArr, pzArr, nxArr, nyArr, nzArr, finalDir);
        byte cullDir = (isFlat && isOnOuterBoundary(pxArr, pyArr, pzArr, finalDir))
            ? (byte) finalDir.get3DDataValue()
            : (byte) -1;

        // Exact outward flat geometric face normal via quad diagonals (p2 - p0) x (p3 - p1)
        // matches Iris's NormalHelper.computeFaceNormal for real-time smooth-vs-flat de-banding!
        float fx, fy, fz;
        if (isFlat) {
            fx = finalDir.getStepX();
            fy = finalDir.getStepY();
            fz = finalDir.getStepZ();
        } else {
            float d1x = pxArr[2] - pxArr[0], d1y = pyArr[2] - pyArr[0], d1z = pzArr[2] - pzArr[0];
            float d2x = pxArr[3] - pxArr[1], d2y = pyArr[3] - pyArr[1], d2z = pzArr[3] - pzArr[1];
            fx = d1y * d2z - d1z * d2y;
            fy = d1z * d2x - d1x * d2z;
            fz = d1x * d2y - d1y * d2x;
            float fLen = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
            if (fLen > 1e-6f) {
                fx /= fLen;
                fy /= fLen;
                fz /= fLen;
                if (fx * aNx + fy * aNy + fz * aNz < 0.0f) {
                    fx = -fx;
                    fy = -fy;
                    fz = -fz;
                }
            } else {
                fx = aNx;
                fy = aNy;
                fz = aNz;
            }
        }

        outVerts.add(qData);
        outFaceNormals.add(new float[]{fx, fy, fz});
        outTints.add(tintIndex);
        outDirs.add(finalDir);
        outCullDirs.add(cullDir);
        outIsCurved.add(!isFlat);
    }

    private static boolean isFlatAxisAlignedQuad(
        float[] pxArr,
        float[] pyArr,
        float[] pzArr,
        float[] nxArr,
        float[] nyArr,
        float[] nzArr,
        Direction finalDir
    ) {
        float minX = Math.min(Math.min(pxArr[0], pxArr[1]), Math.min(pxArr[2], pxArr[3]));
        float maxX = Math.max(Math.max(pxArr[0], pxArr[1]), Math.max(pxArr[2], pxArr[3]));
        float minY = Math.min(Math.min(pyArr[0], pyArr[1]), Math.min(pyArr[2], pyArr[3]));
        float maxY = Math.max(Math.max(pyArr[0], pyArr[1]), Math.max(pyArr[2], pyArr[3]));
        float minZ = Math.min(Math.min(pzArr[0], pzArr[1]), Math.min(pzArr[2], pzArr[3]));
        float maxZ = Math.max(Math.max(pzArr[0], pzArr[1]), Math.max(pzArr[2], pzArr[3]));
        float planeSpan = switch (finalDir.getAxis()) {
            case X -> maxX - minX;
            case Y -> maxY - minY;
            case Z -> maxZ - minZ;
        };
        if (planeSpan > 5e-5f) {
            return false;
        }
        float dx = finalDir.getStepX();
        float dy = finalDir.getStepY();
        float dz = finalDir.getStepZ();
        for (int v = 0; v < 4; v++) {
            float dot = nxArr[v] * dx + nyArr[v] * dy + nzArr[v] * dz;
            if (dot < 0.999f) {
                return false;
            }
        }
        return true;
    }

    private static Direction chooseLightDirection(float nx, float ny, float nz) {
        float ax = Math.abs(nx);
        float ay = Math.abs(ny);
        float az = Math.abs(nz);
        float horizMax = Math.max(ax, az);
        // For 45-degree slopes, roofs, overhangs, and bevels (|ny| ~= max(|nx|,|nz|)), prefer the open
        // horizontal face over UP/DOWN so Vanilla flat lighting never samples a solid block placed on top!
        if (horizMax > 1e-4f && ay <= horizMax + 0.08f) {
            if (ax >= az) {
                return nx >= 0.0f ? Direction.EAST : Direction.WEST;
            }
            return nz >= 0.0f ? Direction.SOUTH : Direction.NORTH;
        }
        return Direction.getNearest(nx, ny, nz);
    }

    private static boolean isOnOuterBoundary(
        float[] pxArr,
        float[] pyArr,
        float[] pzArr,
        Direction finalDir
    ) {
        float minX = Math.min(Math.min(pxArr[0], pxArr[1]), Math.min(pxArr[2], pxArr[3]));
        float maxX = Math.max(Math.max(pxArr[0], pxArr[1]), Math.max(pxArr[2], pxArr[3]));
        float minY = Math.min(Math.min(pyArr[0], pyArr[1]), Math.min(pyArr[2], pyArr[3]));
        float maxY = Math.max(Math.max(pyArr[0], pyArr[1]), Math.max(pyArr[2], pyArr[3]));
        float minZ = Math.min(Math.min(pzArr[0], pzArr[1]), Math.min(pzArr[2], pzArr[3]));
        float maxZ = Math.max(Math.max(pzArr[0], pzArr[1]), Math.max(pzArr[2], pzArr[3]));
        float eps = 1e-4f;
        return switch (finalDir) {
            case DOWN  -> minY >= -eps && maxY <= eps;
            case UP    -> minY >= 1.0f - eps && maxY <= 1.0f + eps;
            case NORTH -> minZ >= -eps && maxZ <= eps;
            case SOUTH -> minZ >= 1.0f - eps && maxZ <= 1.0f + eps;
            case WEST  -> minX >= -eps && maxX <= eps;
            case EAST  -> minX >= 1.0f - eps && maxX <= 1.0f + eps;
        };
    }

    private static boolean isFullBoundaryQuad(
        float[] pxArr,
        float[] pyArr,
        float[] pzArr,
        Direction finalDir
    ) {
        float minX = Math.min(Math.min(pxArr[0], pxArr[1]), Math.min(pxArr[2], pxArr[3]));
        float maxX = Math.max(Math.max(pxArr[0], pxArr[1]), Math.max(pxArr[2], pxArr[3]));
        float minY = Math.min(Math.min(pyArr[0], pyArr[1]), Math.min(pyArr[2], pyArr[3]));
        float maxY = Math.max(Math.max(pyArr[0], pyArr[1]), Math.max(pyArr[2], pyArr[3]));
        float minZ = Math.min(Math.min(pzArr[0], pzArr[1]), Math.min(pzArr[2], pzArr[3]));
        float maxZ = Math.max(Math.max(pzArr[0], pzArr[1]), Math.max(pzArr[2], pzArr[3]));
        float eps = 1e-4f;
        boolean fullBounds = switch (finalDir) {
            case DOWN  -> minY >= -eps && maxY <= eps && minX >= -eps && minX <= eps && maxX >= 1.0f - eps && maxX <= 1.0f + eps && minZ >= -eps && minZ <= eps && maxZ >= 1.0f - eps && maxZ <= 1.0f + eps;
            case UP    -> minY >= 1.0f - eps && maxY <= 1.0f + eps && minX >= -eps && minX <= eps && maxX >= 1.0f - eps && maxX <= 1.0f + eps && minZ >= -eps && minZ <= eps && maxZ >= 1.0f - eps && maxZ <= 1.0f + eps;
            case NORTH -> minZ >= -eps && maxZ <= eps && minX >= -eps && minX <= eps && maxX >= 1.0f - eps && maxX <= 1.0f + eps && minY >= -eps && minY <= eps && maxY >= 1.0f - eps && maxY <= 1.0f + eps;
            case SOUTH -> minZ >= 1.0f - eps && maxZ <= 1.0f + eps && minX >= -eps && minX <= eps && maxX >= 1.0f - eps && maxX <= 1.0f + eps && minY >= -eps && minY <= eps && maxY >= 1.0f - eps && maxY <= 1.0f + eps;
            case WEST  -> minX >= -eps && maxX <= eps && minY >= -eps && minY <= eps && maxY >= 1.0f - eps && maxY <= 1.0f + eps && minZ >= -eps && minZ <= eps && maxZ >= 1.0f - eps && maxZ <= 1.0f + eps;
            case EAST  -> minX >= 1.0f - eps && maxX <= 1.0f + eps && minY >= -eps && minY <= eps && maxY >= 1.0f - eps && maxY <= 1.0f + eps && minZ >= -eps && minZ <= eps && maxZ >= 1.0f - eps && maxZ <= 1.0f + eps;
        };
        if (!fullBounds) {
            return false;
        }
        // Verify full 1x1 area via diagonal cross product so 0.5-area triangular side walls (e.g., roof_tile)
        // are NEVER misclassified as full 1x1 squares (which would corrupt full-face AO corners!).
        float d1x = pxArr[2] - pxArr[0], d1y = pyArr[2] - pyArr[0], d1z = pzArr[2] - pzArr[0];
        float d2x = pxArr[3] - pxArr[1], d2y = pyArr[3] - pyArr[1], d2z = pzArr[3] - pzArr[1];
        float cx = d1y * d2z - d1z * d2y;
        float cy = d1z * d2x - d1x * d2z;
        float cz = d1x * d2y - d1y * d2x;
        float area = 0.5f * (float) Math.sqrt(cx * cx + cy * cy + cz * cz);
        return area >= 0.995f;
    }

    @SuppressWarnings("unchecked")
    private ArchQuadCache.QuadBuckets bakeRemappedQuads(
        Direction attachFace,
        int spin,
        RandomSource rand,
        BlockState mimic,
        boolean shadersActive,
        boolean omitCurvedForBer,
        boolean isItemRender,
        int texTransform
    ) {
        BakedModel mimicModel = Minecraft.getInstance().getBlockRenderer().getBlockModel(mimic);
        TextureAtlasSprite fallbackSprite = mimicModel.getParticleIcon(ModelData.EMPTY);
        Map<Direction, FaceTexture> faceCache = new EnumMap<>(Direction.class);
        var reg = ArchShapeRegistry.get(shapeId);
        boolean emissive = reg != null && reg.definition().emissive();

        List<BakedQuad> baseQuads = new ArrayList<>(originalModel.getQuads(null, null, rand, ModelData.EMPTY, null));
        for (Direction d : Direction.values()) {
            baseQuads.addAll(originalModel.getQuads(null, d, rand, ModelData.EMPTY, null));
        }

        List<BakedQuad> general = new ArrayList<>(baseQuads.size());
        List<BakedQuad>[] sidedMut = new List[6];
        for (int i = 0; i < 6; i++) {
            sidedMut[i] = new ArrayList<>(4);
        }
        Direction[] cullOut = new Direction[1];

        for (BakedQuad quad : baseQuads) {
            Direction localDir = quad.getDirection() != null ? quad.getDirection() : Direction.NORTH;
            Direction worldDir = ArchOrientation.transformDirection(attachFace, spin, localDir);
            FaceTexture target = faceCache.computeIfAbsent(worldDir, d -> resolveMimicFace(mimicModel, mimic, d, rand, fallbackSprite));
            cullOut[0] = null;
            BakedQuad out = transformAndRemapQuad(quad, attachFace, spin, worldDir, target.sprite(), target.tintIndex(), emissive, shadersActive, omitCurvedForBer, isItemRender, modelWithinUnitBounds, texTransform, cullOut);
            if (out != null) {
                if (cullOut[0] != null) {
                    sidedMut[cullOut[0].get3DDataValue()].add(out);
                } else {
                    general.add(out);
                }
            }
        }

        List<BakedQuad>[] sided = new List[6];
        for (int i = 0; i < 6; i++) {
            sided[i] = List.copyOf(sidedMut[i]);
        }
        return new ArchQuadCache.QuadBuckets(List.copyOf(general), sided);
    }

    /**
     * Resolves the real per-face TextureAtlasSprite and tintIndex from ANY vanilla or modded block model.
     * Supports multi-sided blocks (Grass, Logs, Quartz Pillars, modded decorative blocks) and biome tinting.
     */
    private static FaceTexture resolveMimicFace(
        BakedModel mimicModel,
        BlockState mimic,
        Direction face,
        RandomSource rand,
        TextureAtlasSprite fallbackSprite
    ) {
        List<BakedQuad> sided = mimicModel.getQuads(mimic, face, rand, ModelData.EMPTY, null);
        if (!sided.isEmpty()) {
            BakedQuad q = sided.getFirst();
            return new FaceTexture(q.getSprite(), q.getTintIndex());
        }
        List<BakedQuad> general = mimicModel.getQuads(mimic, null, rand, ModelData.EMPTY, null);
        for (BakedQuad q : general) {
            if (q.getDirection() == face) {
                return new FaceTexture(q.getSprite(), q.getTintIndex());
            }
        }
        if (!general.isEmpty()) {
            BakedQuad q = general.getFirst();
            return new FaceTexture(q.getSprite(), q.getTintIndex());
        }
        return new FaceTexture(fallbackSprite, -1);
    }

    /**
     * Modern Hybrid Shading Pipeline (Vanilla 1.21.1 + Sodium 0.6.13 + Iris 1.8.12):
     * - Flat axis-aligned faces: 100% native Vanilla/Sodium directional shade + smooth AO (zero seams next to full blocks).
     * - Curved & sloped faces (no shaderpack): disables Sodium's buggy partial-quad AO banding (hasAo=false, shade=false)
     *   and computes universal pure world-normal C1 sky-hemisphere shading from 45-deg smoothed outward vertex normals:
     *   exact vanilla shade at all 6 cardinal axes (UP=1.0, N/S=0.8, E/W=0.6, DOWN=0.5), bright luminous roofs/overhangs,
     *   and guaranteed 0-seam blending across ANY stacked, rotated, or upside-down block combinations!
     * - Curved & sloped faces (Iris shaderpack active): pure white vertex colors + 45-deg smoothed normals for true per-pixel PBR.
     */
    private static @Nullable BakedQuad transformAndRemapQuad(
        BakedQuad quad,
        Direction attachFace,
        int spin,
        Direction worldDir,
        TextureAtlasSprite newSprite,
        int tintIndex,
        boolean emissive,
        boolean shadersActive,
        boolean omitCurvedForBer,
        boolean isItemRender,
        boolean modelWithinUnitBounds,
        int texTransform,
        Direction[] cullOut
    ) {
        TextureAtlasSprite oldSprite = quad.getSprite();
        int[] vertices = quad.getVertices().clone();
        int stride = 8; // DefaultVertexFormat.BLOCK = 8 ints per vertex (pos3, color1, uv2, light1, normal1)

        float oldU0 = oldSprite.getU0();
        float oldV0 = oldSprite.getV0();
        float oldUSpan = Math.max(1e-6f, oldSprite.getU1() - oldU0);
        float oldVSpan = Math.max(1e-6f, oldSprite.getV1() - oldV0);

        float newU0 = newSprite.getU0();
        float newV0 = newSprite.getV0();
        float newUSpan = newSprite.getU1() - newU0;
        float newVSpan = newSprite.getV1() - newV0;

        float[] tmp = new float[3];
        float[] uvTmp = new float[2];
        float[] pxArr = new float[4];
        float[] pyArr = new float[4];
        float[] pzArr = new float[4];
        float[] nxArr = new float[4];
        float[] nyArr = new float[4];
        float[] nzArr = new float[4];

        boolean rotate = attachFace != Direction.DOWN || (spin & 3) != 0;
        float avgNx = 0.0f;
        float avgNy = 0.0f;
        float avgNz = 0.0f;

        for (int v = 0; v < 4; v++) {
            int offset = v * stride;

            // 1. Transform vertex position and snap/clamp cleanly to [0, 1] for Sodium/Vanilla LightDataAccess
            float px = Float.intBitsToFloat(vertices[offset]);
            float py = Float.intBitsToFloat(vertices[offset + 1]);
            float pz = Float.intBitsToFloat(vertices[offset + 2]);
            if (rotate) {
                ArchOrientation.transformPoint(attachFace, spin, px, py, pz, tmp);
                px = tmp[0];
                py = tmp[1];
                pz = tmp[2];
            }
            px = snapUnit(px);
            py = snapUnit(py);
            pz = snapUnit(pz);
            vertices[offset] = Float.floatToRawIntBits(px);
            vertices[offset + 1] = Float.floatToRawIntBits(py);
            vertices[offset + 2] = Float.floatToRawIntBits(pz);
            pxArr[v] = px;
            pyArr[v] = py;
            pzArr[v] = pz;

            // 2. Remap UV to mimicked block's TextureAtlasSprite (with per-block Texture Brush rotation/flip)
            float u = Float.intBitsToFloat(vertices[offset + 4]);
            float vv = Float.intBitsToFloat(vertices[offset + 5]);
            float normU = Math.clamp((u - oldU0) / oldUSpan, 0.0f, 1.0f);
            float normV = Math.clamp((vv - oldV0) / oldVSpan, 0.0f, 1.0f);
            applyTextureTransform(normU, normV, texTransform, uvTmp);
            vertices[offset + 4] = Float.floatToRawIntBits(newU0 + Math.clamp(uvTmp[0], 1e-4f, 1.0f - 1e-4f) * newUSpan);
            vertices[offset + 5] = Float.floatToRawIntBits(newV0 + Math.clamp(uvTmp[1], 1e-4f, 1.0f - 1e-4f) * newVSpan);

            // 2b. Normalize baked lightmap UV2 so non-emissive blocks always receive full dynamic skylight/blocklight
            vertices[offset + 6] = emissive ? 0x00F000F0 : 0;

            // 3. Read, normalize & write true outward per-vertex normal (from 45-deg smoothed OBJ vn table)
            int packed = vertices[offset + 7];
            float nx = ((byte) (packed & 0xFF)) / 127.0f;
            float ny = ((byte) ((packed >> 8) & 0xFF)) / 127.0f;
            float nz = ((byte) ((packed >> 16) & 0xFF)) / 127.0f;
            float nLen = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (nLen > 1e-4f) {
                nx /= nLen;
                ny /= nLen;
                nz /= nLen;
                if (rotate) {
                    ArchOrientation.transformVector(attachFace, spin, nx, ny, nz, tmp);
                    nx = tmp[0];
                    ny = tmp[1];
                    nz = tmp[2];
                }
            } else {
                nx = worldDir.getStepX();
                ny = worldDir.getStepY();
                nz = worldDir.getStepZ();
            }
            int bnx = ((int) Math.round(Math.clamp(nx, -1.0f, 1.0f) * 127.0f)) & 0xFF;
            int bny = ((int) Math.round(Math.clamp(ny, -1.0f, 1.0f) * 127.0f)) & 0xFF;
            int bnz = ((int) Math.round(Math.clamp(nz, -1.0f, 1.0f) * 127.0f)) & 0xFF;
            vertices[offset + 7] = (packed & 0xFF000000) | (bnz << 16) | (bny << 8) | bnx;

            nxArr[v] = nx;
            nyArr[v] = ny;
            nzArr[v] = nz;
            avgNx += nx;
            avgNy += ny;
            avgNz += nz;
        }

        float avgLen = (float) Math.sqrt(avgNx * avgNx + avgNy * avgNy + avgNz * avgNz);
        if (avgLen > 1e-5f) {
            avgNx /= avgLen;
            avgNy /= avgLen;
            avgNz /= avgLen;
        } else {
            avgNx = worldDir.getStepX();
            avgNy = worldDir.getStepY();
            avgNz = worldDir.getStepZ();
        }

        Direction finalDir = isItemRender
            ? Direction.getNearest(avgNx, avgNy, avgNz)
            : chooseLightDirection(avgNx, avgNy, avgNz);
        boolean isFlatAxisAligned = isFlatAxisAlignedQuad(pxArr, pyArr, pzArr, nxArr, nyArr, nzArr, finalDir);

        // Exact complement of ArchSmoothShaderRenderer: skip non-flat-axis-aligned (curved) quads from terrain chunk
        if (omitCurvedForBer && !isFlatAxisAligned) {
            return null;
        }

        // Full 1x1 outer boundary faces route to their cardinal cullFace bucket for Vanilla/Sodium smooth AO & culling
        boolean onOuterBoundary = !isItemRender && isFlatAxisAligned && isOnOuterBoundary(pxArr, pyArr, pzArr, finalDir);
        if (onOuterBoundary && isFullBoundaryQuad(pxArr, pyArr, pzArr, finalDir)) {
            cullOut[0] = finalDir;
        }

        boolean useVanillaShade;
        boolean hasAo;

        if (emissive) {
            useVanillaShade = false;
            hasAo = false;
            for (int v = 0; v < 4; v++) {
                vertices[v * stride + 3] = 0xFFFFFFFF;
            }
        } else if (isItemRender) {
            // UI (Sawbench, Inventory, Hotbar) & Held in Hand: ALWAYS pure white vertex colors + native Vanilla 3D item lighting!
            // Prevents double-darkening when ItemRenderer applies GPU Lighting.setupFor3DItems() on curved/sloped normals.
            useVanillaShade = true;
            hasAo = false;
            for (int v = 0; v < 4; v++) {
                vertices[v * stride + 3] = 0xFFFFFFFF;
            }
        } else if (isFlatAxisAligned) {
            // Flat axis-aligned world faces: 100% native Vanilla/Sodium directional shade + smooth skylight & AO.
            // Disable Sodium partial-quad AO uniformly across any overhanging shape (stair banisters, overhanging
            // cornices, gable eaves, tall newels) so rails never split into bright/dark-gray AO patches at Y=0/1!
            useVanillaShade = true;
            hasAo = modelWithinUnitBounds && isWithinUnitBounds(pxArr, pyArr, pzArr);
            for (int v = 0; v < 4; v++) {
                vertices[v * stride + 3] = 0xFFFFFFFF;
            }
        } else if (shadersActive) {
            // Ghost previews when shaders are active
            useVanillaShade = false;
            hasAo = false;
            for (int v = 0; v < 4; v++) {
                vertices[v * stride + 3] = 0xFFFFFFFF;
            }
        } else {
            // Ghost previews when shaders are OFF: pure C-infinity world-normal sky-hemisphere shading
            useVanillaShade = false;
            hasAo = false;
            for (int v = 0; v < 4; v++) {
                float nx = nxArr[v];
                float ny = Math.clamp(nyArr[v], -1.0f, 1.0f);
                float nz = nzArr[v];
                float h2 = nx * nx + nz * nz;
                float horiz = h2 > 1e-6f ? (nx * nx * 0.60f + nz * nz * 0.80f) / h2 : 0.70f;
                float shade = horiz + 0.25f * ny + (0.75f - horiz) * ny * ny;
                int gray = Math.clamp(Math.round(shade * 255.0f), 0, 255);
                vertices[v * stride + 3] = 0xFF000000 | (gray << 16) | (gray << 8) | gray;
            }
        }

        // Align flat world faces to canonical FaceInfo corner order for Vanilla & Sodium smooth AO
        if (!emissive && !isItemRender && isFlatAxisAligned) {
            alignQuadToFaceInfo(vertices, stride, pxArr, pyArr, pzArr, finalDir);
        }

        return new BakedQuad(vertices, tintIndex, finalDir, newSprite, useVanillaShade, hasAo);
    }

    private static void applyTextureTransform(float normU, float normV, int texTransform, float[] uvOut) {
        float tu = normU;
        float tv = normV;
        if (texTransform != 0) {
            int flip = (texTransform >> 2) & 3;
            if (flip == 1) {
                tv = 1.0f - tv;
            } else if (flip == 2) {
                tu = 1.0f - tu;
            }
            switch (texTransform & 3) {
                case 1 -> {
                    float oldU = tu;
                    tu = 1.0f - tv;
                    tv = oldU;
                }
                case 2 -> {
                    tu = 1.0f - tu;
                    tv = 1.0f - tv;
                }
                case 3 -> {
                    float oldU = tu;
                    tu = tv;
                    tv = 1.0f - oldU;
                }
                default -> {}
            }
        }
        uvOut[0] = tu;
        uvOut[1] = tv;
    }

    private static boolean isWithinUnitBounds(float[] pxArr, float[] pyArr, float[] pzArr) {
        final float eps = 1e-4f;
        for (int v = 0; v < 4; v++) {
            if (pxArr[v] < -eps || pxArr[v] > 1.0f + eps
                || pyArr[v] < -eps || pyArr[v] > 1.0f + eps
                || pzArr[v] < -eps || pzArr[v] > 1.0f + eps) {
                return false;
            }
        }
        return true;
    }

    private static float snapUnit(float v) {
        if (Math.abs(v) <= 2e-5f) return 0.0f;
        if (Math.abs(v - 1.0f) <= 2e-5f) return 1.0f;
        return v;
    }

    /**
     * Cyclically shifts the 4 vertices (preserving outward CCW winding) so v0..v3 match
     * Minecraft's canonical FaceInfo.fromFacing(finalDir) corner layout (Top-Left, Bottom-Left, Bottom-Right, Top-Right).
     */
    private static void alignQuadToFaceInfo(
        int[] vertices,
        int stride,
        float[] pxArr,
        float[] pyArr,
        float[] pzArr,
        Direction dir
    ) {
        FaceInfo info = FaceInfo.fromFacing(dir);
        float[] cx = new float[4];
        float[] cy = new float[4];
        float[] cz = new float[4];
        for (int i = 0; i < 4; i++) {
            FaceInfo.VertexInfo vi = info.getVertexInfo(i);
            cx[i] = vi.xFace == FaceInfo.Constants.MIN_X ? 0.0f : 1.0f;
            cy[i] = vi.yFace == FaceInfo.Constants.MIN_Y ? 0.0f : 1.0f;
            cz[i] = vi.zFace == FaceInfo.Constants.MIN_Z ? 0.0f : 1.0f;
        }

        int bestShift = 0;
        float bestCost = Float.POSITIVE_INFINITY;
        for (int shift = 0; shift < 4; shift++) {
            float cost = 0.0f;
            for (int i = 0; i < 4; i++) {
                int src = (i + shift) & 3;
                float dx = pxArr[src] - cx[i];
                float dy = pyArr[src] - cy[i];
                float dz = pzArr[src] - cz[i];
                cost += dx * dx + dy * dy + dz * dz;
            }
            if (cost < bestCost) {
                bestCost = cost;
                bestShift = shift;
            }
        }

        if (bestShift != 0) {
            int[] copy = vertices.clone();
            for (int i = 0; i < 4; i++) {
                int src = (i + bestShift) & 3;
                System.arraycopy(copy, src * stride, vertices, i * stride, stride);
            }
        }
    }

    /**
     * ItemStack wrapper that overrides BOTH 3-arg and 5-arg NeoForge getQuads + render types
     * so Sawbench GUI previews, Output Slot, Hotbar, Hand, and Dropped Items show the exact mimicked block texture!
     */
    private static final class ItemMimicWrapper extends BakedModelWrapper<DynamicArchModel> {
        private final BlockState mimic;
        private final ModelData itemData;

        ItemMimicWrapper(DynamicArchModel parent, BlockState mimic) {
            super(parent);
            this.mimic = mimic;
            this.itemData = ModelData.builder().with(ArchBlockEntity.MIMIC_PROPERTY, mimic).build();
        }

        @Override
        public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, @NotNull RandomSource rand) {
            return originalModel.getQuads(state, side, rand, itemData, null);
        }

        @Override
        public @NotNull List<BakedQuad> getQuads(
            @Nullable BlockState state,
            @Nullable Direction side,
            @NotNull RandomSource rand,
            @NotNull ModelData extraData,
            @Nullable RenderType renderType
        ) {
            return originalModel.getQuads(state, side, rand, itemData, null);
        }

        @Override
        public TextureAtlasSprite getParticleIcon(@NotNull ModelData data) {
            return originalModel.getParticleIcon(itemData);
        }

        @Override
        public BakedModel applyTransform(ItemDisplayContext transformType, PoseStack poseStack, boolean applyLeftHandTransform) {
            super.applyTransform(transformType, poseStack, applyLeftHandTransform);
            return this;
        }

        @Override
        public List<BakedModel> getRenderPasses(ItemStack itemStack, boolean fabulous) {
            // Critical for NeoForge 1.21.1 ItemRenderer: ensures Sawbench GUI, Hotbar, Hand, and Jade render mimicked quads!
            return List.of(this);
        }

        @Override
        public List<RenderType> getRenderTypes(ItemStack itemStack, boolean fabulous) {
            BakedModel mimicModel = Minecraft.getInstance().getBlockRenderer().getBlockModel(mimic);
            return mimicModel.getRenderTypes(new ItemStack(mimic.getBlock()), fabulous);
        }
    }
}
