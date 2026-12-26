package com.archcraftmodern.block;

import com.archcraftmodern.item.ArchitectsBrushItem;
import com.archcraftmodern.item.ArchitectsCopierItem;
import com.archcraftmodern.item.ArchitectsWrenchItem;
import com.archcraftmodern.item.BlockSettingsData;
import com.archcraftmodern.item.CopiedBlockData;
import com.archcraftmodern.item.ToolStorage;
import com.archcraftmodern.menu.ToolWorkbenchMenu;
import com.archcraftmodern.network.SyncToolSettingsPayload;
import com.archcraftmodern.registry.ArchDataComponents;
import com.archcraftmodern.registry.ArchShapeRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * Persistent BlockEntity for the Architect's Tool Workbench.
 * Slots:
 * - Slot 0 (SLOT_BLOCK):  ArchCraft Block Shape input (up to 64)
 * - Slot 1 (SLOT_TOOL):   Architect Tool input (Copier / Texture Brush / Wrench)
 * - Slot 2 (SLOT_OUTPUT): Configured ArchCraft Block output (up to 64)
 *
 * Sided Automation (Hoppers, Create Funnels, Mekanism Logistical Transporters, AE2, Pipez):
 * - Top (UP) & Left:      Insert ArchCraft Block shapes into SLOT_BLOCK
 * - Right:                Insert/Extract Architect Tool in SLOT_TOOL
 * - Bottom (DOWN) & Back: Extract configured blocks from SLOT_OUTPUT
 */
public class ToolWorkbenchBlockEntity extends BlockEntity implements WorldlyContainer, MenuProvider {
    public static final int SLOT_BLOCK = 0;
    public static final int SLOT_TOOL = 1;
    public static final int SLOT_OUTPUT = 2;
    public static final int SLOT_COUNT = 3;

    public static final int TOOL_NONE = 0;
    public static final int TOOL_COPIER = 1;
    public static final int TOOL_BRUSH = 2;
    public static final int TOOL_WRENCH = 3;

    public static final int ACTION_TOGGLE_LOCK = 0;
    public static final int ACTION_CYCLE_FACE = 1;
    public static final int ACTION_CYCLE_SPIN = 2;
    public static final int ACTION_CYCLE_TEX_ROT = 3;
    public static final int ACTION_CYCLE_TEX_FLIP = 4;
    public static final int ACTION_RESET = 5;
    public static final int ACTION_APPLY_FROM_TOOL = 6;
    public static final int ACTION_SAVE_TO_TOOL = 7;
    public static final int ACTION_APPLY_ONE = 8;
    public static final int ACTION_APPLY_STACK = 9;
    public static final int ACTION_TOGGLE_AUTO = 10;

    private static final int[] SLOTS_BLOCK = { SLOT_BLOCK };
    private static final int[] SLOTS_TOOL = { SLOT_TOOL };
    private static final int[] SLOTS_OUTPUT = { SLOT_OUTPUT };
    private static final int[] SLOTS_NONE = {};
    private static final Direction[] FACE_CYCLE = {
        Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST
    };

    private final NonNullList<ItemStack> items = NonNullList.withSize(SLOT_COUNT, ItemStack.EMPTY);
    private boolean lockOrientation = false;
    private Direction attachFace = Direction.DOWN;
    private int spin = 0;
    private int textureTransform = 0;
    private boolean autoApply = false;
    private boolean applyingGuard = false;

    private final ContainerData dataAccess = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> lockOrientation ? 1 : 0;
                case 1 -> attachFace.get3DDataValue();
                case 2 -> spin & 3;
                case 3 -> textureTransform;
                case 4 -> autoApply ? 1 : 0;
                case 5 -> getInsertedToolKind();
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
            switch (index) {
                case 0 -> lockOrientation = value != 0;
                case 1 -> attachFace = Direction.from3DDataValue(Math.floorMod(value, 6));
                case 2 -> spin = value & 3;
                case 3 -> {
                    int r = value & 3;
                    int f = (value >> 2) & 3;
                    if (f > 2) f = 0;
                    textureTransform = r | (f << 2);
                }
                case 4 -> autoApply = value != 0;
                default -> {}
            }
        }

        @Override
        public int getCount() {
            return 6;
        }
    };

    public ToolWorkbenchBlockEntity(BlockPos pos, BlockState state) {
        super(ArchShapeRegistry.TOOL_WORKBENCH_BLOCK_ENTITY.get(), pos, state);
    }

    public ContainerData getDataAccess() {
        return dataAccess;
    }

    public static boolean isArchBlockStack(ItemStack stack) {
        return !stack.isEmpty()
            && stack.getItem() instanceof BlockItem bi
            && bi.getBlock() instanceof ArchBlock;
    }

    public static boolean isSupportedTool(ItemStack stack) {
        return ToolStorage.isArchTool(stack);
    }

    public int getInsertedToolKind() {
        ItemStack tool = items.get(SLOT_TOOL);
        if (tool.isEmpty()) return TOOL_NONE;
        if (tool.getItem() instanceof ArchitectsCopierItem) return TOOL_COPIER;
        if (tool.getItem() instanceof ArchitectsBrushItem) return TOOL_BRUSH;
        if (tool.getItem() instanceof ArchitectsWrenchItem) return TOOL_WRENCH;
        return TOOL_NONE;
    }

    public BlockSettingsData getCurrentSettings() {
        return new BlockSettingsData(lockOrientation, attachFace, spin, textureTransform);
    }

    public boolean isAutoApply() {
        return autoApply;
    }

    /** Builds a single configured output ItemStack from the input ArchBlock + current workbench settings. */
    public ItemStack buildConfiguredStack(ItemStack inputBlock, int count) {
        if (!isArchBlockStack(inputBlock) || count <= 0) return ItemStack.EMPTY;
        ItemStack out = inputBlock.copyWithCount(count);
        BlockSettingsData settings = getCurrentSettings();
        if (settings.isDefault()) {
            out.remove(ArchDataComponents.BLOCK_SETTINGS.get());
        } else {
            out.set(ArchDataComponents.BLOCK_SETTINGS.get(), settings);
        }
        return out;
    }

    public boolean canApplyOne() {
        ItemStack in = items.get(SLOT_BLOCK);
        if (!isArchBlockStack(in)) return false;
        ItemStack candidate = buildConfiguredStack(in, 1);
        if (candidate.isEmpty()) return false;
        ItemStack out = items.get(SLOT_OUTPUT);
        if (out.isEmpty()) return true;
        return ItemStack.isSameItemSameComponents(out, candidate)
            && out.getCount() + 1 <= out.getMaxStackSize();
    }

    public int applyToOutput(int maxBlocks) {
        if (applyingGuard || maxBlocks <= 0) return 0;
        ItemStack in = items.get(SLOT_BLOCK);
        if (!isArchBlockStack(in)) return 0;
        ItemStack candidate = buildConfiguredStack(in, 1);
        if (candidate.isEmpty()) return 0;

        ItemStack out = items.get(SLOT_OUTPUT);
        int space;
        if (out.isEmpty()) {
            space = candidate.getMaxStackSize();
        } else if (ItemStack.isSameItemSameComponents(out, candidate)) {
            space = out.getMaxStackSize() - out.getCount();
        } else {
            return 0;
        }
        int toMove = Math.min(maxBlocks, Math.min(in.getCount(), space));
        if (toMove <= 0) return 0;

        applyingGuard = true;
        try {
            in.shrink(toMove);
            if (in.isEmpty()) {
                items.set(SLOT_BLOCK, ItemStack.EMPTY);
            }
            if (out.isEmpty()) {
                items.set(SLOT_OUTPUT, candidate.copyWithCount(toMove));
            } else {
                out.grow(toMove);
            }
            setChanged();
            return toMove;
        } finally {
            applyingGuard = false;
        }
    }

    public void tryAutoApply() {
        if (!autoApply || applyingGuard || level == null || level.isClientSide) return;
        applyToOutput(64);
    }

    public void handleUiAction(@Nullable Player player, int action) {
        boolean settingsChanged = false;
        switch (action) {
            case ACTION_TOGGLE_LOCK -> {
                this.lockOrientation = !this.lockOrientation;
                settingsChanged = true;
            }
            case ACTION_CYCLE_FACE -> {
                int idx = 0;
                for (int i = 0; i < FACE_CYCLE.length; i++) {
                    if (FACE_CYCLE[i] == this.attachFace) {
                        idx = i;
                        break;
                    }
                }
                this.attachFace = FACE_CYCLE[(idx + 1) % FACE_CYCLE.length];
                this.lockOrientation = true;
                settingsChanged = true;
            }
            case ACTION_CYCLE_SPIN -> {
                this.spin = (this.spin + 1) & 3;
                this.lockOrientation = true;
                settingsChanged = true;
            }
            case ACTION_CYCLE_TEX_ROT -> {
                int rot = ((this.textureTransform & 3) + 1) & 3;
                int flip = (this.textureTransform >> 2) & 3;
                this.textureTransform = rot | (flip << 2);
                settingsChanged = true;
            }
            case ACTION_CYCLE_TEX_FLIP -> {
                int rot = this.textureTransform & 3;
                int flip = (((this.textureTransform >> 2) & 3) + 1) % 3;
                this.textureTransform = rot | (flip << 2);
                settingsChanged = true;
            }
            case ACTION_RESET -> {
                this.lockOrientation = false;
                this.attachFace = Direction.DOWN;
                this.spin = 0;
                this.textureTransform = 0;
                settingsChanged = true;
            }
            case ACTION_APPLY_FROM_TOOL -> {
                settingsChanged = applyFromTool(player);
            }
            case ACTION_SAVE_TO_TOOL -> {
                saveToTool(player);
            }
            case ACTION_APPLY_ONE -> {
                int moved = applyToOutput(1);
                if (moved > 0 && level != null && !level.isClientSide) {
                    level.playSound(null, worldPosition, SoundEvents.UI_STONECUTTER_TAKE_RESULT, SoundSource.BLOCKS, 0.55f, 1.15f);
                }
            }
            case ACTION_APPLY_STACK -> {
                int moved = applyToOutput(64);
                if (moved > 0 && level != null && !level.isClientSide) {
                    level.playSound(null, worldPosition, SoundEvents.UI_STONECUTTER_TAKE_RESULT, SoundSource.BLOCKS, 0.65f, 1.05f);
                }
            }
            case ACTION_TOGGLE_AUTO -> {
                this.autoApply = !this.autoApply;
                setChanged();
                if (this.autoApply) {
                    tryAutoApply();
                }
            }
            default -> {}
        }

        if (settingsChanged) {
            setChanged();
            tryAutoApply();
        }
    }

    private boolean applyFromTool(@Nullable Player player) {
        ItemStack tool = items.get(SLOT_TOOL);
        if (tool.isEmpty()) return false;

        if (tool.getItem() instanceof ArchitectsCopierItem) {
            CopiedBlockData copied = ArchitectsCopierItem.getCopiedData(tool);
            if (copied == null) {
                if (player != null) {
                    player.displayClientMessage(Component.literal("Copier has no copied block data yet").withStyle(ChatFormatting.YELLOW), true);
                }
                return false;
            }
            this.lockOrientation = true;
            this.attachFace = copied.attachFace();
            this.spin = copied.spin() & 3;
            this.textureTransform = copied.textureTransform();
            playToolSound(1.25f);
            return true;
        }

        if (tool.getItem() instanceof ArchitectsBrushItem) {
            BlockSettingsData saved = tool.get(ArchDataComponents.BLOCK_SETTINGS.get());
            int live = player != null ? ArchPlacement.getPlayerBrushTransform(player.getUUID()) : 0;
            if (live != 0 || saved == null) {
                this.textureTransform = live;
            } else {
                this.textureTransform = saved.textureTransform();
            }
            playToolSound(1.2f);
            return true;
        }

        if (tool.getItem() instanceof ArchitectsWrenchItem) {
            BlockSettingsData saved = tool.get(ArchDataComponents.BLOCK_SETTINGS.get());
            int fm = player != null ? ArchPlacement.getPlayerFaceMode(player.getUUID()) : 0;
            int sp = player != null ? ArchPlacement.getPlayerSpinOffset(player.getUUID()) : 0;
            if (fm != 0 || sp != 0 || saved == null) {
                Direction dir = ArchPlacement.faceModeToDirection(fm);
                this.lockOrientation = (dir != null || sp != 0);
                this.attachFace = dir != null ? dir : Direction.DOWN;
                this.spin = sp & 3;
            } else {
                this.lockOrientation = saved.lockOrientation();
                this.attachFace = saved.attachFace();
                this.spin = saved.spin() & 3;
            }
            playToolSound(1.15f);
            return true;
        }
        return false;
    }

    private void saveToTool(@Nullable Player player) {
        ItemStack tool = items.get(SLOT_TOOL);
        if (tool.isEmpty()) return;

        if (tool.getItem() instanceof ArchitectsCopierItem) {
            // If an ArchBlock is in Slot 0, snapshot that block's shape & material + workbench orientation & texture!
            ItemStack in = items.get(SLOT_BLOCK);
            if (isArchBlockStack(in) && in.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ArchBlock archBlock) {
                BlockState mimic = in.get(ArchDataComponents.MIMIC_STATE.get());
                if (mimic == null || mimic.isAir()) mimic = Blocks.WHITE_CONCRETE.defaultBlockState();
                BlockState sec = in.get(ArchDataComponents.SECONDARY_MIMIC_STATE.get());
                ArchitectsCopierItem.setCopiedData(tool, new CopiedBlockData(
                    archBlock.definition().id(),
                    mimic,
                    Optional.ofNullable(sec),
                    this.attachFace,
                    this.spin & 3,
                    this.textureTransform
                ));
                setChanged();
                playToolSound(1.35f);
                return;
            }
            CopiedBlockData existing = ArchitectsCopierItem.getCopiedData(tool);
            if (existing != null) {
                ArchitectsCopierItem.setCopiedData(tool, new CopiedBlockData(
                    existing.shapeId(),
                    existing.mimicState(),
                    existing.secondaryMimicState(),
                    this.attachFace,
                    this.spin & 3,
                    this.textureTransform
                ));
                setChanged();
                playToolSound(1.35f);
            }
            return;
        }

        if (tool.getItem() instanceof ArchitectsBrushItem) {
            tool.set(ArchDataComponents.BLOCK_SETTINGS.get(), new BlockSettingsData(false, Direction.DOWN, 0, this.textureTransform));
            if (player != null) {
                ArchPlacement.setPlayerBrushTransform(player.getUUID(), this.textureTransform);
                if (player instanceof ServerPlayer serverPlayer) {
                    PacketDistributor.sendToPlayer(serverPlayer, new SyncToolSettingsPayload(false, 0, 0, true, this.textureTransform));
                }
            }
            setChanged();
            playToolSound(1.35f);
            return;
        }

        if (tool.getItem() instanceof ArchitectsWrenchItem) {
            tool.set(ArchDataComponents.BLOCK_SETTINGS.get(), new BlockSettingsData(this.lockOrientation, this.attachFace, this.spin & 3, 0));
            if (player != null) {
                int fm = 0;
                if (this.lockOrientation) {
                    fm = switch (this.attachFace) {
                        case DOWN -> 1;
                        case UP -> 2;
                        case NORTH -> 3;
                        case SOUTH -> 4;
                        case EAST -> 5;
                        case WEST -> 6;
                    };
                }
                int sp = this.lockOrientation ? (this.spin & 3) : 0;
                ArchPlacement.setPlayerFaceMode(player.getUUID(), fm);
                ArchPlacement.setPlayerSpinOffset(player.getUUID(), sp);
                if (player instanceof ServerPlayer serverPlayer) {
                    PacketDistributor.sendToPlayer(serverPlayer, new SyncToolSettingsPayload(true, sp, fm, false, 0));
                }
            }
            setChanged();
            playToolSound(1.35f);
        }
    }

    private void playToolSound(float pitch) {
        if (level != null && !level.isClientSide) {
            level.playSound(null, worldPosition, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.BLOCKS, 0.55f, pitch);
        }
    }

    private int[] resolveSlotsForSide(@Nullable Direction side) {
        if (side == null) {
            return new int[]{ SLOT_BLOCK, SLOT_TOOL, SLOT_OUTPUT };
        }
        if (side == Direction.UP) return SLOTS_BLOCK;
        if (side == Direction.DOWN) return SLOTS_OUTPUT;

        Direction front = getBlockState().hasProperty(ToolWorkbenchBlock.FACING)
            ? getBlockState().getValue(ToolWorkbenchBlock.FACING)
            : Direction.NORTH;
        Direction back = front.getOpposite();
        Direction left = front.getClockWise();
        Direction right = front.getCounterClockWise();

        if (side == left) return SLOTS_BLOCK;
        if (side == right) return SLOTS_TOOL;
        if (side == back) return SLOTS_OUTPUT;
        return SLOTS_NONE;
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return resolveSlotsForSide(side);
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction side) {
        if (slot == SLOT_BLOCK) return isArchBlockStack(stack);
        if (slot == SLOT_TOOL) return isSupportedTool(stack);
        return false;
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return slot == SLOT_OUTPUT;
    }

    @Override
    public int getContainerSize() {
        return SLOT_COUNT;
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack s : items) {
            if (!s.isEmpty()) return false;
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return (slot >= 0 && slot < SLOT_COUNT) ? items.get(slot) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack removed = ContainerHelper.removeItem(items, slot, amount);
        if (!removed.isEmpty()) {
            setChanged();
            tryAutoApply();
        }
        return removed;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (slot < 0 || slot >= SLOT_COUNT) return;
        items.set(slot, stack);
        if (stack.getCount() > getMaxStackSize()) {
            stack.setCount(getMaxStackSize());
        }
        setChanged();
        tryAutoApply();
    }

    @Override
    public boolean stillValid(Player player) {
        return level != null
            && level.getBlockEntity(worldPosition) == this
            && player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) <= 64.0;
    }

    @Override
    public void clearContent() {
        items.clear();
        setChanged();
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("container.archcraftmodern.tool_workbench");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInv, Player player) {
        return new ToolWorkbenchMenu(containerId, playerInv, this, this.dataAccess);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items, registries);
        tag.putBoolean("LockOrientation", lockOrientation);
        tag.putInt("AttachFace", attachFace.get3DDataValue());
        tag.putInt("Spin", spin & 3);
        tag.putInt("TextureTransform", textureTransform);
        tag.putBoolean("AutoApply", autoApply);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        items.clear();
        ContainerHelper.loadAllItems(tag, items, registries);
        this.lockOrientation = tag.getBoolean("LockOrientation");
        this.attachFace = Direction.from3DDataValue(Math.floorMod(tag.getInt("AttachFace"), 6));
        this.spin = tag.getInt("Spin") & 3;
        int rawTex = tag.getInt("TextureTransform");
        int flip = (rawTex >> 2) & 3;
        if (flip > 2) flip = 0;
        this.textureTransform = (rawTex & 3) | (flip << 2);
        this.autoApply = tag.getBoolean("AutoApply");
    }

    @Override
    public void setChanged() {
        super.setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    @Nullable
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Nullable
    public IItemHandler getItemHandlerForSide(@Nullable Direction side) {
        int[] allowed = resolveSlotsForSide(side);
        if (allowed.length == 0) return null;
        return new SidedToolWorkbenchHandler(allowed);
    }

    private final class SidedToolWorkbenchHandler implements IItemHandler {
        private final int[] slots;

        private SidedToolWorkbenchHandler(int[] slots) {
            this.slots = slots;
        }

        private int toInternal(int slot) {
            return (slot >= 0 && slot < slots.length) ? slots[slot] : -1;
        }

        @Override
        public int getSlots() {
            return slots.length;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            int internal = toInternal(slot);
            return internal >= 0 ? items.get(internal) : ItemStack.EMPTY;
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (stack.isEmpty()) return ItemStack.EMPTY;
            int internal = toInternal(slot);
            if (internal != SLOT_BLOCK && internal != SLOT_TOOL) return stack;
            if (!isItemValid(slot, stack)) return stack;

            int limit = internal == SLOT_TOOL ? 1 : Math.min(64, stack.getMaxStackSize());
            ItemStack existing = items.get(internal);
            if (existing.isEmpty()) {
                int accept = Math.min(stack.getCount(), limit);
                if (!simulate) {
                    items.set(internal, stack.copyWithCount(accept));
                    setChanged();
                    tryAutoApply();
                }
                return accept >= stack.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - accept);
            }
            if (!ItemStack.isSameItemSameComponents(existing, stack)) return stack;
            int space = limit - existing.getCount();
            if (space <= 0) return stack;
            int accept = Math.min(space, stack.getCount());
            if (!simulate) {
                existing.grow(accept);
                setChanged();
                tryAutoApply();
            }
            return accept >= stack.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - accept);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (amount <= 0) return ItemStack.EMPTY;
            int internal = toInternal(slot);
            if (internal != SLOT_OUTPUT) return ItemStack.EMPTY;

            ItemStack existing = items.get(SLOT_OUTPUT);
            if (existing.isEmpty()) return ItemStack.EMPTY;
            int take = Math.min(amount, existing.getCount());
            ItemStack extracted = existing.copyWithCount(take);
            if (!simulate) {
                existing.shrink(take);
                if (existing.isEmpty()) {
                    items.set(SLOT_OUTPUT, ItemStack.EMPTY);
                }
                setChanged();
                tryAutoApply();
            }
            return extracted;
        }

        @Override
        public int getSlotLimit(int slot) {
            return toInternal(slot) == SLOT_TOOL ? 1 : 64;
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            int internal = toInternal(slot);
            if (internal == SLOT_BLOCK) return isArchBlockStack(stack);
            if (internal == SLOT_TOOL) return isSupportedTool(stack);
            return false;
        }
    }
}
