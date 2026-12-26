package com.archcraftmodern.compat;

import com.archcraftmodern.ArchCraftModern;
import com.archcraftmodern.block.ArchBlock;
import com.archcraftmodern.block.ArchBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Soft-compatibility bridge for Building Gadgets 2 (Copy-Paste, Building, and Exchanging Gadgets).
 *
 * Building Gadgets 2 intentionally copies only BlockStates (stripping BlockEntity NBT) for its Copy-Paste,
 * Building, and Exchanging Gadgets, which otherwise resets copied ArchBlocks to default White Concrete.
 * This bridge observes Building Gadgets 2 selections via standard NeoForge events and DataComponent inspection
 * (zero hard dependency or fragile Mixins), snapshots all ArchBlockEntity materials & texture transforms in the
 * copied region, and restores them onto untouched newly placed ArchBlocks on the exact same server tick—including
 * multi-material builds and 0/90/180/270-degree rotated pastes!
 */
@EventBusSubscriber(modid = ArchCraftModern.MOD_ID)
public final class ArchBuildingGadgetsCompat {
    private static final String BG2_NAMESPACE = "buildinggadgets2";
    private static final int MAX_COPY_VOLUME = 512_000;
    private static final int MAX_CHUNK_SPAN = 20;
    private static final long BUILD_SESSION_TTL_TICKS = 160L;
    private static final long PASTE_SESSION_TTL_TICKS = 300L;
    private static final double MAX_SESSION_DIST_SQ = 192.0 * 192.0;

    private record ArchStyle(
        BlockState mimic,
        @Nullable BlockState secondary,
        int textureTransform
    ) {
        static ArchStyle from(ArchBlockEntity be) {
            return new ArchStyle(be.getMimicState(), be.getSecondaryMimicState(), be.getTextureTransform());
        }
    }

    private record CopiedArchEntry(
        BlockPos relPos,
        BlockState origState,
        ArchStyle style
    ) {}

    private static final class CopySnapshot {
        final ResourceKey<Level> dimension;
        final BlockPos startPos;
        final BlockPos endPos;
        final int sizeX;
        final int sizeY;
        final int sizeZ;
        @Nullable final UUID copyUuid;
        final List<CopiedArchEntry> entries;
        final Map<BlockPos, CopiedArchEntry> byRelPos;
        @Nullable final ArchStyle uniformStyle;
        final ArchStyle dominantStyle;

        CopySnapshot(
            ResourceKey<Level> dimension,
            BlockPos startPos,
            BlockPos endPos,
            int sizeX,
            int sizeY,
            int sizeZ,
            @Nullable UUID copyUuid,
            List<CopiedArchEntry> entries,
            @Nullable ArchStyle uniformStyle,
            ArchStyle dominantStyle
        ) {
            this.dimension = dimension;
            this.startPos = startPos;
            this.endPos = endPos;
            this.sizeX = sizeX;
            this.sizeY = sizeY;
            this.sizeZ = sizeZ;
            this.copyUuid = copyUuid;
            this.entries = entries;
            this.byRelPos = new HashMap<>(entries.size() * 2);
            for (CopiedArchEntry e : entries) {
                this.byRelPos.put(e.relPos(), e);
            }
            this.uniformStyle = uniformStyle;
            this.dominantStyle = dominantStyle;
        }
    }

    private record Bg2GadgetInfo(
        String gadgetPath,
        @Nullable BlockPos copyStart,
        @Nullable BlockPos copyEnd,
        @Nullable BlockPos anchor,
        @Nullable BlockPos pasteOffset,
        @Nullable UUID copyUuid,
        String modeHint
    ) {
        boolean isCopyPaste() {
            return gadgetPath.contains("copy_paste") || gadgetPath.contains("copypaste");
        }

        boolean isBuildingOrExchanging() {
            return gadgetPath.contains("building") || gadgetPath.contains("exchanging");
        }

        boolean isCopyModeHint() {
            return modeHint.contains("copy") && !modeHint.contains("paste");
        }

        boolean isPasteModeHint() {
            return modeHint.contains("paste") && !modeHint.contains("copy");
        }
    }

    private static final class ActiveBuildSession {
        final ResourceKey<Level> dimension;
        final ArchStyle style;
        BlockPos centerPos;
        long lastActivityTick;

        ActiveBuildSession(ResourceKey<Level> dimension, ArchStyle style, BlockPos centerPos, long tick) {
            this.dimension = dimension;
            this.style = style;
            this.centerPos = centerPos;
            this.lastActivityTick = tick;
        }
    }

    private static final class ActivePasteSession {
        final ResourceKey<Level> dimension;
        final CopySnapshot snapshot;
        final BlockPos expectedOrigin;
        final Map<BlockPos, BlockState> placedBlocks = new LinkedHashMap<>();
        @Nullable BlockPos lockedOrigin = null;
        Rotation lockedRotation = Rotation.NONE;
        int lockedScore = -1;
        long lastActivityTick;

        ActivePasteSession(ResourceKey<Level> dimension, CopySnapshot snapshot, BlockPos expectedOrigin, long tick) {
            this.dimension = dimension;
            this.snapshot = snapshot;
            this.expectedOrigin = expectedOrigin;
            this.lastActivityTick = tick;
        }
    }

    private record PendingPlacement(ServerLevel level, BlockPos pos, BlockState state) {}

    private static final Map<UUID, ArchStyle> PICKED_STYLE_BY_PLAYER = new HashMap<>();
    private static final Map<UUID, CopySnapshot> COPY_BY_PLAYER = new HashMap<>();
    private static final Map<UUID, CopySnapshot> COPY_BY_UUID = new HashMap<>();
    private static final Map<UUID, BlockPos> LAST_COPY_START_CLICK = new HashMap<>();
    private static final Map<UUID, BlockPos> LAST_COPY_END_CLICK = new HashMap<>();
    private static final Map<UUID, ResourceKey<Level>> LAST_COPY_DIM = new HashMap<>();
    private static final Map<UUID, ActiveBuildSession> BUILD_SESSIONS = new HashMap<>();
    private static final Map<UUID, ActivePasteSession> PASTE_SESSIONS = new HashMap<>();
    private static final Map<UUID, InteractionHand> DEFERRED_SCAN_PLAYERS = new HashMap<>();
    private static final List<PendingPlacement> PENDING_PLACEMENTS = new ArrayList<>();
    private static long serverTickCounter = 0L;

    /**
     * Invoked from ArchBlock.onPlace on the server whenever a fresh ArchBlock is placed into the world.
     * Processed at the end of the same server tick so hand placements, WorldEdit, and BG2 Cut-Paste NBT
     * loads finish first (marking hasExplicitData = true) and are never overwritten.
     */
    public static void onArchBlockPlaced(ServerLevel level, BlockPos pos, BlockState state) {
        if (BUILD_SESSIONS.isEmpty() && PASTE_SESSIONS.isEmpty()) {
            return;
        }
        PENDING_PLACEMENTS.add(new PendingPlacement(level, pos.immutable(), state));
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ItemStack stack = event.getItemStack();
        Bg2GadgetInfo info = readBg2Info(stack);
        if (info == null) {
            return;
        }
        ServerLevel level = player.serverLevel();
        BlockPos clickedPos = event.getPos();
        Direction face = event.getFace() != null ? event.getFace() : Direction.UP;

        if (info.isBuildingOrExchanging()) {
            if (player.isShiftKeyDown()) {
                if (level.getBlockEntity(clickedPos) instanceof ArchBlockEntity be) {
                    PICKED_STYLE_BY_PLAYER.put(player.getUUID(), ArchStyle.from(be));
                }
            } else {
                ArchStyle picked = PICKED_STYLE_BY_PLAYER.get(player.getUUID());
                if (picked != null) {
                    BUILD_SESSIONS.put(
                        player.getUUID(),
                        new ActiveBuildSession(level.dimension(), picked, clickedPos.immutable(), serverTickCounter)
                    );
                }
            }
            return;
        }

        if (info.isCopyPaste()) {
            // Track fallback corner clicks only when not in Paste mode
            if (!info.isPasteModeHint()) {
                LAST_COPY_DIM.put(player.getUUID(), level.dimension());
                if (player.isShiftKeyDown()) {
                    LAST_COPY_END_CLICK.put(player.getUUID(), clickedPos.immutable());
                } else {
                    LAST_COPY_START_CLICK.put(player.getUUID(), clickedPos.immutable());
                }
            }
            // Schedule post-tick scan after BG2's own Item.use/useOn updates the gadget's DataComponents
            DEFERRED_SCAN_PLAYERS.put(player.getUUID(), event.getHand());

            // Refresh existing snapshot right now if available and open a PasteSession in case this click pastes
            CopySnapshot snap = refreshCopySnapshot(player, level, info);
            if (snap != null && !snap.entries.isEmpty() && !info.isCopyModeHint()) {
                BlockPos expectedOrigin = computeExpectedPasteOrigin(clickedPos, face, info);
                PASTE_SESSIONS.put(
                    player.getUUID(),
                    new ActivePasteSession(level.dimension(), snap, expectedOrigin, serverTickCounter)
                );
            }
        }
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ItemStack stack = event.getItemStack();
        Bg2GadgetInfo info = readBg2Info(stack);
        if (info == null) {
            return;
        }
        ServerLevel level = player.serverLevel();
        if (info.isBuildingOrExchanging()) {
            ArchStyle picked = PICKED_STYLE_BY_PLAYER.get(player.getUUID());
            if (picked != null && !player.isShiftKeyDown()) {
                BlockPos origin = info.anchor() != null ? info.anchor() : player.blockPosition();
                BUILD_SESSIONS.put(
                    player.getUUID(),
                    new ActiveBuildSession(level.dimension(), picked, origin.immutable(), serverTickCounter)
                );
            }
            return;
        }
        if (info.isCopyPaste()) {
            DEFERRED_SCAN_PLAYERS.put(player.getUUID(), event.getHand());
            CopySnapshot snap = refreshCopySnapshot(player, level, info);
            if (snap != null && !snap.entries.isEmpty() && !info.isCopyModeHint()) {
                BlockPos base = info.anchor() != null ? info.anchor() : player.blockPosition();
                BlockPos expectedOrigin = info.pasteOffset() != null ? base.offset(info.pasteOffset()) : base;
                PASTE_SESSIONS.put(
                    player.getUUID(),
                    new ActivePasteSession(level.dimension(), snap, expectedOrigin.immutable(), serverTickCounter)
                );
            }
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        serverTickCounter++;
        MinecraftServer server = event.getServer();

        // 1. Run deferred post-click scans (and periodic 5-tick scans for players holding a BG2 Copy-Paste gadget
        //    so edits made inside BG2's Copy-Paste GUI screen are also captured immediately!)
        if (!DEFERRED_SCAN_PLAYERS.isEmpty()) {
            for (Map.Entry<UUID, InteractionHand> entry : DEFERRED_SCAN_PLAYERS.entrySet()) {
                ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
                if (player != null) {
                    Bg2GadgetInfo info = readBg2Info(player.getItemInHand(entry.getValue()));
                    if (info != null && info.isCopyPaste()) {
                        refreshCopySnapshot(player, player.serverLevel(), info);
                    }
                }
            }
            DEFERRED_SCAN_PLAYERS.clear();
        }
        if ((serverTickCounter & 3L) == 0L) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                Bg2GadgetInfo info = readBg2Info(player.getMainHandItem());
                if (info == null) {
                    info = readBg2Info(player.getOffhandItem());
                }
                if (info != null && info.isCopyPaste()) {
                    refreshCopySnapshot(player, player.serverLevel(), info);
                }
            }
        }

        // 2. Process newly placed ArchBlocks from this tick whose BlockEntity received no explicit hand/NBT data
        if (!PENDING_PLACEMENTS.isEmpty()) {
            List<PendingPlacement> batch = new ArrayList<>(PENDING_PLACEMENTS);
            PENDING_PLACEMENTS.clear();
            for (PendingPlacement p : batch) {
                if (!p.level().isLoaded(p.pos())) continue;
                BlockState current = p.level().getBlockState(p.pos());
                if (!(current.getBlock() instanceof ArchBlock)) continue;
                if (!(p.level().getBlockEntity(p.pos()) instanceof ArchBlockEntity be)) continue;
                if (be.hasExplicitData()) continue;

                applyActiveSessionStyle(p.level(), p.pos(), current, be);
            }
        }

        // 3. Expire stale sessions cleanly
        if ((serverTickCounter & 31L) == 0L) {
            Iterator<ActiveBuildSession> bit = BUILD_SESSIONS.values().iterator();
            while (bit.hasNext()) {
                if (serverTickCounter - bit.next().lastActivityTick > BUILD_SESSION_TTL_TICKS) {
                    bit.remove();
                }
            }
            Iterator<ActivePasteSession> pit = PASTE_SESSIONS.values().iterator();
            while (pit.hasNext()) {
                if (serverTickCounter - pit.next().lastActivityTick > PASTE_SESSION_TTL_TICKS) {
                    pit.remove();
                }
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        PICKED_STYLE_BY_PLAYER.clear();
        COPY_BY_PLAYER.clear();
        COPY_BY_UUID.clear();
        LAST_COPY_START_CLICK.clear();
        LAST_COPY_END_CLICK.clear();
        LAST_COPY_DIM.clear();
        BUILD_SESSIONS.clear();
        PASTE_SESSIONS.clear();
        DEFERRED_SCAN_PLAYERS.clear();
        PENDING_PLACEMENTS.clear();
        serverTickCounter = 0L;
    }

    private static void applyActiveSessionStyle(
        ServerLevel level,
        BlockPos pos,
        BlockState state,
        ArchBlockEntity be
    ) {
        ResourceKey<Level> dim = level.dimension();

        // Priority 1: Active Copy-Paste Gadget session
        ActivePasteSession bestPaste = null;
        double bestPasteDistSq = MAX_SESSION_DIST_SQ;
        for (ActivePasteSession s : PASTE_SESSIONS.values()) {
            if (!s.dimension.equals(dim)) continue;
            if (serverTickCounter - s.lastActivityTick > PASTE_SESSION_TTL_TICKS) continue;
            double dSq = s.expectedOrigin.distSqr(pos);
            if (dSq < bestPasteDistSq) {
                bestPasteDistSq = dSq;
                bestPaste = s;
            }
        }
        if (bestPaste != null) {
            bestPaste.lastActivityTick = serverTickCounter;
            bestPaste.placedBlocks.put(pos.immutable(), state);
            CopySnapshot snap = bestPaste.snapshot;

            if (snap.uniformStyle != null) {
                applyStyle(be, snap.uniformStyle);
                return;
            }

            // Multi-material paste: solve or refine exact (origin, rotation) alignment!
            BlockPos prevOrigin = bestPaste.lockedOrigin;
            Rotation prevRot = bestPaste.lockedRotation;
            solvePasteAlignment(bestPaste);

            if (bestPaste.lockedOrigin != null) {
                boolean alignmentChanged = !Objects.equals(prevOrigin, bestPaste.lockedOrigin)
                    || prevRot != bestPaste.lockedRotation;
                if (alignmentChanged && bestPaste.placedBlocks.size() > 1) {
                    // Retroactively update earlier blocks in this paste if a later asymmetric block tightened alignment
                    for (Map.Entry<BlockPos, BlockState> placed : bestPaste.placedBlocks.entrySet()) {
                        BlockPos bp = placed.getKey();
                        if (level.getBlockEntity(bp) instanceof ArchBlockEntity targetBe) {
                            ArchStyle exact = lookupStyleAt(snap, bestPaste.lockedOrigin, bestPaste.lockedRotation, bp);
                            applyStyle(targetBe, exact != null ? exact : snap.dominantStyle);
                        }
                    }
                    return;
                }
                ArchStyle exact = lookupStyleAt(snap, bestPaste.lockedOrigin, bestPaste.lockedRotation, pos);
                applyStyle(be, exact != null ? exact : snap.dominantStyle);
                return;
            }

            applyStyle(be, snap.dominantStyle);
            return;
        }

        // Priority 2: Active Building Gadget / Exchanging Gadget session
        ActiveBuildSession bestBuild = null;
        double bestBuildDistSq = MAX_SESSION_DIST_SQ;
        for (ActiveBuildSession s : BUILD_SESSIONS.values()) {
            if (!s.dimension.equals(dim)) continue;
            if (serverTickCounter - s.lastActivityTick > BUILD_SESSION_TTL_TICKS) continue;
            double dSq = s.centerPos.distSqr(pos);
            if (dSq < bestBuildDistSq) {
                bestBuildDistSq = dSq;
                bestBuild = s;
            }
        }
        if (bestBuild != null) {
            bestBuild.lastActivityTick = serverTickCounter;
            bestBuild.centerPos = pos.immutable();
            applyStyle(be, bestBuild.style);
        }
    }

    private static void applyStyle(ArchBlockEntity be, ArchStyle style) {
        be.applyPlacementData(style.mimic(), style.secondary(), style.textureTransform());
    }

    private static void solvePasteAlignment(ActivePasteSession session) {
        CopySnapshot snap = session.snapshot;
        if (snap.entries.isEmpty() || session.placedBlocks.isEmpty()) {
            return;
        }

        // Fast check: if current locked alignment already matches 100% of placed blocks, keep it!
        if (session.lockedOrigin != null) {
            int currentScore = scoreAlignment(snap, session.lockedOrigin, session.lockedRotation, session.placedBlocks);
            if (currentScore == session.placedBlocks.size()) {
                session.lockedScore = currentScore;
                return;
            }
        }

        // Anchor candidate (origin, rotation) hypotheses using the rarest matching block type placed so far
        Map.Entry<BlockPos, BlockState> seed = null;
        int minCandidates = Integer.MAX_VALUE;
        for (Map.Entry<BlockPos, BlockState> placed : session.placedBlocks.entrySet()) {
            int count = 0;
            for (CopiedArchEntry e : snap.entries) {
                if (e.origState().getBlock() == placed.getValue().getBlock()) {
                    count++;
                }
            }
            if (count > 0 && count < minCandidates) {
                minCandidates = count;
                seed = placed;
                if (count == 1) break;
            }
        }
        if (seed == null) {
            return;
        }

        BlockPos seedPos = seed.getKey();
        BlockState seedState = seed.getValue();
        BlockPos bestOrigin = session.lockedOrigin;
        Rotation bestRot = session.lockedRotation;
        int bestScore = -1;
        double bestDistSq = Double.POSITIVE_INFINITY;

        for (Rotation rot : Rotation.values()) {
            for (CopiedArchEntry entry : snap.entries) {
                if (entry.origState().getBlock() != seedState.getBlock()) continue;
                BlockState rotated = entry.origState().rotate(rot);
                if (!statesMatchOrientation(rotated, seedState)) continue;

                BlockPos rotatedRel = rotateRelPos(entry.relPos(), snap.sizeX, snap.sizeZ, rot);
                BlockPos candOrigin = seedPos.subtract(rotatedRel);
                int score = scoreAlignment(snap, candOrigin, rot, session.placedBlocks);
                double distSq = candOrigin.distSqr(session.expectedOrigin);
                if (score > bestScore || (score == bestScore && distSq < bestDistSq)) {
                    bestScore = score;
                    bestDistSq = distSq;
                    bestOrigin = candOrigin;
                    bestRot = rot;
                }
            }
        }

        if (bestOrigin != null && bestScore > 0) {
            session.lockedOrigin = bestOrigin;
            session.lockedRotation = bestRot;
            session.lockedScore = bestScore;
        }
    }

    private static int scoreAlignment(
        CopySnapshot snap,
        BlockPos origin,
        Rotation rot,
        Map<BlockPos, BlockState> placedBlocks
    ) {
        int matches = 0;
        for (Map.Entry<BlockPos, BlockState> placed : placedBlocks.entrySet()) {
            BlockPos worldRel = placed.getKey().subtract(origin);
            BlockPos origRel = unrotateRelPos(worldRel, snap.sizeX, snap.sizeZ, rot);
            CopiedArchEntry entry = snap.byRelPos.get(origRel);
            if (entry != null && statesMatchOrientation(entry.origState().rotate(rot), placed.getValue())) {
                matches++;
            }
        }
        return matches;
    }

    @Nullable
    private static ArchStyle lookupStyleAt(CopySnapshot snap, BlockPos origin, Rotation rot, BlockPos worldPos) {
        BlockPos worldRel = worldPos.subtract(origin);
        BlockPos origRel = unrotateRelPos(worldRel, snap.sizeX, snap.sizeZ, rot);
        CopiedArchEntry entry = snap.byRelPos.get(origRel);
        return entry != null ? entry.style() : null;
    }

    private static boolean statesMatchOrientation(BlockState a, BlockState b) {
        if (a.getBlock() != b.getBlock()) return false;
        if (a.hasProperty(ArchBlock.FACING) && b.hasProperty(ArchBlock.FACING)
            && a.getValue(ArchBlock.FACING) != b.getValue(ArchBlock.FACING)) {
            return false;
        }
        return !a.hasProperty(ArchBlock.SPIN) || !b.hasProperty(ArchBlock.SPIN)
            || a.getValue(ArchBlock.SPIN).intValue() == b.getValue(ArchBlock.SPIN).intValue();
    }

    private static BlockPos rotateRelPos(BlockPos rel, int sizeX, int sizeZ, Rotation rot) {
        return switch (rot) {
            case CLOCKWISE_90 -> new BlockPos(sizeZ - 1 - rel.getZ(), rel.getY(), rel.getX());
            case CLOCKWISE_180 -> new BlockPos(sizeX - 1 - rel.getX(), rel.getY(), sizeZ - 1 - rel.getZ());
            case COUNTERCLOCKWISE_90 -> new BlockPos(rel.getZ(), rel.getY(), sizeX - 1 - rel.getX());
            case NONE -> rel;
        };
    }

    private static BlockPos unrotateRelPos(BlockPos rotRel, int sizeX, int sizeZ, Rotation rot) {
        return switch (rot) {
            case CLOCKWISE_90 -> new BlockPos(rotRel.getZ(), rotRel.getY(), sizeZ - 1 - rotRel.getX());
            case CLOCKWISE_180 -> new BlockPos(sizeX - 1 - rotRel.getX(), rotRel.getY(), sizeZ - 1 - rotRel.getZ());
            case COUNTERCLOCKWISE_90 -> new BlockPos(sizeX - 1 - rotRel.getZ(), rotRel.getY(), rotRel.getX());
            case NONE -> rotRel;
        };
    }

    private static BlockPos computeExpectedPasteOrigin(BlockPos clickedPos, Direction face, Bg2GadgetInfo info) {
        BlockPos base = info.anchor() != null ? info.anchor() : clickedPos.relative(face);
        return info.pasteOffset() != null ? base.offset(info.pasteOffset()).immutable() : base.immutable();
    }

    @Nullable
    private static CopySnapshot refreshCopySnapshot(ServerPlayer player, ServerLevel level, Bg2GadgetInfo info) {
        UUID playerId = player.getUUID();
        BlockPos start = info.copyStart();
        BlockPos end = info.copyEnd();
        if (start == null || end == null) {
            if (level.dimension().equals(LAST_COPY_DIM.get(playerId))) {
                start = start != null ? start : LAST_COPY_START_CLICK.get(playerId);
                end = end != null ? end : LAST_COPY_END_CLICK.get(playerId);
            }
        }
        if (start == null || end == null) {
            if (info.copyUuid() != null && COPY_BY_UUID.containsKey(info.copyUuid())) {
                return COPY_BY_UUID.get(info.copyUuid());
            }
            return COPY_BY_PLAYER.get(playerId);
        }

        // Reuse existing snapshot if exact same bounds + UUID + dimension were already scanned
        CopySnapshot existing = info.copyUuid() != null ? COPY_BY_UUID.get(info.copyUuid()) : COPY_BY_PLAYER.get(playerId);
        if (existing != null
            && existing.dimension.equals(level.dimension())
            && existing.startPos.equals(start)
            && existing.endPos.equals(end)
            && Objects.equals(existing.copyUuid, info.copyUuid())) {
            return existing;
        }

        int minX = Math.min(start.getX(), end.getX());
        int minY = Math.min(start.getY(), end.getY());
        int minZ = Math.min(start.getZ(), end.getZ());
        int maxX = Math.max(start.getX(), end.getX());
        int maxY = Math.max(start.getY(), end.getY());
        int maxZ = Math.max(start.getZ(), end.getZ());
        int sizeX = maxX - minX + 1;
        int sizeY = maxY - minY + 1;
        int sizeZ = maxZ - minZ + 1;
        if ((long) sizeX * sizeY * sizeZ > MAX_COPY_VOLUME) {
            return existing;
        }

        int minCx = minX >> 4;
        int maxCx = maxX >> 4;
        int minCz = minZ >> 4;
        int maxCz = maxZ >> 4;
        if ((maxCx - minCx) > MAX_CHUNK_SPAN || (maxCz - minCz) > MAX_CHUNK_SPAN) {
            return existing;
        }

        BlockPos minCorner = new BlockPos(minX, minY, minZ);
        List<CopiedArchEntry> entries = new ArrayList<>();
        Map<ArchStyle, Integer> styleCounts = new HashMap<>();

        // O(BlockEntities) chunk scan — instant even for large 64x64x64 regions!
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!(be instanceof ArchBlockEntity archBe)) continue;
                    BlockPos bp = be.getBlockPos();
                    if (bp.getX() < minX || bp.getX() > maxX
                        || bp.getY() < minY || bp.getY() > maxY
                        || bp.getZ() < minZ || bp.getZ() > maxZ) {
                        continue;
                    }
                    BlockState bs = archBe.getBlockState();
                    if (!(bs.getBlock() instanceof ArchBlock)) continue;
                    ArchStyle style = ArchStyle.from(archBe);
                    entries.add(new CopiedArchEntry(bp.subtract(minCorner), bs, style));
                    styleCounts.merge(style, 1, Integer::sum);
                }
            }
        }

        if (entries.isEmpty()) {
            return existing;
        }

        ArchStyle dominant = entries.get(0).style();
        int bestCount = 0;
        for (Map.Entry<ArchStyle, Integer> sc : styleCounts.entrySet()) {
            if (sc.getValue() > bestCount) {
                bestCount = sc.getValue();
                dominant = sc.getKey();
            }
        }
        ArchStyle uniform = styleCounts.size() == 1 ? dominant : null;

        CopySnapshot snap = new CopySnapshot(
            level.dimension(),
            start.immutable(),
            end.immutable(),
            sizeX,
            sizeY,
            sizeZ,
            info.copyUuid(),
            entries,
            uniform,
            dominant
        );
        COPY_BY_PLAYER.put(playerId, snap);
        if (info.copyUuid() != null) {
            COPY_BY_UUID.put(info.copyUuid(), snap);
        }
        return snap;
    }

    @Nullable
    private static Bg2GadgetInfo readBg2Info(ItemStack stack) {
        if (stack.isEmpty()) return null;
        ResourceLocation itemKey = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (itemKey == null || !BG2_NAMESPACE.equals(itemKey.getNamespace())) {
            return null;
        }

        BlockPos copyStart = null;
        BlockPos copyEnd = null;
        BlockPos anchor = null;
        BlockPos pasteOffset = null;
        UUID copyUuid = null;
        String modeHint = "";

        for (TypedDataComponent<?> comp : stack.getComponents()) {
            ResourceLocation compKey = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(comp.type());
            if (compKey == null || !BG2_NAMESPACE.equals(compKey.getNamespace())) {
                continue;
            }
            String p = compKey.getPath().toLowerCase(Locale.ROOT);
            Object val = comp.value();

            BlockPos bp = extractBlockPos(val);
            if (bp != null) {
                if (p.contains("start")) {
                    copyStart = bp;
                } else if (p.contains("end")) {
                    copyEnd = bp;
                } else if (p.contains("anchor")) {
                    anchor = bp;
                } else if (p.contains("paste") || p.contains("offset") || p.contains("rel")) {
                    pasteOffset = bp;
                }
                continue;
            }

            if (val instanceof UUID u) {
                if (copyUuid == null || p.contains("copy") || p.contains("uuid")) {
                    copyUuid = u;
                }
            } else if (val instanceof String s) {
                if (p.contains("uuid")) {
                    try {
                        copyUuid = UUID.fromString(s);
                    } catch (IllegalArgumentException ignored) {}
                } else if (p.contains("mode")) {
                    modeHint = s.toLowerCase(Locale.ROOT);
                }
            } else if (val instanceof CustomData cd) {
                CompoundTag tag = cd.copyTag();
                for (String tk : tag.getAllKeys()) {
                    String tl = tk.toLowerCase(Locale.ROOT);
                    if (tl.contains("start")) {
                        BlockPos parsed = NbtUtils.readBlockPos(tag, tk).orElse(null);
                        if (parsed != null) copyStart = parsed;
                    } else if (tl.contains("end")) {
                        BlockPos parsed = NbtUtils.readBlockPos(tag, tk).orElse(null);
                        if (parsed != null) copyEnd = parsed;
                    } else if (tl.contains("anchor")) {
                        BlockPos parsed = NbtUtils.readBlockPos(tag, tk).orElse(null);
                        if (parsed != null) anchor = parsed;
                    } else if (tl.contains("uuid") && tag.hasUUID(tk)) {
                        copyUuid = tag.getUUID(tk);
                    }
                }
            } else if (p.contains("mode") && val != null) {
                modeHint = val.toString().toLowerCase(Locale.ROOT);
            }
        }

        return new Bg2GadgetInfo(
            itemKey.getPath().toLowerCase(Locale.ROOT),
            copyStart,
            copyEnd,
            anchor,
            pasteOffset,
            copyUuid,
            modeHint
        );
    }

    @Nullable
    private static BlockPos extractBlockPos(@Nullable Object val) {
        if (val instanceof BlockPos bp) {
            return bp;
        }
        if (val instanceof GlobalPos gp) {
            return gp.pos();
        }
        return null;
    }

    private ArchBuildingGadgetsCompat() {}
}
