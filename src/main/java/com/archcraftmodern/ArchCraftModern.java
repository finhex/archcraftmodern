package com.archcraftmodern;

import com.archcraftmodern.block.SawbenchBlockEntity;
import com.archcraftmodern.block.ToolWorkbenchBlockEntity;
import com.archcraftmodern.config.ArchConfig;
import com.archcraftmodern.network.ArchPackets;
import com.archcraftmodern.registry.ArchDataComponents;
import com.archcraftmodern.registry.ArchShapeRegistry;
import com.archcraftmodern.registry.ArchShapes;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

@Mod(ArchCraftModern.MOD_ID)
public final class ArchCraftModern {
    public static final String MOD_ID = "archcraftmodern";
    public static final Logger LOGGER = LogUtils.getLogger();

    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
        DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN_TAB =
        CREATIVE_TABS.register("archcraftmodern_tab", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.archcraftmodern"))
            .icon(() -> new ItemStack(ArchShapeRegistry.ARCHITECTS_SAWBENCH_ITEM.get()))
            .displayItems((params, output) -> {
                // Keep Creative & JEI clean: players craft any of the 129 shapes from any vanilla or modded block in the Sawbench
                output.accept(ArchShapeRegistry.ARCHITECTS_SAWBENCH_ITEM.get());
                output.accept(ArchShapeRegistry.ARCHITECTS_TOOL_WORKBENCH_ITEM.get());
                output.accept(ArchShapeRegistry.ARCHITECTS_WRENCH.get());
                output.accept(ArchShapeRegistry.ARCHITECTS_BRUSH.get());
                output.accept(ArchShapeRegistry.ARCHITECTS_COPIER.get());
            })
            .build());

    public ArchCraftModern(IEventBus modBus, ModContainer modContainer) {
        // 0. Register common config (config/archcraftmodern-common.toml, default placementMode = AUTO)
        modContainer.registerConfig(ModConfig.Type.COMMON, ArchConfig.SPEC);

        // 1. Register all architectural shapes via plug-and-play registry
        ArchShapes.bootstrap();

        // 2. Attach DeferredRegisters
        ArchDataComponents.DATA_COMPONENTS.register(modBus);
        ArchShapeRegistry.registerAll(modBus);
        CREATIVE_TABS.register(modBus);

        // 3. Modern CustomPacketPayload networking & sided automation capabilities
        modBus.addListener(ArchPackets::registerPayloads);
        modBus.addListener(ArchCraftModern::onRegisterCapabilities);

        LOGGER.info("ArchCraft Modern initialized with {} geometric architectural shapes.",
            ArchShapeRegistry.all().size());
    }

    private static void onRegisterCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
            Capabilities.ItemHandler.BLOCK,
            ArchShapeRegistry.SAWBENCH_BLOCK_ENTITY.get(),
            SawbenchBlockEntity::getItemHandlerForSide
        );
        event.registerBlockEntity(
            Capabilities.ItemHandler.BLOCK,
            ArchShapeRegistry.TOOL_WORKBENCH_BLOCK_ENTITY.get(),
            ToolWorkbenchBlockEntity::getItemHandlerForSide
        );
    }

    public static ResourceLocation rl(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
