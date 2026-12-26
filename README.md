# ArchCraft Modern — NeoForge 1.21.1+

Modern Minecraft 1.21.1 (**NeoForge • Java 21 • ModDevGradle**) architectural geometry mod featuring **129 smooth triangulated/quad-merged `.obj` architectural shapes**, **Dynamic Material Mimicking**, **Unified Smooth Curved Rendering** (Vanilla/Sodium Smooth Lighting + Iris/LabPBR shaders), **Architect's Workstations & Tools**, and **fully automated NeoForge Datagen**.

---

## Quick Start

1. Ensure **Java 21** is installed.
2. Run NeoForge Data Generation to emit blockstates, item models, loot tables, tags, Sawbench recipes, and `en_us.json`:
   ```bash
   ./gradlew runData
   ```
3. Launch the development client (loads Sodium, Iris, JEI, Jade, Building Gadgets 2, and WorldEdit automatically):
   ```bash
   ./gradlew runClient
   ```

---

## Workstations, Tools & Controls

- **Architect's Sawbench:** Crafts all 129 shapes from any solid block (plus Glowstone Dust for emissive Glow shapes). Includes live search, a scrollable **Groups** sidebar, and configurable side I/O automation.
- **Architect's Tool Workbench:** Pre-configures baked orientation, spin, and texture transforms on ArchBlocks and tools with a live 3D preview.
- **Architect's Wrench:** Reorients placed ArchBlocks in-world.
- **Architect's Texture Brush:** Rotates and flips mimicked textures on placed ArchBlocks.
- **Architect's Copier:** `Shift + Right-Click` any ArchBlock to copy its shape, material, orientation, and texture transform; `Right-Click` to place copies from its 1-stack supply slot or Off-Hand.
- **Keybinds & Commands:**
  - `R` / `Shift + R` — Rotate placement or Brush texture / Reset
  - `G` / `Shift + G` — Cycle attach face or Brush flip / Reset
  - `X` — Reset active tool settings or clear Copier data
  - `Shift + V` — Open Architect's Copier Block Slot & Copied Block Info GUI
  - `/archhud [on|off]` — Toggle the hotbar HUD overlay for ArchBlocks, Wrench, Brush, and Copier (**OFF by default**, saved to client config; run `/archhud` to toggle or `/archhud on` / `/archhud off`)
  - `/archmode [auto|hand]` — Toggle between smart Auto-Snap and manual Hand placement modes

---

## How to Add Custom Shape Groups

Shape groups appear automatically in the **Architect's Sawbench** scrollable left sidebar and in generated language files (`en_us.json`).

### Step 1: Add your group to `ShapeCategory.java`
Open `src/main/java/com/archcraftmodern/registry/ShapeCategory.java` and add a new enum constant:

```java
public enum ShapeCategory {
    // ... existing categories ...
    GOTHIC("gothic", "Gothic Masonry"),
    CUSTOM("custom", "Custom Models");
```

- First argument (`"gothic"`): lowercase `snake_case` ID used for the translation key `gui.archcraftmodern.category.<id>`.
- Second argument (`"Gothic Masonry"`): full display name shown in tooltips and translations.
- **Note:** A group only appears in the Sawbench sidebar once **at least 1 shape** is registered in it (empty groups are automatically hidden). The sidebar scrolls automatically, so you can add unlimited groups.

### Step 2 (Optional): Set a shorter sidebar label
If your group name is long and you want a custom short label in the narrow Sawbench sidebar, open `src/main/java/com/archcraftmodern/client/screen/SawbenchScreen.java` and add a case to `compactCategoryLabel(...)`:

```java
private static String compactCategoryLabel(ShapeCategory cat, String fullLabel) {
    return switch (cat) {
        // ... existing cases ...
        case GOTHIC -> "Gothic";
        default -> fullLabel;
    };
}
```

*(If skipped, `SawbenchScreen` uses `fullLabel` and auto-truncates gracefully to fit the sidebar row width.)*

---

## How to Add Custom Shapes

Every registered shape automatically receives its **Block**, **BlockItem**, **ArchBlockEntity** membership, **dynamic material mimicking**, **smooth curved shader/Sodium rendering** (auto-detected from vertex normals), **Sawbench crafting & JEI recipe**, **Jade HUD info**, **WorldEdit & Building Gadgets 2 support**, and **all Datagen assets**.

### Step 1: Export your `.obj` + `.mtl` files
Export your mesh from **Blender** (or Blockbench via OBJ export) with these settings:
- **Bounds:** Fit inside the `0.0` to `1.0` unit cube (1 Minecraft block = `1×1×1m`, origin at corner `(0, 0, 0)`).
- **Topology:** Closed watertight manifold mesh, triangulated or planar quads, outward-facing winding, **smooth normals** (`vn`) on curved surfaces, and clean `0..1` UVs (`vt`).
- **Material:** Assign `material_0` in your `.obj` (`mtllib <id>.mtl` and `usemtl material_0`).

Place **both** files into:
```text
src/main/resources/assets/archcraftmodern/models/block/shapes/<id>.obj
src/main/resources/assets/archcraftmodern/models/block/shapes/<id>.mtl
```

Use this minimal `.mtl` template (replace `<id>` with your shape ID):
```mtl
newmtl material_0
Kd 1.000000 1.000000 1.000000
Ka 0.000000 0.000000 0.000000
Ks 0.000000 0.000000 0.000000
d 1.0
illum 1
map_Kd minecraft:block/white_concrete
```
*(At runtime, `DynamicArchModel` automatically remaps `material_0`'s UVs to whichever block material the player mimics.)*

### Step 2: Register the shape in `ArchShapes.java`
Open `src/main/java/com/archcraftmodern/registry/ArchShapes.java` and add **1 line** inside `bootstrap()`:

```java
register(
    "gothic_pointed_arch",                                  // 1. Unique snake_case ID
    "Gothic Pointed Arch",                                  // 2. Display name
    ShapeCategory.GOTHIC,                                   // 3. Group (built-in, CUSTOM, or your own)
    ModelType.OBJ,                                          // 4. Always ModelType.OBJ
    "models/block/shapes/gothic_pointed_arch.obj",          // 5. Path relative to assets/archcraftmodern/
    () -> Block.box(0, 0, 0, 16, 16, 16),                   // 6. Selection & collision VoxelShape (0..16 px)
    2,                                                      // 7. Sawbench output yield per 1 input block
    SymmetryMode.DIRECTIONAL,                               // 8. CORNER | DIRECTIONAL | INVARIANT
    0,                                                      // 9. Placement turn offset (0..3 quarter-turns)
    false,                                                  // 10. banister (true only for stair railings)
    false,                                                  // 11. emissive (true = full-bright + Glowstone cost)
    false,                                                  // 12. dualMaterial (reserve false for standard shapes)
    0x000000                                                // 13. 24-bit 6-face solidity mask (0x000000 = auto off)
);
```

#### Separate Walk-Through Collision Shape (Optional)
For archways or open frames where you want a full selection outline but a recessed walkable collision box, call `registerWithCollision(...)` instead and pass a second `Supplier<VoxelShape>` right after the selection shape:

```java
registerWithCollision(
    "gothic_pointed_arch",
    "Gothic Pointed Arch",
    ShapeCategory.GOTHIC,
    ModelType.OBJ,
    "models/block/shapes/gothic_pointed_arch.obj",
    () -> Shapes.block(),                                   // Selection outline box
    () -> Block.box(0, 10, 0, 16, 16, 16),                  // Walk-under collision box
    2, SymmetryMode.DIRECTIONAL, 0, false, false, false, 0x000000
);
```

#### Quick Parameter Reference
- **`SymmetryMode`:**
  - `DIRECTIONAL` — 4 edge directions (arches, slopes, roofs, stairs, trims, cornices).
  - `CORNER` — 4 quadrant corners (outer/inner corners, quarter-spheres, newels).
  - `INVARIANT` — rotation-invariant (pillars, cylinders, spheres, slabs, cubes).
- **`faceProfile` (24-bit hex):** Optional 6-face solidity bitmask used by smart `AUTO` placement (`0xE_W_S_N_U_D`, 4 bits per face from `0` = empty to `F` = 100% solid). Set `0x000000` to use standard placement, or e.g. `0x000F0F` if the bottom (`DOWN`) and north (`NORTH`) faces are fully solid mounting faces.
- **Smooth Rendering:** You do **not** need to register curved shapes anywhere else — `DynamicArchModel` inspects your `.obj` vertex normals at bake time and automatically routes curved/sloped meshes through `ArchSmoothShaderRenderer` while baking purely axis-aligned flat shapes into static chunk geometry.

### Step 3: Run Datagen & Test
```bash
./gradlew runData
./gradlew runClient
```
Running `runData` automatically generates:
- Blockstate & custom `archcraftmodern:dynamic_obj` block/item models
- Block loot table (drops itself with mimicked material preserved)
- Mineable block tags
- Data-driven Sawbench recipe (`data/archcraftmodern/recipe/sawbench/<id>.json`)
- English translations in `en_us.json` for both your new group and shape

---

## In-Game Verification Checklist

- [ ] **Iris Shaders & Sodium:** Enable Complementary / BSL / IterationT shaderpacks. Place `round_outer_corner` with Glass and `arch_diameter_3_part_a` with White Concrete — verify seamless smooth normals, zero seam lines, and exact lighting parity with Vanilla blocks both with shaders ON and OFF.
- [ ] **Jade HUD:** Look at any placed architectural block and verify Shape Name, Mimicked Material, Orientation, Texture Transform, and Waterlogged state appear cleanly.
- [ ] **JEI Recipes:** Press `U` on White Concrete or `R` on any architectural shape to view the Architect's Sawbench category.
- [ ] **Architect's Copier & Tools:** Copy a block with `Shift + Right-Click`, open the Copier UI with `Shift + V`, and verify the 1-stack supply slot, 3D preview card, and Clear button work cleanly.
- [ ] **WorldEdit:** Select an archway with `//pos1` / `//pos2`, run `//copy`, `//rotate 90`, `//flip`, and `//paste` — verify both orientation and mimicked material persist.
- [ ] **Building Gadgets 2:** Copy-paste architectural structures with the Copy-Paste / Cut-Paste / Exchanging Gadgets and verify shape orientation, mimicked material, and texture transforms persist immediately.
- [ ] **Axiom (Optional Experimental Bridge):** Axiom is Fabric-only (no native NeoForge 1.21.1 build exists). To test it on NeoForge, set `enable_axiom_connector=true` in `gradle.properties` and drop the Axiom Fabric 1.21.1 jar into `run/mods/` (note: Sinytra Connector + Axiom may conflict with Sodium/Iris).
- [ ] **Memory Safety:** Place 1,000+ shapes and reload resource packs (`F3 + T`) — verify `ArchQuadCache` evicts cleanly with zero RAM growth and zero ticking BlockEntity overhead.
