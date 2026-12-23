package com.archcraftmodern.block;

import com.archcraftmodern.registry.ArchDataComponents;
import com.archcraftmodern.registry.ShapeDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Full 24-orientation architectural block (6 attached faces x 4 spins per face + WATERLOGGED).
 * - Normal placement: sits on floor (DOWN) or ceiling (UP) facing player in 4 cardinal directions.
 * - Shift placement: attaches the block's bottom base directly flush against ANY clicked face (floor, ceiling, or all 4 walls)
 *   and selects any of the 4 rotations on that face based on your crosshair quadrant!
 */
public class ArchBlock extends Block implements EntityBlock, SimpleWaterloggedBlock {
    /** Which direction the block's bottom base is attached against (DOWN = floor, UP = ceiling, N/S/E/W = wall). */
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    /** 4 cardinal rotations (0, 1, 2, 3 = 0/90/180/270 deg) on the attached face. */
    public static final IntegerProperty SPIN = IntegerProperty.create("spin", 0, 3);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private final ShapeDefinition definition;
    private final VoxelShape[] cachedShapes = new VoxelShape[24];
    private final VoxelShape[] cachedCollisionShapes = new VoxelShape[24];

    public ArchBlock(ShapeDefinition definition) {
        super(BlockBehaviour.Properties.of()
            .strength(2.0f, 6.0f)
            .noOcclusion()
            .dynamicShape()
            .isViewBlocking((state, level, pos) -> false)
            .isSuffocating((state, level, pos) -> false));
        this.definition = definition;
        this.registerDefaultState(this.stateDefinition.any()
            .setValue(FACING, Direction.DOWN)
            .setValue(SPIN, 0)
            .setValue(WATERLOGGED, false));
    }

    public ShapeDefinition definition() {
        return definition;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SPIN, WATERLOGGED);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ArchBlockEntity(pos, state);
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        // Never let stepped VoxelShape boxes cast harsh light-occlusion shadows onto smooth curves or neighboring slopes
        return false;
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        // Prevent non-full architectural blocks from darkening neighbor smooth AO to 0.2f
        return 1.0f;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getFluidState().isEmpty();
    }

    @Override
    protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        // Never block skylight or blocklight inside any of the 129 architectural shapes
        return state.getFluidState().isEmpty() ? 0 : 1;
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        // Never let VoxelShape bounding boxes occlude skylight or adjacent block faces
        return Shapes.empty();
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        FluidState fluid = ctx.getLevel().getFluidState(ctx.getClickedPos());
        boolean sneaking = ctx.getPlayer() != null && ctx.getPlayer().isShiftKeyDown();
        int spinOffset = ctx.getPlayer() != null ? ArchPlacement.getPlayerSpinOffset(ctx.getPlayer().getUUID()) : 0;
        ArchPlacement.Result orient = ArchPlacement.orient(
            ctx.getLevel(),
            ctx.getClickedPos(),
            ctx.getClickedFace(),
            ctx.getClickLocation(),
            ctx.getHorizontalDirection(),
            sneaking,
            spinOffset,
            this.definition
        );
        return this.defaultBlockState()
            .setValue(FACING, orient.attachFace())
            .setValue(SPIN, orient.spin())
            .setValue(WATERLOGGED, fluid.getType() == Fluids.WATER);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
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
    }

    @Override
    public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, @Nullable Entity entity) {
        if (level.getBlockEntity(pos) instanceof ArchBlockEntity be) {
            return be.getMimicState().getSoundType(level, pos, entity);
        }
        return super.getSoundType(state, level, pos, entity);
    }

    @Override
    public BlockState rotate(BlockState state, LevelAccessor level, BlockPos pos, Rotation rotation) {
        return rotateOrientation(state, rotation);
    }

    @Override
    @SuppressWarnings("deprecation")
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return rotateOrientation(state, rotation);
    }

    private static BlockState rotateOrientation(BlockState state, Rotation rotation) {
        Direction oldAttach = state.getValue(FACING);
        int oldSpin = state.getValue(SPIN);
        Direction oldFront = ArchOrientation.transformDirection(oldAttach, oldSpin, Direction.NORTH);
        Direction newAttach = rotation.rotate(oldAttach);
        Direction newFront = rotation.rotate(oldFront);
        int newSpin = ArchOrientation.findSpinForFront(newAttach, newFront);
        return state.setValue(FACING, newAttach).setValue(SPIN, newSpin);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        Direction oldAttach = state.getValue(FACING);
        int oldSpin = state.getValue(SPIN);
        Direction oldFront = ArchOrientation.transformDirection(oldAttach, oldSpin, Direction.NORTH);
        Direction newAttach = mirror.mirror(oldAttach);
        Direction newFront = mirror.mirror(oldFront);
        int newSpin = ArchOrientation.findSpinForFront(newAttach, newFront);
        return state.setValue(FACING, newAttach).setValue(SPIN, newSpin);
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected BlockState updateShape(
        BlockState state, Direction direction, BlockState neighborState,
        LevelAccessor level, BlockPos pos, BlockPos neighborPos
    ) {
        if (state.getValue(WATERLOGGED)) {
            level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    public int getLightEmission(BlockState state, BlockGetter level, BlockPos pos) {
        if (definition.emissive()) {
            return 15;
        }
        if (level.getBlockEntity(pos) instanceof ArchBlockEntity be) {
            return be.getMimicState().getLightEmission(level, pos);
        }
        return 0;
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof ArchBlockEntity be) {
            return be.getMimicState().getDestroyProgress(player, level, pos);
        }
        return super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        ItemStack stack = super.getCloneItemStack(state, target, level, pos, player);
        if (level.getBlockEntity(pos) instanceof ArchBlockEntity be) {
            stack.set(ArchDataComponents.MIMIC_STATE.get(), be.getMimicState());
            if (be.getSecondaryMimicState() != null) {
                stack.set(ArchDataComponents.SECONDARY_MIMIC_STATE.get(), be.getSecondaryMimicState());
            }
        }
        return stack;
    }

    public VoxelShape getShapeForState(BlockState state) {
        Direction dir = state.getValue(FACING);
        int spin = state.getValue(SPIN);
        int idx = dir.get3DDataValue() * 4 + spin;
        VoxelShape cached = cachedShapes[idx];
        if (cached == null) {
            cached = ArchOrientation.transformShape(definition.baseShape().get(), dir, spin);
            cachedShapes[idx] = cached;
        }
        return cached;
    }

    public VoxelShape getCollisionShapeForState(BlockState state) {
        if (definition.collisionShape() == definition.baseShape()) {
            return getShapeForState(state);
        }
        Direction dir = state.getValue(FACING);
        int spin = state.getValue(SPIN);
        int idx = dir.get3DDataValue() * 4 + spin;
        VoxelShape cached = cachedCollisionShapes[idx];
        if (cached == null) {
            cached = ArchOrientation.transformShape(definition.collisionShape().get(), dir, spin);
            cachedCollisionShapes[idx] = cached;
        }
        return cached;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return getShapeForState(state);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return getCollisionShapeForState(state);
    }
}
