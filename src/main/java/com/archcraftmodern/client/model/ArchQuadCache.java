package com.archcraftmodern.client.model;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Strictly memory-safe bounded quad cache:
 * - maximumSize(2048) + expireAfterAccess(10, TimeUnit.MINUTES)
 * - Automatic eviction on ModelEvent.BakingCompleted & resource pack reload so stale
 *   TextureAtlasSprite references are never leaked.
 */
public final class ArchQuadCache {
    public record CacheKey(
        String shapeId,
        int stateHash,
        BlockState mimicState,
        @Nullable RenderType renderType,
        boolean shadersActive,
        boolean omitCurvedForBer,
        boolean isItemRender,
        int texTransform
    ) {}

    public record QuadBuckets(
        List<BakedQuad> general,
        List<BakedQuad>[] sided
    ) {
        public List<BakedQuad> forSide(@Nullable Direction side) {
            return side == null ? general : sided[side.get3DDataValue()];
        }
    }

    public enum CurvedRenderKind {
        SOLID,
        CUTOUT,
        TRANSLUCENT
    }

    /**
     * Pre-unpacked curved-surface mesh for ArchSmoothShaderRenderer (used ONLY when Iris Shaders are active).
     * Flat layout: 32 floats per quad (4 vertices x [x, y, z, u, v, nx, ny, nz]) + 3 floats per quad faceNormals.
     */
    public record CurvedShaderMesh(
        int quadCount,
        float[] vertexData,
        float[] faceNormals,
        int[] tintIndices,
        Direction[] faceDirs,
        byte[] cullDirIndices,
        int symmetricFaceMask,
        boolean emissive,
        CurvedRenderKind renderKind,
        int seamQuadCount,
        byte[] seamDirIndices,
        float[] seamVertexData,
        float[] seamFaceNormals,
        int[] seamTintIndices
    ) {
        public static final CurvedShaderMesh EMPTY = new CurvedShaderMesh(
            0, new float[0], new float[0], new int[0], new Direction[0], new byte[0], 0, false, CurvedRenderKind.SOLID,
            0, new byte[0], new float[0], new float[0], new int[0]
        );
    }

    public record CurvedKey(
        String shapeId,
        int stateHash,
        BlockState mimicState,
        int texTransform
    ) {}

    private static final Cache<CacheKey, QuadBuckets> CACHE = CacheBuilder.newBuilder()
        .maximumSize(2048)
        .expireAfterAccess(10, TimeUnit.MINUTES)
        .build();

    private static final Cache<CurvedKey, CurvedShaderMesh> CURVED_CACHE = CacheBuilder.newBuilder()
        .maximumSize(2048)
        .expireAfterAccess(10, TimeUnit.MINUTES)
        .build();

    public static QuadBuckets getOrCompute(CacheKey key, Supplier<QuadBuckets> baker) {
        QuadBuckets cached = CACHE.getIfPresent(key);
        if (cached != null) {
            return cached;
        }
        QuadBuckets computed = baker.get();
        CACHE.put(key, computed);
        return computed;
    }

    public static CurvedShaderMesh getOrComputeCurved(CurvedKey key, Supplier<CurvedShaderMesh> baker) {
        CurvedShaderMesh cached = CURVED_CACHE.getIfPresent(key);
        if (cached != null) {
            return cached;
        }
        CurvedShaderMesh computed = baker.get();
        CURVED_CACHE.put(key, computed);
        return computed;
    }

    public static void invalidateAll() {
        CACHE.invalidateAll();
        CURVED_CACHE.invalidateAll();
    }

    private ArchQuadCache() {}
}
