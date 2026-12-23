package com.archcraftmodern.menu;

import com.archcraftmodern.block.ArchBlock;
import com.archcraftmodern.block.SawbenchBlock;
import com.archcraftmodern.datagen.ArchBlockTagsProvider;
import com.archcraftmodern.registry.ArchDataComponents;
import com.archcraftmodern.registry.ArchShapeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Instant stonecutter-style crafting menu for the Architect's Sawbench.
 * Accepts ANY vanilla or modded full building block (stone, wood, glass, terracotta, modded blocks, etc.)
 * and crafts volume-scaled yields (1x to 16x per block) with the exact mimicked BlockState stored in Data Components.
 */
public class SawbenchMenu extends AbstractContainerMenu {
    public static final int CRAFT_ONE_BUTTON = 0;
    public static final int CRAFT_STACK_BUTTON = 1;

    private final ContainerLevelAccess access;
    private final Container inputContainer = new SimpleContainer(1) {
        @Override
        public void setChanged() {
            super.setChanged();
            SawbenchMenu.this.slotsChanged(this);
        }
    };
    private final ResultContainer resultContainer = new ResultContainer();
    private String selectedShapeId = "sloped_roof";

    public SawbenchMenu(int containerId, Inventory playerInv, FriendlyByteBuf extraData) {
        this(containerId, playerInv, ContainerLevelAccess.NULL);
    }

    public SawbenchMenu(int containerId, Inventory playerInv, ContainerLevelAccess access) {
        super(ArchShapeRegistry.SAWBENCH_MENU.get(), containerId);
        this.access = access;

        // Slot 0: Single centered material input slot
        this.addSlot(new Slot(inputContainer, 0, 19, 71) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return isValidMaterial(stack);
            }
        });

        // Slot 1: Instant output slot with volume-scaled yield (1x..16x per input block)
        this.addSlot(new Slot(resultContainer, 0, 195, 71) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }

            @Override
            public void onTake(Player player, ItemStack stack) {
                inputContainer.removeItem(0, 1);
                updateResult();
                super.onTake(player, stack);
            }
        });

        // Player inventory (3x9), centered in 236px dark-mode panel (slots 2..28)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInv, col + row * 9 + 9, 37 + col * 18, 140 + row * 18));
            }
        }
        // Hotbar (1x9) (slots 29..37)
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInv, col, 37 + col * 18, 198));
        }
    }

    public static boolean isValidMaterial(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem blockItem)) return false;
        Block block = blockItem.getBlock();
        if (block instanceof ArchBlock || block instanceof SawbenchBlock) return false;
        BlockState state = block.defaultBlockState();
        if (state.isAir() || state.hasBlockEntity()) return false;
        if (state.is(ArchBlockTagsProvider.VALID_MATERIALS)) return true;
        // Accept any vanilla or modded full-cube building block (including modded glass, bricks, wood, metals, leaves)
        return Block.isShapeFullBlock(state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
    }

    public void selectShape(String shapeId) {
        if (ArchShapeRegistry.get(shapeId) != null) {
            this.selectedShapeId = shapeId;
            updateResult();
        }
    }

    public String getSelectedShapeId() {
        return selectedShapeId;
    }

    public ItemStack getPrimaryInput() {
        return inputContainer.getItem(0);
    }

    public boolean hasOutput() {
        return !resultContainer.getItem(0).isEmpty();
    }

    public int getSelectedYield() {
        var entry = ArchShapeRegistry.get(selectedShapeId);
        return entry != null ? entry.definition().outputCount() : 1;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id != CRAFT_ONE_BUTTON && id != CRAFT_STACK_BUTTON) {
            return false;
        }
        ItemStack preview = resultContainer.getItem(0);
        if (preview.isEmpty()) return false;

        int yield = Math.max(1, preview.getCount());
        int maxCrafts = id == CRAFT_STACK_BUTTON
            ? Math.min(inputContainer.getItem(0).getCount(), Math.max(1, 64 / yield))
            : 1;

        int crafted = 0;
        for (int i = 0; i < maxCrafts; i++) {
            ItemStack batch = preview.copy();
            int initialCount = batch.getCount();
            this.moveItemStackTo(batch, 2, 38, true);
            if (batch.getCount() == initialCount) {
                break; // Inventory full
            }
            if (!batch.isEmpty()) {
                player.getInventory().placeItemBackInInventory(batch);
            }
            inputContainer.removeItem(0, 1);
            crafted++;
        }
        if (crafted > 0) {
            updateResult();
            return true;
        }
        return false;
    }

    @Override
    public void slotsChanged(Container container) {
        updateResult();
    }

    private void updateResult() {
        ItemStack input = inputContainer.getItem(0);
        var entry = ArchShapeRegistry.get(selectedShapeId);
        if (input.isEmpty() || entry == null || !(input.getItem() instanceof BlockItem bi)) {
            resultContainer.setItem(0, ItemStack.EMPTY);
            return;
        }
        int yield = Math.max(1, entry.definition().outputCount());
        ItemStack out = new ItemStack(entry.item().get(), yield);
        out.set(ArchDataComponents.MIMIC_STATE.get(), bi.getBlock().defaultBlockState());
        resultContainer.setItem(0, out);
        broadcastChanges();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack copy = ItemStack.EMPTY;
        Slot slot = this.slots.get(index);
        if (slot.hasItem()) {
            ItemStack current = slot.getItem();
            copy = current.copy();
            if (index == 1) {
                // Shift-click output: craft cleanly into inventory like vanilla Stonecutter
                if (!this.moveItemStackTo(current, 2, 38, true)) return ItemStack.EMPTY;
                slot.onQuickCraft(current, copy);
                slot.onTake(player, current);
                updateResult();
                return copy;
            } else if (index >= 2) {
                if (isValidMaterial(current)) {
                    if (!this.moveItemStackTo(current, 0, 1, false)) return ItemStack.EMPTY;
                } else if (index < 29) {
                    if (!this.moveItemStackTo(current, 29, 38, false)) return ItemStack.EMPTY;
                } else {
                    if (!this.moveItemStackTo(current, 2, 29, false)) return ItemStack.EMPTY;
                }
            } else if (!this.moveItemStackTo(current, 2, 38, false)) {
                return ItemStack.EMPTY;
            }
            if (current.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
            else slot.setChanged();
        }
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, ArchShapeRegistry.ARCHITECTS_SAWBENCH.get());
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        this.access.execute((level, pos) -> this.clearContainer(player, this.inputContainer));
    }
}
