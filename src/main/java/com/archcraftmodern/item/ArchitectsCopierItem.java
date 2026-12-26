package com.archcraftmodern.item;

import com.archcraftmodern.block.ArchBlock;
import com.archcraftmodern.block.ArchBlockEntity;
import com.archcraftmodern.block.ArchPlacement;
import com.archcraftmodern.registry.ArchDataComponents;
import com.archcraftmodern.registry.ArchShapeRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Architect's Copier (Copy Block Data Tool):
 * - Shift + Right-Click an ArchBlock: Copies its full block data (Shape, Material, Attached Face, Spin, Texture Transform).
 * - Right-Click an ArchBlock: Pastes copied orientation, texture transform, and material (consuming 1 block from Tool Slot or Off-Hand in survival).
 * - Right-Click any surface (or matching ArchBlock): Places a new copy of the copied ArchBlock with exact copied orientation & texture,
 *   using blocks from the tool's 1-stack slot (Shift+V) or Off-Hand fallback when empty!
 * - Press [X] (or Clear button in Shift+V UI) to clear copied block data.
 */
public class ArchitectsCopierItem extends Item {
    public enum ActionKind { COPY, PASTE, PLACE, BLOCKED, NEED_COPY, NEED_MATERIAL }

    public record CopierCheck(
        ActionKind kind,
        boolean canExecute,
        BlockPos targetPos,
        @Nullable ArchBlock targetArchBlock,
        @Nullable BlockState targetState,
        @Nullable BlockState finalMimic,
        @Nullable BlockState finalSecondary,
        int finalTexTransform,
        boolean consumesMaterial,
        String actionSummary,
        String statusText
    ) {}

    public ArchitectsCopierItem(Properties properties) {
        super(properties);
    }

    @Nullable
    public static CopiedBlockData getCopiedData(ItemStack stack) {
        CopiedBlockData data = stack.get(ArchDataComponents.COPIED_BLOCK_DATA.get());
        return (data != null && data.isValid()) ? data : null;
    }

    public static void setCopiedData(ItemStack stack, @Nullable CopiedBlockData data) {
        if (data == null || !data.isValid()) {
            stack.remove(ArchDataComponents.COPIED_BLOCK_DATA.get());
        } else {
            stack.set(ArchDataComponents.COPIED_BLOCK_DATA.get(), data);
        }
    }

    /**
     * Unified Copier target computation shared by server clicks, 3D ghost preview, HUD, and Jade.
     */
    public static CopierCheck computeTarget(
        Level level,
        Player player,
        InteractionHand hand,
        ItemStack toolStack,
        BlockHitResult hit
    ) {
        BlockPos clickedPos = hit.getBlockPos();
        BlockState clickedState = level.getBlockState(clickedPos);
        boolean sneaking = player.isShiftKeyDown();

        // 1. Shift + Aim at ArchBlock -> COPY full block snapshot
        if (sneaking && clickedState.getBlock() instanceof ArchBlock archBlock
            && level.getBlockEntity(clickedPos) instanceof ArchBlockEntity be) {
            return new CopierCheck(
                ActionKind.COPY,
                true,
                clickedPos,
                archBlock,
                clickedState,
                be.getMimicState(),
                be.getSecondaryMimicState(),
                be.getTextureTransform(),
                false,
                "Copy: " + archBlock.definition().displayName() + " (" + be.getMimicState().getBlock().getName().getString() + ")",
                "Shift+RMB to Copy"
            );
        }

        CopiedBlockData copied = getCopiedData(toolStack);
        if (copied == null) {
            // Even before copying a block, if the Copier's 1-stack Tool Slot holds an ArchBlock shape, allow placing it as a 2nd hand!
            ItemStack storedSlot = ToolStorage.getStoredStack(toolStack);
            if (!storedSlot.isEmpty() && storedSlot.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ArchBlock storedArch) {
                BlockPlaceContext placeCtx = new BlockPlaceContext(player, hand, storedSlot.copy(), hit);
                int spinOffset = ArchPlacement.getPlayerSpinOffset(player.getUUID());
                int faceMode = ArchPlacement.getPlayerFaceMode(player.getUUID());
                ArchPlacement.PlacementCheck pCheck = ArchPlacement.checkPlacement(level, placeCtx, storedArch, spinOffset, faceMode);
                BlockPos placePos = placeCtx.getClickedPos();
                BlockState mimic = storedSlot.get(ArchDataComponents.MIMIC_STATE.get());
                if (mimic == null || mimic.isAir()) mimic = Blocks.WHITE_CONCRETE.defaultBlockState();
                BlockState sec = storedSlot.get(ArchDataComponents.SECONDARY_MIMIC_STATE.get());
                BlockSettingsData baked = storedSlot.get(ArchDataComponents.BLOCK_SETTINGS.get());
                int tex = baked != null ? baked.textureTransform() : 0;
                FluidState fluid = level.getFluidState(placePos);
                BlockState cand = storedArch.defaultBlockState()
                    .setValue(ArchBlock.FACING, pCheck.orientation().attachFace())
                    .setValue(ArchBlock.SPIN, pCheck.orientation().spin())
                    .setValue(ArchBlock.WATERLOGGED, fluid.getType() == Fluids.WATER);
                if (!pCheck.canPlace()) {
                    return new CopierCheck(
                        ActionKind.BLOCKED,
                        false,
                        placePos,
                        storedArch,
                        pCheck.blockedByBlock() ? null : cand,
                        mimic,
                        sec,
                        tex,
                        false,
                        "Place Blocked",
                        pCheck.statusText()
                    );
                }
                boolean creativeMode = player.getAbilities().instabuild;
                return new CopierCheck(
                    ActionKind.PLACE,
                    true,
                    placePos,
                    storedArch,
                    cand,
                    mimic,
                    sec,
                    tex,
                    !creativeMode,
                    "Place Slot: " + storedArch.definition().displayName() + " (" + mimic.getBlock().getName().getString() + ")",
                    creativeMode ? "Ready (Creative • Tool Slot)" : "Ready (Uses 1 from Slot)"
                );
            }
            return new CopierCheck(
                ActionKind.NEED_COPY,
                false,
                clickedPos,
                null,
                null,
                null,
                null,
                0,
                false,
                "No block copied",
                "Shift+RMB an ArchBlock to copy"
            );
        }

        var reg = ArchShapeRegistry.get(copied.shapeId());
        if (reg == null) {
            return new CopierCheck(
                ActionKind.NEED_COPY,
                false,
                clickedPos,
                null,
                null,
                null,
                null,
                0,
                false,
                "Unknown shape",
                "Shift+RMB an ArchBlock to copy"
            );
        }
        ArchBlock copiedArch = reg.block().get();
        boolean creative = player.getAbilities().instabuild;
        ItemStack slotStack = ToolStorage.getStoredStack(toolStack);
        // In Creative mode, ONLY the Copier's own 1-stack Tool Slot overrides the copied block!
        // Never let an unrelated Off-Hand block hijack Creative exact copying!
        ItemStack activeSupply = creative ? slotStack : ToolStorage.getEffectiveStack(player, hand, toolStack);
        String srcTag = !slotStack.isEmpty() ? "Slot" : (creative ? "Creative" : "Off-Hand");

        // 2. Right-Click an existing ArchBlock -> PASTE orientation/texture/material if anything differs!
        if (clickedState.getBlock() instanceof ArchBlock targetArch
            && level.getBlockEntity(clickedPos) instanceof ArchBlockEntity be) {
            boolean orientDiff = clickedState.getValue(ArchBlock.FACING) != copied.attachFace()
                || (clickedState.getValue(ArchBlock.SPIN) & 3) != (copied.spin() & 3);
            boolean texDiff = be.getTextureTransform() != copied.textureTransform();

            BlockState desiredMimic = copied.mimicState();
            BlockState slotSolidMimic = !slotStack.isEmpty() ? ToolStorage.extractValidMimicState(slotStack) : null;
            if (slotSolidMimic != null) {
                desiredMimic = slotSolidMimic;
            }
            BlockState desiredSecondary = copied.secondaryMimicState().orElse(null);

            boolean matDiff = !Objects.equals(be.getMimicState(), desiredMimic);
            boolean secDiff = desiredSecondary != null && !Objects.equals(be.getSecondaryMimicState(), desiredSecondary);

            boolean canSwapMat = false;
            BlockState swapTargetMimic = be.getMimicState();
            if (matDiff) {
                if (creative || slotSolidMimic != null) {
                    canSwapMat = true;
                    swapTargetMimic = desiredMimic;
                } else {
                    BlockState effMimic = ToolStorage.extractValidMimicState(activeSupply);
                    if (effMimic != null && effMimic.getBlock() == copied.mimicState().getBlock()) {
                        canSwapMat = true;
                        swapTargetMimic = copied.mimicState();
                    }
                }
            }

            if (orientDiff || texDiff || canSwapMat || secDiff) {
                BlockState candidate = clickedState
                    .setValue(ArchBlock.FACING, copied.attachFace())
                    .setValue(ArchBlock.SPIN, copied.spin() & 3);
                VoxelShape col = targetArch.getCollisionShapeForState(candidate);
                boolean entityClear = !orientDiff || col.isEmpty()
                    || level.isUnobstructed(null, col.move(clickedPos.getX(), clickedPos.getY(), clickedPos.getZ()));
                if (!entityClear) {
                    return new CopierCheck(
                        ActionKind.BLOCKED,
                        false,
                        clickedPos,
                        targetArch,
                        candidate,
                        swapTargetMimic,
                        desiredSecondary != null ? desiredSecondary : be.getSecondaryMimicState(),
                        copied.textureTransform(),
                        canSwapMat && !creative,
                        "Paste Blocked",
                        "Blocked: Entity Inside"
                    );
                }
                StringBuilder sb = new StringBuilder("Paste ");
                boolean needPlus = false;
                if (orientDiff) {
                    sb.append(copied.orientationDisplay());
                    needPlus = true;
                }
                if (texDiff) {
                    if (needPlus) sb.append(" + ");
                    sb.append("Tex ").append(copied.textureDisplay());
                    needPlus = true;
                }
                if (canSwapMat) {
                    if (needPlus) sb.append(" + ");
                    sb.append(swapTargetMimic.getBlock().getName().getString());
                    needPlus = true;
                }
                if (!needPlus && secDiff) {
                    sb.append("Secondary");
                }
                return new CopierCheck(
                    ActionKind.PASTE,
                    true,
                    clickedPos,
                    targetArch,
                    candidate,
                    swapTargetMimic,
                    desiredSecondary != null ? desiredSecondary : be.getSecondaryMimicState(),
                    copied.textureTransform(),
                    canSwapMat && !creative,
                    sb.toString(),
                    canSwapMat && !creative ? ("Ready (Uses 1 from " + srcTag + ")") : "Ready"
                );
            }
            // Target already matches -> fall through to PLACE next to it!
        }

        // 3. PLACE a new copy using the 1-stack Tool Slot (or Off-Hand fallback in Survival; exact copy in Creative!)
        ArchBlock placeArch = copiedArch;
        BlockState placeMimic = copied.mimicState();
        BlockState placeSecondary = copied.secondaryMimicState().orElse(null);
        boolean hasSupply = creative;

        if (!activeSupply.isEmpty()) {
            if (activeSupply.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ArchBlock heldArch) {
                hasSupply = true;
                placeArch = heldArch;
                BlockState heldMimic = activeSupply.get(ArchDataComponents.MIMIC_STATE.get());
                if (heldMimic != null && !heldMimic.isAir()) {
                    placeMimic = heldMimic;
                }
                BlockState heldSec = activeSupply.get(ArchDataComponents.SECONDARY_MIMIC_STATE.get());
                if (heldSec != null && !heldSec.isAir()) {
                    placeSecondary = heldSec;
                }
            } else {
                BlockState solidMimic = ToolStorage.extractValidMimicState(activeSupply);
                if (solidMimic != null) {
                    hasSupply = true;
                    placeMimic = solidMimic;
                }
            }
        }

        BlockPlaceContext placeCtx = new BlockPlaceContext(player, hand, new ItemStack(placeArch), hit);
        BlockPos placePos = placeCtx.getClickedPos();
        if (!placeCtx.canPlace()) {
            return new CopierCheck(
                ActionKind.BLOCKED,
                false,
                placePos,
                placeArch,
                null,
                placeMimic,
                placeSecondary,
                copied.textureTransform(),
                false,
                "Place Blocked",
                "Blocked: Space Occupied"
            );
        }

        FluidState fluid = level.getFluidState(placePos);
        BlockState candidateState = placeArch.defaultBlockState()
            .setValue(ArchBlock.FACING, copied.attachFace())
            .setValue(ArchBlock.SPIN, copied.spin() & 3)
            .setValue(ArchBlock.WATERLOGGED, fluid.getType() == Fluids.WATER);

        VoxelShape col = placeArch.getCollisionShapeForState(candidateState);
        if (!col.isEmpty() && !level.isUnobstructed(null, col.move(placePos.getX(), placePos.getY(), placePos.getZ()))) {
            return new CopierCheck(
                ActionKind.BLOCKED,
                false,
                placePos,
                placeArch,
                candidateState,
                placeMimic,
                placeSecondary,
                copied.textureTransform(),
                false,
                "Place Blocked",
                "Blocked: Entity Inside"
            );
        }

        if (!hasSupply) {
            return new CopierCheck(
                ActionKind.NEED_MATERIAL,
                false,
                placePos,
                placeArch,
                candidateState,
                placeMimic,
                placeSecondary,
                copied.textureTransform(),
                false,
                "Place: " + placeArch.definition().displayName(),
                "Load blocks in Tool Slot [Shift+V] or Off-Hand"
            );
        }

        String matName = placeMimic.getBlock().getName().getString();
        String status = creative
            ? (!slotStack.isEmpty() ? "Ready (Creative • Tool Slot)" : "Ready (Creative)")
            : ("Ready (Uses 1 from " + srcTag + ")");
        return new CopierCheck(
            ActionKind.PLACE,
            true,
            placePos,
            placeArch,
            candidateState,
            placeMimic,
            placeSecondary,
            copied.textureTransform(),
            !creative,
            "Place: " + placeArch.definition().displayName() + " (" + matName + ")",
            status
        );
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        Player player = ctx.getPlayer();
        if (player == null) return InteractionResult.PASS;

        ItemStack toolStack = ctx.getItemInHand();
        InteractionHand hand = ctx.getHand();
        BlockHitResult hit = new BlockHitResult(ctx.getClickLocation(), ctx.getClickedFace(), ctx.getClickedPos(), ctx.isInside());
        CopierCheck check = computeTarget(level, player, hand, toolStack, hit);

        if (check.kind() == ActionKind.COPY && check.targetArchBlock() != null && check.targetState() != null && check.finalMimic() != null) {
            CopiedBlockData snapshot = new CopiedBlockData(
                check.targetArchBlock().definition().id(),
                check.finalMimic(),
                Optional.ofNullable(check.finalSecondary()),
                check.targetState().getValue(ArchBlock.FACING),
                check.targetState().getValue(ArchBlock.SPIN) & 3,
                check.finalTexTransform()
            );
            setCopiedData(toolStack, snapshot);
            if (!level.isClientSide) {
                player.inventoryMenu.broadcastChanges();
                level.playSound(null, check.targetPos(), SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.BLOCKS, 0.7f, 1.25f);
                player.displayClientMessage(
                    Component.literal("Copied: ").withStyle(ChatFormatting.AQUA)
                        .append(Component.literal(snapshot.shapeDisplayName()).withStyle(ChatFormatting.WHITE))
                        .append(Component.literal(" | ").withStyle(ChatFormatting.DARK_GRAY))
                        .append(Component.literal(snapshot.materialDisplayName()).withStyle(ChatFormatting.YELLOW))
                        .append(Component.literal(" | " + snapshot.orientationDisplay() + " | Tex " + snapshot.textureDisplay()).withStyle(ChatFormatting.GRAY)),
                    true
                );
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        if (!check.canExecute()) {
            if (check.kind() == ActionKind.NEED_COPY) {
                InteractionResult fallback = ToolStorage.tryPlaceStoredBlock(ctx, false);
                if (fallback != InteractionResult.PASS) {
                    return fallback;
                }
            }
            if (level.isClientSide) {
                player.displayClientMessage(Component.literal(check.statusText()).withStyle(ChatFormatting.RED), true);
            }
            return InteractionResult.FAIL;
        }

        if (check.kind() == ActionKind.PASTE && check.targetState() != null) {
            if (!level.isClientSide) {
                if (check.consumesMaterial() && !ToolStorage.consumeEffective(player, hand, toolStack, 1)) {
                    return InteractionResult.FAIL;
                }
                BlockState oldState = level.getBlockState(check.targetPos());
                if (!oldState.equals(check.targetState())) {
                    level.setBlock(check.targetPos(), check.targetState(), 3);
                }
                if (level.getBlockEntity(check.targetPos()) instanceof ArchBlockEntity be) {
                    be.applyPlacementData(check.finalMimic(), check.finalSecondary(), check.finalTexTransform());
                }
                level.playSound(null, check.targetPos(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.45f, 1.35f);
            } else {
                // Client-side instant prediction for Paste too!
                BlockState oldState = level.getBlockState(check.targetPos());
                if (!oldState.equals(check.targetState())) {
                    level.setBlock(check.targetPos(), check.targetState(), 3);
                }
                if (level.getBlockEntity(check.targetPos()) instanceof ArchBlockEntity be) {
                    be.applyPlacementDataImmediate(check.finalMimic(), check.finalSecondary(), check.finalTexTransform());
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        if (check.kind() == ActionKind.PLACE && check.targetState() != null && check.finalMimic() != null) {
            if (!level.isClientSide) {
                if (check.consumesMaterial() && !ToolStorage.consumeEffective(player, hand, toolStack, 1)) {
                    return InteractionResult.FAIL;
                }
                if (!level.setBlock(check.targetPos(), check.targetState(), Block.UPDATE_NEIGHBORS | Block.UPDATE_CLIENTS)) {
                    return InteractionResult.FAIL;
                }
                if (level.getBlockEntity(check.targetPos()) instanceof ArchBlockEntity be) {
                    be.applyPlacementData(check.finalMimic(), check.finalSecondary(), check.finalTexTransform());
                }
                SoundType sound = check.finalMimic().getSoundType(level, check.targetPos(), player);
                level.playSound(null, check.targetPos(), sound.getPlaceSound(), SoundSource.BLOCKS,
                    (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
            } else {
                // Instant Frame-0 client prediction + curved smooth bridge!
                if (level.setBlock(check.targetPos(), check.targetState(), Block.UPDATE_NEIGHBORS | Block.UPDATE_CLIENTS)) {
                    if (level.getBlockEntity(check.targetPos()) instanceof ArchBlockEntity be) {
                        be.applyPlacementDataImmediate(check.finalMimic(), check.finalSecondary(), check.finalTexTransform());
                    }
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        return InteractionResult.PASS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        ItemStack stored = ToolStorage.getStoredStack(stack);
        if (!stored.isEmpty()) {
            tooltip.add(Component.literal("Tool Slot: ")
                .withStyle(ChatFormatting.GRAY)
                .append(Component.literal(stored.getHoverName().getString() + " x" + stored.getCount()).withStyle(ChatFormatting.YELLOW)));
        } else {
            tooltip.add(Component.literal("Tool Slot: Empty (uses Off-Hand)").withStyle(ChatFormatting.DARK_GRAY));
        }

        CopiedBlockData copied = getCopiedData(stack);
        if (copied != null) {
            tooltip.add(Component.literal("Copied Block:").withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.literal("  Shape: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(copied.shapeDisplayName()).withStyle(ChatFormatting.WHITE)));
            tooltip.add(Component.literal("  Material: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(copied.materialDisplayName()).withStyle(ChatFormatting.YELLOW)));
            tooltip.add(Component.literal("  Orient: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(copied.orientationDisplay()).withStyle(ChatFormatting.GREEN))
                .append(Component.literal("  |  Tex: ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(copied.textureDisplay()).withStyle(ChatFormatting.AQUA)));
        } else {
            tooltip.add(Component.literal("Copied Block: None").withStyle(ChatFormatting.DARK_GRAY));
        }

        tooltip.add(Component.literal("Shift + Right-Click ArchBlock: Copy block data").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("Right-Click: Paste onto ArchBlock or Place copy from 1-Stack Slot").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("[G] Cycle Side  |  [R] Rotate 90°  |  [Shift+G/R] Reset Orient").withStyle(ChatFormatting.GREEN));
        tooltip.add(Component.literal("[Shift+V] Open 1-Stack Slot  |  [X] Clear copied block").withStyle(ChatFormatting.AQUA));
        super.appendHoverText(stack, context, tooltip, flag);
    }
}
