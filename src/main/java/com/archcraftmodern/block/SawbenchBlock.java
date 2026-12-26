package com.archcraftmodern.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class SawbenchBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final MapCodec<SawbenchBlock> CODEC = simpleCodec(SawbenchBlock::new);
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 16, 16);

    public SawbenchBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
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
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    @Nullable
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SawbenchBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof SawbenchBlockEntity be) {
            player.openMenu(be, buf -> {
                buf.writeBlockPos(pos);
                buf.writeUtf(be.getSelectedShapeId());
                buf.writeBoolean(be.isAutoCraft());
            });
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof SawbenchBlockEntity be) {
                be.dropContents(level, pos);
                level.updateNeighbourForOutputSignal(pos, this);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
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
        return AbstractContainerMenu.getRedstoneSignalFromBlockEntity(level.getBlockEntity(pos));
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Carves any building block into 129 architectural shapes.").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("Keeps stored items & selected shape when closed.").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("Automation (Hoppers, Mekanism, Pipes):").withStyle(ChatFormatting.WHITE));
        tooltip.add(Component.literal("  Left / Top: ").withStyle(ChatFormatting.AQUA)
            .append(Component.literal("Building Blocks In").withStyle(ChatFormatting.GRAY)));
        tooltip.add(Component.literal("  Right: ").withStyle(ChatFormatting.GOLD)
            .append(Component.literal("Glowstone Dust In").withStyle(ChatFormatting.GRAY)));
        tooltip.add(Component.literal("  Back / Bottom: ").withStyle(ChatFormatting.GREEN)
            .append(Component.literal("Crafted Output Out").withStyle(ChatFormatting.GRAY)));
        tooltip.add(Component.literal("Toggle Auto-Craft inside GUI to craft automatically.").withStyle(ChatFormatting.YELLOW));
    }
}
