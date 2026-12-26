package com.archcraftmodern.item;

import com.archcraftmodern.block.ArchBlock;
import com.archcraftmodern.block.ArchBlockEntity;
import com.archcraftmodern.block.ArchPlacement;
import com.archcraftmodern.registry.ArchDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Internal 1-stack block storage utility for Architect's Copier (Shift+V slot),
 * plus shared Architect tool helpers for Tool Workbench.
 * Uses the Copier's internal 1-stack slot first, and falls back to the player's opposite hand when empty.
 */
public final class ToolStorage {
    public static boolean isArchTool(ItemStack stack) {
        if (stack.isEmpty()) return false;
        return stack.getItem() instanceof ArchitectsWrenchItem
            || stack.getItem() instanceof ArchitectsBrushItem
            || stack.getItem() instanceof ArchitectsCopierItem;
    }

    /** Only Architect's Copier has a built-in 1-stack block supply slot (Shift+V). */
    public static boolean hasBlockSlot(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof ArchitectsCopierItem;
    }

    public static boolean canInsertIntoTool(ItemStack candidate) {
        return !candidate.isEmpty() && !isArchTool(candidate);
    }

    public static InteractionHand oppositeHand(InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    public static ItemStack getStoredStack(ItemStack tool) {
        if (tool.isEmpty()) return ItemStack.EMPTY;
        ItemContainerContents contents = tool.get(ArchDataComponents.TOOL_INVENTORY.get());
        if (contents == null || contents.getSlots() <= 0) {
            return ItemStack.EMPTY;
        }
        return contents.getStackInSlot(0);
    }

    public static void setStoredStack(ItemStack tool, ItemStack content) {
        if (tool.isEmpty()) return;
        if (content == null || content.isEmpty()) {
            tool.remove(ArchDataComponents.TOOL_INVENTORY.get());
        } else {
            tool.set(ArchDataComponents.TOOL_INVENTORY.get(), ItemContainerContents.fromItems(List.of(content.copy())));
        }
    }

    public static boolean hasStoredStack(ItemStack tool) {
        return !getStoredStack(tool).isEmpty();
    }

    /**
     * Returns the tool's internal 1-stack slot if non-empty; otherwise falls back to the player's opposite hand.
     */
    public static ItemStack getEffectiveStack(Player player, InteractionHand toolHand, ItemStack tool) {
        ItemStack stored = getStoredStack(tool);
        if (!stored.isEmpty()) {
            return stored;
        }
        return player.getItemInHand(oppositeHand(toolHand));
    }

    public static String getEffectiveSourceTag(Player player, InteractionHand toolHand, ItemStack tool) {
        if (hasStoredStack(tool)) {
            return "Slot";
        }
        ItemStack other = player.getItemInHand(oppositeHand(toolHand));
        if (!other.isEmpty()) {
            return toolHand == InteractionHand.MAIN_HAND ? "Off-Hand" : "Main-Hand";
        }
        return "Empty";
    }

    public static boolean consumeStoredOnly(Player player, ItemStack tool, int count) {
        if (count <= 0 || player.getAbilities().instabuild) {
            return true;
        }
        ItemStack stored = getStoredStack(tool);
        if (stored.isEmpty() || stored.getCount() < count) return false;
        ItemStack next = stored.copy();
        next.shrink(count);
        setStoredStack(tool, next);
        player.inventoryMenu.broadcastChanges();
        return true;
    }

    public static boolean consumeEffective(Player player, InteractionHand toolHand, ItemStack tool, int count) {
        if (count <= 0 || player.getAbilities().instabuild) {
            return true;
        }
        ItemStack stored = getStoredStack(tool);
        if (!stored.isEmpty()) {
            if (stored.getCount() < count) return false;
            ItemStack next = stored.copy();
            next.shrink(count);
            setStoredStack(tool, next);
            player.inventoryMenu.broadcastChanges();
            return true;
        }
        ItemStack other = player.getItemInHand(oppositeHand(toolHand));
        if (!other.isEmpty() && other.getCount() >= count) {
            other.shrink(count);
            player.inventoryMenu.broadcastChanges();
            return true;
        }
        return false;
    }

    @Nullable
    public static BlockState extractValidMimicState(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        if (stack.getItem() instanceof BlockItem blockItem) {
            Block block = blockItem.getBlock();
            if (block instanceof ArchBlock) {
                BlockState storedMimic = stack.get(ArchDataComponents.MIMIC_STATE.get());
                return (storedMimic != null && !storedMimic.isAir())
                    ? storedMimic
                    : Blocks.WHITE_CONCRETE.defaultBlockState();
            }
            if (!(block instanceof EntityBlock)) {
                BlockState state = block.defaultBlockState();
                return !state.isAir() ? state : null;
            }
        }
        return null;
    }

    /**
     * Places a block (either an ArchBlock shape OR a normal building block) directly from the tool's
     * internal 1-stack Shift+V slot as a real built-in second hand.
     * When the internal slot is empty, returns PASS so Vanilla seamlessly uses the player's actual Off-Hand.
     */
    public static InteractionResult tryPlaceStoredBlock(UseOnContext ctx, boolean applyBrushTransform) {
        Player player = ctx.getPlayer();
        if (player == null) return InteractionResult.PASS;

        ItemStack toolStack = ctx.getItemInHand();
        ItemStack stored = getStoredStack(toolStack);
        if (stored.isEmpty() || !(stored.getItem() instanceof BlockItem blockItem)) {
            return InteractionResult.PASS;
        }

        Level level = ctx.getLevel();
        BlockHitResult hit = new BlockHitResult(ctx.getClickLocation(), ctx.getClickedFace(), ctx.getClickedPos(), ctx.isInside());

        if (blockItem.getBlock() instanceof ArchBlock archBlock) {
            BlockPlaceContext placeCtx = new BlockPlaceContext(player, ctx.getHand(), stored.copy(), hit);
            int spinOffset = ArchPlacement.getPlayerSpinOffset(player.getUUID());
            int faceMode = ArchPlacement.getPlayerFaceMode(player.getUUID());
            ArchPlacement.PlacementCheck check = ArchPlacement.checkPlacement(level, placeCtx, archBlock, spinOffset, faceMode);
            if (!check.canPlace()) {
                if (level.isClientSide && !check.blockedByBlock()) {
                    player.displayClientMessage(Component.literal(check.statusText()).withStyle(ChatFormatting.RED), true);
                }
                return InteractionResult.FAIL;
            }

            BlockPos placePos = placeCtx.getClickedPos();
            FluidState fluid = level.getFluidState(placePos);
            BlockState targetState = archBlock.defaultBlockState()
                .setValue(ArchBlock.FACING, check.orientation().attachFace())
                .setValue(ArchBlock.SPIN, check.orientation().spin())
                .setValue(ArchBlock.WATERLOGGED, fluid.getType() == Fluids.WATER);

            BlockState mimic = stored.get(ArchDataComponents.MIMIC_STATE.get());
            if (mimic == null || mimic.isAir()) {
                mimic = Blocks.WHITE_CONCRETE.defaultBlockState();
            }
            BlockState secondary = stored.get(ArchDataComponents.SECONDARY_MIMIC_STATE.get());
            BlockSettingsData baked = stored.get(ArchDataComponents.BLOCK_SETTINGS.get());
            int texTransform = baked != null ? baked.textureTransform() : 0;
            if (applyBrushTransform && texTransform == 0) {
                texTransform = ArchPlacement.getPlayerBrushTransform(player.getUUID());
            }

            if (!level.isClientSide) {
                if (!consumeStoredOnly(player, toolStack, 1)) {
                    return InteractionResult.FAIL;
                }
                if (!level.setBlock(placePos, targetState, Block.UPDATE_NEIGHBORS | Block.UPDATE_CLIENTS)) {
                    return InteractionResult.FAIL;
                }
                if (level.getBlockEntity(placePos) instanceof ArchBlockEntity be) {
                    be.applyPlacementData(mimic, secondary, texTransform);
                }
                SoundType sound = mimic.getSoundType(level, placePos, player);
                level.playSound(null, placePos, sound.getPlaceSound(), SoundSource.BLOCKS,
                    (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
            } else {
                if (level.setBlock(placePos, targetState, Block.UPDATE_NEIGHBORS | Block.UPDATE_CLIENTS)) {
                    if (level.getBlockEntity(placePos) instanceof ArchBlockEntity be) {
                        be.applyPlacementDataImmediate(mimic, secondary, texTransform);
                    }
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        // Regular Vanilla / Modded full BlockItem inside the 1-stack Tool Slot
        ItemStack placementCopy = stored.copy();
        BlockPlaceContext placeCtx = new BlockPlaceContext(player, ctx.getHand(), placementCopy, hit);
        InteractionResult res = blockItem.place(placeCtx);
        if (res.consumesAction() && !level.isClientSide && !player.getAbilities().instabuild) {
            setStoredStack(toolStack, placementCopy);
            player.inventoryMenu.broadcastChanges();
        }
        return res;
    }

    public static String formatLoadedSummary(Player player, InteractionHand toolHand, ItemStack tool) {
        ItemStack eff = getEffectiveStack(player, toolHand, tool);
        if (eff.isEmpty()) {
            return "Empty [Shift+V]";
        }
        String src = getEffectiveSourceTag(player, toolHand, tool);
        return eff.getHoverName().getString() + " x" + eff.getCount() + " [" + src + "]";
    }

    private ToolStorage() {}
}
