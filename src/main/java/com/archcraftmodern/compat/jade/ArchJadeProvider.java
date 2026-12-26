package com.archcraftmodern.compat.jade;

import com.archcraftmodern.ArchCraftModern;
import com.archcraftmodern.block.ArchBlock;
import com.archcraftmodern.block.ArchBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

/**
 * Displays Shape Name, Mimicked Material, Orientation Axis & Waterlogged State in Jade HUD.
 */
public enum ArchJadeProvider implements IBlockComponentProvider {
    INSTANCE;

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        if (!(accessor.getBlock() instanceof ArchBlock archBlock)) return;

        tooltip.add(Component.translatable("jade.archcraftmodern.shape",
            archBlock.definition().displayName()).withStyle(ChatFormatting.AQUA));

        if (accessor.getBlockEntity() instanceof ArchBlockEntity be) {
            Component matName = be.getMimicState().getBlock().getName();
            tooltip.add(Component.translatable("jade.archcraftmodern.material", matName)
                .withStyle(ChatFormatting.GRAY));
        }

        var state = accessor.getBlockState();
        var attach = state.getValue(ArchBlock.FACING);
        int spinDeg = state.getValue(ArchBlock.SPIN) * 90;
        String faceLabel = switch (attach) {
            case DOWN -> "FLOOR";
            case UP -> "CEILING";
            default -> attach.getName().toUpperCase() + " WALL";
        };
        tooltip.add(Component.translatable("jade.archcraftmodern.orientation", faceLabel + " / " + spinDeg + "°")
            .withStyle(ChatFormatting.DARK_GRAY));

        if (accessor.getBlockEntity() instanceof ArchBlockEntity be && be.getTextureTransform() != 0) {
            tooltip.add(Component.translatable("jade.archcraftmodern.texture",
                ArchBlockEntity.formatTextureTransform(be.getTextureTransform()))
                .withStyle(ChatFormatting.YELLOW));
        }

        if (state.getValue(ArchBlock.WATERLOGGED)) {
            tooltip.add(Component.translatable("jade.archcraftmodern.waterlogged")
                .withStyle(ChatFormatting.BLUE));
        }
    }

    @Override
    public ResourceLocation getUid() {
        return ArchCraftModern.rl("arch_block_info");
    }
}
