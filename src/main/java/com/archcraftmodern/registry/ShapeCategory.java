package com.archcraftmodern.registry;

public enum ShapeCategory {
    CORE_SHAPES("modern_core", "Modern Core (v1.0)"),
    ROOFING("roofing", "Roofing"),
    ROUNDED("rounded", "Rounded"),
    CLASSICAL("classical", "Classical"),
    SMOOTH_ARCHES("arches", "Arches"),
    RAILINGS("railings", "Railings"),
    OTHER("other", "Slopes & Stairs"),
    GLOW("glow", "Glow (Emissive)"),
    DETAIL("detail", "Detail Microblocks"),
    MODERN_TRIM("modern_trim", "Modern Trim (v1.1)"),
    CUSTOM("custom", "Custom Models");

    private final String id;
    private final String displayName;

    ShapeCategory(String id, String displayName) {
        this.id = id;
        this.displayName = displayName;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String translationKey() {
        return "gui.archcraftmodern.category." + id;
    }
}
