package com.archcraftmodern.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * ArchCraft Modern common configuration (config/archcraftmodern-common.toml).
 * Default placementMode is AUTO (automatic context-aware placement check).
 * Switch placementMode to HAND for pure manual look/Shift/G/R placement.
 */
public final class ArchConfig {
    public enum PlacementMode {
        /**
         * Automatic smart placement check (DEFAULT):
         * Inspects where you are trying to place the block — surrounding walls, 2-wall & 3-wall corners,
         * clicked wall face flush alignment, 1-wide doorways for arches, and lateral continuation runs
         * of matching shapes — while still supporting instant manual overrides via G and R.
         */
        AUTO,
        /**
         * Classic hand-controlled placement:
         * Follows only player look direction, Shift, and manual G / R overrides without
         * automatic neighbor, corner, doorway, or run-continuation snapping.
         */
        HAND
    }

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<PlacementMode> PLACEMENT_MODE;
    public static final ModConfigSpec.BooleanValue SHOW_PLACEMENT_STATUS;
    public static final ModConfigSpec.BooleanValue SHOW_REAL_COLLISION_OUTLINE;
    public static final ModConfigSpec.IntValue SAVED_FACE_MODE;
    public static final ModConfigSpec.IntValue SAVED_SPIN_OFFSET;
    public static final ModConfigSpec.IntValue SAVED_BRUSH_ROT;
    public static final ModConfigSpec.IntValue SAVED_BRUSH_FLIP;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.comment("ArchCraft Modern Configuration").push("placement");

        PLACEMENT_MODE = builder
            .comment(
                "Placement orientation mode.",
                "AUTO (default) = Automatically aligns with neighbors, walls, ceilings, floors, corners, and continuation runs.",
                "HAND           = Manual placement using player look direction + Shift + G/R keys."
            )
            .defineEnum("placementMode", PlacementMode.AUTO);

        SHOW_PLACEMENT_STATUS = builder
            .comment("Show the Block/Wrench/Brush/Copier HUD above the hotbar (default: false; toggle with /archhud on|off).")
            .define("showPlacementStatus", false);

        SHOW_REAL_COLLISION_OUTLINE = builder
            .comment("Render the real collision wireframe when looking at ArchCraft blocks.")
            .define("showRealCollisionOutline", true);

        SAVED_FACE_MODE = builder
            .comment("Saved [G] side lock (0=Auto, 1=Floor, 2=Ceiling, 3=North, 4=South, 5=East, 6=West).")
            .defineInRange("savedFaceMode", 0, 0, 6);

        SAVED_SPIN_OFFSET = builder
            .comment("Saved [R] rotation offset (0=Auto, 1=+90, 2=+180, 3=+270).")
            .defineInRange("savedSpinOffset", 0, 0, 3);

        SAVED_BRUSH_ROT = builder
            .comment("Saved Texture Brush [R] rotation (0=0 deg, 1=90 deg, 2=180 deg, 3=270 deg).")
            .defineInRange("savedBrushRot", 0, 0, 3);

        SAVED_BRUSH_FLIP = builder
            .comment("Saved Texture Brush [G] flip mode (0=Normal, 1=Flip V, 2=Flip H).")
            .defineInRange("savedBrushFlip", 0, 0, 2);

        builder.pop();
        SPEC = builder.build();
    }

    private ArchConfig() {}

    public static PlacementMode getPlacementMode() {
        try {
            return PLACEMENT_MODE.get();
        } catch (IllegalStateException ignored) {
            return PlacementMode.AUTO;
        }
    }

    public static boolean isAutoPlacement() {
        return getPlacementMode() == PlacementMode.AUTO;
    }

    public static boolean isSmartNeighborSnap() {
        return isAutoPlacement();
    }

    public static boolean isSmartCornerDetection() {
        return isAutoPlacement();
    }

    public static boolean isShowPlacementStatus() {
        try {
            return SHOW_PLACEMENT_STATUS.get();
        } catch (IllegalStateException ignored) {
            return false;
        }
    }

    public static boolean isShowRealCollisionOutline() {
        try {
            return SHOW_REAL_COLLISION_OUTLINE.get();
        } catch (IllegalStateException ignored) {
            return true;
        }
    }

    public static int getSavedFaceMode() {
        try {
            return Math.floorMod(SAVED_FACE_MODE.get(), 7);
        } catch (IllegalStateException ignored) {
            return 0;
        }
    }

    public static int getSavedSpinOffset() {
        try {
            return SAVED_SPIN_OFFSET.get() & 3;
        } catch (IllegalStateException ignored) {
            return 0;
        }
    }

    public static void saveRotationConfig(int faceMode, int spinOffset) {
        try {
            SAVED_FACE_MODE.set(Math.floorMod(faceMode, 7));
            SAVED_SPIN_OFFSET.set(spinOffset & 3);
            SAVED_FACE_MODE.save();
            SAVED_SPIN_OFFSET.save();
        } catch (IllegalStateException ignored) {
            // Config spec not loaded yet
        }
    }

    public static void resetRotationConfig() {
        saveRotationConfig(0, 0);
    }

    public static int getSavedBrushRot() {
        try {
            return SAVED_BRUSH_ROT.get() & 3;
        } catch (IllegalStateException ignored) {
            return 0;
        }
    }

    public static int getSavedBrushFlip() {
        try {
            int f = SAVED_BRUSH_FLIP.get();
            return (f >= 0 && f <= 2) ? f : 0;
        } catch (IllegalStateException ignored) {
            return 0;
        }
    }

    public static void saveBrushConfig(int rot, int flip) {
        try {
            SAVED_BRUSH_ROT.set(rot & 3);
            SAVED_BRUSH_FLIP.set(Math.floorMod(flip, 3));
            SAVED_BRUSH_ROT.save();
            SAVED_BRUSH_FLIP.save();
        } catch (IllegalStateException ignored) {
            // Config spec not loaded yet
        }
    }

    public static void resetBrushConfig() {
        saveBrushConfig(0, 0);
    }
}
