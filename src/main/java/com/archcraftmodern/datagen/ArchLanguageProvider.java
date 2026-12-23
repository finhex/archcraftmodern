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
        add("key.archcraftmodern.rotate_placement", "Rotate / Reverse Placement (Shift+R Reset)");
        add("block.archcraftmodern.architects_sawbench", "Architect's Sawbench");
        add("item.archcraftmodern.architects_wrench", "Architect's Wrench");
        add("container.archcraftmodern.architects_sawbench", "Architect's Sawbench");

        // Jade tooltip & config strings
        add("config.jade.plugin_archcraftmodern", "ArchCraft Modern");
        add("config.jade.plugin_archcraftmodern.arch_block_info", "Architectural Block Info");
        add("jade.archcraftmodern.shape", "Shape: %s");
        add("jade.archcraftmodern.material", "Material: %s");
        add("jade.archcraftmodern.orientation", "Orientation: %s");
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
