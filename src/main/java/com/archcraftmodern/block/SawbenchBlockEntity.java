package com.archcraftmodern.block;

import com.archcraftmodern.menu.SawbenchMenu;
import com.archcraftmodern.recipe.SawbenchRecipe;
import com.archcraftmodern.registry.ArchShapeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

/**
 * Persistent BlockEntity for the Architect's Sawbench with full vanilla Hopper and modded Pipe
 * automation support (NeoForge Capabilities.ItemHandler.BLOCK + WorldlyContainer for Mekanism, Create, Pipez, AE2).
 *
 * Sided Routing (relative to the Sawbench front facing the player):
 * - LEFT, TOP      -> Slot 0: Building Blocks input only
 * - RIGHT          -> Slot 1: Glowstone Dust input only
 * - BACK, BOTTOM   -> Slot 2: Crafted Architectural Output extraction only (on-demand auto-crafting)
 * - FRONT          -> Player work side (no pipe attachment)
 */
public class SawbenchBlockEntity extends BlockEntity implements WorldlyContainer, MenuProvider {
    public static final int SLOT_MATERIAL = 0;
    public static final int SLOT_GLOW = 1;
    public static final int SLOT_OUTPUT = 2;

    private static final int[] SLOTS_NONE = new int[0];
    private static final int[] SLOTS_MATERIAL = new int[] { SLOT_MATERIAL };
    private static final int[] SLOTS_GLOW = new int[] { SLOT_GLOW };
    private static final int[] SLOTS_OUTPUT = new int[] { SLOT_OUTPUT };
    private static final int[] SLOTS_ALL = new int[] { SLOT_MATERIAL, SLOT_GLOW, SLOT_OUTPUT };

    public enum SideRole {
        MATERIAL,
        GLOW,
        OUTPUT,
        NONE,
        ALL
    }

    private final NonNullList<ItemStack> items = NonNullList.withSize(3, ItemStack.EMPTY);
    private String selectedShapeId = "roof_tile";
    private boolean autoCraft = false;
    private boolean craftingGuard = false;

    private final IItemHandler materialHandler = new SideHandler(SideRole.MATERIAL);
    private final IItemHandler glowHandler = new SideHandler(SideRole.GLOW);
    private final IItemHandler outputHandler = new SideHandler(SideRole.OUTPUT);
    private final IItemHandler combinedHandler = new SideHandler(SideRole.ALL);

    public SawbenchBlockEntity(BlockPos pos, BlockState state) {
        super(ArchShapeRegistry.SAWBENCH_BLOCK_ENTITY.get(), pos, state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void setBlockState(BlockState state) {
        super.setBlockState(state);
        if (this.level != null) {
            this.level.invalidateCapabilities(this.worldPosition);
        }
    }

    public String getSelectedShapeId() {
        return selectedShapeId;
    }

    public void setSelectedShapeId(String shapeId) {
        if (ArchShapeRegistry.get(shapeId) != null && !shapeId.equals(this.selectedShapeId)) {
            this.selectedShapeId = shapeId;
            setChanged();
            tryAutoCraft();
            syncToClient();
        }
    }

    public boolean isAutoCraft() {
        return autoCraft;
    }

    public void setAutoCraft(boolean enabled) {
        if (this.autoCraft != enabled) {
            this.autoCraft = enabled;
            setChanged();
            if (enabled) {
                tryAutoCraft();
            }
            syncToClient();
        }
    }

    public void setAutoCraftFromClientSync(boolean enabled) {
        this.autoCraft = enabled;
    }

    /**
     * Automatically crafts available inputs into SLOT_OUTPUT ONLY when Auto-Craft is enabled.
     * Protected by craftingGuard so slot updates never recurse.
     */
    public void tryAutoCraft() {
        if (!this.autoCraft || this.craftingGuard) {
            return;
        }
        if (this.level != null && this.level.isClientSide) {
            return;
        }
        this.craftingGuard = true;
        try {
            craftIntoOutput(64);
        } finally {
            this.craftingGuard = false;
        }
    }

    public SawbenchRecipe getActiveRecipe() {
        return SawbenchRecipe.findForShape(this.level, this.selectedShapeId);
    }

    public ItemStack getBufferedOutput() {
        return items.get(SLOT_OUTPUT);
    }

    public boolean canAcceptMaterial(ItemStack stack) {
        return SawbenchMenu.isValidMaterial(stack);
    }

    public boolean canAcceptGlow(ItemStack stack) {
        return SawbenchRecipe.isDefaultGlowReagent(stack);
    }

    /**
     * Computes a fresh output ItemStack from the current inputs and active JSON SawbenchRecipe
     * WITHOUT consuming any inputs. Returns EMPTY if inputs are missing or insufficient.
     */
    public ItemStack buildCraftPreview() {
        ItemStack mat = items.get(SLOT_MATERIAL);
        if (mat.isEmpty() || !SawbenchMenu.isValidMaterial(mat)) {
            return ItemStack.EMPTY;
        }
        SawbenchRecipe recipe = getActiveRecipe();
        if (recipe.requiresGlow()) {
            ItemStack glow = items.get(SLOT_GLOW);
            if (!recipe.matchesGlow(glow) || glow.getCount() < recipe.glowCount()) {
                return ItemStack.EMPTY;
            }
        }
        return recipe.createResult(mat);
    }

    /**
     * Returns true when current inputs can craft at least one batch AND SLOT_OUTPUT can receive it.
     */
    public boolean canCraftIntoOutput() {
        ItemStack preview = buildCraftPreview();
        if (preview.isEmpty()) {
            return false;
        }
        ItemStack existing = items.get(SLOT_OUTPUT);
        if (existing.isEmpty()) {
            return true;
        }
        return ItemStack.isSameItemSameComponents(existing, preview)
            && existing.getCount() + preview.getCount() <= existing.getMaxStackSize();
    }

    /**
     * Crafts up to maxBatches directly into SLOT_OUTPUT, accumulating the real crafted amount (up to 64)
     * in the workbench output slot for players, Hoppers, Mekanism pipes, and automation mods.
     */
    public int craftIntoOutput(int maxBatches) {
        if (maxBatches <= 0) {
            return 0;
        }
        int totalProduced = 0;
        for (int i = 0; i < maxBatches; i++) {
            ItemStack preview = buildCraftPreview();
            if (preview.isEmpty()) {
                break;
            }
            ItemStack existing = items.get(SLOT_OUTPUT);
            if (!existing.isEmpty()) {
                if (!ItemStack.isSameItemSameComponents(existing, preview)
                    || existing.getCount() + preview.getCount() > existing.getMaxStackSize()) {
                    break;
                }
            }
            ItemStack crafted = consumeOneCraft();
            if (crafted.isEmpty()) {
                break;
            }
            if (existing.isEmpty()) {
                items.set(SLOT_OUTPUT, crafted.copy());
            } else {
                existing.grow(crafted.getCount());
            }
            totalProduced += crafted.getCount();
        }
        if (totalProduced > 0) {
            setChanged();
            syncToClient();
        }
        return totalProduced;
    }

    /**
     * Consumes one batch of inputs (1 block + recipe.glowCount() glow reagent) and returns the crafted ItemStack.
     */
    public ItemStack consumeOneCraft() {
        ItemStack crafted = buildCraftPreview();
        if (crafted.isEmpty()) {
            return ItemStack.EMPTY;
        }
        SawbenchRecipe recipe = getActiveRecipe();
        items.get(SLOT_MATERIAL).shrink(1);
        if (items.get(SLOT_MATERIAL).isEmpty()) {
            items.set(SLOT_MATERIAL, ItemStack.EMPTY);
        }
        if (recipe.glowCount() > 0) {
            items.get(SLOT_GLOW).shrink(recipe.glowCount());
            if (items.get(SLOT_GLOW).isEmpty()) {
                items.set(SLOT_GLOW, ItemStack.EMPTY);
            }
        }
        setChanged();
        return crafted;
    }

    public void dropContents(Level level, BlockPos pos) {
        for (int i = 0; i < items.size(); i++) {
            ItemStack stack = items.get(i);
            if (!stack.isEmpty()) {
                Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, stack.copy());
                items.set(i, ItemStack.EMPTY);
            }
        }
    }

    private void syncToClient() {
        if (this.level != null && !this.level.isClientSide) {
            BlockState state = getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    // ==================== Sided Capability Routing ====================

    public static SideRole getRoleForSide(BlockState state, @Nullable Direction side) {
        if (side == null) return SideRole.ALL;
        if (side == Direction.DOWN) return SideRole.OUTPUT;
        if (side == Direction.UP) return SideRole.MATERIAL;

        Direction facing = state.hasProperty(SawbenchBlock.FACING)
            ? state.getValue(SawbenchBlock.FACING)
            : Direction.NORTH;

        // Facing points toward the player when placed:
        // Left (facing.getClockWise()) & Top -> Building Blocks Input (Slot 0)
        // Right (facing.getCounterClockWise()) -> Glow Reagent Input (Slot 1)
        // Back (facing.getOpposite()) & Bottom -> Crafted Output Extract (Slot 2)
        // Front (facing) -> Player work face (no pipe connection)
        if (side == facing.getClockWise()) return SideRole.MATERIAL;
        if (side == facing.getCounterClockWise()) return SideRole.GLOW;
        if (side == facing.getOpposite()) return SideRole.OUTPUT;
        return SideRole.NONE;
    }

    public static String getRelativeFaceName(BlockState state, Direction side) {
        if (side == Direction.UP) return "Top";
        if (side == Direction.DOWN) return "Bottom";
        Direction facing = state.hasProperty(SawbenchBlock.FACING)
            ? state.getValue(SawbenchBlock.FACING)
            : Direction.NORTH;
        if (side == facing) return "Front";
        if (side == facing.getOpposite()) return "Back";
        if (side == facing.getClockWise()) return "Left";
        return "Right";
    }

    private SideRole roleForSide(@Nullable Direction side) {
        return getRoleForSide(getBlockState(), side);
    }

    @Nullable
    public IItemHandler getItemHandlerForSide(@Nullable Direction side) {
        return switch (roleForSide(side)) {
            case MATERIAL -> materialHandler;
            case GLOW -> glowHandler;
            case OUTPUT -> outputHandler;
            case ALL -> combinedHandler;
            case NONE -> null;
        };
    }

    // ==================== MenuProvider ====================

    @Override
    public Component getDisplayName() {
        return Component.translatable("container.archcraftmodern.architects_sawbench");
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInv, Player player) {
        return new SawbenchMenu(containerId, playerInv, this, this.selectedShapeId, this.autoCraft);
    }

    // ==================== WorldlyContainer ====================

    @Override
    public int[] getSlotsForFace(Direction side) {
        return switch (roleForSide(side)) {
            case MATERIAL -> SLOTS_MATERIAL;
            case GLOW -> SLOTS_GLOW;
            case OUTPUT -> SLOTS_OUTPUT;
            case ALL -> SLOTS_ALL;
            case NONE -> SLOTS_NONE;
        };
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        if (slot == SLOT_MATERIAL) return canAcceptMaterial(stack);
        if (slot == SLOT_GLOW) return canAcceptGlow(stack);
        return false;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction side) {
        SideRole role = roleForSide(side);
        if (slot == SLOT_MATERIAL && (role == SideRole.MATERIAL || role == SideRole.ALL)) {
            return canAcceptMaterial(stack);
        }
        if (slot == SLOT_GLOW && (role == SideRole.GLOW || role == SideRole.ALL)) {
            return canAcceptGlow(stack);
        }
        return false;
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        SideRole role = roleForSide(side);
        return slot == SLOT_OUTPUT && (role == SideRole.OUTPUT || role == SideRole.ALL);
    }

    @Override
    public int getContainerSize() {
        return items.size();
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack stack : items) {
            if (!stack.isEmpty()) return false;
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        if (slot < 0 || slot >= items.size()) return ItemStack.EMPTY;
        return items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack removed = ContainerHelper.removeItem(items, slot, amount);
        if (!removed.isEmpty()) {
            setChanged();
            if (slot == SLOT_OUTPUT && this.autoCraft) {
                tryAutoCraft();
            }
        }
        return removed;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (slot < 0 || slot >= items.size()) return;
        items.set(slot, stack);
        stack.limitSize(this.getMaxStackSize(stack));
        setChanged();
        if (this.autoCraft) {
            tryAutoCraft();
        }
    }

    @Override
    public boolean stillValid(Player player) {
        if (this.level == null || this.level.getBlockEntity(this.worldPosition) != this) {
            return false;
        }
        return player.distanceToSqr(
            this.worldPosition.getX() + 0.5,
            this.worldPosition.getY() + 0.5,
            this.worldPosition.getZ() + 0.5
        ) <= 64.0;
    }

    @Override
    public void clearContent() {
        for (int i = 0; i < items.size(); i++) {
            items.set(i, ItemStack.EMPTY);
        }
        setChanged();
    }

    // ==================== NBT Persistence & Client Sync ====================

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, this.items, registries);
        tag.putString("SelectedShape", this.selectedShapeId);
        tag.putBoolean("AutoCraft", this.autoCraft);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        for (int i = 0; i < this.items.size(); i++) {
            this.items.set(i, ItemStack.EMPTY);
        }
        ContainerHelper.loadAllItems(tag, this.items, registries);
        if (tag.contains("SelectedShape")) {
            String id = tag.getString("SelectedShape");
            if (ArchShapeRegistry.get(id) != null) {
                this.selectedShapeId = id;
            }
        }
        this.autoCraft = tag.getBoolean("AutoCraft");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        saveAdditional(tag, registries);
        return tag;
    }

    @Override
    @Nullable
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    // ==================== Directional IItemHandler (Mekanism / Hoppers / Pipes) ====================

    private final class SideHandler implements IItemHandler {
        private final SideRole role;

        private SideHandler(SideRole role) {
            this.role = role;
        }

        private int toInternalSlot(int slot) {
            return switch (role) {
                case MATERIAL -> slot == 0 ? SLOT_MATERIAL : -1;
                case GLOW -> slot == 0 ? SLOT_GLOW : -1;
                case OUTPUT -> slot == 0 ? SLOT_OUTPUT : -1;
                case ALL -> (slot >= 0 && slot < 3) ? slot : -1;
                case NONE -> -1;
            };
        }

        @Override
        public int getSlots() {
            return switch (role) {
                case ALL -> 3;
                case NONE -> 0;
                default -> 1;
            };
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            int internal = toInternalSlot(slot);
            if (internal < 0) return ItemStack.EMPTY;
            if (internal == SLOT_OUTPUT) {
                ItemStack buffered = items.get(SLOT_OUTPUT);
                if (!buffered.isEmpty()) {
                    return buffered;
                }
                return SawbenchBlockEntity.this.autoCraft ? buildCraftPreview() : ItemStack.EMPTY;
            }
            return items.get(internal);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (stack.isEmpty()) return ItemStack.EMPTY;
            int internal = toInternalSlot(slot);
            if (internal != SLOT_MATERIAL && internal != SLOT_GLOW) {
                return stack;
            }
            if (!isItemValid(slot, stack)) {
                return stack;
            }

            ItemStack existing = items.get(internal);
            int limit = Math.min(getSlotLimit(slot), stack.getMaxStackSize());
            if (!existing.isEmpty()) {
                if (!ItemStack.isSameItemSameComponents(existing, stack)) {
                    return stack;
                }
                limit -= existing.getCount();
            }
            if (limit <= 0) {
                return stack;
            }

            int toInsert = Math.min(stack.getCount(), limit);
            if (!simulate) {
                if (existing.isEmpty()) {
                    items.set(internal, stack.copyWithCount(toInsert));
                } else {
                    existing.grow(toInsert);
                }
                setChanged();
                if (SawbenchBlockEntity.this.autoCraft) {
                    tryAutoCraft();
                }
            }
            return toInsert == stack.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - toInsert);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (amount <= 0) return ItemStack.EMPTY;
            int internal = toInternalSlot(slot);
            if (internal != SLOT_OUTPUT) {
                return ItemStack.EMPTY;
            }

            ItemStack buffered = items.get(SLOT_OUTPUT);
            if (!buffered.isEmpty()) {
                int take = Math.min(amount, buffered.getCount());
                if (simulate) {
                    return buffered.copyWithCount(take);
                }
                ItemStack extracted = buffered.split(take);
                if (buffered.isEmpty()) {
                    items.set(SLOT_OUTPUT, ItemStack.EMPTY);
                }
                setChanged();
                if (SawbenchBlockEntity.this.autoCraft) {
                    tryAutoCraft();
                }
                return extracted;
            }

            // Auto-craft on demand ONLY when Auto-Craft button is toggled ON!
            if (!SawbenchBlockEntity.this.autoCraft) {
                return ItemStack.EMPTY;
            }
            ItemStack preview = buildCraftPreview();
            if (preview.isEmpty()) {
                return ItemStack.EMPTY;
            }
            int take = Math.min(amount, preview.getCount());
            if (simulate) {
                return preview.copyWithCount(take);
            }
            ItemStack crafted = consumeOneCraft();
            if (crafted.isEmpty()) {
                return ItemStack.EMPTY;
            }
            int actualTake = Math.min(amount, crafted.getCount());
            ItemStack extracted = crafted.split(actualTake);
            if (!crafted.isEmpty()) {
                items.set(SLOT_OUTPUT, crafted);
            }
            setChanged();
            tryAutoCraft();
            return extracted;
        }

        @Override
        public int getSlotLimit(int slot) {
            return 64;
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            int internal = toInternalSlot(slot);
            if (internal == SLOT_MATERIAL) return canAcceptMaterial(stack);
            if (internal == SLOT_GLOW) return canAcceptGlow(stack);
            return false;
        }
    }
}
