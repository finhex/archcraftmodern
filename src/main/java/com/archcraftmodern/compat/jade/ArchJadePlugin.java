package com.archcraftmodern.compat.jade;

import com.archcraftmodern.block.ArchBlock;
import com.archcraftmodern.block.SawbenchBlock;
import com.archcraftmodern.block.ToolWorkbenchBlock;
import net.minecraft.world.level.block.Block;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

@WailaPlugin
public final class ArchJadePlugin implements IWailaPlugin {
    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(ArchJadeProvider.INSTANCE, ArchBlock.class);
        registration.registerBlockComponent(SawbenchJadeProvider.INSTANCE, SawbenchBlock.class);
        registration.registerBlockComponent(ToolWorkbenchJadeProvider.INSTANCE, ToolWorkbenchBlock.class);
        registration.registerBlockComponent(ArchPlacementJadeProvider.INSTANCE, Block.class);
    }
}
