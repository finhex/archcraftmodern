package com.archcraftmodern.registry;

/**
 * Placement symmetry mode used by ArchPlacement Step D:
 * - CORNER (0): 4 (±X, ±Z) quadrants on the local face — corners, newels, quarter spheres/cylinders
 * - DIRECTIONAL (1): 4 edge wedges (|X| vs |Z|) — roofs, slopes, stairs, arches, cornices, balustrades
 * - INVARIANT (2): rotation-invariant (turn = 0) — cylinders, pillars, spheres, slabs, cubes
 */
public enum SymmetryMode {
    CORNER,
    DIRECTIONAL,
    INVARIANT
}
