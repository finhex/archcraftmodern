package com.archcraftmodern.item;

import com.archcraftmodern.block.ArchBlockEntity;
import com.archcraftmodern.registry.ArchDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class ArchBlockItem extends BlockItem {
    public ArchBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    /**
     * Instant Client + Server Sync: applies mimicked material synchronously on BOTH client and server
     * during placement so there is NEVER a 1-frame white concrete flash!
     */
    @Override
    protected boolean updateCustomBlockEntityTag(BlockPos pos, Level level, @Nullable Player player, ItemStack stack, BlockState state) {
        boolean result = super.updateCustomBlockEntityTag(pos, level, player, stack, state);
        if (level.getBlockEntity(pos) instanceof ArchBlockEntity be) {
            BlockState mimic = stack.get(ArchDataComponents.MIMIC_STATE.get());
            if (mimic != null && !mimic.isAir()) {
                be.setMimicState(mimic);
            }
            BlockState secondary = stack.get(ArchDataComponents.SECONDARY_MIMIC_STATE.get());
            if (secondary != null && !secondary.isAir()) {
                be.setSecondaryMimicState(secondary);
            }
        }
        return result;
    }

    @Override
    public Component getName(ItemStack stack) {
        BlockState mimic = stack.get(ArchDataComponents.MIMIC_STATE.get());
        if (mimic != null && !mimic.isAir()) {
            return Component.empty()
                .append(mimic.getBlock().getName())
                .append(" ")
                .append(super.getName(stack));
        }
        return super.getName(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        BlockState mimic = stack.get(ArchDataComponents.MIMIC_STATE.get());
        if (mimic != null && !mimic.isAir()) {
            tooltip.add(Component.translatable("jade.archcraftmodern.material", mimic.getBlock().getName())
                .withStyle(ChatFormatting.GRAY));
        }
        super.appendHoverText(stack, context, tooltip, flag);
    }
}
