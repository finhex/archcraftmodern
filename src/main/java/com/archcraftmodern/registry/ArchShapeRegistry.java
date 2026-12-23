package com.archcraftmodern.registry;

import com.archcraftmodern.ArchCraftModern;
import com.archcraftmodern.block.ArchBlock;
import com.archcraftmodern.block.ArchBlockEntity;
import com.archcraftmodern.block.SawbenchBlock;
import com.archcraftmodern.item.ArchBlockItem;
import com.archcraftmodern.item.ArchitectsWrenchItem;
import com.archcraftmodern.menu.SawbenchMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Centralized Plug-and-Play Registry enforcing the Zero Block Bloat rule:
 * exactly 1 Block + 1 BlockItem per geometric shape, sharing one non-ticking ArchBlockEntity.
 */
public final class ArchShapeRegistry {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ArchCraftModern.MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ArchCraftModern.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
        DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ArchCraftModern.MOD_ID);
    public static final DeferredRegister<MenuType<?>> MENUS =
        DeferredRegister.create(Registries.MENU, ArchCraftModern.MOD_ID);

    public record RegisteredShape(
        ShapeDefinition definition,
        DeferredBlock<ArchBlock> block,
        DeferredItem<BlockItem> item
    ) {}

    private static final Map<String, RegisteredShape> SHAPES = new LinkedHashMap<>();

    public static final DeferredBlock<SawbenchBlock> ARCHITECTS_SAWBENCH = BLOCKS.register(
        "architects_sawbench",
        () -> new SawbenchBlock(BlockBehaviour.Properties.of()
            .strength(2.5f)
            .sound(SoundType.WOOD)
            .noOcclusion())
    );

    public static final DeferredItem<BlockItem> ARCHITECTS_SAWBENCH_ITEM = ITEMS.registerSimpleBlockItem(
        "architects_sawbench", ARCHITECTS_SAWBENCH
    );

    public static final DeferredItem<ArchitectsWrenchItem> ARCHITECTS_WRENCH = ITEMS.register(
        "architects_wrench",
        () -> new ArchitectsWrenchItem(new Item.Properties().stacksTo(1))
    );

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ArchBlockEntity>> ARCH_BLOCK_ENTITY =
        BLOCK_ENTITIES.register("arch_block_entity", () -> {
            Block[] validBlocks = SHAPES.values().stream()
                .map(entry -> entry.block().get())
                .toArray(Block[]::new);
            return BlockEntityType.Builder.of(ArchBlockEntity::new, validBlocks).build(null);
        });

    public static final DeferredHolder<MenuType<?>, MenuType<SawbenchMenu>> SAWBENCH_MENU =
        MENUS.register("sawbench_menu", () -> IMenuTypeExtension.create(SawbenchMenu::new));

    public static RegisteredShape register(ShapeDefinition definition) {
        DeferredBlock<ArchBlock> block = BLOCKS.register(definition.id(), () -> new ArchBlock(definition));
        DeferredItem<BlockItem> item = ITEMS.register(definition.id(), () -> new ArchBlockItem(block.get(), new Item.Properties()));
        RegisteredShape registered = new RegisteredShape(definition, block, item);
        SHAPES.put(definition.id(), registered);
        return registered;
    }

    public static List<RegisteredShape> all() {
        return Collections.unmodifiableList(new ArrayList<>(SHAPES.values()));
    }

    public static List<RegisteredShape> byCategory(ShapeCategory category) {
        return SHAPES.values().stream()
            .filter(s -> s.definition().category() == category)
            .toList();
    }

    public static RegisteredShape get(String id) {
        return SHAPES.get(id);
    }

    public static void registerAll(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        MENUS.register(modBus);
    }

    private ArchShapeRegistry() {}
}
