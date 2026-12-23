package com.archcraftmodern.compat.jade;

import com.archcraftmodern.block.ArchBlock;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

@WailaPlugin
public final class ArchJadePlugin implements IWailaPlugin {
    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(ArchJadeProvider.INSTANCE, ArchBlock.class);
    }
}
