package com.archcraftmodern.block;

import com.archcraftmodern.config.ArchConfig;
import com.archcraftmodern.item.ArchitectsWrenchItem;
import com.archcraftmodern.item.BlockSettingsData;
import com.archcraftmodern.item.ToolStorage;
import com.archcraftmodern.registry.ArchDataComponents;
import com.archcraftmodern.registry.ShapeDefinition;
import com.archcraftmodern.registry.SymmetryMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 10x Smart Architectural Placement & Wrench Rotation Engine supporting both AUTO (default) and HAND config modes:
 * - AUTO mode (config/archcraftmodern-common.toml -> placementMode = "AUTO"):
 *     1. Banister snapping onto stairs & balustrades.
 *     2. Lateral same-shape / compatible continuation runs (strictly on extrusion/end faces — never hijacks face-on clicks!).
 *     3. Automatic 3D context detection at placePos:
 *        * CORNER shapes: 2-wall & 3-wall corner flush snapping + single-wall cursor-guided flush snapping!
 *        * DIRECTIONAL edges/slopes/mouldings: wall-click flush alignment (even while walking sideways along a wall!)
 *          + single adjacent wall edge snapping on floors/ceilings!
 *        * Symmetric walk-through arches: automatic 1-wide doorway span detection between opposite walls!
 *        * Axial cylinders/pillars & wall plates: flush mounting on walls + end-to-end horizontal extension!
 * - HAND mode (config/archcraftmodern-common.toml -> placementMode = "HAND"):
 *     Pure manual look-direction + Shift + G (side lock) + R (rotation) without automatic neighbor snapping.
 * - Live PlacementCheck & WrenchCheck validate target replaceability and exact REAL collision shape against entities.
 */
public final class ArchPlacement {
    public record Result(Direction attachFace, int spin, String stepUsed, float localHitX, float localHitZ) {}

    public record PlacementCheck(
        boolean canPlace,
        boolean blockedByEntity,
        boolean blockedByBlock,
        String statusText,
        Result orientation
    ) {}

    public record WrenchCheck(
        boolean canApply,
        boolean blockedByEntity,
        boolean isMaterialSwap,
        @Nullable BlockState swapMimic,
        Direction currentFace,
        int currentSpin,
        Direction targetFace,
        int targetSpin,
        String stepUsed,
        String statusText
    ) {}

    private static final Map<UUID, Integer> PLAYER_SPIN_OFFSETS = new ConcurrentHashMap<>();
    /** 0 = Auto, 1 = DOWN (Floor), 2 = UP (Ceiling), 3 = NORTH, 4 = SOUTH, 5 = EAST, 6 = WEST */
    private static final Map<UUID, Integer> PLAYER_FACE_MODES = new ConcurrentHashMap<>();
    /** Packed Texture Brush setting per player: bits 0..1 = rot (0..3), bits 2..3 = flip (0..2). */
    private static final Map<UUID, Integer> PLAYER_BRUSH_SETTINGS = new ConcurrentHashMap<>();

    private static final Direction[] HORIZONTAL_DIRS = {
        Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST
    };

    private ArchPlacement() {}

    public static void setPlayerSpinOffset(UUID playerId, int offset) {
        if (playerId == null) return;
        int clean = offset & 3;
        if (clean == 0) {
            PLAYER_SPIN_OFFSETS.remove(playerId);
        } else {
            PLAYER_SPIN_OFFSETS.put(playerId, clean);
        }
    }

    public static int getPlayerSpinOffset(UUID playerId) {
        return playerId == null ? 0 : PLAYER_SPIN_OFFSETS.getOrDefault(playerId, 0);
    }

    public static void setPlayerFaceMode(UUID playerId, int faceMode) {
        if (playerId == null) return;
        int clean = Math.floorMod(faceMode, 7);
        if (clean == 0) {
            PLAYER_FACE_MODES.remove(playerId);
        } else {
            PLAYER_FACE_MODES.put(playerId, clean);
        }
    }

    public static int getPlayerFaceMode(UUID playerId) {
        return playerId == null ? 0 : PLAYER_FACE_MODES.getOrDefault(playerId, 0);
    }

    public static void setPlayerBrushTransform(UUID playerId, int transform) {
        if (playerId == null) return;
        int rot = transform & 3;
        int flip = (transform >> 2) & 3;
        if (flip > 2) flip = 0;
        int clean = rot | (flip << 2);
        if (clean == 0) {
            PLAYER_BRUSH_SETTINGS.remove(playerId);
        } else {
            PLAYER_BRUSH_SETTINGS.put(playerId, clean);
        }
    }

    public static int getPlayerBrushTransform(UUID playerId) {
        return playerId == null ? 0 : PLAYER_BRUSH_SETTINGS.getOrDefault(playerId, 0);
    }

    public static int getPlayerBrushRot(UUID playerId) {
        return getPlayerBrushTransform(playerId) & 3;
    }

    public static int getPlayerBrushFlip(UUID playerId) {
        int f = (getPlayerBrushTransform(playerId) >> 2) & 3;
        return f <= 2 ? f : 0;
    }

    public static String formatBrushFlipShort(int flip) {
        return switch (flip) {
            case 1 -> "Flip V";
            case 2 -> "Flip H";
            default -> "Normal";
        };
    }

    public static void clearAllPlayerSpinOffsets() {
        PLAYER_SPIN_OFFSETS.clear();
        PLAYER_FACE_MODES.clear();
        PLAYER_BRUSH_SETTINGS.clear();
    }

    public static Direction faceModeToDirection(int faceMode) {
        return switch (Math.floorMod(faceMode, 7)) {
            case 1 -> Direction.DOWN;
            case 2 -> Direction.UP;
            case 3 -> Direction.NORTH;
            case 4 -> Direction.SOUTH;
            case 5 -> Direction.EAST;
            case 6 -> Direction.WEST;
            default -> null;
        };
    }

    public static String formatDirectionShort(Direction dir) {
        if (dir == null) return "AUTO";
        return switch (dir) {
            case DOWN -> "FLOOR";
            case UP -> "CEILING";
            case NORTH -> "NORTH";
            case SOUTH -> "SOUTH";
            case EAST -> "EAST";
            case WEST -> "WEST";
        };
    }

    public static String formatFaceStatus(int faceMode, Direction resolvedAttach) {
        Direction locked = faceModeToDirection(faceMode);
        if (locked != null) {
            return formatDirectionShort(locked) + " (LOCK)";
        }
        return resolvedAttach != null ? ("Auto->" + formatDirectionShort(resolvedAttach)) : "Auto";
    }

    public static String formatSpinStatus(int spinOffset, int resolvedSpin) {
        int extra = spinOffset & 3;
        int deg = (resolvedSpin & 3) * 90;
        return switch (extra) {
            case 1 -> "+90° (" + deg + "°)";
            case 2 -> "+180° REV (" + deg + "°)";
            case 3 -> "+270° (" + deg + "°)";
            default -> "Auto->" + deg + "°";
        };
    }

    public static String formatSpinOffsetShort(int spinOffset) {
        return switch (spinOffset & 3) {
            case 1 -> "+90°";
            case 2 -> "+180° REV";
            case 3 -> "+270°";
            default -> "Auto";
        };
    }

    public static String formatFaceModeShort(int faceMode) {
        Direction locked = faceModeToDirection(faceMode);
        return locked == null ? "Auto" : formatDirectionShort(locked);
    }

    public static PlacementCheck checkPlacement(
        Level level,
        BlockPlaceContext ctx,
        ArchBlock archBlock,
        int spinOffset,
        int faceMode
    ) {
        boolean sneaking = ctx.getPlayer() != null && ctx.getPlayer().isShiftKeyDown();
        BlockSettingsData baked = ctx.getItemInHand().get(ArchDataComponents.BLOCK_SETTINGS.get());
        Result orientation;
        if (baked != null && baked.lockOrientation()) {
            // Exact locked side + spin stored on this block stack.
            orientation = new Result(baked.attachFace(), baked.spin() & 3, "Preset", 0.5f, 0.5f);
        } else {
            int effectiveSpin = (baked != null && (baked.spin() & 3) != 0) ? (baked.spin() & 3) : spinOffset;
            orientation = orient(
                level,
                ctx.getClickedPos(),
                ctx.getClickedFace(),
                ctx.getClickLocation(),
                ctx.getHorizontalDirection(),
                sneaking,
                effectiveSpin,
                faceMode,
                archBlock.definition()
            );
        }

        boolean replaceable = ctx.canPlace();
        if (!replaceable) {
            return new PlacementCheck(false, false, true, "Blocked: Space Occupied", orientation);
        }

        BlockPos pos = ctx.getClickedPos();
        BlockState candidateState = archBlock.defaultBlockState()
            .setValue(ArchBlock.FACING, orientation.attachFace())
            .setValue(ArchBlock.SPIN, orientation.spin());
        VoxelShape realCollision = archBlock.getCollisionShapeForState(candidateState);
        boolean entityClear = realCollision.isEmpty()
            || level.isUnobstructed(null, realCollision.move(pos.getX(), pos.getY(), pos.getZ()));

        if (!entityClear) {
            return new PlacementCheck(false, true, false, "Blocked: Entity Inside", orientation);
        }

        return new PlacementCheck(true, false, false, "Ready", orientation);
    }

    /**
     * Unified Architect's Wrench target computation shared by server clicks, 3D ghost preview, Vanilla HUD, and Jade.
     * Uses the exact same [G] side lock & [R] spin controls as block placement, but modifies an already-placed ArchBlock in-place.
     */
    public static @Nullable WrenchCheck computeWrenchTarget(
        Level level,
        Player player,
        BlockPos pos,
        Direction clickedFace,
        Vec3 clickLocation,
        BlockState currentState,
        int spinOffset,
        int faceMode
    ) {
        if (!(currentState.getBlock() instanceof ArchBlock archBlock) || player == null) {
            return null;
        }

        Direction curFace = currentState.getValue(ArchBlock.FACING);
        int curSpin = currentState.getValue(ArchBlock.SPIN) & 3;
        boolean sneaking = player.isShiftKeyDown();

        // 1. Shift + Off-Hand (or opposite hand) non-Arch full block -> swap mimicked texture in-place
        if (sneaking) {
            InteractionHand wrenchHand = player.getMainHandItem().getItem() instanceof ArchitectsWrenchItem
                ? InteractionHand.MAIN_HAND
                : InteractionHand.OFF_HAND;
            InteractionHand otherHand = ToolStorage.oppositeHand(wrenchHand);
            ItemStack otherStack = player.getItemInHand(otherHand);
            BlockState swapMimic = ToolStorage.extractValidMimicState(otherStack);
            if (swapMimic != null) {
                boolean sameMaterial = level.getBlockEntity(pos) instanceof ArchBlockEntity be
                    && be.getMimicState().equals(swapMimic);
                String srcTag = wrenchHand == InteractionHand.MAIN_HAND ? "Off-Hand" : "Main-Hand";
                return new WrenchCheck(
                    !sameMaterial,
                    false,
                    true,
                    swapMimic,
                    curFace,
                    curSpin,
                    curFace,
                    curSpin,
                    "Swap -> " + swapMimic.getBlock().getName().getString() + " [" + srcTag + "]",
                    sameMaterial ? "Already using this material" : ("Ready (Uses 1 from " + srcTag + ")")
                );
            }
        }

        // 2. Wrench NEVER randomly jumps or changes side based on which face you aim at!
        //    It starts strictly from the block's current (curFace, curSpin) and ONLY rotates/moves
        //    when the player explicitly chooses a side via [G] or a rotation step via [R].
        Direction lockedFace = faceModeToDirection(faceMode);
        int extraSpin = spinOffset & 3;
        Direction targetFace = (lockedFace != null) ? lockedFace : curFace;
        int targetSpin = (curSpin + extraSpin) & 3;

        String stepUsed;
        if (lockedFace != null && extraSpin != 0) {
            stepUsed = "G: " + formatDirectionShort(targetFace) + " + R: +" + (extraSpin * 90) + "°";
        } else if (lockedFace != null) {
            stepUsed = "G: " + formatDirectionShort(targetFace);
        } else if (extraSpin != 0) {
            stepUsed = "R: +" + (extraSpin * 90) + "°";
        } else {
            stepUsed = "Press [G] Side or [R] Rotate";
        }

        BlockState candidateState = currentState
            .setValue(ArchBlock.FACING, targetFace)
            .setValue(ArchBlock.SPIN, targetSpin);
        VoxelShape realCollision = archBlock.getCollisionShapeForState(candidateState);
        boolean entityClear = realCollision.isEmpty()
            || level.isUnobstructed(null, realCollision.move(pos.getX(), pos.getY(), pos.getZ()));

        return new WrenchCheck(
            entityClear,
            !entityClear,
            false,
            null,
            curFace,
            curSpin,
            targetFace,
            targetSpin,
            stepUsed,
            entityClear ? "Ready" : "Blocked: Entity Inside"
        );
    }

    public static Result orient(
        BlockGetter level,
        BlockPos placePos,
        Direction clickedFace,
        Vec3 clickLocation,
        Direction playerHorizontalFacing,
        boolean sneaking,
        ShapeDefinition def
    ) {
        return orient(level, placePos, clickedFace, clickLocation, playerHorizontalFacing, sneaking, 0, 0, def);
    }

    public static Result orient(
        BlockGetter level,
        BlockPos placePos,
        Direction clickedFace,
        Vec3 clickLocation,
        Direction playerHorizontalFacing,
        boolean sneaking,
        int spinOffset,
        ShapeDefinition def
    ) {
        return orient(level, placePos, clickedFace, clickLocation, playerHorizontalFacing, sneaking, spinOffset, 0, def);
    }

    public static Result orient(
        BlockGetter level,
        BlockPos placePos,
        Direction clickedFace,
        Vec3 clickLocation,
        Direction playerHorizontalFacing,
        boolean sneaking,
        int spinOffset,
        int faceMode,
        ShapeDefinition def
    ) {
        // Clamped local hit relative to destination block center in [-0.5, +0.5]
        float hx = (float) Math.clamp(clickLocation.x - (placePos.getX() + 0.5), -0.5, 0.5);
        float hy = (float) Math.clamp(clickLocation.y - (placePos.getY() + 0.5), -0.5, 0.5);
        float hz = (float) Math.clamp(clickLocation.z - (placePos.getZ() + 0.5), -0.5, 0.5);
        int extraSpin = spinOffset & 3;
        Direction lockedFace = faceModeToDirection(faceMode);
        boolean autoMode = ArchConfig.isAutoPlacement();
        boolean smartSnap = ArchConfig.isSmartNeighborSnap();
        boolean smartCorner = ArchConfig.isSmartCornerDetection();

        BlockPos neighborPos = placePos.relative(clickedFace.getOpposite());
        BlockState neighborState = level.getBlockState(neighborPos);

        // =========================================================================
        // Stage 1 — Banister / End-Piece Snapping onto Same-Side Neighbor (!sneaking)
        // =========================================================================
        if (autoMode && !sneaking && extraSpin == 0 && lockedFace == null && def.banister() && neighborState.getBlock() instanceof ArchBlock neighborArch) {
            Direction nSide = neighborState.getValue(ArchBlock.FACING);
            int nSpin = neighborState.getValue(ArchBlock.SPIN);
            if (nSide == clickedFace.getOpposite()) {
                int alignedSpin = (nSpin - neighborArch.definition().placementTurnOffset() + def.placementTurnOffset()) & 3;
                return new Result(nSide, alignedSpin, "Auto: Banister Snap", hx, hz);
            }
        }

        // =========================================================================
        // Stage 2 — Smart Neighbor Continuation & Side-by-Side Copy (AUTO only)
        // Checks the clicked ArchBlock first, then scans all adjacent neighbors of
        // placePos so clicking the floor/wall/ceiling NEXT TO an existing roof, slope,
        // arch, cornice, or pillar seamlessly copies its exact orientation!
        // =========================================================================
        if (smartSnap && !sneaking && lockedFace == null) {
            // 2a. Direct click on a compatible ArchBlock's continuation face
            if (neighborState.getBlock() instanceof ArchBlock neighborArch) {
                ShapeDefinition nDef = neighborArch.definition();
                if (isCompatibleContinuation(def, nDef)) {
                    Direction nSide = neighborState.getValue(ArchBlock.FACING);
                    int nSpin = neighborState.getValue(ArchBlock.SPIN);

                    if (def.symmetryMode() == SymmetryMode.INVARIANT && isAxialPillar(def)) {
                        if (clickedFace == nSide || clickedFace == nSide.getOpposite()) {
                            return new Result(nSide, 0, "Auto: Pillar Run", hx, hz);
                        }
                    } else if (def.symmetryMode() == SymmetryMode.CORNER) {
                        if (clickedFace == nSide || clickedFace == nSide.getOpposite()) {
                            int nBaseSpin = (nSpin - nDef.placementTurnOffset()) & 3;
                            int alignedSpin = (nBaseSpin + def.placementTurnOffset()) & 3;
                            ArchOrientation.Orientation rot = ArchOrientation.rotateAroundAxis(nSide, alignedSpin, clickedFace.getOpposite(), extraSpin);
                            return new Result(rot.attachFace(), rot.spin(), appendSpinTag("Auto: Corner Stack", extraSpin), hx, hz);
                        }
                    } else if (def.symmetryMode() == SymmetryMode.DIRECTIONAL) {
                        int nBaseSpin = (nSpin - nDef.placementTurnOffset()) & 3;
                        Direction nLeft = ArchOrientation.transformDirection(nSide, nBaseSpin, Direction.WEST);
                        Direction nRight = ArchOrientation.transformDirection(nSide, nBaseSpin, Direction.EAST);
                        if (clickedFace == nLeft || clickedFace == nRight) {
                            int alignedSpin = (nBaseSpin + def.placementTurnOffset()) & 3;
                            ArchOrientation.Orientation rot = ArchOrientation.rotateAroundAxis(nSide, alignedSpin, clickedFace.getOpposite(), extraSpin);
                            return new Result(rot.attachFace(), rot.spin(), appendSpinTag("Auto: Run Continue", extraSpin), hx, hz);
                        }
                    }
                }
            }

            // 2b. Adjacent-neighbor copy when clicking the floor/ceiling/wall next to an existing compatible ArchBlock
            Direction supportDir = clickedFace.getOpposite();
            Direction[] scanOrder = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.DOWN, Direction.UP};
            for (Direction toAdj : scanOrder) {
                if (toAdj == supportDir) continue;
                BlockPos adjPos = placePos.relative(toAdj);
                BlockState adjState = level.getBlockState(adjPos);
                if (!(adjState.getBlock() instanceof ArchBlock adjArch)) continue;

                ShapeDefinition nDef = adjArch.definition();
                if (!isCompatibleContinuation(def, nDef)) continue;

                Direction nSide = adjState.getValue(ArchBlock.FACING);
                int nSpin = adjState.getValue(ArchBlock.SPIN);
                Direction fromNeighborToPlace = toAdj.getOpposite();

                // Verify the neighbor's attachment plane OR another solid mounting face matches our clicked support
                Direction neighborLocalSupport = ArchOrientation.inverseTransformDirection(nSide, nSpin, supportDir);
                boolean planeMatches = (nSide == supportDir)
                    || nDef.faceSolidity(neighborLocalSupport) >= 0.45f
                    || isSupportSolid(level, placePos, nSide);
                if (!planeMatches) continue;

                if (def.symmetryMode() == SymmetryMode.DIRECTIONAL) {
                    int nBaseSpin = (nSpin - nDef.placementTurnOffset()) & 3;
                    Direction nLeft = ArchOrientation.transformDirection(nSide, nBaseSpin, Direction.WEST);
                    Direction nRight = ArchOrientation.transformDirection(nSide, nBaseSpin, Direction.EAST);
                    if (fromNeighborToPlace == nLeft || fromNeighborToPlace == nRight) {
                        int alignedSpin = (nBaseSpin + def.placementTurnOffset()) & 3;
                        ArchOrientation.Orientation rot = extraSpin == 0
                            ? new ArchOrientation.Orientation(nSide, alignedSpin)
                            : ArchOrientation.rotateAroundAxis(nSide, alignedSpin, nSide, extraSpin);
                        return new Result(rot.attachFace(), rot.spin(), appendSpinTag("Auto: Copy Neighbor", extraSpin), hx, hz);
                    }
                } else if (def.symmetryMode() == SymmetryMode.INVARIANT && isAxialPillar(def)) {
                    if (fromNeighborToPlace == nSide || fromNeighborToPlace == nSide.getOpposite()) {
                        return new Result(nSide, 0, "Auto: Copy Pillar", hx, hz);
                    }
                } else if (def.symmetryMode() == SymmetryMode.CORNER) {
                    if (fromNeighborToPlace == nSide || fromNeighborToPlace == nSide.getOpposite()) {
                        int nBaseSpin = (nSpin - nDef.placementTurnOffset()) & 3;
                        int alignedSpin = (nBaseSpin + def.placementTurnOffset()) & 3;
                        ArchOrientation.Orientation rot = extraSpin == 0
                            ? new ArchOrientation.Orientation(nSide, alignedSpin)
                            : ArchOrientation.rotateAroundAxis(nSide, alignedSpin, nSide, extraSpin);
                        return new Result(rot.attachFace(), rot.spin(), appendSpinTag("Auto: Copy Corner", extraSpin), hx, hz);
                    }
                }
            }
        }

        // =========================================================================
        // Stage 3 — 10x Geometry-Driven 24-Orientation 3D Contact Solver (AUTO mode)
        // Automatically scores ALL 24 (attachFace, spin) orientations using each shape's
        // REAL 3D flat-face solidity profile against the clicked Wall/Ceiling/Floor
        // AND all 6 surrounding neighbors! Works universally for arches, edges, slopes,
        // coves, rounded corners, louvers, half-cylinders, overhangs, cornices & microblocks.
        // =========================================================================
        if (autoMode && smartCorner && !sneaking && lockedFace == null && shouldUse24ContactSolver(def)) {
            Result solved = solveBest24Orientation(
                level, placePos, clickedFace, playerHorizontalFacing, hx, hy, hz, extraSpin, def
            );
            if (solved != null) {
                return solved;
            }
        }

        // =========================================================================
        // Stage 4 — Specialized Architectural Rules & Manual HAND / G-Lock / Shift Modes
        // Handles:
        //   * Walk-through symmetric span arches (always upright on Floor, Ceiling & Wall!)
        //   * Classical capitals (always upright so wide abacus hugs Ceiling & neck sits on Pillar!)
        //   * Axial pillars & flat wall plates (flush mount on all 6 faces!)
        //   * Gravity-upright stairs, railings, slabs, friezes & near-full-cube cutouts
        //   * Full manual HAND mode, [G] Side Lock, and [Shift] Wall/Flip overrides
        // =========================================================================
        Direction attachFace;
        boolean autoVerticalAttach = false;
        if (lockedFace != null) {
            attachFace = lockedFace;
        } else if (isSymmetricSpanArch(def) && !sneaking) {
            // Walk-through arches have flat lintel on local UP and open arch on local DOWN:
            // ALWAYS upright (attachFace = DOWN) on Floor, Ceiling (flat top hugs ceiling!), and Wall!
            attachFace = Direction.DOWN;
        } else if (isClassicalCapital(def) && !sneaking) {
            // Classical capitals (Doric/Ionic/Corinthian): always upright on Floor (sits on pillar)
            // AND Ceiling (wide 16x16 abacus sits flush against ceiling)!
            attachFace = Direction.DOWN;
        } else if (clickedFace == Direction.UP) {
            // Top of any block: Normal = Upright (DOWN), Shift = Upside-down (UP)
            attachFace = sneaking ? Direction.UP : Direction.DOWN;
        } else if (clickedFace == Direction.DOWN) {
            // Underside of any ceiling/leaves: Normal = Upside-down (UP), Shift = Upright (DOWN)
            attachFace = sneaking ? Direction.DOWN : Direction.UP;
        } else if (isAxialPillar(def) || isFlatWallPlate(def)) {
            // Cylinders, pillars, poles, thin covers/panels & hemispheres mount flush on clicked wall;
            // Shift places them upright/upside-down vertically!
            attachFace = sneaking ? (hy > 0.0f ? Direction.UP : Direction.DOWN) : clickedFace.getOpposite();
        } else if (sneaking) {
            // Holding Shift on ANY vertical wall mounts bottom base flush sideways against that wall!
            attachFace = clickedFace.getOpposite();
        } else {
            // Normal vertical-wall click (gravity-upright shapes or HAND mode):
            boolean solidUp = autoMode && smartCorner && isSupportSolid(level, placePos, Direction.UP);
            boolean solidDown = autoMode && smartCorner && isSupportSolid(level, placePos, Direction.DOWN);
            if (solidUp && !solidDown) {
                attachFace = Direction.UP;
                autoVerticalAttach = true;
            } else if (solidDown && !solidUp) {
                attachFace = Direction.DOWN;
                autoVerticalAttach = true;
            } else {
                attachFace = hy > 0.0f ? Direction.UP : Direction.DOWN;
            }
        }

        // =========================================================================
        // Stage 5 — Turn (0..3) Resolution for Specialized / HAND / G-Lock / Shift Modes
        // =========================================================================
        float[] local = new float[3];
        ArchOrientation.inverseTransformVector(attachFace, 0, hx, hy, hz, local);
        float lx = local[0];
        float lz = local[2];

        int baseSpin;
        String autoReason = null;

        switch (def.symmetryMode()) {
            case INVARIANT -> {
                baseSpin = 0;
                if (autoMode && lockedFace == null && !sneaking) {
                    if (clickedFace.getAxis().isHorizontal() && (isAxialPillar(def) || isFlatWallPlate(def))) {
                        autoReason = "Auto: Wall Mount";
                    } else if (isClassicalCapital(def) && clickedFace == Direction.DOWN) {
                        autoReason = "Auto: Ceiling Capital";
                    }
                }
            }
            case CORNER -> {
                int smartSpin = -1;
                if (autoMode && smartCorner && lockedFace == null && !sneaking) {
                    if (attachFace.getAxis().isVertical()) {
                        List<Direction> walls = findSolidNeighbors(level, placePos, HORIZONTAL_DIRS);
                        if (clickedFace.getAxis().isHorizontal()) {
                            Direction clickedWall = clickedFace.getOpposite();
                            Direction perpWall = findPerpendicularWall(walls, clickedWall, hx, hy, hz);
                            if (perpWall != null) {
                                smartSpin = findCornerSpinForWalls(attachFace, clickedWall, perpWall);
                                if (smartSpin >= 0) autoReason = "Auto: 2-Wall Corner";
                            }
                            if (smartSpin < 0) {
                                smartSpin = findCornerSpinForSingleWall(attachFace, clickedWall, hx, hy, hz);
                                if (smartSpin >= 0) {
                                    autoReason = autoVerticalAttach
                                        ? (attachFace == Direction.UP ? "Auto: Ceiling+Wall" : "Auto: Floor+Wall")
                                        : "Auto: Wall Flush";
                                }
                            }
                        } else if (walls.size() == 2 && walls.get(0).getAxis() != walls.get(1).getAxis()) {
                            smartSpin = findCornerSpinForWalls(attachFace, walls.get(0), walls.get(1));
                            if (smartSpin >= 0) autoReason = "Auto: 2-Wall Corner";
                        } else if (walls.size() == 1) {
                            smartSpin = findCornerSpinForSingleWall(attachFace, walls.get(0), hx, hy, hz);
                            if (smartSpin >= 0) {
                                autoReason = attachFace == Direction.UP ? "Auto: Ceiling+Wall" : "Auto: Floor+Wall";
                            }
                        }
                    } else {
                        Direction[] planeDirs = getPerpendicularDirections(attachFace);
                        List<Direction> planeWalls = findSolidNeighbors(level, placePos, planeDirs);
                        if (planeWalls.size() == 2 && planeWalls.get(0).getAxis() != planeWalls.get(1).getAxis()) {
                            smartSpin = findCornerSpinForWalls(attachFace, planeWalls.get(0), planeWalls.get(1));
                            if (smartSpin >= 0) autoReason = "Auto: 3D Corner";
                        } else if (planeWalls.size() == 1) {
                            smartSpin = findCornerSpinForSingleWall(attachFace, planeWalls.get(0), hx, hy, hz);
                            if (smartSpin >= 0) autoReason = "Auto: Wall Edge";
                        }
                    }
                }

                if (smartSpin >= 0) {
                    baseSpin = (smartSpin + extraSpin) & 3;
                } else {
                    if (lx < 0.0f && lz >= 0.0f) {
                        baseSpin = 0; // (-X, +Z)
                    } else if (lx < 0.0f && lz < 0.0f) {
                        baseSpin = 1; // (-X, -Z)
                    } else if (lx >= 0.0f && lz < 0.0f) {
                        baseSpin = 2; // (+X, -Z)
                    } else {
                        baseSpin = 3; // (+X, +Z)
                    }
                    baseSpin = (baseSpin + extraSpin) & 3;
                }
            }
            case DIRECTIONAL -> {
                if (attachFace.getAxis().isVertical()) {
                    Direction facing = (playerHorizontalFacing != null && playerHorizontalFacing.getAxis().isHorizontal())
                        ? playerHorizontalFacing
                        : Direction.NORTH;

                    Direction targetBack = null;
                    if (autoMode && smartCorner && lockedFace == null && !sneaking) {
                        if (isSymmetricSpanArch(def)) {
                            boolean solidN = isSupportSolid(level, placePos, Direction.NORTH);
                            boolean solidS = isSupportSolid(level, placePos, Direction.SOUTH);
                            boolean solidE = isSupportSolid(level, placePos, Direction.EAST);
                            boolean solidW = isSupportSolid(level, placePos, Direction.WEST);
                            if (solidE && solidW && !(solidN && solidS)) {
                                targetBack = Direction.EAST;
                                autoReason = "Auto: Doorway Span";
                            } else if (solidN && solidS && !(solidE && solidW)) {
                                targetBack = Direction.NORTH;
                                autoReason = "Auto: Doorway Span";
                            } else if (clickedFace.getAxis().isHorizontal()) {
                                targetBack = clickedFace.getOpposite();
                                autoReason = "Auto: Wall Arch";
                            } else if (clickedFace == Direction.DOWN) {
                                autoReason = "Auto: Ceiling Arch";
                            }
                        } else if (clickedFace.getAxis().isHorizontal()) {
                            targetBack = clickedFace.getOpposite();
                            if (autoVerticalAttach) {
                                autoReason = attachFace == Direction.UP ? "Auto: Ceiling+Wall" : "Auto: Floor+Wall";
                            } else {
                                autoReason = attachFace == Direction.UP ? "Auto: Upper Wall" : "Auto: Lower Wall";
                            }
                        } else {
                            List<Direction> walls = findSolidNeighbors(level, placePos, HORIZONTAL_DIRS);
                            if (walls.size() == 1) {
                                targetBack = walls.get(0);
                                autoReason = attachFace == Direction.UP ? "Auto: Ceiling+Wall" : "Auto: Floor+Wall";
                            } else if (walls.size() == 2 && walls.get(0).getAxis() == walls.get(1).getAxis()) {
                                targetBack = pickClosestDirection(walls, hx, hy, hz);
                                autoReason = attachFace == Direction.UP ? "Auto: Ceiling+Wall" : "Auto: Floor+Wall";
                            }
                        }
                    }

                    if (targetBack == null) {
                        targetBack = isSymmetricSpanArch(def) ? facing.getClockWise() : facing;
                    }
                    baseSpin = (baseSpinForWorldBack(attachFace, targetBack) + extraSpin) & 3;
                } else {
                    int smartSideSpin = -1;
                    if (autoMode && smartCorner && lockedFace == null) {
                        Direction[] planeDirs = getPerpendicularDirections(attachFace);
                        List<Direction> planeWalls = findSolidNeighbors(level, placePos, planeDirs);
                        if (planeWalls.size() == 1) {
                            smartSideSpin = baseSpinForWorldBack(attachFace, planeWalls.get(0));
                            autoReason = "Auto: Side Edge";
                        }
                    }
                    if (smartSideSpin >= 0) {
                        baseSpin = (smartSideSpin + extraSpin) & 3;
                    } else {
                        if (Math.max(Math.abs(lx), Math.abs(lz)) < 0.08f) {
                            baseSpin = 0;
                        } else if (Math.abs(lz) >= Math.abs(lx)) {
                            baseSpin = lz >= 0.0f ? 0 : 2;
                        } else {
                            baseSpin = lx < 0.0f ? 1 : 3;
                        }
                        baseSpin = (baseSpin + extraSpin) & 3;
                    }
                }
            }
            default -> baseSpin = 0;
        }

        int spin = def.symmetryMode() == SymmetryMode.INVARIANT ? 0 : (baseSpin + def.placementTurnOffset()) & 3;
        String label;
        if (lockedFace != null) {
            label = "G-Lock: " + formatDirectionShort(lockedFace);
        } else if (sneaking) {
            label = clickedFace.getAxis().isVertical() ? "Shift Flip" : "Shift Wall";
        } else if (autoReason != null) {
            label = autoReason;
        } else {
            label = autoMode ? ("Auto: " + formatDirectionShort(attachFace)) : ("Hand: " + formatDirectionShort(attachFace));
        }
        if (def.symmetryMode() != SymmetryMode.INVARIANT) {
            label = appendSpinTag(label, extraSpin);
        }
        return new Result(attachFace, spin, label, lx, lz);
    }

    /**
     * Geometry-driven 24-orientation 3D Contact Solver:
     * Evaluates all 24 right-handed orientations (6 attach faces x 4 spins) using the shape's exact
     * 3D solid-face profile against the clicked block surface and all 6 surrounding neighbors,
     * so every arch piece, edge, slope, cove, louver, half-cylinder, cornice, corner & microblock
     * automatically presses its REAL flat mounting faces flush against Walls, Ceilings, and Floors!
     */
    private static Result solveBest24Orientation(
        BlockGetter level,
        BlockPos placePos,
        Direction clickedFace,
        Direction playerHorizontalFacing,
        float hx,
        float hy,
        float hz,
        int extraSpin,
        ShapeDefinition def
    ) {
        Direction[] allDirs = Direction.values();
        float[] wLocal = new float[6];
        for (int i = 0; i < 6; i++) {
            wLocal[i] = def.faceSolidity(allDirs[i]);
        }

        Direction clickedSurface = clickedFace.getOpposite();
        boolean clickedSurfaceIsSolid = isSupportSolid(level, placePos, clickedSurface);
        boolean[] solid = new boolean[6];
        int horizWallCount = 0;
        int otherSolidCount = 0;
        boolean hasNS = false;
        boolean hasEW = false;
        for (int i = 0; i < 6; i++) {
            Direction d = allDirs[i];
            boolean isSol = (d == clickedSurface) ? clickedSurfaceIsSolid : isSupportSolid(level, placePos, d);
            solid[i] = isSol;
            if (isSol && d != clickedSurface) {
                otherSolidCount++;
            }
            if (isSol && d.getAxis().isHorizontal()) {
                horizWallCount++;
                if (d.getAxis() == Direction.Axis.Z) hasNS = true;
                if (d.getAxis() == Direction.Axis.X) hasEW = true;
            }
        }
        boolean hasPerpHorizWalls = horizWallCount >= 2 && hasNS && hasEW;

        float wLocalDown = def.faceSolidity(Direction.DOWN);
        float wLocalUp = def.faceSolidity(Direction.UP);
        boolean hasNaturalDown = wLocalDown >= 0.55f;
        boolean isSymmetricVertCorner = def.symmetryMode() == SymmetryMode.CORNER
            && wLocalDown >= 0.12f
            && Math.abs(wLocalDown - wLocalUp) <= 0.15f;

        // Detect whether the shape has at least 2 perpendicular strong mounting faces (e.g. sloped roofs, coves, corners)
        int strongLocalFaces = 0;
        for (int i = 0; i < 6; i++) {
            if (wLocal[i] >= 0.70f) strongLocalFaces++;
        }
        boolean hasTwoPerpMounts = strongLocalFaces >= 2;

        // On an open vertical wall (no adjacent floor/ceiling/corner wall), use 4-quadrant cursor targeting:
        // - Bottom / Top half -> upright Floor+Wall / upside-down Ceiling+Wall
        // - Left / Right outer quadrant (|horiz| > |hy| and > 0.16) -> vertical sideways mount flush on wall!
        Direction wallSidePref = null;
        boolean preferSidewaysWall = false;
        if (clickedFace.getAxis().isHorizontal() && clickedSurfaceIsSolid && otherSolidCount == 0 && hasTwoPerpMounts) {
            float wallHoriz = (clickedFace.getAxis() == Direction.Axis.Z) ? hx : hz;
            if (Math.abs(wallHoriz) > Math.abs(hy) && Math.abs(wallHoriz) > 0.16f) {
                preferSidewaysWall = true;
                if (clickedFace.getAxis() == Direction.Axis.Z) {
                    wallSidePref = wallHoriz < 0.0f ? Direction.WEST : Direction.EAST;
                } else {
                    wallSidePref = wallHoriz < 0.0f ? Direction.NORTH : Direction.SOUTH;
                }
            }
        }

        Direction facing = (playerHorizontalFacing != null && playerHorizontalFacing.getAxis().isHorizontal())
            ? playerHorizontalFacing
            : Direction.NORTH;

        float bestScore = -Float.MAX_VALUE;
        Direction bestFace = Direction.DOWN;
        int bestSpin = 0;
        int bestSolidMatchCount = 0;
        boolean bestMatchesUp = false;
        boolean bestMatchesDown = false;
        int bestHorizMatchCount = 0;

        float[] wWorld = new float[6];
        for (int fi = 0; fi < 6; fi++) {
            Direction face = allDirs[fi];
            boolean isVerticalAttach = face.getAxis().isVertical();
            for (int spin = 0; spin < 4; spin++) {
                for (int k = 0; k < 6; k++) wWorld[k] = 0.0f;
                for (int li = 0; li < 6; li++) {
                    Direction wd = ArchOrientation.transformDirection(face, spin, allDirs[li]);
                    wWorld[wd.ordinal()] = wLocal[li];
                }

                float wClicked = wWorld[clickedSurface.ordinal()];
                float score = 0.0f;
                int fullSolidMatches = 0;
                int strongMatches = 0;
                if (clickedSurfaceIsSolid) {
                    score += 1.60f * wClicked + (wClicked >= 0.55f ? 0.50f : 0.0f);
                    if (wClicked >= 0.85f) fullSolidMatches++;
                    if (wClicked >= 0.25f) strongMatches++;
                }

                boolean matchesUp = solid[Direction.UP.ordinal()] && wWorld[Direction.UP.ordinal()] >= 0.25f;
                boolean matchesDown = solid[Direction.DOWN.ordinal()] && wWorld[Direction.DOWN.ordinal()] >= 0.25f;
                int horizMatches = 0;
                for (int i = 0; i < 6; i++) {
                    Direction d = allDirs[i];
                    if (solid[i] && d.getAxis().isHorizontal() && wWorld[i] >= 0.25f) {
                        horizMatches++;
                    }
                    if (d == clickedSurface) continue;
                    if (solid[i]) {
                        float w = wWorld[i];
                        score += 1.15f * w;
                        if (w >= 0.85f) fullSolidMatches++;
                        if (w >= 0.25f) strongMatches++;
                    }
                }
                if (fullSolidMatches >= 2) {
                    score += 0.75f;
                }

                if (preferSidewaysWall && wallSidePref != null) {
                    // Aiming at left/right outer quadrant of an open wall mounts sideways cleanly
                    score += 0.85f * wWorld[wallSidePref.ordinal()];
                    if (!isVerticalAttach) {
                        score += 0.35f;
                    }
                } else if (isVerticalAttach && hasNaturalDown) {
                    score += 0.65f;
                } else if (isVerticalAttach && clickedFace.getAxis().isHorizontal()) {
                    score += 0.25f;
                }

                // Vertical corner extrusions (round_outer_corner, round_inner_corner, quarter_cylinder, bevelled_outer_corner):
                // Stay upright on open floors/ceilings or inside 2-wall L-corners,
                // while automatically tilting horizontally on Ceiling+1Wall or Floor+1Wall!
                if (isSymmetricVertCorner && clickedFace.getAxis().isVertical()) {
                    if ((horizWallCount == 0 || hasPerpHorizWalls) && face == clickedSurface) {
                        score += 1.80f;
                    }
                }

                // On vertical wall clicks (bottom/top quadrants), cursor upper/lower half guides vertical orientation
                if (clickedFace.getAxis().isHorizontal() && !preferSidewaysWall) {
                    Direction prefV = hy > 0.0f ? Direction.UP : Direction.DOWN;
                    score += 0.22f * wWorld[prefV.ordinal()];
                    if (hasNaturalDown && face == prefV) {
                        score += 0.06f;
                    }
                }

                // Secondary tie-breakers: cursor position & player look direction (curved/sloped front faces player!)
                float cursorDot = 0.0f;
                for (int i = 0; i < 6; i++) {
                    Direction d = allDirs[i];
                    if (d == clickedSurface) continue;
                    cursorDot += wWorld[i] * (d.getStepX() * hx + d.getStepY() * hy + d.getStepZ() * hz);
                }
                if (def.symmetryMode() == SymmetryMode.CORNER) {
                    score += 0.16f * cursorDot + 0.06f * wWorld[facing.ordinal()];
                } else {
                    score += 0.16f * wWorld[facing.ordinal()] + 0.08f * cursorDot;
                }

                // Deterministic canonical preference
                if (clickedFace == Direction.UP && face == Direction.DOWN) score += 0.04f;
                if (clickedFace == Direction.DOWN && face == Direction.UP) score += 0.04f;
                score -= fi * 0.001f + spin * 0.0001f;

                if (score > bestScore) {
                    bestScore = score;
                    bestFace = face;
                    bestSpin = spin;
                    bestSolidMatchCount = strongMatches;
                    bestMatchesUp = matchesUp;
                    bestMatchesDown = matchesDown;
                    bestHorizMatchCount = horizMatches;
                }
            }
        }

        // Apply [R] key rotation cleanly IN THE PLANE of the clicked surface (exact SO(3, Z) rotation!)
        Direction finalFace = bestFace;
        int finalSpin = bestSpin;
        if (extraSpin != 0) {
            ArchOrientation.Orientation rotated = ArchOrientation.rotateAroundAxis(bestFace, bestSpin, clickedSurface, extraSpin);
            finalFace = rotated.attachFace();
            finalSpin = rotated.spin();
        }

        String tag;
        if (preferSidewaysWall && !bestFace.getAxis().isVertical()) {
            tag = "Auto: Wall Side";
        } else if (bestSolidMatchCount >= 3) {
            tag = "Auto: 3-Face Fit";
        } else if (bestMatchesUp && bestHorizMatchCount >= 1) {
            tag = "Auto: Ceiling+Wall";
        } else if (bestMatchesDown && bestHorizMatchCount >= 1) {
            tag = "Auto: Floor+Wall";
        } else if (bestHorizMatchCount >= 2) {
            tag = "Auto: 2-Wall Corner";
        } else if (clickedFace == Direction.DOWN) {
            tag = "Auto: Ceiling Flush";
        } else if (clickedFace == Direction.UP) {
            tag = "Auto: Floor Flush";
        } else {
            tag = "Auto: Wall Flush";
        }

        float[] localOut = new float[3];
        ArchOrientation.inverseTransformVector(finalFace, 0, hx, hy, hz, localOut);
        return new Result(finalFace, finalSpin, appendSpinTag(tag, extraSpin), localOut[0], localOut[2]);
    }

    private static boolean shouldUse24ContactSolver(ShapeDefinition d) {
        if (d.faceProfile() == 0) return false;
        if (d.symmetryMode() == SymmetryMode.INVARIANT) return false;
        if (d.banister()) return false;
        if (isSymmetricSpanArch(d)) return false;
        if (isGravityUprightOnly(d)) return false;
        // Skip near-full-cube cutouts (e.g. stairs_inner_corner, bevelled_inner_corner)
        // whose 6 faces all have high solidity — Stage 4/5 handles their exact cutout corner.
        return d.minFaceSolidityNibble() < 8;
    }

    private static boolean isGravityUprightOnly(ShapeDefinition d) {
        String id = d.id();
        return id.contains("balustrade")
            || id.contains("banister")
            || id.contains("newel")
            || id.startsWith("stairs")
            || id.equals("triglyph")
            || id.equals("metope")
            || id.equals("architrave")
            || id.equals("slab")
            || id.equals("glow_slab")
            || id.equals("detail_slab")
            || id.equals("detail_hollow_slab")
            || id.equals("face_panel_cladding");
    }

    private static boolean isClassicalCapital(ShapeDefinition d) {
        String id = d.id();
        return id.equals("doric_capital")
            || id.equals("ionic_capital")
            || id.equals("corinthian_capital");
    }

    private static String appendSpinTag(String base, int extraSpin) {
        return switch (extraSpin & 3) {
            case 1 -> base + " [R+90°]";
            case 2 -> base + " [R+180°]";
            case 3 -> base + " [R+270°]";
            default -> base;
        };
    }

    private static boolean isSupportSolid(BlockGetter level, BlockPos placePos, Direction dir) {
        BlockPos np = placePos.relative(dir);
        BlockState st = level.getBlockState(np);
        if (st.isAir() || st.canBeReplaced()) return false;
        if (st.getBlock() instanceof ArchBlock neighborArch) {
            // Check the neighbor ArchBlock's REAL touching face solidity so thin/open edges (0.0) never fake a solid wall!
            Direction nAttach = st.getValue(ArchBlock.FACING);
            int nSpin = st.getValue(ArchBlock.SPIN);
            Direction neighborLocalFace = ArchOrientation.inverseTransformDirection(nAttach, nSpin, dir.getOpposite());
            return neighborArch.definition().faceSolidity(neighborLocalFace) >= 0.45f;
        }
        return !st.getCollisionShape(level, np).isEmpty();
    }

    private static List<Direction> findSolidNeighbors(BlockGetter level, BlockPos placePos, Direction[] dirs) {
        List<Direction> found = new ArrayList<>(4);
        for (Direction d : dirs) {
            if (isSupportSolid(level, placePos, d)) {
                found.add(d);
            }
        }
        return found;
    }

    private static Direction pickClosestDirection(List<Direction> dirs, float hx, float hy, float hz) {
        Direction best = dirs.get(0);
        float bestDot = -Float.MAX_VALUE;
        for (Direction d : dirs) {
            float dot = d.getStepX() * hx + d.getStepY() * hy + d.getStepZ() * hz;
            if (dot > bestDot) {
                bestDot = dot;
                best = d;
            }
        }
        return best;
    }

    private static Direction[] getPerpendicularDirections(Direction axisDir) {
        Direction[] out = new Direction[4];
        int i = 0;
        for (Direction d : Direction.values()) {
            if (d.getAxis() != axisDir.getAxis()) {
                out[i++] = d;
            }
        }
        return out;
    }

    private static Direction findPerpendicularWall(List<Direction> walls, Direction clickedWall, float hx, float hy, float hz) {
        Direction best = null;
        float bestDot = -Float.MAX_VALUE;
        for (Direction w : walls) {
            if (w.getAxis() != clickedWall.getAxis()) {
                float dot = w.getStepX() * hx + w.getStepY() * hy + w.getStepZ() * hz;
                if (dot > bestDot) {
                    bestDot = dot;
                    best = w;
                }
            }
        }
        return best;
    }

    private static int findCornerSpinForWalls(Direction attachFace, Direction wallA, Direction wallB) {
        for (int s = 0; s < 4; s++) {
            Direction back1 = ArchOrientation.transformDirection(attachFace, s, Direction.WEST);
            Direction back2 = ArchOrientation.transformDirection(attachFace, s, Direction.SOUTH);
            if ((back1 == wallA && back2 == wallB) || (back1 == wallB && back2 == wallA)) {
                return s;
            }
        }
        return -1;
    }

    private static int findCornerSpinForSingleWall(Direction attachFace, Direction wall, float hx, float hy, float hz) {
        int bestSpin = -1;
        float bestDot = -Float.MAX_VALUE;
        for (int s = 0; s < 4; s++) {
            Direction back1 = ArchOrientation.transformDirection(attachFace, s, Direction.WEST);
            Direction back2 = ArchOrientation.transformDirection(attachFace, s, Direction.SOUTH);
            Direction otherBack = null;
            if (back1 == wall) otherBack = back2;
            else if (back2 == wall) otherBack = back1;
            if (otherBack != null) {
                float dot = otherBack.getStepX() * hx + otherBack.getStepY() * hy + otherBack.getStepZ() * hz;
                if (dot > bestDot) {
                    bestDot = dot;
                    bestSpin = s;
                }
            }
        }
        return bestSpin;
    }

    private static int baseSpinForWorldBack(Direction attachFace, Direction worldBack) {
        for (int s = 0; s < 4; s++) {
            if (ArchOrientation.transformDirection(attachFace, s, Direction.SOUTH) == worldBack) {
                return s;
            }
        }
        return 0;
    }

    private static boolean isCompatibleContinuation(ShapeDefinition held, ShapeDefinition neighbor) {
        if (held.id().equals(neighbor.id())) {
            return true;
        }
        if (held.id().startsWith("arch_diameter_3_") && neighbor.id().startsWith("arch_diameter_3_")) {
            return true;
        }
        if (held.id().startsWith("arch_diameter_4_") && neighbor.id().startsWith("arch_diameter_4_")) {
            return true;
        }
        return isAxialPillar(held) && isAxialPillar(neighbor);
    }

    private static boolean isSymmetricSpanArch(ShapeDefinition d) {
        String id = d.id();
        return id.equals("arch_diameter_1")
            || id.equals("arch_diameter_3_part_c");
    }

    private static boolean isAxialPillar(ShapeDefinition d) {
        if (d.symmetryMode() != SymmetryMode.INVARIANT) {
            return false;
        }
        String id = d.id();
        return id.equals("cylinder")
            || id.equals("round_pillar")
            || id.equals("round_post")
            || id.equals("round_pole")
            || id.equals("detail_thin_pole")
            || id.equals("detail_pole")
            || id.equals("detail_thick_pole");
    }

    private static boolean isFlatWallPlate(ShapeDefinition d) {
        if (d.symmetryMode() != SymmetryMode.INVARIANT) {
            return false;
        }
        String id = d.id();
        return id.equals("detail_cover")
            || id.equals("detail_panel")
            || id.equals("detail_hollow_cover")
            || id.equals("detail_hollow_panel")
            || id.equals("hemisphere");
    }
}
