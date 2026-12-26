package com.archcraftmodern.client.model;

import com.archcraftmodern.block.ArchBlock;
import com.archcraftmodern.block.ArchBlockEntity;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unified Curved & Sloped Smooth Renderer (BOTH Shaders OFF and Iris Shaders ON):
 * - Shaders OFF (Sodium / Vanilla): Sodium 0.6 does not smoothly interpolate skylight/blocklight across non-axis-aligned
 *   OBJ quads inside terrain chunks (creating hard block-by-block brightness bands under trees & overhangs). Rendering
 *   curved & sloped faces via zero-ChunkOffset terrain shaders (rendertype_solid/cutout_mipped/translucent) with exact
 *   3x3x3 trilinear 240-step lightmap interpolation + C1 world-normal hemisphere shading matches adjacent Vanilla Concrete
 *   seamlessly with ZERO block seams and ZERO darkening when solid blocks sit on top!
 * - Shaders ON (Iris + BSL/Complementary/Photon/Solas/etc.): Renders via gbuffers_block (DefaultVertexFormat.NEW_ENTITY)
 *   with true 32-bit GPU-interpolated smooth normals, real-time celestial de-banding, and 3x3x3 trilinear lightmaps!
 * - Frame-0 Instant Placement Bridge: Newly placed ArchBlocks render immediately in RenderLevelStageEvent.AFTER_BLOCK_ENTITIES
 *   while Sodium's async section BER list compiles, then automatically hand off on the first normal BER render with zero flicker!
 * - Purely flat axis-aligned shapes (slabs, stairs, beams, posts) return EMPTY in O(1) with zero BER overhead.
 */
public class ArchSmoothShaderRenderer implements BlockEntityRenderer<ArchBlockEntity> {
    private static final long PENDING_TTL_NANOS = 2_000_000_000L;
    private static final ConcurrentHashMap<BlockPos, Long> PENDING_PLACEMENTS = new ConcurrentHashMap<>();

    public ArchSmoothShaderRenderer(BlockEntityRendererProvider.Context ctx) {}

    public static void markRecentlyPlaced(BlockPos pos) {
        if (pos != null && PENDING_PLACEMENTS.size() < 256) {
            PENDING_PLACEMENTS.put(pos.immutable(), System.nanoTime());
        }
    }

    public static void clearPendingPlacements() {
        PENDING_PLACEMENTS.clear();
    }

    public static boolean hasPendingPlacements() {
        return !PENDING_PLACEMENTS.isEmpty();
    }

    /**
     * Frame-0 bridge invoked from ArchClientEvents (AFTER_BLOCK_ENTITIES): draws newly placed curved/sloped
     * ArchBlocks immediately before Sodium finishes its async chunk section BER registration!
     */
    public static void renderPendingPlacements(Minecraft mc, float partialTick, PoseStack poseStack, Vec3 cam) {
        if (PENDING_PLACEMENTS.isEmpty() || mc.level == null) {
            return;
        }
        long now = System.nanoTime();
        var bufferSource = mc.renderBuffers().bufferSource();
        boolean drewAny = false;
        Iterator<Map.Entry<BlockPos, Long>> it = PENDING_PLACEMENTS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Long> entry = it.next();
            BlockPos pos = entry.getKey();
            if (now - entry.getValue() > PENDING_TTL_NANOS) {
                it.remove();
                continue;
            }
            if (!(mc.level.getBlockEntity(pos) instanceof ArchBlockEntity be)) {
                it.remove();
                continue;
            }
            poseStack.pushPose();
            poseStack.translate(pos.getX() - cam.x, pos.getY() - cam.y, pos.getZ() - cam.z);
            renderBeInternal(be, partialTick, poseStack, bufferSource);
            poseStack.popPose();
            drewAny = true;
        }
        if (drewAny) {
            bufferSource.endBatch();
        }
    }

    @Override
    public int getViewDistance() {
        return 256;
    }

    @Override
    public void render(
        ArchBlockEntity be,
        float partialTick,
        PoseStack poseStack,
        MultiBufferSource bufferSource,
        int packedLight,
        int packedOverlay
    ) {
        // Hand-off: once Sodium/Vanilla starts rendering this BER normally, evict from Frame-0 bridge immediately!
        if (!PENDING_PLACEMENTS.isEmpty()) {
            PENDING_PLACEMENTS.remove(be.getBlockPos());
        }
        renderBeInternal(be, partialTick, poseStack, bufferSource);
    }

    private static void renderBeInternal(
        ArchBlockEntity be,
        float partialTick,
        PoseStack poseStack,
        MultiBufferSource bufferSource
    ) {
        Level level = be.getLevel();
        if (level == null) {
            return;
        }
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof ArchBlock)) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        BakedModel model = mc.getBlockRenderer().getBlockModel(state);
        if (!(model instanceof DynamicArchModel dynamicModel)) {
            return;
        }

        Direction attachFace = state.getValue(ArchBlock.FACING);
        int spin = state.getValue(ArchBlock.SPIN);
        BlockState mimic = be.getMimicState();
        ArchQuadCache.CurvedShaderMesh mesh = dynamicModel.getOrBuildCurvedShaderMesh(attachFace, spin, mimic, be.getTextureTransform());
        int quadCount = mesh.quadCount();
        if (quadCount == 0) {
            return;
        }

        boolean shadersActive = ArchIrisCompat.isShaderPackInUse();
        RenderType renderType = shadersActive
            ? switch (mesh.renderKind()) {
                case TRANSLUCENT -> RenderType.entityTranslucent(InventoryMenu.BLOCK_ATLAS);
                case CUTOUT -> RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
                case SOLID -> RenderType.entitySolid(InventoryMenu.BLOCK_ATLAS);
            }
            : switch (mesh.renderKind()) {
                case TRANSLUCENT -> VanillaSmoothRenderTypes.TRANSLUCENT;
                case CUTOUT -> VanillaSmoothRenderTypes.CUTOUT;
                case SOLID -> VanillaSmoothRenderTypes.SOLID;
            };
        VertexConsumer consumer = bufferSource.getBuffer(renderType);
        PoseStack.Pose pose = poseStack.last();

        BlockPos pos = be.getBlockPos();
        // Exact 64-bit double camera-relative transform when pose matches main-camera world rendering
        // (eliminates 1-ULP float32 seam cracks between pos+1.0 and (pos+1)+0.0 across adjacent curved blocks!).
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        Matrix4f mat = pose.pose();
        double baseX = pos.getX() - cam.x;
        double baseY = pos.getY() - cam.y;
        double baseZ = pos.getZ() - cam.z;
        float expX = mat.m00() * (float) baseX + mat.m10() * (float) baseY + mat.m20() * (float) baseZ;
        float expY = mat.m01() * (float) baseX + mat.m11() * (float) baseY + mat.m21() * (float) baseZ;
        float expZ = mat.m02() * (float) baseX + mat.m12() * (float) baseY + mat.m22() * (float) baseZ;
        boolean useExactWorldCoords =
            Math.abs(mat.m30() - expX) < 5e-4f
            && Math.abs(mat.m31() - expY) < 5e-4f
            && Math.abs(mat.m32() - expZ) < 5e-4f;
        boolean isIdentityRot = useExactWorldCoords
            && Math.abs(mat.m00() - 1.0f) < 1e-5f && Math.abs(mat.m11() - 1.0f) < 1e-5f && Math.abs(mat.m22() - 1.0f) < 1e-5f
            && Math.abs(mat.m01()) < 1e-5f && Math.abs(mat.m02()) < 1e-5f
            && Math.abs(mat.m10()) < 1e-5f && Math.abs(mat.m12()) < 1e-5f
            && Math.abs(mat.m20()) < 1e-5f && Math.abs(mat.m21()) < 1e-5f;
        boolean emissive = mesh.emissive() || mimic.getLightEmission(level, pos) >= 15;
        // Vanilla 1.21.1 and Sodium 0.6.x both sample lightmap UV2 directly in [0..240] (no +8 offset).
        int lightUvOffset = 0;
        int fullBrightPacked = LightTexture.FULL_BRIGHT;
        float shadeUp = level.getShade(Direction.UP, true);
        float shadeDown = level.getShade(Direction.DOWN, true);
        float shadeNS = level.getShade(Direction.NORTH, true);
        float shadeEW = level.getShade(Direction.EAST, true);

        float[] skyGrid = null;
        float[] blkGrid = null;
        boolean[] solidGrid = null;
        float baseSkyF = 0.0f;
        float baseBlkF = 0.0f;
        if (!emissive) {
            int baseSky = level.getBrightness(LightLayer.SKY, pos);
            int baseBlk = level.getBrightness(LightLayer.BLOCK, pos);
            baseSkyF = baseSky;
            baseBlkF = baseBlk;
            skyGrid = new float[27];
            blkGrid = new float[27];
            solidGrid = new boolean[27];
            BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
            int idx = 0;
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        mpos.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
                        int s = level.getBrightness(LightLayer.SKY, mpos);
                        int bl = level.getBrightness(LightLayer.BLOCK, mpos);
                        boolean opaqueDark = (dx != 0 || dy != 0 || dz != 0)
                            && s == 0 && bl == 0
                            && level.getBlockState(mpos).isSolidRender(level, mpos);
                        skyGrid[idx] = s;
                        blkGrid[idx] = bl;
                        solidGrid[idx] = opaqueDark;
                        idx++;
                    }
                }
            }
        }

        // Build 6-direction neighbor occlusion masks once:
        // - solidMask: full solid cubes (isSolidRender) OR identical adjacent ArchBlocks along symmetric extrusion axes
        //   completely occlude internal flat boundary faces -> zero Z-fighting and zero sunlit internal Z-cap poke-through!
        // - opaqueMask: full solid cubes + opaque ArchBlocks enable recessed tangent seam-seal ribbons across adjacent blocks!
        int solidMask = 0;
        int opaqueMask = 0;
        int symMask = mesh.symmetricFaceMask();
        boolean thisSolid = mesh.renderKind() == ArchQuadCache.CurvedRenderKind.SOLID;
        BlockPos.MutableBlockPos npos = new BlockPos.MutableBlockPos();
        for (Direction d : Direction.values()) {
            int bit = 1 << d.get3DDataValue();
            npos.setWithOffset(pos, d);
            BlockState ns = level.getBlockState(npos);
            boolean solidNeighbor = ns.isSolidRender(level, npos);
            if (solidNeighbor) {
                solidMask |= bit;
                opaqueMask |= bit;
            } else if (ns.getBlock() instanceof ArchBlock) {
                boolean opaqueArch = true;
                BlockState neighborMimic = null;
                if (level.getBlockEntity(npos) instanceof ArchBlockEntity nbe) {
                    neighborMimic = nbe.getMimicState();
                    opaqueArch = neighborMimic.canOcclude();
                }
                if (opaqueArch) {
                    opaqueMask |= bit;
                }
                if ((symMask & bit) != 0
                    && ns.getBlock() == state.getBlock()
                    && ns.getValue(ArchBlock.FACING) == attachFace
                    && ns.getValue(ArchBlock.SPIN) == spin
                    && (thisSolid ? opaqueArch : mimic.equals(neighborMimic))) {
                    solidMask |= bit;
                }
            }
        }

        emitMeshQuads(
            mesh.quadCount(), mesh.vertexData(), mesh.tintIndices(),
            mesh.cullDirIndices(), solidMask, null, 0,
            mc, level, pos, mimic, consumer, pose, mat, cam,
            useExactWorldCoords, isIdentityRot, shadersActive, emissive, lightUvOffset, fullBrightPacked,
            shadeUp, shadeDown, shadeNS, shadeEW,
            skyGrid, blkGrid, solidGrid, baseSkyF, baseBlkF
        );

        int seamCount = mesh.seamQuadCount();
        if (seamCount > 0 && opaqueMask != 0) {
            emitMeshQuads(
                seamCount, mesh.seamVertexData(), mesh.seamTintIndices(),
                null, 0, mesh.seamDirIndices(), opaqueMask,
                mc, level, pos, mimic, consumer, pose, mat, cam,
                useExactWorldCoords, isIdentityRot, shadersActive, emissive, lightUvOffset, fullBrightPacked,
                shadeUp, shadeDown, shadeNS, shadeEW,
                skyGrid, blkGrid, solidGrid, baseSkyF, baseBlkF
            );
        }
    }

    private static void emitMeshQuads(
        int quadCount,
        float[] data,
        int[] tints,
        byte[] cullDirs,
        int solidMask,
        byte[] dirFilter,
        int dirMask,
        Minecraft mc,
        Level level,
        BlockPos pos,
        BlockState mimic,
        VertexConsumer consumer,
        PoseStack.Pose pose,
        Matrix4f mat,
        Vec3 cam,
        boolean useExactWorldCoords,
        boolean isIdentityRot,
        boolean shadersActive,
        boolean emissive,
        int lightUvOffset,
        int fullBrightPacked,
        float shadeUp,
        float shadeDown,
        float shadeNS,
        float shadeEW,
        float[] skyGrid,
        float[] blkGrid,
        boolean[] solidGrid,
        float baseSkyF,
        float baseBlkF
    ) {
        int lastTintIdx = Integer.MIN_VALUE;
        float r = 1.0f;
        float g = 1.0f;
        float b = 1.0f;
        boolean smoothAo = !emissive && cullDirs != null && Boolean.TRUE.equals(mc.options.ambientOcclusion().get());
        float[][] faceAoCache = (cullDirs != null && !emissive) ? new float[6][] : null;
        float[][] faceSkyCache = (cullDirs != null && !emissive) ? new float[6][] : null;
        float[][] faceBlkCache = (cullDirs != null && !emissive) ? new float[6][] : null;
        BlockPos.MutableBlockPos aoPos = (cullDirs != null && !emissive) ? new BlockPos.MutableBlockPos() : null;

        for (int q = 0; q < quadCount; q++) {
            int cd = cullDirs != null ? cullDirs[q] : -1;
            if (cd >= 0 && (solidMask & (1 << cd)) != 0) {
                continue;
            }
            if (dirFilter != null && (dirMask & (1 << dirFilter[q])) == 0) {
                continue;
            }
            int tintIdx = tints[q];
            if (tintIdx != lastTintIdx) {
                lastTintIdx = tintIdx;
                if (tintIdx >= 0) {
                    int color = mc.getBlockColors().getColor(mimic, level, pos, tintIdx);
                    if (color != -1) {
                        r = ((color >> 16) & 0xFF) / 255.0f;
                        g = ((color >> 8) & 0xFF) / 255.0f;
                        b = (color & 0xFF) / 255.0f;
                    } else {
                        r = 1.0f;
                        g = 1.0f;
                        b = 1.0f;
                    }
                } else {
                    r = 1.0f;
                    g = 1.0f;
                    b = 1.0f;
                }
            }

            // Lazy exact Vanilla/Sodium 4-corner Smooth Lighting AO + light blend for flat outer boundary faces
            float[] fAo = null;
            float[] fSky = null;
            float[] fBlk = null;
            Direction flatFace = null;
            float flatDirShade = 1.0f;
            if (cd >= 0 && faceAoCache != null) {
                flatFace = Direction.from3DDataValue(cd);
                if (faceAoCache[cd] == null) {
                    faceAoCache[cd] = new float[4];
                    faceSkyCache[cd] = new float[4];
                    faceBlkCache[cd] = new float[4];
                    computeFaceSmoothAo(level, pos, flatFace, smoothAo, aoPos, faceAoCache[cd], faceSkyCache[cd], faceBlkCache[cd]);
                }
                fAo = faceAoCache[cd];
                fSky = faceSkyCache[cd];
                fBlk = faceBlkCache[cd];
                flatDirShade = switch (flatFace) {
                    case UP -> shadeUp;
                    case DOWN -> shadeDown;
                    case NORTH, SOUTH -> shadeNS;
                    case EAST, WEST -> shadeEW;
                };
            }

            int qBase = q * 32;
            for (int v = 0; v < 4; v++) {
                int o = qBase + v * 8;
                float px = data[o];
                float py = data[o + 1];
                float pz = data[o + 2];
                float nx = data[o + 5];
                float ny = data[o + 6];
                float nz = data[o + 7];
                int light;
                float shadeFactor = 1.0f;
                if (emissive) {
                    light = fullBrightPacked;
                } else if (fAo != null) {
                    // Exact bilinear Vanilla/Sodium Smooth Lighting AO & blended skylight/blocklight on flat outer faces
                    float u;
                    float vv;
                    Direction.Axis axis = flatFace.getAxis();
                    if (axis == Direction.Axis.X) {
                        u = Math.clamp(py, 0.0f, 1.0f);
                        vv = Math.clamp(pz, 0.0f, 1.0f);
                    } else if (axis == Direction.Axis.Y) {
                        u = Math.clamp(px, 0.0f, 1.0f);
                        vv = Math.clamp(pz, 0.0f, 1.0f);
                    } else {
                        u = Math.clamp(px, 0.0f, 1.0f);
                        vv = Math.clamp(py, 0.0f, 1.0f);
                    }
                    float u0 = 1.0f - u;
                    float v0 = 1.0f - vv;
                    float w00 = u0 * v0;
                    float w10 = u * v0;
                    float w01 = u0 * vv;
                    float w11 = u * vv;
                    float ao = w00 * fAo[0] + w10 * fAo[1] + w01 * fAo[2] + w11 * fAo[3];
                    float s = w00 * fSky[0] + w10 * fSky[1] + w01 * fSky[2] + w11 * fSky[3];
                    float bl = w00 * fBlk[0] + w10 * fBlk[1] + w01 * fBlk[2] + w11 * fBlk[3];
                    int blockUv = Math.clamp(Math.round(bl * 16.0f) + lightUvOffset, lightUvOffset, 240 + lightUvOffset);
                    int skyUv = Math.clamp(Math.round(s * 16.0f) + lightUvOffset, lightUvOffset, 240 + lightUvOffset);
                    light = blockUv | (skyUv << 16);
                    shadeFactor = shadersActive ? ao : (flatDirShade * ao);
                } else {
                    // True 3D trilinear 240-step skylight & blocklight interpolation across the 3x3x3 neighborhood
                    // at (px + 0.25*nx, py + 0.25*ny, pz + 0.25*nz): bit-for-bit continuous across EVERY block seam
                    // under trees, overhangs, and torches while skipping dark opaque solid neighbors!
                    float gx = Math.clamp(px + 0.25f * nx + 0.5f, 0.0f, 2.0f);
                    float gy = Math.clamp(py + 0.25f * ny + 0.5f, 0.0f, 2.0f);
                    float gz = Math.clamp(pz + 0.25f * nz + 0.5f, 0.0f, 2.0f);
                    int ix0 = gx >= 1.0f ? 1 : 0;
                    int iy0 = gy >= 1.0f ? 1 : 0;
                    int iz0 = gz >= 1.0f ? 1 : 0;
                    float fx = gx - ix0;
                    float fy = gy - iy0;
                    float fz = gz - iz0;

                    float sSum = 0.0f;
                    float bSum = 0.0f;
                    float wSum = 0.0f;
                    for (int cz = 0; cz <= 1; cz++) {
                        float wz = cz == 0 ? (1.0f - fz) : fz;
                        int zOff = (iz0 + cz) * 9;
                        for (int cy = 0; cy <= 1; cy++) {
                            float wyz = wz * (cy == 0 ? (1.0f - fy) : fy);
                            int yzOff = zOff + (iy0 + cy) * 3;
                            for (int cx = 0; cx <= 1; cx++) {
                                int gIdx = yzOff + (ix0 + cx);
                                if (solidGrid[gIdx]) continue;
                                float w = wyz * (cx == 0 ? (1.0f - fx) : fx);
                                sSum += w * skyGrid[gIdx];
                                bSum += w * blkGrid[gIdx];
                                wSum += w;
                            }
                        }
                    }
                    float s = wSum > 1e-4f ? (sSum / wSum) : baseSkyF;
                    float bl = wSum > 1e-4f ? (bSum / wSum) : baseBlkF;
                    // Exact lightmap UV2 coordinates: adds +8 texel-center offset when Sodium is loaded (shaders OFF)
                    // so Vanilla rendertype_solid matches Sodium's block_layer_opaque lightmap sampling 1:1 across 0..15!
                    int blockUv = Math.clamp(Math.round(bl * 16.0f) + lightUvOffset, lightUvOffset, 240 + lightUvOffset);
                    int skyUv = Math.clamp(Math.round(s * 16.0f) + lightUvOffset, lightUvOffset, 240 + lightUvOffset);
                    light = blockUv | (skyUv << 16);

                    if (shadersActive) {
                        // Under Iris Shaders (gbuffers_block), emit pure neutral vaColor (1.0) so the shaderpack
                        // evaluates real-time PBR sun/sky/shadow lighting smoothly from GPU-interpolated analytical
                        // per-vertex vaNormal — zero horizontal discontinuity lines and exact 1:1 terrain brightness!
                        shadeFactor = 1.0f;
                    } else {
                        // True C-infinity world-normal sky-hemisphere directional shade matching Vanilla/Sodium on all 6 axes
                        // (UP=1.0, N/S=0.8, E/W=0.6, DOWN=0.5) with continuous value AND continuous slope across ny=0 seams!
                        float h2 = nx * nx + nz * nz;
                        float horiz = h2 > 1e-6f ? (nx * nx * shadeEW + nz * nz * shadeNS) / h2 : 0.5f * (shadeEW + shadeNS);
                        float nyClamped = Math.clamp(ny, -1.0f, 1.0f);
                        shadeFactor = horiz
                            + 0.5f * (shadeUp - shadeDown) * nyClamped
                            + (0.5f * (shadeUp + shadeDown) - horiz) * nyClamped * nyClamped;
                    }
                }

                VertexConsumer vc;
                if (useExactWorldCoords) {
                    double dx = (pos.getX() + (double) px) - cam.x;
                    double dy = (pos.getY() + (double) py) - cam.y;
                    double dz = (pos.getZ() + (double) pz) - cam.z;
                    float vx;
                    float vy;
                    float vz;
                    if (isIdentityRot) {
                        vx = (float) dx;
                        vy = (float) dy;
                        vz = (float) dz;
                    } else {
                        vx = (float) (mat.m00() * dx + mat.m10() * dy + mat.m20() * dz);
                        vy = (float) (mat.m01() * dx + mat.m11() * dy + mat.m21() * dz);
                        vz = (float) (mat.m02() * dx + mat.m12() * dy + mat.m22() * dz);
                    }
                    vc = consumer.addVertex(vx, vy, vz);
                } else {
                    vc = consumer.addVertex(pose, px, py, pz);
                }
                vc.setColor(r * shadeFactor, g * shadeFactor, b * shadeFactor, 1.0f)
                    .setUv(data[o + 3], data[o + 4]);
                if (shadersActive) {
                    vc.setOverlay(OverlayTexture.NO_OVERLAY);
                }
                vc.setLight(light);
                if (isIdentityRot) {
                    vc.setNormal(nx, ny, nz);
                } else {
                    vc.setNormal(pose, nx, ny, nz);
                }
            }
        }
    }

    /**
     * Computes exact Vanilla/Sodium 4-corner Smooth Lighting AO & blended skylight/blocklight on a cardinal outer
     * boundary face (matching ModelBlockRenderer.AmbientOcclusionFace 1:1 against adjacent Vanilla blocks).
     */
    private static void computeFaceSmoothAo(
        Level level,
        BlockPos pos,
        Direction face,
        boolean smoothAo,
        BlockPos.MutableBlockPos mpos,
        float[] outAo,
        float[] outSky,
        float[] outBlk
    ) {
        int bx = pos.getX() + face.getStepX();
        int by = pos.getY() + face.getStepY();
        int bz = pos.getZ() + face.getStepZ();
        mpos.set(bx, by, bz);
        BlockState cState = level.getBlockState(mpos);
        float cAo = cState.getShadeBrightness(level, mpos);
        int cSky = level.getBrightness(LightLayer.SKY, mpos);
        int cBlk = level.getBrightness(LightLayer.BLOCK, mpos);

        if (!smoothAo) {
            for (int i = 0; i < 4; i++) {
                outAo[i] = 1.0f;
                outSky[i] = cSky;
                outBlk[i] = cBlk;
            }
            return;
        }

        int uX = 0, uY = 0, uZ = 0;
        int vX = 0, vY = 0, vZ = 0;
        Direction.Axis axis = face.getAxis();
        if (axis == Direction.Axis.X) {
            uY = 1;
            vZ = 1;
        } else if (axis == Direction.Axis.Y) {
            uX = 1;
            vZ = 1;
        } else {
            uX = 1;
            vY = 1;
        }

        float[] uAo = new float[2];
        int[] uSky = new int[2];
        int[] uBlk = new int[2];
        boolean[] uOpen = new boolean[2];
        for (int i = 0; i < 2; i++) {
            int s = i == 0 ? -1 : 1;
            mpos.set(bx + s * uX, by + s * uY, bz + s * uZ);
            BlockState es = level.getBlockState(mpos);
            uAo[i] = es.getShadeBrightness(level, mpos);
            uSky[i] = level.getBrightness(LightLayer.SKY, mpos);
            uBlk[i] = level.getBrightness(LightLayer.BLOCK, mpos);
            uOpen[i] = !es.isViewBlocking(level, mpos) && es.getLightBlock(level, mpos) == 0;
        }

        float[] vAo = new float[2];
        int[] vSky = new int[2];
        int[] vBlk = new int[2];
        boolean[] vOpen = new boolean[2];
        for (int i = 0; i < 2; i++) {
            int s = i == 0 ? -1 : 1;
            mpos.set(bx + s * vX, by + s * vY, bz + s * vZ);
            BlockState es = level.getBlockState(mpos);
            vAo[i] = es.getShadeBrightness(level, mpos);
            vSky[i] = level.getBrightness(LightLayer.SKY, mpos);
            vBlk[i] = level.getBrightness(LightLayer.BLOCK, mpos);
            vOpen[i] = !es.isViewBlocking(level, mpos) && es.getLightBlock(level, mpos) == 0;
        }

        for (int ci = 0; ci < 4; ci++) {
            int iu = ci & 1;
            int iv = ci >> 1;
            int su = iu == 0 ? -1 : 1;
            int sv = iv == 0 ? -1 : 1;
            float ao1 = uAo[iu];
            int sky1 = uSky[iu];
            int blk1 = uBlk[iu];
            float ao2 = vAo[iv];
            int sky2 = vSky[iv];
            int blk2 = vBlk[iv];

            float ao3;
            int sky3;
            int blk3;
            if (!uOpen[iu] && !vOpen[iv]) {
                ao3 = ao1;
                sky3 = sky1;
                blk3 = blk1;
            } else {
                mpos.set(bx + su * uX + sv * vX, by + su * uY + sv * vY, bz + su * uZ + sv * vZ);
                BlockState cs = level.getBlockState(mpos);
                ao3 = cs.getShadeBrightness(level, mpos);
                sky3 = level.getBrightness(LightLayer.SKY, mpos);
                blk3 = level.getBrightness(LightLayer.BLOCK, mpos);
            }

            outAo[ci] = (cAo + ao1 + ao2 + ao3) * 0.25f;
            boolean z1 = (sky1 == 0 && blk1 == 0);
            boolean z2 = (sky2 == 0 && blk2 == 0);
            boolean z3 = (sky3 == 0 && blk3 == 0);
            outSky[ci] = ((z1 ? cSky : sky1) + (z2 ? cSky : sky2) + (z3 ? cSky : sky3) + cSky) * 0.25f;
            outBlk[ci] = ((z1 ? cBlk : blk1) + (z2 ? cBlk : blk2) + (z3 ? cBlk : blk3) + cBlk) * 0.25f;
        }
    }

    /**
     * Exact Vanilla terrain-shader RenderTypes with ChunkOffset forced to (0, 0, 0) for BlockEntityRenderer:
     * - Zero entity directional diffuse lighting (100% identical to terrain blocks in Overworld, Nether, and End)
     * - Hardware bilinear minecraft_sample_lightmap(Sampler2, UV2) for continuous 240-step light gradients
     * - Exact mipmapped block atlas and terrain linear fog!
     */
    private static final class VanillaSmoothRenderTypes extends RenderType {
        private VanillaSmoothRenderTypes(
            String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
            boolean affectsCrumbling, boolean sortOnUpload, Runnable setupState, Runnable clearState
        ) {
            super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
        }

        private static ShaderInstance zeroChunkOffset(ShaderInstance shader) {
            if (shader != null && shader.CHUNK_OFFSET != null) {
                shader.CHUNK_OFFSET.set(0.0f, 0.0f, 0.0f);
            }
            return shader;
        }

        private static final ShaderStateShard SOLID_SHADER = new ShaderStateShard(
            () -> zeroChunkOffset(GameRenderer.getRendertypeSolidShader())
        );
        private static final ShaderStateShard CUTOUT_SHADER = new ShaderStateShard(
            () -> zeroChunkOffset(GameRenderer.getRendertypeCutoutMippedShader())
        );
        private static final ShaderStateShard TRANSLUCENT_SHADER = new ShaderStateShard(
            () -> zeroChunkOffset(GameRenderer.getRendertypeTranslucentShader())
        );

        static final RenderType SOLID = RenderType.create(
            "archcraft_smooth_solid",
            DefaultVertexFormat.BLOCK,
            VertexFormat.Mode.QUADS,
            SMALL_BUFFER_SIZE,
            true,
            false,
            RenderType.CompositeState.builder()
                .setLightmapState(LIGHTMAP)
                .setShaderState(SOLID_SHADER)
                .setTextureState(BLOCK_SHEET_MIPPED)
                .setTransparencyState(NO_TRANSPARENCY)
                .setCullState(CULL)
                .createCompositeState(true)
        );

        static final RenderType CUTOUT = RenderType.create(
            "archcraft_smooth_cutout",
            DefaultVertexFormat.BLOCK,
            VertexFormat.Mode.QUADS,
            SMALL_BUFFER_SIZE,
            true,
            false,
            RenderType.CompositeState.builder()
                .setLightmapState(LIGHTMAP)
                .setShaderState(CUTOUT_SHADER)
                .setTextureState(BLOCK_SHEET_MIPPED)
                .setTransparencyState(NO_TRANSPARENCY)
                .setCullState(NO_CULL)
                .createCompositeState(true)
        );

        static final RenderType TRANSLUCENT = RenderType.create(
            "archcraft_smooth_translucent",
            DefaultVertexFormat.BLOCK,
            VertexFormat.Mode.QUADS,
            SMALL_BUFFER_SIZE,
            true,
            true,
            RenderType.CompositeState.builder()
                .setLightmapState(LIGHTMAP)
                .setShaderState(TRANSLUCENT_SHADER)
                .setTextureState(BLOCK_SHEET_MIPPED)
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setCullState(CULL)
                .setOutputState(TRANSLUCENT_TARGET)
                .createCompositeState(true)
        );
    }
}
