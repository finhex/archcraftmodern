package com.archcraftmodern.menu;

import com.archcraftmodern.item.ArchitectsCopierItem;
import com.archcraftmodern.item.ToolStorage;
import com.archcraftmodern.registry.ArchShapeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Dedicated 1-stack Block Slot menu opened via Shift + V while holding Architect's Copier.
 * Persists the stored stack directly to the Copier's TOOL_INVENTORY DataComponent and locks
 * the active Copier hotbar slot while open to prevent moving or duplicating the tool.
 */
public class ToolPouchMenu extends AbstractContainerMenu {
    private final Player player;
    private final InteractionHand toolHand;
    private final int lockedHotbarIndex;
    private final boolean copierMode;
    private final SimpleContainer toolSlotContainer;

    public ToolPouchMenu(int containerId, Inventory playerInv, FriendlyByteBuf buf) {
        this(containerId, playerInv, buf.readBoolean() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
    }

    public ToolPouchMenu(int containerId, Inventory playerInv, InteractionHand toolHand) {
        super(ArchShapeRegistry.TOOL_POUCH_MENU.get(), containerId);
        this.player = playerInv.player;
        this.toolHand = toolHand;
        this.lockedHotbarIndex = toolHand == InteractionHand.MAIN_HAND ? playerInv.selected : -1;

        ItemStack heldTool = player.getItemInHand(toolHand);
        this.copierMode = heldTool.getItem() instanceof ArchitectsCopierItem;

        this.toolSlotContainer = new SimpleContainer(1) {
            @Override
            public void setChanged() {
                super.setChanged();
                ToolPouchMenu.this.syncBackToTool();
            }
        };
        ItemStack initialStored = ToolStorage.getStoredStack(heldTool);
        if (!initialStored.isEmpty()) {
            this.toolSlotContainer.setItem(0, initialStored.copy());
        }

        // Slot 0: Dedicated 1-Stack Tool Slot (centered at x=80, y=40)
        this.addSlot(new Slot(this.toolSlotContainer, 0, 80, 40) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return ToolStorage.canInsertIntoTool(stack);
            }

            @Override
            public int getMaxStackSize() {
                return 64;
            }
        });

        int invStartY = this.copierMode ? 134 : 88;
        // Player main inventory (3x9)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInv, col + row * 9 + 9, 8 + col * 18, invStartY + row * 18));
            }
        }
        // Player hotbar (1x9) — lock the active tool slot if tool is in MAIN_HAND
        for (int col = 0; col < 9; col++) {
            final boolean isLocked = (col == this.lockedHotbarIndex);
            this.addSlot(new Slot(playerInv, col, 8 + col * 18, invStartY + 58) {
                @Override
                public boolean mayPickup(Player p) {
                    return !isLocked;
                }

                @Override
                public boolean mayPlace(ItemStack stack) {
                    return !isLocked;
                }
            });
        }
    }

    public InteractionHand getToolHand() {
        return toolHand;
    }

    public boolean isCopierMode() {
        return copierMode;
    }

    public ItemStack getHeldToolStack() {
        return player.getItemInHand(toolHand);
    }

    private void syncBackToTool() {
        ItemStack held = player.getItemInHand(toolHand);
        if (ToolStorage.hasBlockSlot(held)) {
            ToolStorage.setStoredStack(held, toolSlotContainer.getItem(0));
        }
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player p) {
        // Prevent number-key hotbar swap (ClickType.SWAP) from moving the active open tool!
        if (clickType == ClickType.SWAP && lockedHotbarIndex >= 0 && button == lockedHotbarIndex) {
            return;
        }
        if (slotId >= 0 && slotId < this.slots.size()) {
            Slot slot = this.slots.get(slotId);
            if (lockedHotbarIndex >= 0 && slot.container == p.getInventory() && slot.getContainerSlot() == lockedHotbarIndex) {
                return;
            }
        }
        super.clicked(slotId, button, clickType, p);
        syncBackToTool();
    }

    @Override
    public ItemStack quickMoveStack(Player p, int index) {
        if (index < 0 || index >= this.slots.size()) return ItemStack.EMPTY;
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        if (lockedHotbarIndex >= 0 && slot.container == p.getInventory() && slot.getContainerSlot() == lockedHotbarIndex) {
            return ItemStack.EMPTY;
        }

        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();

        if (index == 0) {
            // Move from Tool Slot -> Player Inventory
            if (!this.moveItemStackTo(stack, 1, 37, true)) {
                return ItemStack.EMPTY;
            }
        } else {
            // Move from Player Inventory -> Tool Slot (if valid non-tool item)
            if (!ToolStorage.canInsertIntoTool(stack)) {
                return ItemStack.EMPTY;
            }
            if (!this.moveItemStackTo(stack, 0, 1, false)) {
                return ItemStack.EMPTY;
            }
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        syncBackToTool();
        return copy;
    }

    @Override
    public boolean stillValid(Player p) {
        return ToolStorage.hasBlockSlot(p.getItemInHand(toolHand));
    }

    @Override
    public void removed(Player p) {
        syncBackToTool();
        super.removed(p);
    }
}
