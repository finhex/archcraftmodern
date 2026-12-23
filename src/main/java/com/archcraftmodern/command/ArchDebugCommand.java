package com.archcraftmodern.command;

import com.archcraftmodern.ArchCraftModern;
import com.archcraftmodern.block.ArchBlock;
import com.archcraftmodern.block.ArchBlockEntity;
import com.archcraftmodern.registry.ArchShapeRegistry;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.blocks.BlockInput;
import net.minecraft.commands.arguments.blocks.BlockStateArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.List;
import java.util.Locale;

/**
 * In-Game Debug Suite (/archdebug):
 * - /archdebug showcase [block]    : Spawns all 129 shapes in a neat spaced grid with vanilla reference blocks beside every row (full native block picker autocomplete!)
 * - /archdebug audit               : Validates all 129 shapes' VoxelShape collision bounds live in-game
 * - /archdebug orient <side> <0-3> : Sets the looked-at ArchBlock to any of the 24 exact orientations
 * - /archdebug help                : Lists all debug tools including client /archhud overlay
 */
@EventBusSubscriber(modid = ArchCraftModern.MOD_ID)
public final class ArchDebugCommand {
    private static final List<String> SIDE_SUGGESTIONS = List.of("down", "up", "north", "south", "west", "east");
    private static final List<String> TURN_SUGGESTIONS = List.of("0", "1", "2", "3");

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
            Commands.literal("archdebug")
                .requires(src -> src.hasPermission(2))
                .executes(ctx -> showHelp(ctx.getSource()))
                .then(Commands.literal("help").executes(ctx -> showHelp(ctx.getSource())))
                .then(Commands.literal("audit").executes(ctx -> runAudit(ctx.getSource())))
                .then(Commands.literal("showcase")
                    .executes(ctx -> spawnShowcase(ctx.getSource(), Blocks.WHITE_CONCRETE.defaultBlockState()))
                    .then(Commands.argument("block", BlockStateArgument.block(event.getBuildContext()))
                        .executes(ctx -> {
                            BlockInput input = BlockStateArgument.getBlock(ctx, "block");
                            BlockState state = input.getState();
                            if (state.isAir()) {
                                state = Blocks.WHITE_CONCRETE.defaultBlockState();
                            }
                            return spawnShowcase(ctx.getSource(), state);
                        })
                    )
                )
                .then(Commands.literal("orient")
                    .then(Commands.argument("side", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(SIDE_SUGGESTIONS, builder))
                        .then(Commands.argument("turn", IntegerArgumentType.integer(0, 3))
                            .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(TURN_SUGGESTIONS, builder))
                            .executes(ctx -> setLookedAtOrient(
                                ctx.getSource(),
                                StringArgumentType.getString(ctx, "side"),
                                IntegerArgumentType.getInteger(ctx, "turn")
                            ))
                        )
                    )
                )
        );
    }

    private static int showHelp(CommandSourceStack src) {
        src.sendSuccess(() -> Component.literal("§b[ArchCraft Debug Tools]"), false);
        src.sendSuccess(() -> Component.literal("§e/archhud §7- Toggle live placement HUD, collision bounds, light & 3D face wedge guides"), false);
        src.sendSuccess(() -> Component.literal("§e/archdebug showcase [block] §7- Spawn all 129 shapes + vanilla comparison blocks (Tab-completes all blocks!)"), false);
        src.sendSuccess(() -> Component.literal("§e/archdebug audit §7- Verify all 129 shapes' VoxelShape bounds & non-empty collisions"), false);
        src.sendSuccess(() -> Component.literal("§e/archdebug orient <down|up|north|south|west|east> <0..3> §7- Set looked-at block orientation"), false);
        return 1;
    }

    private static int spawnShowcase(CommandSourceStack src, BlockState mimic) {
        if (!(src.getEntity() instanceof ServerPlayer player)) {
            src.sendFailure(Component.literal("Run /archdebug showcase as a player."));
            return 0;
        }
        ServerLevel level = player.serverLevel();
        BlockPos origin = player.blockPosition().offset(3, 0, -6);
        List<ArchShapeRegistry.RegisteredShape> all = ArchShapeRegistry.all();
        int cols = 12;

        for (int i = 0; i < all.size(); i++) {
            int row = i / cols;
            int col = i % cols;
            BlockPos pos = origin.offset(row * 3, 0, col * 2);

            // Place a vanilla reference block at the start of every row for side-by-side shading comparison!
            if (col == 0) {
                BlockPos refPos = origin.offset(row * 3, 0, -2);
                level.setBlock(refPos.below(), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                level.setBlock(refPos, mimic, 3);
            }

            level.setBlock(pos.below(), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
            ArchBlock archBlock = all.get(i).block().get();
            BlockState placed = archBlock.defaultBlockState()
                .setValue(ArchBlock.FACING, Direction.DOWN)
                .setValue(ArchBlock.SPIN, 0);
            level.setBlock(pos, placed, 3);
            if (level.getBlockEntity(pos) instanceof ArchBlockEntity be) {
                be.setMimicState(mimic);
            }
        }

        src.sendSuccess(() -> Component.literal("§a[ArchCraft Debug] Spawned all " + all.size() + " shapes with vanilla reference blocks using " + mimic.getBlock().getName().getString() + "!"), false);
        return all.size();
    }

    private static int runAudit(CommandSourceStack src) {
        List<ArchShapeRegistry.RegisteredShape> all = ArchShapeRegistry.all();
        int oob = 0;
        int empty = 0;
        int totalBoxes = 0;

        for (var reg : all) {
            ArchBlock block = reg.block().get();
            for (Direction dir : Direction.values()) {
                for (int spin = 0; spin < 4; spin++) {
                    BlockState st = block.defaultBlockState()
                        .setValue(ArchBlock.FACING, dir)
                        .setValue(ArchBlock.SPIN, spin);
                    VoxelShape shape = block.getShapeForState(st);
                    if (shape.isEmpty()) {
                        empty++;
                        continue;
                    }
                    AABB b = shape.bounds();
                    if (b.minX < -0.005 || b.minY < -0.005 || b.minZ < -0.005 || b.maxX > 1.005 || b.maxY > 1.005 || b.maxZ > 1.005) {
                        oob++;
                    }
                    if (dir == Direction.DOWN && spin == 0) {
                        int[] count = {0};
                        shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> count[0]++);
                        totalBoxes += count[0];
                    }
                }
            }
        }

        int finalOob = oob;
        int finalEmpty = empty;
        int avgBoxes = all.isEmpty() ? 0 : Math.round((float) totalBoxes / all.size());
        src.sendSuccess(() -> Component.literal(String.format(
            Locale.ROOT,
            "§b[ArchCraft Audit] %d shapes x 24 orientations = %d states | Empty: %d | OutOfBounds: %d | Avg boxes/shape: %d",
            all.size(), all.size() * 24, finalEmpty, finalOob, avgBoxes
        )), false);
        return (oob == 0 && empty == 0) ? 1 : 0;
    }

    private static int setLookedAtOrient(CommandSourceStack src, String sideName, int turn) {
        if (!(src.getEntity() instanceof ServerPlayer player)) return 0;
        Direction dir = Direction.byName(sideName.toLowerCase(Locale.ROOT));
        if (dir == null) {
            src.sendFailure(Component.literal("Invalid side: " + sideName + " (use down, up, north, south, west, east)"));
            return 0;
        }
        HitResult hit = player.pick(8.0, 0.0f, false);
        if (!(hit instanceof BlockHitResult bhr) || hit.getType() != HitResult.Type.BLOCK) {
            src.sendFailure(Component.literal("Look directly at a placed ArchBlock within 8 blocks."));
            return 0;
        }
        BlockPos pos = bhr.getBlockPos();
        ServerLevel level = player.serverLevel();
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof ArchBlock)) {
            src.sendFailure(Component.literal("Target block is not an ArchBlock."));
            return 0;
        }
        level.setBlock(pos, state.setValue(ArchBlock.FACING, dir).setValue(ArchBlock.SPIN, turn), 3);
        src.sendSuccess(() -> Component.literal("§aSet orientation to side=" + dir + ", turn=" + turn + " (" + (turn * 90) + "°)"), false);
        return 1;
    }

    private ArchDebugCommand() {}
}
