package com.archcraftmodern.block;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Architect's Tool Workbench (All-Tools Workstation):
 * - Configure Orientation Lock, Attach Side, Spin Rotation, Texture Rotation, and Texture Flip for any ArchCraft block.
 * - Sync stats directly from (or back to) an Architect's Copier, Texture Brush, or Wrench in the Tool Slot.
 * - Full Vanilla UI with live 3D block preview, manual Apply, Auto-Apply toggle, and full Hopper/Pipe automation.
 */
public class ToolWorkbenchBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    public ToolWorkbenchBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return this.defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ToolWorkbenchBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            if (level.getBlockEntity(pos) instanceof ToolWorkbenchBlockEntity be) {
                serverPlayer.openMenu(be, pos);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof ToolWorkbenchBlockEntity be) {
                Containers.dropContents(level, pos, be);
                level.updateNeighbourForOutputSignal(pos, this);
            }
            super.onRemove(state, level, pos, newState, movedByPiston);
        }
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        Float explosionRadius = params.getOptionalParameter(LootContextParams.EXPLOSION_RADIUS);
        if (explosionRadius != null && explosionRadius > 0.0f
            && params.getLevel().getRandom().nextFloat() > 1.0f / explosionRadius) {
            return List.of();
        }
        return List.of(new ItemStack(this));
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof ToolWorkbenchBlockEntity be) {
            return AbstractContainerMenu.getRedstoneSignalFromContainer(be);
        }
        return 0;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Configures orientation & texture presets for ArchCraft blocks.").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("Syncs settings to/from Copier, Texture Brush & Wrench.").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("Keeps stored items & settings when closed.").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("Automation (Hoppers, Mekanism, Pipes):").withStyle(ChatFormatting.WHITE));
        tooltip.add(Component.literal("  Left / Top: ").withStyle(ChatFormatting.AQUA)
            .append(Component.literal("ArchCraft Blocks In").withStyle(ChatFormatting.GRAY)));
        tooltip.add(Component.literal("  Right: ").withStyle(ChatFormatting.GOLD)
            .append(Component.literal("Architect Tool In (Copier / Brush / Wrench)").withStyle(ChatFormatting.GRAY)));
        tooltip.add(Component.literal("  Back / Bottom: ").withStyle(ChatFormatting.GREEN)
            .append(Component.literal("Configured Output Out").withStyle(ChatFormatting.GRAY)));
        tooltip.add(Component.literal("Toggle Auto-Apply inside GUI to process automatically.").withStyle(ChatFormatting.YELLOW));
    }
}
