package com.archcraftmodern.datagen;

import com.archcraftmodern.ArchCraftModern;
import com.archcraftmodern.registry.ArchShapeRegistry;
import com.archcraftmodern.registry.ShapeCategory;
import net.minecraft.data.PackOutput;
import net.neoforged.neoforge.common.data.LanguageProvider;

public class ArchLanguageProvider extends LanguageProvider {
    public ArchLanguageProvider(PackOutput output) {
        super(output, ArchCraftModern.MOD_ID, "en_us");
    }

    @Override
    protected void addTranslations() {
        add("itemGroup.archcraftmodern", "ArchCraft Modern");
        add("key.categories.archcraftmodern", "ArchCraft Modern");
        add("key.archcraftmodern.rotate_placement", "Rotate Placement / Brush Texture (Shift+R Reset)");
        add("key.archcraftmodern.cycle_face", "Cycle Placement Side / Brush Flip (Shift+G Reset)");
        add("key.archcraftmodern.reset_tool", "Reset Tool Settings / Clear Copier");
        add("key.archcraftmodern.open_tool_ui", "Open Copier 1-Stack Slot (Hold Shift + V)");
        add("block.archcraftmodern.architects_sawbench", "Architect's Sawbench");
        add("block.archcraftmodern.architects_tool_workbench", "Architect's Tool Workbench");
        add("item.archcraftmodern.architects_wrench", "Architect's Wrench");
        add("item.archcraftmodern.architects_brush", "Architect's Texture Brush");
        add("item.archcraftmodern.architects_copier", "Architect's Copier");
        add("container.archcraftmodern.architects_sawbench", "Architect's Sawbench");
        add("container.archcraftmodern.tool_workbench", "Architect's Tool Workbench");
        add("container.archcraftmodern.tool_pouch", "Copier Block Slot");

        // Jade tooltip & config strings
        add("config.jade.plugin_archcraftmodern", "ArchCraft Modern");
        add("config.jade.plugin_archcraftmodern.arch_block_info", "Architectural Block Info");
        add("config.jade.plugin_archcraftmodern.arch_placement_status", "Live Placement [G]/[R] Status");
        add("config.jade.plugin_archcraftmodern.sawbench_sides", "Sawbench Side I/O & Shape");
        add("config.jade.plugin_archcraftmodern.tool_workbench_sides", "Tool Workbench Side I/O & Preset");
        add("jade.archcraftmodern.shape", "Shape: %s");
        add("jade.archcraftmodern.material", "Material: %s");
        add("jade.archcraftmodern.orientation", "Orientation: %s");
        add("jade.archcraftmodern.texture", "Texture: %s");
        add("jade.archcraftmodern.waterlogged", "Waterlogged");

        // Category tabs
        for (ShapeCategory cat : ShapeCategory.values()) {
            add(cat.translationKey(), cat.displayName());
        }

        // All registered shapes automatically
        for (var entry : ArchShapeRegistry.all()) {
            add(entry.block().get(), entry.definition().displayName());
        }
    }
}
