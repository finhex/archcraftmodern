package com.archcraftmodern.item;

import com.archcraftmodern.block.ArchBlock;
import com.archcraftmodern.block.ArchBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Architect's Wrench:
 * - Right-click an ArchBlock to rotate 90° across all 4 spins on the current attached face.
 * - Shift-right-click to cycle across all 6 attached faces (or swap mimicked texture if holding a block in offhand).
 */
public class ArchitectsWrenchItem extends Item {
    public ArchitectsWrenchItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        BlockState state = level.getBlockState(pos);
        Player player = ctx.getPlayer();

        if (!(state.getBlock() instanceof ArchBlock) || player == null) {
            return InteractionResult.PASS;
        }

        if (!level.isClientSide) {
            if (player.isShiftKeyDown()) {
                ItemStack offhand = player.getOffhandItem();
                if (offhand.getItem() instanceof BlockItem blockItem && level.getBlockEntity(pos) instanceof ArchBlockEntity be) {
                    be.setMimicState(blockItem.getBlock().defaultBlockState());
                } else {
                    Direction nextFace = Direction.from3DDataValue((state.getValue(ArchBlock.FACING).get3DDataValue() + 1) % 6);
                    level.setBlock(pos, state.setValue(ArchBlock.FACING, nextFace), 3);
                }
            } else {
                int nextSpin = (state.getValue(ArchBlock.SPIN) + 1) & 3;
                level.setBlock(pos, state.setValue(ArchBlock.SPIN, nextSpin), 3);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
