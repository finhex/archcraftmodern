package com.archcraftmodern.client.screen;

import com.archcraftmodern.menu.SawbenchMenu;
import com.archcraftmodern.network.SelectShapePayload;
import com.archcraftmodern.registry.ArchDataComponents;
import com.archcraftmodern.registry.ArchShapeRegistry;
import com.archcraftmodern.registry.ShapeCategory;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Modern Dark-Mode Workstation GUI for the Architect's Sawbench:
 * - 5x4 scrollable shape selector grid (20 visible shapes) with interactive draggable scrollbar
 * - Clean 2-row dark-mode category pills (zero clipped text) + live search bar
 * - Live 3D isometric previews textured with ANY vanilla or modded block placed in Input
 * - Dedicated dark-mode slot frames for Input, Output, Inventory, Hotbar + working CRAFT button
 */
public class SawbenchScreen extends AbstractContainerScreen<SawbenchMenu> {
    private static final int GRID_COLS = 5;
    private static final int GRID_ROWS = 4;
    private static final int CELL_SIZE = 18;
    private static final int GRID_X_REL = 54;
    private static final int GRID_Y_REL = 54;
    private static final int SCROLL_X_REL = 148;
    private static final int SCROLL_Y_REL = 54;
    private static final int SCROLL_W = 8;
    private static final int SCROLL_H = 72;
    private static final int CRAFT_X_REL = 181;
    private static final int CRAFT_Y_REL = 99;
    private static final int CRAFT_W = 44;
    private static final int CRAFT_H = 15;

    private record CategoryTab(@Nullable ShapeCategory category, String shortLabel, String fullLabel, int relX, int relY, int width) {}

    private final List<CategoryTab> tabs = new ArrayList<>();
    @Nullable
    private ShapeCategory activeCategory = null; // null = All 129 shapes
    private String searchQuery = "";
    private EditBox searchBox;
    private int scrollOffset = 0;
    private boolean draggingScrollbar = false;

    public SawbenchScreen(SawbenchMenu menu, Inventory playerInv, Component title) {
        super(menu, playerInv, title);
        this.imageWidth = 236;
        this.imageHeight = 222;
    }

    @Override
    protected void init() {
        super.init();
        buildCategoryTabs();

        this.searchBox = new EditBox(this.font, leftPos + 142, topPos + 4, 86, 12, Component.literal("Search"));
        this.searchBox.setMaxLength(32);
        this.searchBox.setBordered(false);
        this.searchBox.setTextColor(0xFFE2E8F0);
        this.searchBox.setHint(Component.literal("Search...").withStyle(ChatFormatting.DARK_GRAY));
        this.searchBox.setValue(searchQuery);
        this.searchBox.setResponder(text -> {
            this.searchQuery = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
            this.scrollOffset = 0;
        });
        addRenderableWidget(this.searchBox);
    }

    private void buildCategoryTabs() {
        tabs.clear();
        Object[][] row1 = {
            {null, "All", "All Shapes"},
            {ShapeCategory.CORE_SHAPES, "Core", "Modern Core"},
            {ShapeCategory.ROOFING, "Roof", "Roofing"},
            {ShapeCategory.ROUNDED, "Round", "Rounded"},
            {ShapeCategory.CLASSICAL, "Classic", "Classical"},
            {ShapeCategory.SMOOTH_ARCHES, "Arch", "Arches"}
        };
        Object[][] row2 = {
            {ShapeCategory.RAILINGS, "Rail", "Railings"},
            {ShapeCategory.OTHER, "Slope", "Slopes & Stairs"},
            {ShapeCategory.GLOW, "Glow", "Glow (Emissive)"},
            {ShapeCategory.DETAIL, "Detail", "Detail Microblocks"},
            {ShapeCategory.MODERN_TRIM, "Trim", "Modern Trim"}
        };

        layoutTabRow(row1, 20);
        layoutTabRow(row2, 34);
    }

    private void layoutTabRow(Object[][] defs, int relY) {
        int cursorX = 8;
        for (Object[] def : defs) {
            ShapeCategory cat = (ShapeCategory) def[0];
            String shortLabel = (String) def[1];
            String fullLabel = (String) def[2];
            int w = this.font.width(shortLabel) + 8;
            tabs.add(new CategoryTab(cat, shortLabel, fullLabel, cursorX, relY, w));
            cursorX += w + 3;
        }
    }

    private List<ArchShapeRegistry.RegisteredShape> getFilteredShapes() {
        List<ArchShapeRegistry.RegisteredShape> base = activeCategory == null
            ? ArchShapeRegistry.all()
            : ArchShapeRegistry.byCategory(activeCategory);
        if (searchQuery.isEmpty()) {
            return base;
        }
        List<ArchShapeRegistry.RegisteredShape> out = new ArrayList<>();
        for (var entry : base) {
            String name = entry.definition().displayName().toLowerCase(Locale.ROOT);
            String id = entry.definition().id().toLowerCase(Locale.ROOT);
            if (name.contains(searchQuery) || id.contains(searchQuery)) {
                out.add(entry);
            }
        }
        return out;
    }

    private int getMaxScrollOffset(int totalShapes) {
        int totalRows = (int) Math.ceil(totalShapes / (double) GRID_COLS);
        return Math.max(0, totalRows - GRID_ROWS);
    }

    private void drawRecessedSlot(GuiGraphics gfx, int x, int y) {
        gfx.fill(x, y, x + 18, y + 18, 0xFF10141C);
        // Dark top/left inset shadow
        gfx.fill(x, y, x + 18, y + 1, 0xFF090C11);
        gfx.fill(x, y, x + 1, y + 18, 0xFF090C11);
        // Subtle bottom/right bevel highlight
        gfx.fill(x + 1, y + 17, x + 18, y + 18, 0xFF2C3546);
        gfx.fill(x + 17, y + 1, x + 18, y + 18, 0xFF2C3546);
    }

    private void drawArrow(GuiGraphics gfx, int x, int y, boolean active) {
        int color = active ? 0xFF60A5FA : 0xFF475569;
        gfx.fill(x, y + 3, x + 7, y + 5, color);
        gfx.fill(x + 6, y + 1, x + 8, y + 7, color);
        gfx.fill(x + 8, y + 2, x + 9, y + 6, color);
        gfx.fill(x + 9, y + 3, x + 10, y + 5, color);
    }

    @Override
    protected void renderBg(GuiGraphics gfx, float partialTick, int mouseX, int mouseY) {
        // Outer dark-mode slate chassis with crisp beveled border
        gfx.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFF1A1F29);
        gfx.fill(leftPos + 1, topPos + 1, leftPos + imageWidth - 1, topPos + 18, 0xFF141821);
        gfx.renderOutline(leftPos, topPos, imageWidth, imageHeight, 0xFF333D4E);
        gfx.renderOutline(leftPos + 1, topPos + 1, imageWidth - 2, imageHeight - 2, 0xFF0B0E14);

        // Header divider & search input frame
        gfx.fill(leftPos + 2, topPos + 18, leftPos + imageWidth - 2, topPos + 19, 0xFF273040);
        gfx.fill(leftPos + 139, topPos + 3, leftPos + 230, topPos + 16, 0xFF0E1219);
        gfx.renderOutline(leftPos + 139, topPos + 3, 91, 13, searchBox != null && searchBox.isFocused() ? 0xFF3B82F6 : 0xFF2A3446);

        // Category filter pills (2 neat rows inside panel)
        for (CategoryTab tab : tabs) {
            int tx = leftPos + tab.relX();
            int ty = topPos + tab.relY();
            boolean active = tab.category() == activeCategory;
            boolean hovered = mouseX >= tx && mouseX < tx + tab.width() && mouseY >= ty && mouseY < ty + 12;
            int bg = active ? 0xFF2563EB : (hovered ? 0xFF283244 : 0xFF131822);
            int border = active ? 0xFF60A5FA : (hovered ? 0xFF475569 : 0xFF283142);
            int textColor = active ? 0xFFFFFFFF : (hovered ? 0xFFE2E8F0 : 0xFF94A3B8);

            gfx.fill(tx, ty, tx + tab.width(), ty + 12, bg);
            gfx.renderOutline(tx, ty, tab.width(), 12, border);
            gfx.drawString(this.font, tab.shortLabel(), tx + 4, ty + 2, textColor, false);
        }

        // Single centered Input Slot (accented frame matching Output)
        int inFrameX = leftPos + 14;
        int inFrameY = topPos + 66;
        boolean hasInput = !menu.getPrimaryInput().isEmpty();
        gfx.fill(inFrameX, inFrameY, inFrameX + 26, inFrameY + 26, 0xFF131822);
        gfx.renderOutline(inFrameX, inFrameY, 26, 26, hasInput ? 0xFF3B82F6 : 0xFF2D3748);
        drawRecessedSlot(gfx, leftPos + 18, topPos + 70);

        drawArrow(gfx, leftPos + 42, topPos + 76, hasInput);
        drawArrow(gfx, leftPos + 165, topPos + 76, menu.hasOutput());

        // Center 5x4 shape selector recessed well + scrollbar
        int wellX = leftPos + GRID_X_REL - 2;
        int wellY = topPos + GRID_Y_REL - 2;
        gfx.fill(wellX, wellY, wellX + 106, wellY + 76, 0xFF0F131B);
        gfx.renderOutline(wellX, wellY, 106, 76, 0xFF2B3548);

        List<ArchShapeRegistry.RegisteredShape> shapes = getFilteredShapes();
        int maxScroll = getMaxScrollOffset(shapes.size());
        if (scrollOffset > maxScroll) scrollOffset = maxScroll;

        ItemStack input = menu.getPrimaryInput();

        for (int i = 0; i < GRID_COLS * GRID_ROWS; i++) {
            int idx = i + scrollOffset * GRID_COLS;
            int sx = leftPos + GRID_X_REL + (i % GRID_COLS) * CELL_SIZE;
            int sy = topPos + GRID_Y_REL + (i / GRID_COLS) * CELL_SIZE;

            if (idx >= shapes.size()) {
                gfx.fill(sx, sy, sx + 17, sy + 17, 0xFF131822);
                continue;
            }
            var entry = shapes.get(idx);
            boolean selected = entry.definition().id().equals(menu.getSelectedShapeId());
            boolean hovered = mouseX >= sx && mouseX < sx + 17 && mouseY >= sy && mouseY < sy + 17;

            int cellBg = selected ? 0xFF1E3A5F : (hovered ? 0xFF242E40 : 0xFF171D28);
            int cellBorder = selected ? 0xFF3B82F6 : (hovered ? 0xFF64748B : 0xFF252E3E);
            gfx.fill(sx, sy, sx + 17, sy + 17, cellBg);
            gfx.renderOutline(sx, sy, 17, 17, cellBorder);

            ItemStack preview = new ItemStack(entry.item().get());
            if (input.getItem() instanceof BlockItem bi) {
                preview.set(ArchDataComponents.MIMIC_STATE.get(), bi.getBlock().defaultBlockState());
            }
            gfx.renderItem(preview, sx + 1, sy + 1);
        }

        // Scrollbar track & proportional draggable thumb
        int sbX = leftPos + SCROLL_X_REL;
        int sbY = topPos + SCROLL_Y_REL;
        gfx.fill(sbX, sbY, sbX + SCROLL_W, sbY + SCROLL_H, 0xFF0A0D13);
        gfx.renderOutline(sbX, sbY, SCROLL_W, SCROLL_H, 0xFF252E3E);

        int totalRows = Math.max(GRID_ROWS, (int) Math.ceil(shapes.size() / (double) GRID_COLS));
        int thumbH = maxScroll == 0 ? SCROLL_H - 2 : Math.max(12, (int) ((SCROLL_H - 2) * (GRID_ROWS / (double) totalRows)));
        int travel = (SCROLL_H - 2) - thumbH;
        int thumbY = sbY + 1 + (maxScroll == 0 ? 0 : (int) Math.round(travel * (scrollOffset / (double) maxScroll)));
        boolean sbHover = mouseX >= sbX && mouseX < sbX + SCROLL_W && mouseY >= sbY && mouseY < sbY + SCROLL_H;
        int thumbColor = maxScroll == 0 ? 0xFF273040 : (draggingScrollbar || sbHover ? 0xFF60A5FA : 0xFF475569);
        gfx.fill(sbX + 1, thumbY, sbX + SCROLL_W - 1, thumbY + thumbH, thumbColor);

        // Right Output Slot (accented frame)
        int outFrameX = leftPos + 190;
        int outFrameY = topPos + 66;
        gfx.fill(outFrameX, outFrameY, outFrameX + 26, outFrameY + 26, 0xFF131822);
        gfx.renderOutline(outFrameX, outFrameY, 26, 26, menu.hasOutput() ? 0xFF3B82F6 : 0xFF2D3748);
        drawRecessedSlot(gfx, leftPos + 194, topPos + 70);

        // Dark-mode CRAFT button below Output Slot
        int cx = leftPos + CRAFT_X_REL;
        int cy = topPos + CRAFT_Y_REL;
        boolean canCraft = menu.hasOutput();
        boolean craftHover = canCraft && mouseX >= cx && mouseX < cx + CRAFT_W && mouseY >= cy && mouseY < cy + CRAFT_H;
        int craftBg = !canCraft ? 0xFF141923 : (craftHover ? 0xFF2563EB : 0xFF1D4ED8);
        int craftBorder = !canCraft ? 0xFF262F3F : (craftHover ? 0xFF93C5FD : 0xFF3B82F6);
        int craftText = canCraft ? 0xFFFFFFFF : 0xFF475569;
        gfx.fill(cx, cy, cx + CRAFT_W, cy + CRAFT_H, craftBg);
        gfx.renderOutline(cx, cy, CRAFT_W, CRAFT_H, craftBorder);
        int textW = this.font.width("CRAFT");
        gfx.drawString(this.font, "CRAFT", cx + (CRAFT_W - textW) / 2, cy + 4, craftText, false);

        // Divider above Inventory
        gfx.fill(leftPos + 8, topPos + 129, leftPos + imageWidth - 8, topPos + 130, 0xFF263040);

        // Player Inventory (3x9) & Hotbar (1x9) recessed dark-mode slot frames
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                drawRecessedSlot(gfx, leftPos + 36 + col * 18, topPos + 139 + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            drawRecessedSlot(gfx, leftPos + 36 + col * 18, topPos + 197);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics gfx, int mouseX, int mouseY) {
        gfx.drawString(this.font, "ARCHITECT'S SAWBENCH", 8, 6, 0xFFE2E8F0, false);
        gfx.drawString(this.font, "INPUT", 13, 55, 0xFF94A3B8, false);
        gfx.drawString(this.font, "OUTPUT", 185, 55, 0xFF94A3B8, false);
        gfx.drawString(this.font, "INVENTORY", 36, 131, 0xFF94A3B8, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // 1. Category pill click
        for (CategoryTab tab : tabs) {
            int tx = leftPos + tab.relX();
            int ty = topPos + tab.relY();
            if (mouseX >= tx && mouseX < tx + tab.width() && mouseY >= ty && mouseY < ty + 12) {
                activeCategory = tab.category();
                scrollOffset = 0;
                if (searchBox != null) searchBox.setFocused(false);
                playClickSound();
                return true;
            }
        }

        // 2. Shape selector 5x4 grid click
        List<ArchShapeRegistry.RegisteredShape> shapes = getFilteredShapes();
        for (int i = 0; i < GRID_COLS * GRID_ROWS; i++) {
            int idx = i + scrollOffset * GRID_COLS;
            if (idx >= shapes.size()) break;
            int sx = leftPos + GRID_X_REL + (i % GRID_COLS) * CELL_SIZE;
            int sy = topPos + GRID_Y_REL + (i / GRID_COLS) * CELL_SIZE;
            if (mouseX >= sx && mouseX < sx + 17 && mouseY >= sy && mouseY < sy + 17) {
                String shapeId = shapes.get(idx).definition().id();
                menu.selectShape(shapeId);
                PacketDistributor.sendToServer(new SelectShapePayload(shapeId));
                if (searchBox != null) searchBox.setFocused(false);
                playClickSound();
                return true;
            }
        }

        // 3. Scrollbar click & drag start
        int sbX = leftPos + SCROLL_X_REL;
        int sbY = topPos + SCROLL_Y_REL;
        if (mouseX >= sbX && mouseX < sbX + SCROLL_W && mouseY >= sbY && mouseY < sbY + SCROLL_H) {
            draggingScrollbar = true;
            if (searchBox != null) searchBox.setFocused(false);
            updateScrollFromMouseY(mouseY, shapes.size());
            return true;
        }

        // 4. CRAFT button click
        int cx = leftPos + CRAFT_X_REL;
        int cy = topPos + CRAFT_Y_REL;
        if (menu.hasOutput() && mouseX >= cx && mouseX < cx + CRAFT_W && mouseY >= cy && mouseY < cy + CRAFT_H) {
            if (this.minecraft != null && this.minecraft.gameMode != null) {
                int btnId = hasShiftDown() ? SawbenchMenu.CRAFT_STACK_BUTTON : SawbenchMenu.CRAFT_ONE_BUTTON;
                this.minecraft.gameMode.handleInventoryButtonClick(menu.containerId, btnId);
                playClickSound();
            }
            return true;
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingScrollbar) {
            updateScrollFromMouseY(mouseY, getFilteredShapes().size());
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        draggingScrollbar = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void updateScrollFromMouseY(double mouseY, int totalShapes) {
        int maxScroll = getMaxScrollOffset(totalShapes);
        if (maxScroll <= 0) {
            scrollOffset = 0;
            return;
        }
        double rel = (mouseY - (topPos + SCROLL_Y_REL)) / (double) SCROLL_H;
        scrollOffset = Mth.clamp((int) Math.round(rel * maxScroll), 0, maxScroll);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int maxOffset = getMaxScrollOffset(getFilteredShapes().size());
        scrollOffset = Mth.clamp(scrollOffset - (int) Math.signum(scrollY), 0, maxOffset);
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (searchBox != null && searchBox.isFocused()) {
            if (keyCode == 256) { // ESC closes screen
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
            if (searchBox.keyPressed(keyCode, scanCode, modifiers) || searchBox.canConsumeInput()) {
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private static void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0F));
    }

    @Override
    public void render(GuiGraphics gfx, int mouseX, int mouseY, float partialTick) {
        super.render(gfx, mouseX, mouseY, partialTick);
        renderTooltip(gfx, mouseX, mouseY);

        // Hover tooltip for shape selector tiles
        List<ArchShapeRegistry.RegisteredShape> shapes = getFilteredShapes();
        for (int i = 0; i < GRID_COLS * GRID_ROWS; i++) {
            int idx = i + scrollOffset * GRID_COLS;
            if (idx >= shapes.size()) break;
            int sx = leftPos + GRID_X_REL + (i % GRID_COLS) * CELL_SIZE;
            int sy = topPos + GRID_Y_REL + (i / GRID_COLS) * CELL_SIZE;
            if (mouseX >= sx && mouseX < sx + 17 && mouseY >= sy && mouseY < sy + 17) {
                var def = shapes.get(idx).definition();
                int yield = def.outputCount();
                List<Component> tip = List.of(
                    Component.literal(def.displayName()).withStyle(ChatFormatting.WHITE),
                    Component.literal(def.category().displayName()).withStyle(ChatFormatting.AQUA),
                    Component.literal("Yield: " + yield + "x per block")
                        .withStyle(yield > 1 ? ChatFormatting.GOLD : ChatFormatting.GRAY),
                    Component.literal("Click to select shape").withStyle(ChatFormatting.DARK_GRAY)
                );
                gfx.renderComponentTooltip(this.font, tip, mouseX, mouseY);
                return;
            }
        }

        // Hover tooltip for category pills
        for (CategoryTab tab : tabs) {
            int tx = leftPos + tab.relX();
            int ty = topPos + tab.relY();
            if (mouseX >= tx && mouseX < tx + tab.width() && mouseY >= ty && mouseY < ty + 12) {
                int count = tab.category() == null
                    ? ArchShapeRegistry.all().size()
                    : ArchShapeRegistry.byCategory(tab.category()).size();
                gfx.renderTooltip(this.font, Component.literal(tab.fullLabel() + " (" + count + ")"), mouseX, mouseY);
                return;
            }
        }

        // Hover tooltip for CRAFT button
        int cx = leftPos + CRAFT_X_REL;
        int cy = topPos + CRAFT_Y_REL;
        if (mouseX >= cx && mouseX < cx + CRAFT_W && mouseY >= cy && mouseY < cy + CRAFT_H) {
            int yield = menu.getSelectedYield();
            List<Component> tip = List.of(
                Component.literal("Click: Craft " + yield + "x").withStyle(ChatFormatting.WHITE),
                Component.literal("Shift-Click: Craft Stack").withStyle(ChatFormatting.GRAY)
            );
            gfx.renderComponentTooltip(this.font, tip, mouseX, mouseY);
        }
    }
}
