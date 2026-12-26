# ArchCraft Modern — NeoForge 1.21.1+

Modern Minecraft 1.21.1 (NeoForge • Java 21 • ModDevGradle) architectural geometry mod featuring **129 smooth triangulated `.obj` & geometric shapes**, **Dynamic Texture Baking**, **strict memory-safety caching**, **automated Datagen**, and **full Iris/Sodium LabPBR shader support**.

## Quick Start

1. Ensure **Java 21** is installed.
2. Run NeoForge Data Generation to emit blockstates, item models, loot tables, tags, recipes, and `en_us.json`:
   ```bash
   ./gradlew runData
   ```
3. Launch the development client (loads Sodium, Iris, JEI, Jade, Building Gadgets 2, and WorldEdit automatically):
   ```bash
   ./gradlew runClient
   ```

## Plug-and-Play Custom Models (< 60 Seconds)

1. Export your smooth mesh from **Blender** (`.obj` + `.mtl`, triangulated, smooth normals, `0..1` UVs, `1×1×1m` scale) or **Blockbench** (`.json`).
2. Drop it into:
   `src/main/resources/assets/archcraftmodern/models/block/shapes/<id>.obj`
3. Add **1 line** to `ArchShapes.java`.
4. Run `./gradlew runData`.

## In-Game Verification Checklist

- [ ] **Iris Shaders & Sodium:** Enable Complementary / BSL / IterationT shaderpacks. Place `round_outer_corner` with Glass — verify translucent reflections/refraction, smooth normals on `round_pillar` & `arch_diameter_3_part_a`, and LabPBR `_n`/`_s` specular highlights.
- [ ] **Jade HUD:** Look at any placed architectural block and verify Shape Name, Mimicked Material, Orientation Axis, and Waterlogged state appear cleanly.
- [ ] **JEI Recipes:** Press `U` on White Concrete or `R` on any architectural shape to view the Architect's Sawbench category.
- [ ] **WorldEdit:** Select an archway with `//pos1` / `//pos2`, run `//copy`, `//rotate 90`, `//flip`, and `//paste` — verify both orientation and mimicked material persist.
- [ ] **Building Gadgets 2 (Pre-installed in `runClient`):** Copy-paste architectural structures with the Copy-Paste / Cut-Paste / Exchanging Gadgets and verify shape orientation, mimicked material, and texture transforms persist immediately.
- [ ] **Axiom (Optional Experimental Bridge):** Axiom is Fabric-only (no native NeoForge 1.21.1 build exists). To test it on NeoForge, set `enable_axiom_connector=true` in `gradle.properties` and drop the Axiom Fabric 1.21.1 jar into `run/mods/` (note: Sinytra Connector + Axiom may conflict with Sodium/Iris).
- [ ] **Survival Placement Mode:** Run `/archmode [auto|hand]` to toggle between Auto-Snap and Hand placement modes. All 129 shapes match the exact RE-Architecture-Craft 26.4 catalog.
- [ ] **Memory Safety:** Place 1,000+ shapes and reload resource packs (`F3 + T`) — verify `ArchQuadCache` evicts cleanly with zero RAM growth and zero ticking BlockEntity overhead.
