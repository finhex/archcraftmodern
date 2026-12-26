package com.archcraftmodern.item;

import com.archcraftmodern.block.ArchBlock;
import com.archcraftmodern.block.ArchBlockEntity;
import com.archcraftmodern.block.ArchPlacement;
import com.archcraftmodern.registry.ArchDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
 * Architect's Texture Brush:
 * - Works like Architect's Wrench with saved per-player settings:
 *   Press [R] to set Texture Rotation (0 / 90 / 180 / 270 deg), [G] to set Flip (Normal / Flip V / Flip H),
 *   and [X] (or Shift+R / Shift+G) to Reset brush settings back to 0 deg / Normal.
 * - Right-Click any ArchBlock to apply your saved brush texture transform directly in-place.
 * - Shift + Right-Click any ArchBlock to instantly reset that block's texture back to 0 deg (Normal).
 */
public class ArchitectsBrushItem extends Item {
    public ArchitectsBrushItem(Properties properties) {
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
        if (!(level.getBlockEntity(pos) instanceof ArchBlockEntity be)) {
            return InteractionResult.PASS;
        }

        boolean resetBlock = player.isShiftKeyDown();
        int targetTransform = resetBlock ? 0 : ArchPlacement.getPlayerBrushTransform(player.getUUID());
        int currentTransform = be.getTextureTransform();

        if (currentTransform == targetTransform) {
            if (level.isClientSide) {
                Component msg = resetBlock
                    ? Component.literal("Block texture is already 0° (Normal)").withStyle(ChatFormatting.GRAY)
                    : Component.literal("Press [R] to rotate, [G] to flip, or [X] to reset brush").withStyle(ChatFormatting.GRAY);
                player.displayClientMessage(msg, true);
            }
            return InteractionResult.PASS;
        }

        if (!level.isClientSide) {
            be.setTextureTransform(targetTransform);
            level.playSound(
                null,
                pos,
                SoundEvents.BRUSH_GENERIC,
                SoundSource.BLOCKS,
                0.7f,
                resetBlock ? 0.85f : 1.15f
            );
            String label = resetBlock
                ? "0° (Reset)"
                : ArchBlockEntity.formatTextureTransform(targetTransform);
            player.displayClientMessage(
                Component.literal("Texture: ")
                    .withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(label).withStyle(resetBlock ? ChatFormatting.GOLD : ChatFormatting.AQUA)),
                true
            );
        } else {
            // Instant Frame-0 client prediction for Texture Brush edits
            be.applyPlacementDataImmediate(null, null, targetTransform);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        BlockSettingsData saved = stack.get(ArchDataComponents.BLOCK_SETTINGS.get());
        if (saved != null && saved.textureTransform() != 0) {
            tooltip.add(Component.literal("Saved Texture: ")
                .withStyle(ChatFormatting.GRAY)
                .append(Component.literal(saved.textureDisplay()).withStyle(ChatFormatting.AQUA)));
        }
        tooltip.add(Component.literal("Press [R] to rotate or [G] to flip, then Right-Click").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("[X] or Shift+G/R: Reset brush").withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.literal("Shift + Right-Click: Reset block texture to 0°").withStyle(ChatFormatting.GOLD));
        super.appendHoverText(stack, context, tooltip, flag);
    }
}
