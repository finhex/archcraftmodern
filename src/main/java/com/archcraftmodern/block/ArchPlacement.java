package com.archcraftmodern.block;

import com.archcraftmodern.registry.ShapeDefinition;
import com.archcraftmodern.registry.SymmetryMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Universal RE:Architecture Craft Placement Engine (100% consistent regardless of what block you click!):
 * - Step A: Banister snapping onto stairs & balustrades when not sneaking.
 * - Step C (Attachment Side, 0..5):
 *     * Top face (UP):    Normal = Upright (DOWN), Shift = Upside-down (UP)
 *     * Bottom face (DOWN): Normal = Upside-down (UP), Shift = Upright (DOWN)
 *     * Vertical walls (N/S/E/W):
 *         - Axial pillars & flat wall plates: Normal = Flush on wall, Shift = Upright/Upside-down
 *         - All other shapes: Normal = Lower half Upright (DOWN) / Upper half Upside-down (UP),
 *                             Shift  = Bottom base flush sideways against the wall (all 24 orientations!)
 * - Step D (Rotation Turn, 0..3):
 *     * DIRECTIONAL on Floor / Ceiling / Normal Wall: follows player look direction cleanly (4 directions),
 *       so looking at any wall snaps the block's back flush to it and turning rotates smoothly with zero jitter!
 *     * DIRECTIONAL with Shift on Vertical Wall: 4 edge wedges (top/bottom/left/right) for all 4 wall spins.
 *     * CORNER: 4 quadrants of the clicked face (NW/NE/SW/SE; on walls, back snaps flush to wall + left/right).
 *     * INVARIANT: spin = 0.
 * - Pre-placement R-key rotation offset (0..3 = Auto / +90 / +180 Reversed / +270, Shift+R = Reset)
 *   synced client <-> server so ANY orientation or reversal is reachable on ANY block and ANY face!
 */
public final class ArchPlacement {
    public record Result(Direction attachFace, int spin, String stepUsed, float localHitX, float localHitZ) {}

    private static final Map<UUID, Integer> PLAYER_SPIN_OFFSETS = new ConcurrentHashMap<>();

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

    public static void clearAllPlayerSpinOffsets() {
        PLAYER_SPIN_OFFSETS.clear();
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
        return orient(level, placePos, clickedFace, clickLocation, playerHorizontalFacing, sneaking, 0, def);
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
        // Clamped local hit relative to destination block center in [-0.5, +0.5]
        float hx = (float) Math.clamp(clickLocation.x - (placePos.getX() + 0.5), -0.5, 0.5);
        float hy = (float) Math.clamp(clickLocation.y - (placePos.getY() + 0.5), -0.5, 0.5);
        float hz = (float) Math.clamp(clickLocation.z - (placePos.getZ() + 0.5), -0.5, 0.5);
        int extraSpin = spinOffset & 3;

        BlockPos neighborPos = placePos.relative(clickedFace.getOpposite());
        BlockState neighborState = level.getBlockState(neighborPos);

        // =========================================================================
        // Step A — Banister / End-Piece Snapping onto Same-Side Neighbor (!sneaking)
        // =========================================================================
        if (!sneaking && extraSpin == 0 && def.banister() && neighborState.getBlock() instanceof ArchBlock neighborArch) {
            Direction nSide = neighborState.getValue(ArchBlock.FACING);
            int nSpin = neighborState.getValue(ArchBlock.SPIN);
            if (nSide == clickedFace.getOpposite()) {
                int alignedSpin = (nSpin - neighborArch.definition().placementTurnOffset() + def.placementTurnOffset()) & 3;
                return new Result(nSide, alignedSpin, "Step A (Banister Snap)", hx, hz);
            }
        }

        // =========================================================================
        // Step C — Universal Attachment Side (0..5) — works identically on ANY block!
        // =========================================================================
        Direction attachFace;
        if (clickedFace == Direction.UP) {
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
            // Normal vertical-wall click: lower half = Upright (DOWN), upper half = Upside-down (UP)
            attachFace = hy > 0.0f ? Direction.UP : Direction.DOWN;
        }

        // =========================================================================
        // Step D — Universal Turn (0..3) + Optional R-Key Spin Offset
        // =========================================================================
        float[] local = new float[3];
        ArchOrientation.inverseTransformVector(attachFace, 0, hx, hy, hz, local);
        float lx = local[0];
        float lz = local[2];

        int baseSpin;
        switch (def.symmetryMode()) {
            case INVARIANT -> baseSpin = 0;
            case CORNER -> {
                // 4 quadrants of local (+-X, +-Z):
                // Floor/Ceiling -> exact quadrant under cursor (NW/NE/SW/SE)
                // Vertical Wall -> back snaps flush to wall & left/right half picks left vs right corner
                // Shift Wall -> 4 quadrants of the wall face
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
            case DIRECTIONAL -> {
                if (attachFace.getAxis().isVertical()) {
                    // Floor, Ceiling, and normal Vertical-Wall placement:
                    // Cleanly follows player horizontal facing across all 4 cardinal directions (zero cursor-jitter!).
                    // Looking straight at a wall snaps the block's back flush against it; turning rotates smoothly!
                    Direction facing = (playerHorizontalFacing != null && playerHorizontalFacing.getAxis().isHorizontal())
                        ? playerHorizontalFacing
                        : Direction.NORTH;
                    // For symmetric walk-through arches (Diameter 1, Wide, Recessed, D3 Part C),
                    // orient the archway opening to face the player instead of showing a flat side jamb.
                    Direction targetBack = isSymmetricSpanArch(def) ? facing.getClockWise() : facing;
                    baseSpin = (baseSpinForWorldBack(attachFace, targetBack) + extraSpin) & 3;
                } else {
                    // Wall-mounted sideways (Shift + Vertical Wall):
                    // 4 edge wedges on the clicked wall face select all 4 sideways orientations.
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
            default -> baseSpin = 0;
        }

        int spin = def.symmetryMode() == SymmetryMode.INVARIANT ? 0 : (baseSpin + def.placementTurnOffset()) & 3;
        String label = sneaking
            ? (clickedFace.getAxis().isVertical() ? "Shift Flip" : "Shift Wall")
            : ("RE:Arch " + def.symmetryMode().name());
        if (extraSpin != 0 && def.symmetryMode() != SymmetryMode.INVARIANT) {
            label += " [R+" + (extraSpin * 90) + "]";
        }
        return new Result(attachFace, spin, label, lx, lz);
    }

    private static int baseSpinForWorldBack(Direction attachFace, Direction worldBack) {
        float[] localDir = new float[3];
        ArchOrientation.inverseTransformVector(attachFace, 0, worldBack.getStepX(), worldBack.getStepY(), worldBack.getStepZ(), localDir);
        float lx = localDir[0];
        float lz = localDir[2];
        if (Math.abs(lz) >= Math.abs(lx)) {
            return lz >= 0.0f ? 0 : 2;
        }
        return lx < 0.0f ? 1 : 3;
    }

    private static boolean isSymmetricSpanArch(ShapeDefinition d) {
        String id = d.id();
        return id.equals("arch_diameter_1")
            || id.equals("arch_wide")
            || id.equals("arch_recessed")
            || id.equals("arch_diameter_3_part_c");
    }

    private static boolean isAxialPillar(ShapeDefinition d) {
        if (d.symmetryMode() != SymmetryMode.INVARIANT) {
            return false;
        }
        String id = d.id();
        return id.equals("cylinder")
            || id.equals("fluted_pillar")
            || id.equals("round_pillar")
            || id.equals("round_post")
            || id.equals("round_pole")
            || id.equals("detail_thin_pole")
            || id.equals("detail_pole")
            || id.equals("detail_thick_pole");
    }

    private static boolean isFlatWallPlate(ShapeDefinition d) {
        // Shapes whose flat mounting base is on local -Y (DOWN) and should mount flush against any clicked wall
        if (d.symmetryMode() != SymmetryMode.INVARIANT) {
            return false;
        }
        String id = d.id();
        return id.equals("detail_cover")
            || id.equals("detail_panel")
            || id.equals("detail_slab")
            || id.equals("detail_hollow_cover")
            || id.equals("detail_hollow_panel")
            || id.equals("detail_hollow_slab")
            || id.equals("hemisphere");
    }
}
