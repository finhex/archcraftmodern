package com.archcraftmodern.menu;

import com.archcraftmodern.block.ArchBlock;
import com.archcraftmodern.block.SawbenchBlock;
import com.archcraftmodern.block.SawbenchBlockEntity;
import com.archcraftmodern.block.ToolWorkbenchBlock;
import com.archcraftmodern.datagen.ArchBlockTagsProvider;
import com.archcraftmodern.recipe.SawbenchRecipe;
import com.archcraftmodern.registry.ArchShapeRegistry;
import com.archcraftmodern.registry.ShapeDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Persistent stonecutter-style crafting menu for the Architect's Sawbench.
 * - Directly backed by SawbenchBlockEntity so all items & selected shape stay saved on close
 *   and work seamlessly with Hoppers, Mekanism, and Pipe mods (Left/Top = Blocks, Right = Glow, Back/Bottom = Output).
 * - Driven by data-packable JSON recipes (data/archcraftmodern/recipe/sawbench/<shape_id>.json).
 */
public class SawbenchMenu extends AbstractContainerMenu {
    public static final int CRAFT_ONE_BUTTON = 0;
    public static final int CRAFT_STACK_BUTTON = 1;
    public static final int TOGGLE_AUTO_CRAFT_BUTTON = 2;

    private record OpenData(BlockPos pos, String shapeId, boolean autoCraft) {
        static OpenData read(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            String shape = buf.isReadable() ? buf.readUtf(128) : "roof_tile";
            boolean auto = buf.isReadable() && buf.readBoolean();
            return new OpenData(pos, shape, auto);
        }
    }

    private final Level level;
    private final ContainerLevelAccess access;
    @Nullable
    private final SawbenchBlockEntity blockEntity;
    private final Container storage;
    private final ResultContainer resultContainer = new ResultContainer();
    private String selectedShapeId = "roof_tile";
    private boolean fallbackAutoCraft = false;

    public SawbenchMenu(int containerId, Inventory playerInv, FriendlyByteBuf extraData) {
        this(containerId, playerInv, OpenData.read(extraData));
    }

    private SawbenchMenu(int containerId, Inventory playerInv, OpenData data) {
        this(
            containerId,
            playerInv,
            playerInv.player.level().getBlockEntity(data.pos()) instanceof SawbenchBlockEntity be ? be : null,
            data.shapeId(),
            data.autoCraft()
        );
    }

    public SawbenchMenu(int containerId, Inventory playerInv, @Nullable SawbenchBlockEntity be, String initialShapeId, boolean initialAutoCraft) {
        super(ArchShapeRegistry.SAWBENCH_MENU.get(), containerId);
        this.level = playerInv.player.level();
        this.blockEntity = be;
        this.access = (be != null && be.getLevel() != null)
            ? ContainerLevelAccess.create(be.getLevel(), be.getBlockPos())
            : ContainerLevelAccess.NULL;
        this.storage = be != null ? be : new SimpleContainer(3);
        this.fallbackAutoCraft = be != null ? be.isAutoCraft() : initialAutoCraft;
        if (be != null && this.level.isClientSide) {
            be.setAutoCraftFromClientSync(initialAutoCraft);
        }

        if (initialShapeId != null && ArchShapeRegistry.get(initialShapeId) != null) {
            this.selectedShapeId = initialShapeId;
        } else if (be != null && ArchShapeRegistry.get(be.getSelectedShapeId()) != null) {
            this.selectedShapeId = be.getSelectedShapeId();
        }

        // Slot 0: Primary building material input (Pipes / Hoppers: Left or Top)
        this.addSlot(new Slot(storage, SawbenchBlockEntity.SLOT_MATERIAL, 19, 38) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return isValidMaterial(stack);
            }

            @Override
            public void setChanged() {
                super.setChanged();
                SawbenchMenu.this.refreshResult();
            }
        });

        // Slot 1: Glow reagent additive (Pipes / Hoppers: Right)
        this.addSlot(new Slot(storage, SawbenchBlockEntity.SLOT_GLOW, 19, 66) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return isValidGlowForLevel(stack);
            }

            @Override
            public void setChanged() {
                super.setChanged();
                SawbenchMenu.this.refreshResult();
            }
        });

        // Slot 2: Persistent Output Slot (Pipes / Hoppers / Mekanism: Back or Bottom)
        // Directly holds real crafted stacks (up to 64) produced by the Craft button or Auto-Craft!
        this.addSlot(new Slot(storage, SawbenchBlockEntity.SLOT_OUTPUT, 195, 51) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }

            @Override
            public void setChanged() {
                super.setChanged();
                if (!SawbenchMenu.this.level.isClientSide && SawbenchMenu.this.blockEntity != null) {
                    SawbenchMenu.this.blockEntity.tryAutoCraft();
                }
                SawbenchMenu.this.refreshResult();
            }
        });

        // Player inventory (3x9), centered in 236px panel (slots 3..29)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInv, col + row * 9 + 9, 37 + col * 18, 123 + row * 18));
            }
        }
        // Hotbar (1x9) (slots 30..38)
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInv, col, 37 + col * 18, 181));
        }

        // Sync live Auto-Craft toggle state between server & client GUI
        this.addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return SawbenchMenu.this.blockEntity != null
                    ? (SawbenchMenu.this.blockEntity.isAutoCraft() ? 1 : 0)
                    : (SawbenchMenu.this.fallbackAutoCraft ? 1 : 0);
            }

            @Override
            public void set(int value) {
                boolean enabled = value != 0;
                SawbenchMenu.this.fallbackAutoCraft = enabled;
                if (SawbenchMenu.this.blockEntity != null) {
                    SawbenchMenu.this.blockEntity.setAutoCraftFromClientSync(enabled);
                }
            }
        });

        refreshResult();
    }

    public static boolean isValidMaterial(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem blockItem)) return false;
        Block block = blockItem.getBlock();
        if (block instanceof ArchBlock || block instanceof SawbenchBlock || block instanceof ToolWorkbenchBlock) return false;
        BlockState state = block.defaultBlockState();
        if (state.isAir() || state.hasBlockEntity()) return false;
        if (state.is(ArchBlockTagsProvider.VALID_MATERIALS)) return true;
        // Accept any vanilla or modded full-cube building block (including modded glass, bricks, wood, metals, leaves)
        return Block.isShapeFullBlock(state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
    }

    public static boolean isValidGlowMaterial(ItemStack stack) {
        return SawbenchRecipe.isDefaultGlowReagent(stack);
    }

    public boolean isValidGlowForLevel(ItemStack stack) {
        return SawbenchRecipe.isDefaultGlowReagent(stack);
    }

    public static int getGlowCost(ShapeDefinition def) {
        return SawbenchRecipe.defaultGlowCost(def);
    }

    public SawbenchRecipe getRecipeForShape(String shapeId) {
        return SawbenchRecipe.findForShape(this.level, shapeId);
    }

    public SawbenchRecipe getActiveRecipe() {
        return SawbenchRecipe.findForShape(this.level, this.selectedShapeId);
    }

    public void selectShape(String shapeId) {
        if (ArchShapeRegistry.get(shapeId) != null) {
            this.selectedShapeId = shapeId;
            if (this.blockEntity != null) {
                this.blockEntity.setSelectedShapeId(shapeId);
            }
            refreshResult();
            broadcastChanges();
        }
    }

    public String getSelectedShapeId() {
        return selectedShapeId;
    }

    public ItemStack getPrimaryInput() {
        return storage.getItem(SawbenchBlockEntity.SLOT_MATERIAL);
    }

    public ItemStack getGlowInput() {
        return storage.getItem(SawbenchBlockEntity.SLOT_GLOW);
    }

    public boolean isSelectedShapeGlow() {
        return getRequiredGlowCount() > 0;
    }

    public int getRequiredGlowCount() {
        return getActiveRecipe().glowCount();
    }

    public int getAvailableGlowCount() {
        SawbenchRecipe recipe = getActiveRecipe();
        ItemStack glow = storage.getItem(SawbenchBlockEntity.SLOT_GLOW);
        if (glow.isEmpty()) return 0;
        if (recipe.requiresGlow()) {
            return recipe.matchesGlow(glow) ? glow.getCount() : 0;
        }
        return isValidGlowForLevel(glow) ? glow.getCount() : 0;
    }

    public boolean isMissingGlowInput() {
        int req = getRequiredGlowCount();
        return req > 0 && getAvailableGlowCount() < req;
    }

    public ItemStack getOutputStack() {
        return storage.getItem(SawbenchBlockEntity.SLOT_OUTPUT);
    }

    public ItemStack getOutputPreview() {
        return buildLivePreview(getActiveRecipe());
    }

    public boolean canCraftIntoOutput() {
        if (this.blockEntity != null) {
            return this.blockEntity.canCraftIntoOutput();
        }
        ItemStack preview = buildLivePreview(getActiveRecipe());
        if (preview.isEmpty()) return false;
        ItemStack existing = storage.getItem(SawbenchBlockEntity.SLOT_OUTPUT);
        if (existing.isEmpty()) return true;
        return ItemStack.isSameItemSameComponents(existing, preview)
            && existing.getCount() + preview.getCount() <= existing.getMaxStackSize();
    }

    public boolean hasOutput() {
        return canCraftIntoOutput();
    }

    public int getSelectedYield() {
        return getActiveRecipe().outputCount();
    }

    public boolean isAutoCraftEnabled() {
        return this.blockEntity != null ? this.blockEntity.isAutoCraft() : this.fallbackAutoCraft;
    }

    private int craftIntoOutputFallback(int maxBatches) {
        int totalProduced = 0;
        for (int i = 0; i < maxBatches; i++) {
            SawbenchRecipe recipe = getActiveRecipe();
            ItemStack preview = buildLivePreview(recipe);
            if (preview.isEmpty()) break;
            ItemStack existing = storage.getItem(SawbenchBlockEntity.SLOT_OUTPUT);
            if (!existing.isEmpty()) {
                if (!ItemStack.isSameItemSameComponents(existing, preview)
                    || existing.getCount() + preview.getCount() > existing.getMaxStackSize()) {
                    break;
                }
            }
            int reqGlow = recipe.glowCount();
            storage.removeItem(SawbenchBlockEntity.SLOT_MATERIAL, 1);
            if (reqGlow > 0) {
                storage.removeItem(SawbenchBlockEntity.SLOT_GLOW, reqGlow);
            }
            if (existing.isEmpty()) {
                storage.setItem(SawbenchBlockEntity.SLOT_OUTPUT, preview.copy());
            } else {
                existing.grow(preview.getCount());
                storage.setItem(SawbenchBlockEntity.SLOT_OUTPUT, existing);
            }
            totalProduced += preview.getCount();
        }
        return totalProduced;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id == TOGGLE_AUTO_CRAFT_BUTTON) {
            boolean next = !isAutoCraftEnabled();
            this.fallbackAutoCraft = next;
            if (this.blockEntity != null) {
                this.blockEntity.setAutoCraft(next);
            }
            refreshResult();
            broadcastChanges();
            return true;
        }
        if (id != CRAFT_ONE_BUTTON && id != CRAFT_STACK_BUTTON) {
            return false;
        }
        int maxBatches = id == CRAFT_STACK_BUTTON ? 64 : 1;
        int produced = this.blockEntity != null
            ? this.blockEntity.craftIntoOutput(maxBatches)
            : craftIntoOutputFallback(maxBatches);
        if (produced > 0) {
            refreshResult();
            broadcastChanges();
            return true;
        }
        return false;
    }

    @Override
    public void slotsChanged(Container container) {
        refreshResult();
    }

    @Override
    public void broadcastChanges() {
        refreshResult();
        super.broadcastChanges();
    }

    private ItemStack buildLivePreview(SawbenchRecipe recipe) {
        ItemStack input = storage.getItem(SawbenchBlockEntity.SLOT_MATERIAL);
        if (input.isEmpty() || !isValidMaterial(input)) {
            return ItemStack.EMPTY;
        }
        if (recipe.requiresGlow()) {
            ItemStack glow = storage.getItem(SawbenchBlockEntity.SLOT_GLOW);
            if (!recipe.matchesGlow(glow) || glow.getCount() < recipe.glowCount()) {
                return ItemStack.EMPTY;
            }
        }
        return recipe.createResult(input);
    }

    private void refreshResult() {
        ItemStack preview = buildLivePreview(getActiveRecipe());
        if (!ItemStack.matches(resultContainer.getItem(0), preview)) {
            resultContainer.setItem(0, preview);
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack copy = ItemStack.EMPTY;
        Slot slot = this.slots.get(index);
        if (slot.hasItem()) {
            ItemStack current = slot.getItem();
            copy = current.copy();
            if (index == 2) {
                // Shift-click output slot: move real crafted output stack into player inventory
                if (!this.moveItemStackTo(current, 3, 39, true)) return ItemStack.EMPTY;
                slot.onQuickCraft(current, copy);
            } else if (index >= 3) {
                boolean moved = false;
                boolean glowAllowed = isValidGlowForLevel(current);
                if (glowAllowed && (isSelectedShapeGlow() || !isValidMaterial(current) || !storage.getItem(SawbenchBlockEntity.SLOT_MATERIAL).isEmpty())) {
                    moved = this.moveItemStackTo(current, 1, 2, false);
                }
                if (!moved && isValidMaterial(current)) {
                    moved = this.moveItemStackTo(current, 0, 1, false);
                }
                if (!moved && glowAllowed) {
                    moved = this.moveItemStackTo(current, 1, 2, false);
                }
                if (!moved) {
                    if (index < 30) {
                        if (!this.moveItemStackTo(current, 30, 39, false)) return ItemStack.EMPTY;
                    } else {
                        if (!this.moveItemStackTo(current, 3, 30, false)) return ItemStack.EMPTY;
                    }
                }
            } else if (!this.moveItemStackTo(current, 3, 39, false)) {
                return ItemStack.EMPTY;
            }
            if (current.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
            else slot.setChanged();
            refreshResult();
        }
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        if (this.blockEntity != null) {
            return this.blockEntity.stillValid(player);
        }
        return stillValid(access, player, ArchShapeRegistry.ARCHITECTS_SAWBENCH.get());
    }

    @Override
    public void removed(Player player) {
        // Items and selected shape intentionally persist inside the SawbenchBlockEntity!
        super.removed(player);
    }
}
