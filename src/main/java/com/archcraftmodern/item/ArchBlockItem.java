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
import net.minecraft.world.item.context.BlockPlaceContext;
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
     * Place using UPDATE_NEIGHBORS | UPDATE_CLIENTS (flag 3 instead of 11) so Sodium/Vanilla does NOT
     * trigger a premature synchronous chunk rebuild with default White Concrete BEFORE updateCustomBlockEntityTag
     * applies the real mimicked material & triggers our single Frame-0 immediate render!
     */
    @Override
    protected boolean placeBlock(BlockPlaceContext ctx, BlockState state) {
        return ctx.getLevel().setBlock(ctx.getClickedPos(), state, Block.UPDATE_NEIGHBORS | Block.UPDATE_CLIENTS);
    }

    /**
     * Instant Client + Server Sync: applies mimicked material atomically on BOTH client and server
     * during placement and registers the BlockPos for Frame-0 smooth curved rendering (zero 1-second delay!).
     */
    @Override
    protected boolean updateCustomBlockEntityTag(BlockPos pos, Level level, @Nullable Player player, ItemStack stack, BlockState state) {
        boolean result = super.updateCustomBlockEntityTag(pos, level, player, stack, state);
        if (level.getBlockEntity(pos) instanceof ArchBlockEntity be) {
            BlockState mimic = stack.get(ArchDataComponents.MIMIC_STATE.get());
            BlockState secondary = stack.get(ArchDataComponents.SECONDARY_MIMIC_STATE.get());
            BlockSettingsData baked = stack.get(ArchDataComponents.BLOCK_SETTINGS.get());
            Integer tex = baked != null ? baked.textureTransform() : null;
            be.applyPlacementDataImmediate(mimic, secondary, tex);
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
        BlockSettingsData baked = stack.get(ArchDataComponents.BLOCK_SETTINGS.get());
        if (baked != null && !baked.isDefault()) {
            if (baked.lockOrientation() || (baked.spin() & 3) != 0) {
                tooltip.add(Component.literal(baked.lockOrientation() ? "Preset Orient: " : "Orient: ")
                    .withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(baked.orientationDisplay()).withStyle(ChatFormatting.GREEN)));
            }
            if (baked.textureTransform() != 0) {
                tooltip.add(Component.literal("Preset Texture: ")
                    .withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(baked.textureDisplay()).withStyle(ChatFormatting.AQUA)));
            }
        }
        tooltip.add(Component.literal("[G] Side  |  [R] Rotate  |  [Shift+G/R] Reset")
            .withStyle(ChatFormatting.DARK_GRAY));
        super.appendHoverText(stack, context, tooltip, flag);
    }
}
