package com.archcraftmodern.item;

import com.archcraftmodern.block.ArchBlock;
import com.archcraftmodern.block.ArchBlockEntity;
import com.archcraftmodern.block.ArchPlacement;
import com.archcraftmodern.client.ArchClientHooks;
import com.archcraftmodern.registry.ArchDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Architect's Wrench:
 * - Rotates or moves already-placed ArchBlocks in-place ONLY when you choose a rotation via [R]
 *   or a target side via [G] (never randomly changes position based on which face you aim at!).
 * - Shift-Right-Click with a solid block in your Off-Hand swaps the mimicked material texture
 *   in-place (consuming 1 block in survival).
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

        if (player == null || !(state.getBlock() instanceof ArchBlock)) {
            return InteractionResult.PASS;
        }

        int spinOffset = ArchPlacement.getPlayerSpinOffset(player.getUUID());
        int faceMode = ArchPlacement.getPlayerFaceMode(player.getUUID());
        ArchPlacement.WrenchCheck check = ArchPlacement.computeWrenchTarget(
            level,
            player,
            pos,
            ctx.getClickedFace(),
            ctx.getClickLocation(),
            state,
            spinOffset,
            faceMode
        );

        if (check == null) {
            return InteractionResult.PASS;
        }

        // Only rotate/reposition if [G] or [R] actually changes the orientation (or Shift + Off-Hand block swaps material)
        boolean orientationChanged = check.targetFace() != check.currentFace() || check.targetSpin() != check.currentSpin();
        if (!check.isMaterialSwap() && !orientationChanged) {
            if (level.isClientSide) {
                player.displayClientMessage(Component.literal("Press [R] to rotate or [G] to change side").withStyle(ChatFormatting.GRAY), true);
            }
            return InteractionResult.PASS;
        }

        if (!check.canApply()) {
            if (level.isClientSide) {
                player.displayClientMessage(Component.literal(check.statusText()).withStyle(ChatFormatting.RED), true);
            }
            return InteractionResult.FAIL;
        }

        if (!level.isClientSide) {
            if (check.isMaterialSwap() && check.swapMimic() != null) {
                if (level.getBlockEntity(pos) instanceof ArchBlockEntity be) {
                    if (be.getMimicState().equals(check.swapMimic())) {
                        return InteractionResult.PASS;
                    }
                    if (!player.getAbilities().instabuild) {
                        ItemStack other = player.getItemInHand(ToolStorage.oppositeHand(ctx.getHand()));
                        if (other.isEmpty()) {
                            return InteractionResult.FAIL;
                        }
                        other.shrink(1);
                        player.inventoryMenu.broadcastChanges();
                    }
                    be.setMimicState(check.swapMimic());
                }
            } else {
                level.setBlock(
                    pos,
                    state.setValue(ArchBlock.FACING, check.targetFace()).setValue(ArchBlock.SPIN, check.targetSpin()),
                    3
                );
            }
        } else {
            // Instant Frame-0 client prediction for Wrench edits
            if (check.isMaterialSwap() && check.swapMimic() != null) {
                if (level.getBlockEntity(pos) instanceof ArchBlockEntity be) {
                    be.applyPlacementDataImmediate(check.swapMimic(), null, null);
                }
            } else {
                level.setBlock(
                    pos,
                    state.setValue(ArchBlock.FACING, check.targetFace()).setValue(ArchBlock.SPIN, check.targetSpin()),
                    3
                );
                ArchClientHooks.onClientArchBlockPlaced(pos);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        BlockSettingsData saved = stack.get(ArchDataComponents.BLOCK_SETTINGS.get());
        if (saved != null && saved.lockOrientation()) {
            tooltip.add(Component.literal("Saved Preset: ")
                .withStyle(ChatFormatting.GRAY)
                .append(Component.literal(saved.orientationDisplay()).withStyle(ChatFormatting.GREEN)));
        }
        tooltip.add(Component.literal("Press [R] to rotate or [G] to pick side, then Right-Click").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("[X] or Shift+G/R: Reset rotation").withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.literal("Shift + Right-Click: Swap material from Off-Hand").withStyle(ChatFormatting.GOLD));
        super.appendHoverText(stack, context, tooltip, flag);
    }
}
