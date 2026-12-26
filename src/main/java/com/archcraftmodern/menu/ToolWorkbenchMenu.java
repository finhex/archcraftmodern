package com.archcraftmodern.menu;

import com.archcraftmodern.block.ToolWorkbenchBlockEntity;
import com.archcraftmodern.item.BlockSettingsData;
import com.archcraftmodern.registry.ArchDataComponents;
import com.archcraftmodern.registry.ArchShapeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Persistent menu for the Architect's Tool Workbench (All-Tools Workstation).
 * Slot 0: ArchCraft Block Shape input (up to 64)
 * Slot 1: Architect Tool input (Copier / Texture Brush / Wrench)
 * Slot 2: Configured ArchCraft Block output (up to 64)
 */
public class ToolWorkbenchMenu extends AbstractContainerMenu {
    private final Container container;
    private final ContainerData data;
    private final @Nullable ToolWorkbenchBlockEntity blockEntity;

    public ToolWorkbenchMenu(int containerId, Inventory playerInv, FriendlyByteBuf buf) {
        this(containerId, playerInv, resolveBlockEntity(playerInv, buf.readBlockPos()));
    }

    private static @Nullable ToolWorkbenchBlockEntity resolveBlockEntity(Inventory playerInv, BlockPos pos) {
        if (playerInv.player.level().getBlockEntity(pos) instanceof ToolWorkbenchBlockEntity be) {
            return be;
        }
        return null;
    }

    private ToolWorkbenchMenu(int containerId, Inventory playerInv, @Nullable ToolWorkbenchBlockEntity be) {
        this(
            containerId,
            playerInv,
            be != null ? be : new SimpleContainer(ToolWorkbenchBlockEntity.SLOT_COUNT),
            be != null ? be.getDataAccess() : new SimpleContainerData(6),
            be
        );
    }

    public ToolWorkbenchMenu(int containerId, Inventory playerInv, ToolWorkbenchBlockEntity be, ContainerData data) {
        this(containerId, playerInv, (Container) be, data, be);
    }

    private ToolWorkbenchMenu(
        int containerId,
        Inventory playerInv,
        Container container,
        ContainerData data,
        @Nullable ToolWorkbenchBlockEntity be
    ) {
        super(ArchShapeRegistry.TOOL_WORKBENCH_MENU.get(), containerId);
        this.container = container;
        this.data = data;
        this.blockEntity = be;
        this.addDataSlots(data);

        // Slot 0: ArchCraft Block Shape input
        this.addSlot(new Slot(container, ToolWorkbenchBlockEntity.SLOT_BLOCK, 27, 29) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return ToolWorkbenchBlockEntity.isArchBlockStack(stack);
            }
        });

        // Slot 1: Architect Tool input (Copier / Brush / Wrench)
        this.addSlot(new Slot(container, ToolWorkbenchBlockEntity.SLOT_TOOL, 27, 65) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return ToolWorkbenchBlockEntity.isSupportedTool(stack);
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });

        // Slot 2: Configured ArchCraft Block output
        this.addSlot(new Slot(container, ToolWorkbenchBlockEntity.SLOT_OUTPUT, 208, 115) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }
        });

        // Standard Vanilla 3x9 Player Inventory (centered in 256px window -> x = 48)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInv, col + row * 9 + 9, 48 + col * 18, 150 + row * 18));
            }
        }
        // Standard Vanilla 1x9 Hotbar
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInv, col, 48 + col * 18, 208));
        }
    }

    public boolean isOrientationLocked() {
        return data.get(0) != 0;
    }

    public Direction getAttachFace() {
        return Direction.from3DDataValue(Math.floorMod(data.get(1), 6));
    }

    public int getSpin() {
        return data.get(2) & 3;
    }

    public int getTextureTransform() {
        int raw = data.get(3);
        int flip = (raw >> 2) & 3;
        if (flip > 2) flip = 0;
        return (raw & 3) | (flip << 2);
    }

    public boolean isAutoApply() {
        return data.get(4) != 0;
    }

    public int getInsertedToolKind() {
        return data.get(5);
    }

    public ItemStack getInputBlockStack() {
        return container.getItem(ToolWorkbenchBlockEntity.SLOT_BLOCK);
    }

    public ItemStack getToolStack() {
        return container.getItem(ToolWorkbenchBlockEntity.SLOT_TOOL);
    }

    public ItemStack getOutputStack() {
        return container.getItem(ToolWorkbenchBlockEntity.SLOT_OUTPUT);
    }

    public BlockSettingsData getCurrentSettings() {
        return new BlockSettingsData(isOrientationLocked(), getAttachFace(), getSpin(), getTextureTransform());
    }

    /** Builds a client-safe preview ItemStack with current orientation & texture settings applied for live 3D rendering. */
    public ItemStack buildPreviewStack() {
        ItemStack in = getInputBlockStack();
        if (!ToolWorkbenchBlockEntity.isArchBlockStack(in)) return ItemStack.EMPTY;
        ItemStack preview = in.copyWithCount(1);
        // Always lock orientation in the live preview when configured so changing Face/Spin visibly rotates the 3D block!
        BlockSettingsData settings = new BlockSettingsData(isOrientationLocked(), getAttachFace(), getSpin(), getTextureTransform());
        if (settings.isDefault()) {
            preview.remove(ArchDataComponents.BLOCK_SETTINGS.get());
        } else {
            preview.set(ArchDataComponents.BLOCK_SETTINGS.get(), settings);
        }
        return preview;
    }

    public boolean canApplyOneClient() {
        ItemStack in = getInputBlockStack();
        if (!ToolWorkbenchBlockEntity.isArchBlockStack(in)) return false;
        ItemStack candidate = buildPreviewStack();
        if (candidate.isEmpty()) return false;
        ItemStack out = getOutputStack();
        if (out.isEmpty()) return true;
        return ItemStack.isSameItemSameComponents(out, candidate)
            && out.getCount() + 1 <= out.getMaxStackSize();
    }

    public void handleUiAction(Player player, int action) {
        if (blockEntity != null) {
            blockEntity.handleUiAction(player, action);
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= this.slots.size()) return ItemStack.EMPTY;
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;

        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();

        if (index <= ToolWorkbenchBlockEntity.SLOT_OUTPUT) {
            // Move from Workbench slots -> Player Inventory
            if (!this.moveItemStackTo(stack, 3, 39, true)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (ToolWorkbenchBlockEntity.isSupportedTool(stack)) {
                if (!this.moveItemStackTo(stack, ToolWorkbenchBlockEntity.SLOT_TOOL, ToolWorkbenchBlockEntity.SLOT_TOOL + 1, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (ToolWorkbenchBlockEntity.isArchBlockStack(stack)) {
                if (!this.moveItemStackTo(stack, ToolWorkbenchBlockEntity.SLOT_BLOCK, ToolWorkbenchBlockEntity.SLOT_BLOCK + 1, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (index < 30) {
                if (!this.moveItemStackTo(stack, 30, 39, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (!this.moveItemStackTo(stack, 3, 30, false)) {
                return ItemStack.EMPTY;
            }
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return container.stillValid(player);
    }
}
