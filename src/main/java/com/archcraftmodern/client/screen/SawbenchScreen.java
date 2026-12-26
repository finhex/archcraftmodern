package com.archcraftmodern.client.screen;

import com.archcraftmodern.menu.SawbenchMenu;
import com.archcraftmodern.network.SelectShapePayload;
import com.archcraftmodern.recipe.SawbenchRecipe;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Exact Vanilla Minecraft 1.21.1 Workstation GUI for the Architect's Sawbench:
 * - Authentic Mojang #C6C6C6 beveled container panel & #404040 unshadowed labels
 * - Attached Left Vertical Scrollable Shape Groups List (dynamically built from ShapeCategory.values(),
 *   with dedicated vertical Vanilla scrollbar, clear selected row highlight + gold accent bar, and shape counts)
 * - Vertically centered Vanilla search bar
 * - 2-slot crafting on the left: Material Slot + Glowstone Dust Slot
 * - 5x4 scrollable Stonecutter-style 16x18 shape selector grid with live 3D mimicked block previews
 * - Classic 26x26 Vanilla output slot + Vanilla Craft button
 */
public class SawbenchScreen extends AbstractContainerScreen<SawbenchMenu> {
    private static final ResourceLocation SLOT_SPRITE =
        ResourceLocation.withDefaultNamespace("container/slot");
    private static final ResourceLocation RECIPE_SPRITE =
        ResourceLocation.withDefaultNamespace("container/stonecutter/recipe");
    private static final ResourceLocation RECIPE_HIGHLIGHTED_SPRITE =
        ResourceLocation.withDefaultNamespace("container/stonecutter/recipe_highlighted");
    private static final ResourceLocation RECIPE_SELECTED_SPRITE =
        ResourceLocation.withDefaultNamespace("container/stonecutter/recipe_selected");
    private static final ResourceLocation SCROLLER_SPRITE =
        ResourceLocation.withDefaultNamespace("container/stonecutter/scroller");
    private static final ResourceLocation SCROLLER_DISABLED_SPRITE =
        ResourceLocation.withDefaultNamespace("container/stonecutter/scroller_disabled");
    private static final ResourceLocation BUTTON_SPRITE =
        ResourceLocation.withDefaultNamespace("widget/button");
    private static final ResourceLocation BUTTON_HIGHLIGHTED_SPRITE =
        ResourceLocation.withDefaultNamespace("widget/button_highlighted");
    private static final ResourceLocation BUTTON_DISABLED_SPRITE =
        ResourceLocation.withDefaultNamespace("widget/button_disabled");

    private static final int SEARCH_X_REL = 138;
    private static final int SEARCH_Y_REL = 5;
    private static final int SEARCH_W = 90;
    private static final int SEARCH_H = 14;

    // Left Vertical Scrollable Category Groups Sidebar Panel (leaves right side 100% clear for JEI)
    private static final int SIDEBAR_W = 104;
    private static final int SIDEBAR_H = 206;
    private static final int CAT_LIST_X_OFF = 6;
    private static final int CAT_LIST_Y_OFF = 19;
    private static final int CAT_ROW_W = 76;
    private static final int CAT_ROW_H = 18;
    private static final int CAT_VISIBLE_ROWS = 10;
    private static final int CAT_LIST_INNER_H = CAT_VISIBLE_ROWS * CAT_ROW_H;
    private static final int CAT_SCROLL_X_OFF = 86;
    private static final int CAT_SCROLL_W = 12;

    private static final int GRID_COLS = 5;
    private static final int GRID_ROWS = 4;
    private static final int CELL_W = 16;
    private static final int CELL_H = 18;
    private static final int GRID_X_REL = 58;
    private static final int GRID_Y_REL = 28;
    private static final int SCROLL_X_REL = 141;
    private static final int SCROLL_Y_REL = 28;
    private static final int SCROLL_W = 12;
    private static final int SCROLL_H = 72;
    private static final int SCROLLER_THUMB_H = 15;
    private static final int CRAFT_X_REL = 162;
    private static final int CRAFT_Y_REL = 79;
    private static final int CRAFT_W = 44;
    private static final int CRAFT_H = 20;
    private static final int AUTO_X_REL = 208;
    private static final int AUTO_Y_REL = 79;
    private static final int AUTO_W = 20;
    private static final int AUTO_H = 20;

    private record CategoryEntry(@Nullable ShapeCategory category, String label, String fullLabel, int count) {}

    private final List<CategoryEntry> categories = new ArrayList<>();
    private final ItemStack glowGhostIcon = new ItemStack(Items.GLOWSTONE_DUST);
    @Nullable
    private ShapeCategory activeCategory = null; // null = All shapes
    private String searchQuery = "";
    private EditBox searchBox;
    private int scrollOffset = 0;
    private int catScrollOffset = 0;
    private boolean draggingScrollbar = false;
    private boolean draggingCatScrollbar = false;

    public SawbenchScreen(SawbenchMenu menu, Inventory playerInv, Component title) {
        super(menu, playerInv, title);
        this.imageWidth = 236;
        this.imageHeight = 206;
        this.titleLabelX = 8;
        this.titleLabelY = 7;
        this.inventoryLabelX = 36;
        this.inventoryLabelY = 111;
    }

    private int getSidebarX() {
        return Math.max(4, leftPos - SIDEBAR_W + 3);
    }

    private int getSidebarY() {
        return topPos;
    }

    @Override
    protected void init() {
        super.init();
        buildCategoryEntries();

        // Borderless EditBox nested inside our 14px Vanilla text box at y+3 for pixel-perfect vertical centering
        this.searchBox = new EditBox(
            this.font,
            leftPos + SEARCH_X_REL + 4,
            topPos + SEARCH_Y_REL + 3,
            SEARCH_W - 8,
            9,
            Component.translatable("itemGroup.search")
        );
        this.searchBox.setMaxLength(32);
        this.searchBox.setBordered(false);
        this.searchBox.setTextColor(0xFFFFFFFF);
        this.searchBox.setHint(Component.literal("Search...").withStyle(ChatFormatting.GRAY));
        this.searchBox.setValue(searchQuery);
        this.searchBox.setResponder(text -> {
            this.searchQuery = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
            this.scrollOffset = 0;
        });
        addRenderableWidget(this.searchBox);
    }

    /**
     * Dynamically builds the vertical scrollable Shape Groups list from ShapeCategory.values() so adding
     * unlimited new shape groups automatically appears and scrolls cleanly in the left sidebar.
     */
    private void buildCategoryEntries() {
        categories.clear();
        categories.add(new CategoryEntry(null, "All", "All Shapes", ArchShapeRegistry.all().size()));

        for (ShapeCategory cat : ShapeCategory.values()) {
            int count = ArchShapeRegistry.byCategory(cat).size();
            if (count <= 0) continue;
            String fullLabel = cat.displayName();
            String label = compactCategoryLabel(cat, fullLabel);
            categories.add(new CategoryEntry(cat, label, fullLabel, count));
        }
        catScrollOffset = Mth.clamp(catScrollOffset, 0, getMaxCatScrollOffset());
    }

    private static String compactCategoryLabel(ShapeCategory cat, String fullLabel) {
        return switch (cat) {
            case CORE_SHAPES -> "Core";
            case ROOFING -> "Roofing";
            case ROUNDED -> "Rounded";
            case CLASSICAL -> "Classical";
            case SMOOTH_ARCHES -> "Arches";
            case RAILINGS -> "Railings";
            case OTHER -> "Other";
            case GLOW -> "Glow";
            case DETAIL -> "Detail";
            case MODERN_TRIM -> "Trim";
            case CUSTOM -> "Custom";
            default -> fullLabel;
        };
    }

    private int getMaxCatScrollOffset() {
        return Math.max(0, categories.size() - CAT_VISIBLE_ROWS);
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

    /**
     * Pixel-accurate Vanilla Minecraft container background (#C6C6C6 panel, 2px white highlight,
     * 2px #555555 shadow, 1px #000000 stepped rounded corners — identical to stonecutter.png & crafting_table.png).
     */
    public static void drawVanillaPanel(GuiGraphics gfx, int x, int y, int w, int h) {
        gfx.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0xFFC6C6C6);
        gfx.fill(x + 2, y + 1, x + w - 3, y + 3, 0xFFFFFFFF);
        gfx.fill(x + 1, y + 2, x + 3, y + h - 3, 0xFFFFFFFF);
        gfx.fill(x + 3, y + h - 3, x + w - 2, y + h - 1, 0xFF555555);
        gfx.fill(x + w - 3, y + 3, x + w - 1, y + h - 2, 0xFF555555);
        gfx.fill(x + w - 3, y + 2, x + w - 2, y + 3, 0xFFC6C6C6);
        gfx.fill(x + 2, y + h - 3, x + 3, y + h - 2, 0xFFC6C6C6);
        gfx.fill(x + 2, y, x + w - 2, y + 1, 0xFF000000);
        gfx.fill(x + 2, y + h - 1, x + w - 2, y + h, 0xFF000000);
        gfx.fill(x, y + 2, x + 1, y + h - 2, 0xFF000000);
        gfx.fill(x + w - 1, y + 2, x + w, y + h - 2, 0xFF000000);
        gfx.fill(x + 1, y + 1, x + 2, y + 2, 0xFF000000);
        gfx.fill(x + w - 2, y + 1, x + w - 1, y + 2, 0xFF000000);
        gfx.fill(x + 1, y + h - 2, x + 2, y + h - 1, 0xFF000000);
        gfx.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, 0xFF000000);
    }

    /** Exact Vanilla recessed well / slot frame (#373737 top/left, #FFFFFF bottom/right, #8B8B8B interior). */
    public static void drawVanillaRecessedBox(GuiGraphics gfx, int x, int y, int w, int h) {
        gfx.fill(x, y, x + w, y + h, 0xFF8B8B8B);
        gfx.fill(x, y, x + w - 1, y + 1, 0xFF373737);
        gfx.fill(x, y, x + 1, y + h - 1, 0xFF373737);
        gfx.fill(x + 1, y + h - 1, x + w, y + h, 0xFFFFFFFF);
        gfx.fill(x + w - 1, y + 1, x + w, y + h, 0xFFFFFFFF);
    }

    /** Classic Vanilla Minecraft crafting arrow (#8B8B8B body with subtle #373737 top-left & #FFFFFF bottom-right). */
    public static void drawVanillaArrow(GuiGraphics gfx, int x, int y, boolean small) {
        int body = 0xFF8B8B8B;
        int dark = 0xFF555555;
        int light = 0xFFFFFFFF;
        if (small) {
            gfx.fill(x, y + 3, x + 8, y + 6, body);
            gfx.fill(x + 7, y + 1, x + 9, y + 8, body);
            gfx.fill(x + 9, y + 2, x + 11, y + 7, body);
            gfx.fill(x + 11, y + 3, x + 12, y + 6, body);
            gfx.fill(x + 12, y + 4, x + 13, y + 5, body);
            gfx.fill(x, y + 3, x + 7, y + 4, dark);
            gfx.fill(x, y + 6, x + 7, y + 7, light);
        } else {
            gfx.fill(x, y + 5, x + 14, y + 10, body);
            gfx.fill(x + 13, y + 1, x + 15, y + 14, body);
            gfx.fill(x + 15, y + 2, x + 17, y + 13, body);
            gfx.fill(x + 17, y + 4, x + 19, y + 11, body);
            gfx.fill(x + 19, y + 5, x + 21, y + 10, body);
            gfx.fill(x + 21, y + 7, x + 22, y + 8, body);
            gfx.fill(x, y + 5, x + 13, y + 6, dark);
            gfx.fill(x, y + 10, x + 13, y + 11, light);
        }
    }

    /** Small crisp Vanilla '+' connector between Material Slot and Glow Reagent Slot. */
    public static void drawPlusSign(GuiGraphics gfx, int x, int y, int color) {
        gfx.fill(x + 2, y, x + 4, y + 6, color);
        gfx.fill(x, y + 2, x + 6, y + 4, color);
    }

    /**
     * Crisp 12x12 pixel-art Auto-Craft cycle-arrows icon centered inside the 20x20 toggle button.
     */
    private static void drawAutoCraftIcon(GuiGraphics gfx, int bx, int by, boolean active, boolean hovered) {
        int ox = bx + 4;
        int oy = by + 4;
        int shadow = active ? 0xFF0A3312 : 0xFF282828;
        int fg = active
            ? (hovered ? 0xFFCCFFCC : 0xFF55FF66)
            : (hovered ? 0xFFFFFFA0 : 0xFFE0E0E0);

        // Draw 1px offset shadow first, then foreground loop arrows
        for (int pass = 0; pass < 2; pass++) {
            int dx = pass == 0 ? 1 : 0;
            int dy = pass == 0 ? 1 : 0;
            int col = pass == 0 ? shadow : fg;

            // Top arc + right-pointing arrowhead
            gfx.fill(ox + 3 + dx, oy + 1 + dy, ox + 9 + dx, oy + 2 + dy, col);
            gfx.fill(ox + 2 + dx, oy + 2 + dy, ox + 4 + dx, oy + 3 + dy, col);
            gfx.fill(ox + 1 + dx, oy + 3 + dy, ox + 3 + dx, oy + 5 + dy, col);
            // Upper-right arrowhead
            gfx.fill(ox + 8 + dx, oy + 0 + dy, ox + 9 + dx, oy + 4 + dy, col);
            gfx.fill(ox + 9 + dx, oy + 1 + dy, ox + 10 + dx, oy + 4 + dy, col);
            gfx.fill(ox + 10 + dx, oy + 2 + dy, ox + 11 + dx, oy + 3 + dy, col);

            // Bottom arc + left-pointing arrowhead
            gfx.fill(ox + 3 + dx, oy + 10 + dy, ox + 9 + dx, oy + 11 + dy, col);
            gfx.fill(ox + 8 + dx, oy + 9 + dy, ox + 10 + dx, oy + 10 + dy, col);
            gfx.fill(ox + 9 + dx, oy + 7 + dy, ox + 11 + dx, oy + 9 + dy, col);
            // Lower-left arrowhead
            gfx.fill(ox + 3 + dx, oy + 8 + dy, ox + 4 + dx, oy + 12 + dy, col);
            gfx.fill(ox + 2 + dx, oy + 8 + dy, ox + 3 + dx, oy + 11 + dy, col);
            gfx.fill(ox + 1 + dx, oy + 9 + dy, ox + 2 + dx, oy + 10 + dy, col);

            // Center power/status core dot (solid when ON, hollow/subtle when OFF)
            if (active) {
                gfx.fill(ox + 5 + dx, oy + 5 + dy, ox + 7 + dx, oy + 7 + dy, col);
            }
        }
    }

    private void renderCategorySidebar(GuiGraphics gfx, int mouseX, int mouseY) {
        int sbX = getSidebarX();
        int sbY = getSidebarY();

        // 1. Attached Vanilla #C6C6C6 side panel chassis
        drawVanillaPanel(gfx, sbX, sbY, SIDEBAR_W, SIDEBAR_H);
        gfx.drawString(this.font, "Groups", sbX + 7, sbY + 7, 0xFF404040, false);

        // 2. Recessed Vanilla list well + dedicated vertical scrollbar track
        int listX = sbX + CAT_LIST_X_OFF;
        int listY = sbY + CAT_LIST_Y_OFF;
        drawVanillaRecessedBox(gfx, listX, listY, CAT_ROW_W + 2, CAT_LIST_INNER_H + 2);

        int trackX = sbX + CAT_SCROLL_X_OFF;
        int trackY = listY;
        drawVanillaRecessedBox(gfx, trackX, trackY, CAT_SCROLL_W + 2, CAT_LIST_INNER_H + 2);

        int maxCatScroll = getMaxCatScrollOffset();
        catScrollOffset = Mth.clamp(catScrollOffset, 0, maxCatScroll);

        // 3. Scrollable category rows with unmistakable selected highlight
        for (int r = 0; r < CAT_VISIBLE_ROWS; r++) {
            int idx = r + catScrollOffset;
            if (idx >= categories.size()) break;
            CategoryEntry entry = categories.get(idx);

            int rx = listX + 1;
            int ry = listY + 1 + r * CAT_ROW_H;
            boolean selected = entry.category() == activeCategory;
            boolean hovered = mouseX >= rx && mouseX < rx + CAT_ROW_W && mouseY >= ry && mouseY < ry + CAT_ROW_H;

            String countStr = Integer.toString(entry.count());
            int countW = this.font.width(countStr);
            int maxLabelW = CAT_ROW_W - countW - (selected ? 13 : 11);
            String label = this.font.width(entry.label()) > maxLabelW
                ? this.font.plainSubstrByWidth(entry.label(), Math.max(12, maxLabelW - 4)) + "."
                : entry.label();

            if (selected) {
                // Bright highlighted selected row with crisp Vanilla bevel + gold selection indicator bar
                gfx.fill(rx, ry, rx + CAT_ROW_W, ry + CAT_ROW_H, 0xFFFFF4C2);
                gfx.fill(rx, ry, rx + CAT_ROW_W, ry + 1, 0xFF2B220B);
                gfx.fill(rx, ry + CAT_ROW_H - 1, rx + CAT_ROW_W, ry + CAT_ROW_H, 0xFF2B220B);
                gfx.fill(rx, ry, rx + 1, ry + CAT_ROW_H, 0xFF2B220B);
                gfx.fill(rx + CAT_ROW_W - 1, ry, rx + CAT_ROW_W, ry + CAT_ROW_H, 0xFF2B220B);
                gfx.fill(rx + 1, ry + 1, rx + CAT_ROW_W - 1, ry + 2, 0xFFFFFFFF);
                gfx.fill(rx + 1, ry + CAT_ROW_H - 2, rx + CAT_ROW_W - 1, ry + CAT_ROW_H - 1, 0xFFD4A024);
                gfx.fill(rx + CAT_ROW_W - 2, ry + 1, rx + CAT_ROW_W - 1, ry + CAT_ROW_H - 1, 0xFFD4A024);
                // Bold 3px gold accent indicator on left edge of selected category
                gfx.fill(rx + 1, ry + 1, rx + 4, ry + CAT_ROW_H - 1, 0xFFFFAA00);
                gfx.drawString(this.font, label, rx + 6, ry + 5, 0xFF241C08, false);
                gfx.drawString(this.font, countStr, rx + CAT_ROW_W - 3 - countW, ry + 5, 0xFF6B5318, false);
            } else {
                gfx.blitSprite(hovered ? BUTTON_HIGHLIGHTED_SPRITE : BUTTON_SPRITE, rx, ry, CAT_ROW_W, CAT_ROW_H);
                int labelColor = hovered ? 0xFFFFFFA0 : 0xFFE0E0E0;
                int countColor = hovered ? 0xFFE8E090 : 0xFFB0B0B0;
                gfx.drawString(this.font, label, rx + 4, ry + 5, labelColor, true);
                gfx.drawString(this.font, countStr, rx + CAT_ROW_W - 3 - countW, ry + 5, countColor, true);
            }
        }

        // 4. Vertical Vanilla scroller thumb
        int travel = CAT_LIST_INNER_H - SCROLLER_THUMB_H;
        int thumbY = trackY + 1 + (maxCatScroll == 0 ? 0 : (int) Math.round(travel * (catScrollOffset / (double) maxCatScroll)));
        gfx.blitSprite(maxCatScroll > 0 ? SCROLLER_SPRITE : SCROLLER_DISABLED_SPRITE, trackX + 1, thumbY, CAT_SCROLL_W, SCROLLER_THUMB_H);
    }

    @Override
    protected void renderBg(GuiGraphics gfx, float partialTick, int mouseX, int mouseY) {
        // 0. Attached Left Vertical Scrollable Category Groups Sidebar
        renderCategorySidebar(gfx, mouseX, mouseY);

        // 1. Classic Vanilla #C6C6C6 beveled container chassis
        drawVanillaPanel(gfx, leftPos, topPos, imageWidth, imageHeight);

        // 1b. Crisp Vanilla Search Text Field Frame (with borderless EditBox dead-centered vertically inside)
        int sxBox = leftPos + SEARCH_X_REL;
        int syBox = topPos + SEARCH_Y_REL;
        int borderCol = (searchBox != null && searchBox.isFocused()) ? 0xFFFFFFFF : 0xFFA0A0A0;
        gfx.fill(sxBox, syBox, sxBox + SEARCH_W, syBox + SEARCH_H, borderCol);
        gfx.fill(sxBox + 1, syBox + 1, sxBox + SEARCH_W - 1, syBox + SEARCH_H - 1, 0xFF000000);

        // 2. Two Input Slots on the Left: Slot 0 (Material) + Slot 1 (Glow Reagent)
        SawbenchRecipe activeRecipe = menu.getActiveRecipe();
        int reqGlow = activeRecipe.glowCount();
        int haveGlow = menu.getAvailableGlowCount();
        boolean glowSelected = reqGlow > 0;
        boolean missingGlow = menu.isMissingGlowInput();

        // Side indicator label right above Building Block input slot (Left / Top)
        String matSide = "L / Top";
        gfx.drawString(this.font, matSide, leftPos + 27 - this.font.width(matSide) / 2, topPos + 27, 0xFF1B5599, false);

        gfx.blitSprite(SLOT_SPRITE, leftPos + 18, topPos + 37, 18, 18);
        drawPlusSign(gfx, leftPos + 24, topPos + 57, glowSelected ? 0xFFB87800 : 0xFF606060);
        gfx.blitSprite(SLOT_SPRITE, leftPos + 18, topPos + 65, 18, 18);

        // Subtle Glowstone Dust ghost icon inside Slot 1 when empty (+ required count badge for Glow shapes)
        if (menu.getGlowInput().isEmpty()) {
            gfx.renderFakeItem(glowGhostIcon, leftPos + 19, topPos + 66);
            gfx.pose().pushPose();
            gfx.pose().translate(0.0F, 0.0F, 200.0F);
            gfx.fill(leftPos + 19, topPos + 66, leftPos + 35, topPos + 82, 0x998B8B8B);
            if (reqGlow > 0) {
                String reqStr = Integer.toString(reqGlow);
                int rw = this.font.width(reqStr);
                gfx.drawString(this.font, reqStr, leftPos + 36 - rw, topPos + 74, 0xFFFFDD55, true);
            }
            gfx.pose().popPose();
        }
        // Highlight Slot 1 border in gold ONLY when a Glow shape is selected and Glow reagent count is below required
        if (missingGlow) {
            int gx = leftPos + 18;
            int gy = topPos + 65;
            gfx.fill(gx, gy, gx + 18, gy + 1, 0xFFFFAA00);
            gfx.fill(gx, gy + 17, gx + 18, gy + 18, 0xFFFFAA00);
            gfx.fill(gx, gy, gx + 1, gy + 18, 0xFFFFAA00);
            gfx.fill(gx + 17, gy, gx + 18, gy + 18, 0xFFFFAA00);
        }
        // Show required reagent counter (have/need) + Right side label neatly under Slot 1
        if (reqGlow > 0) {
            String counter = haveGlow + "/" + reqGlow;
            int cw = this.font.width(counter);
            int counterColor = missingGlow ? 0xFFAA1818 : 0xFF1A6E1A;
            gfx.drawString(this.font, counter, leftPos + 27 - cw / 2, topPos + 85, counterColor, false);
            String glowSide = "Right";
            gfx.drawString(this.font, glowSide, leftPos + 27 - this.font.width(glowSide) / 2, topPos + 95, 0xFF9E5A00, false);
        } else {
            String glowSide = "Right";
            gfx.drawString(this.font, glowSide, leftPos + 27 - this.font.width(glowSide) / 2, topPos + 86, 0xFF9E5A00, false);
        }

        // Vanilla crafting arrows
        drawVanillaArrow(gfx, leftPos + 40, topPos + 56, true);
        drawVanillaArrow(gfx, leftPos + 161, topPos + 51, false);

        // 3. Center 5x4 Vanilla Stonecutter Recipe Well + 12px Scrollbar Track
        drawVanillaRecessedBox(gfx, leftPos + GRID_X_REL - 1, topPos + GRID_Y_REL - 1, GRID_COLS * CELL_W + 2, GRID_ROWS * CELL_H + 2);
        drawVanillaRecessedBox(gfx, leftPos + SCROLL_X_REL - 1, topPos + SCROLL_Y_REL - 1, SCROLL_W + 2, SCROLL_H + 2);

        List<ArchShapeRegistry.RegisteredShape> shapes = getFilteredShapes();
        int maxScroll = getMaxScrollOffset(shapes.size());
        if (scrollOffset > maxScroll) scrollOffset = maxScroll;

        ItemStack input = menu.getPrimaryInput();

        for (int i = 0; i < GRID_COLS * GRID_ROWS; i++) {
            int idx = i + scrollOffset * GRID_COLS;
            if (idx >= shapes.size()) break;
            int sx = leftPos + GRID_X_REL + (i % GRID_COLS) * CELL_W;
            int sy = topPos + GRID_Y_REL + (i / GRID_COLS) * CELL_H;

            var entry = shapes.get(idx);
            boolean selected = entry.definition().id().equals(menu.getSelectedShapeId());
            boolean hovered = mouseX >= sx && mouseX < sx + CELL_W && mouseY >= sy && mouseY < sy + CELL_H;

            ResourceLocation tileSprite = selected
                ? RECIPE_SELECTED_SPRITE
                : (hovered ? RECIPE_HIGHLIGHTED_SPRITE : RECIPE_SPRITE);
            gfx.blitSprite(tileSprite, sx, sy, CELL_W, CELL_H);

            ItemStack preview = new ItemStack(entry.item().get());
            if (input.getItem() instanceof BlockItem bi) {
                preview.set(ArchDataComponents.MIMIC_STATE.get(), bi.getBlock().defaultBlockState());
            }
            gfx.renderItem(preview, sx, sy + 1);
        }

        // Exact Vanilla Stonecutter 12x15 Scroller Thumb
        int sbX = leftPos + SCROLL_X_REL;
        int sbY = topPos + SCROLL_Y_REL;
        int travel = SCROLL_H - SCROLLER_THUMB_H;
        int thumbY = sbY + (maxScroll == 0 ? 0 : (int) Math.round(travel * (scrollOffset / (double) maxScroll)));
        gfx.blitSprite(maxScroll > 0 ? SCROLLER_SPRITE : SCROLLER_DISABLED_SPRITE, sbX, thumbY, SCROLL_W, SCROLLER_THUMB_H);

        // 4. Classic Vanilla 26x26 Big Output Slot + Side Label (Back / Bottom)
        String outSide = "Back/Bot";
        gfx.drawString(this.font, outSide, leftPos + 203 - this.font.width(outSide) / 2, topPos + 35, 0xFF196E2E, false);
        drawVanillaRecessedBox(gfx, leftPos + 190, topPos + 46, 26, 26);

        // When Output Slot is empty but inputs are ready, show a subtle ghost preview + batch yield inside Slot 2
        if (menu.getOutputStack().isEmpty()) {
            ItemStack outPreview = menu.getOutputPreview();
            if (!outPreview.isEmpty()) {
                gfx.renderFakeItem(outPreview, leftPos + 195, topPos + 51);
                gfx.pose().pushPose();
                gfx.pose().translate(0.0F, 0.0F, 200.0F);
                gfx.fill(leftPos + 195, topPos + 51, leftPos + 211, topPos + 67, 0x888B8B8B);
                String yStr = "+" + outPreview.getCount();
                int yw = this.font.width(yStr);
                gfx.drawString(this.font, yStr, leftPos + 212 - yw, topPos + 59, 0xFFCCFFCC, true);
                gfx.pose().popPose();
            }
        }

        // 5. Standard Vanilla 9-sliced Craft Button + Auto-Craft Toggle Icon Button below Output Slot
        int cx = leftPos + CRAFT_X_REL;
        int cy = topPos + CRAFT_Y_REL;
        boolean canCraft = menu.hasOutput();
        boolean craftHover = canCraft && mouseX >= cx && mouseX < cx + CRAFT_W && mouseY >= cy && mouseY < cy + CRAFT_H;
        ResourceLocation btnSprite = !canCraft
            ? BUTTON_DISABLED_SPRITE
            : (craftHover ? BUTTON_HIGHLIGHTED_SPRITE : BUTTON_SPRITE);
        gfx.blitSprite(btnSprite, cx, cy, CRAFT_W, CRAFT_H);
        int btnTextColor = !canCraft ? 0xFFA0A0A0 : (craftHover ? 0xFFFFFFA0 : 0xFFFFFFFF);
        int textW = this.font.width("Craft");
        gfx.drawString(this.font, "Craft", cx + (CRAFT_W - textW) / 2, cy + 6, btnTextColor, true);

        // 5a. 20x20 Auto-Craft Toggle Button right next to Craft (pressed green = ON, unpressed = OFF)
        int ax = leftPos + AUTO_X_REL;
        int ay = topPos + AUTO_Y_REL;
        boolean autoOn = menu.isAutoCraftEnabled();
        boolean autoHover = mouseX >= ax && mouseX < ax + AUTO_W && mouseY >= ay && mouseY < ay + AUTO_H;
        if (autoOn) {
            // Pressed emerald-green toggle frame so ON state is unmistakable at a glance
            gfx.fill(ax, ay, ax + AUTO_W, ay + AUTO_H, 0xFF0E2A14);
            gfx.fill(ax + 1, ay + 1, ax + AUTO_W - 1, ay + AUTO_H - 1, autoHover ? 0xFF287D3A : 0xFF1F662E);
            // Pressed inner bevel (dark top/left, bright green bottom/right)
            gfx.fill(ax + 1, ay + 1, ax + AUTO_W - 1, ay + 2, 0xFF13421D);
            gfx.fill(ax + 1, ay + 1, ax + 2, ay + AUTO_H - 1, 0xFF13421D);
            gfx.fill(ax + 2, ay + AUTO_H - 2, ax + AUTO_W - 1, ay + AUTO_H - 1, 0xFF47C960);
            gfx.fill(ax + AUTO_W - 2, ay + 2, ax + AUTO_W - 1, ay + AUTO_H - 1, 0xFF47C960);
        } else {
            gfx.blitSprite(autoHover ? BUTTON_HIGHLIGHTED_SPRITE : BUTTON_SPRITE, ax, ay, AUTO_W, AUTO_H);
        }
        drawAutoCraftIcon(gfx, ax, ay, autoOn, autoHover);

        // 5b. Compact hoverable Pipe/Hopper Side Guide badge aligned right of "Inventory"
        int ioX = leftPos + 171;
        int ioY = topPos + 109;
        int ioW = 56;
        int ioH = 11;
        boolean ioHover = mouseX >= ioX && mouseX < ioX + ioW && mouseY >= ioY && mouseY < ioY + ioH;
        gfx.fill(ioX, ioY, ioX + ioW, ioY + ioH, ioHover ? 0xFF9C9C9C : 0xFFB0B0B0);
        gfx.fill(ioX, ioY, ioX + ioW, ioY + 1, 0xFF555555);
        gfx.fill(ioX, ioY, ioX + 1, ioY + ioH, 0xFF555555);
        gfx.fill(ioX + 1, ioY + ioH - 1, ioX + ioW, ioY + ioH, 0xFFFFFFFF);
        gfx.fill(ioX + ioW - 1, ioY + 1, ioX + ioW, ioY + ioH, 0xFFFFFFFF);
        String ioLabel = "I/O Sides";
        gfx.drawString(this.font, ioLabel, ioX + (ioW - this.font.width(ioLabel)) / 2, ioY + 2, ioHover ? 0xFF1A1A1A : 0xFF383838, false);

        // 6. Player Inventory (3x9) & Hotbar (1x9)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                gfx.blitSprite(SLOT_SPRITE, leftPos + 36 + col * 18, topPos + 122 + row * 18, 18, 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            gfx.blitSprite(SLOT_SPRITE, leftPos + 36 + col * 18, topPos + 180, 18, 18);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics gfx, int mouseX, int mouseY) {
        gfx.drawString(this.font, this.title, this.titleLabelX, this.titleLabelY, 0xFF404040, false);
        gfx.drawString(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, 0xFF404040, false);
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int guiLeft, int guiTop, int mouseButton) {
        int sbX = getSidebarX();
        int sbY = getSidebarY();
        if (mouseX >= sbX && mouseX < sbX + SIDEBAR_W && mouseY >= sbY && mouseY < sbY + SIDEBAR_H) {
            return false;
        }
        return super.hasClickedOutside(mouseX, mouseY, guiLeft, guiTop, mouseButton);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // 0. Click anywhere inside the outer 14px search box focuses EditBox cleanly
        int sxBox = leftPos + SEARCH_X_REL;
        int syBox = topPos + SEARCH_Y_REL;
        if (mouseX >= sxBox && mouseX < sxBox + SEARCH_W && mouseY >= syBox && mouseY < syBox + SEARCH_H) {
            if (searchBox != null) {
                searchBox.setFocused(true);
                this.setFocused(searchBox);
                searchBox.mouseClicked(mouseX, mouseY, button);
                return true;
            }
        }

        // 1. Left Category Groups Sidebar: row click & vertical scrollbar drag
        int sbX = getSidebarX();
        int sbY = getSidebarY();
        int listX = sbX + CAT_LIST_X_OFF + 1;
        int listY = sbY + CAT_LIST_Y_OFF + 1;
        if (mouseX >= listX && mouseX < listX + CAT_ROW_W && mouseY >= listY && mouseY < listY + CAT_LIST_INNER_H) {
            int row = (int) ((mouseY - listY) / CAT_ROW_H);
            int idx = row + catScrollOffset;
            if (idx >= 0 && idx < categories.size()) {
                activeCategory = categories.get(idx).category();
                scrollOffset = 0;
                if (searchBox != null) searchBox.setFocused(false);
                playClickSound();
                return true;
            }
        }
        int catTrackX = sbX + CAT_SCROLL_X_OFF;
        int catTrackY = sbY + CAT_LIST_Y_OFF;
        if (mouseX >= catTrackX && mouseX < catTrackX + CAT_SCROLL_W + 2 && mouseY >= catTrackY && mouseY < catTrackY + CAT_LIST_INNER_H + 2) {
            draggingCatScrollbar = true;
            if (searchBox != null) searchBox.setFocused(false);
            updateCatScrollFromMouseY(mouseY);
            return true;
        }

        // 2. Shape selector 5x4 grid click
        List<ArchShapeRegistry.RegisteredShape> shapes = getFilteredShapes();
        for (int i = 0; i < GRID_COLS * GRID_ROWS; i++) {
            int idx = i + scrollOffset * GRID_COLS;
            if (idx >= shapes.size()) break;
            int sx = leftPos + GRID_X_REL + (i % GRID_COLS) * CELL_W;
            int sy = topPos + GRID_Y_REL + (i / GRID_COLS) * CELL_H;
            if (mouseX >= sx && mouseX < sx + CELL_W && mouseY >= sy && mouseY < sy + CELL_H) {
                String shapeId = shapes.get(idx).definition().id();
                menu.selectShape(shapeId);
                PacketDistributor.sendToServer(new SelectShapePayload(shapeId));
                if (searchBox != null) searchBox.setFocused(false);
                playStonecutterSound();
                return true;
            }
        }

        // 3. Recipe grid scrollbar click & drag start
        int gridSbX = leftPos + SCROLL_X_REL;
        int gridSbY = topPos + SCROLL_Y_REL;
        if (mouseX >= gridSbX && mouseX < gridSbX + SCROLL_W && mouseY >= gridSbY && mouseY < gridSbY + SCROLL_H) {
            draggingScrollbar = true;
            if (searchBox != null) searchBox.setFocused(false);
            updateScrollFromMouseY(mouseY, shapes.size());
            return true;
        }

        // 4. Craft button click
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

        // 4b. Auto-Craft toggle button click
        int ax = leftPos + AUTO_X_REL;
        int ay = topPos + AUTO_Y_REL;
        if (mouseX >= ax && mouseX < ax + AUTO_W && mouseY >= ay && mouseY < ay + AUTO_H) {
            if (this.minecraft != null && this.minecraft.gameMode != null) {
                this.minecraft.gameMode.handleInventoryButtonClick(menu.containerId, SawbenchMenu.TOGGLE_AUTO_CRAFT_BUTTON);
                playClickSound();
            }
            return true;
        }

        if (searchBox != null) searchBox.setFocused(false);
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingCatScrollbar) {
            updateCatScrollFromMouseY(mouseY);
            return true;
        }
        if (draggingScrollbar) {
            updateScrollFromMouseY(mouseY, getFilteredShapes().size());
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        draggingScrollbar = false;
        draggingCatScrollbar = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void updateCatScrollFromMouseY(double mouseY) {
        int maxCat = getMaxCatScrollOffset();
        if (maxCat <= 0) {
            catScrollOffset = 0;
            return;
        }
        double travel = Math.max(1.0, CAT_LIST_INNER_H - SCROLLER_THUMB_H);
        double rel = (mouseY - (getSidebarY() + CAT_LIST_Y_OFF + 1) - SCROLLER_THUMB_H * 0.5) / travel;
        catScrollOffset = Mth.clamp((int) Math.round(rel * maxCat), 0, maxCat);
    }

    private void updateScrollFromMouseY(double mouseY, int totalShapes) {
        int maxScroll = getMaxScrollOffset(totalShapes);
        if (maxScroll <= 0) {
            scrollOffset = 0;
            return;
        }
        double travel = Math.max(1.0, SCROLL_H - SCROLLER_THUMB_H);
        double rel = (mouseY - (topPos + SCROLL_Y_REL) - SCROLLER_THUMB_H * 0.5) / travel;
        scrollOffset = Mth.clamp((int) Math.round(rel * maxScroll), 0, maxScroll);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        // Scroll the Left Category Groups List when hovering anywhere inside the sidebar
        int sbX = getSidebarX();
        int sbY = getSidebarY();
        if (mouseX >= sbX && mouseX < sbX + SIDEBAR_W && mouseY >= sbY && mouseY < sbY + SIDEBAR_H) {
            int maxCat = getMaxCatScrollOffset();
            catScrollOffset = Mth.clamp(catScrollOffset - (int) Math.signum(scrollY), 0, maxCat);
            return true;
        }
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

    private static void playStonecutterSound() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_STONECUTTER_SELECT_RECIPE, 1.0F));
    }

    @Override
    public void render(GuiGraphics gfx, int mouseX, int mouseY, float partialTick) {
        super.render(gfx, mouseX, mouseY, partialTick);
        renderTooltip(gfx, mouseX, mouseY);

        // Hover tooltip for Left Category Groups Sidebar rows
        int listX = getSidebarX() + CAT_LIST_X_OFF + 1;
        int listY = getSidebarY() + CAT_LIST_Y_OFF + 1;
        if (mouseX >= listX && mouseX < listX + CAT_ROW_W && mouseY >= listY && mouseY < listY + CAT_LIST_INNER_H) {
            int row = (int) ((mouseY - listY) / CAT_ROW_H);
            int idx = row + catScrollOffset;
            if (idx >= 0 && idx < categories.size()) {
                CategoryEntry entry = categories.get(idx);
                gfx.renderTooltip(this.font, Component.literal(entry.fullLabel() + " (" + entry.count() + ")"), mouseX, mouseY);
                return;
            }
        }

        // Hover tooltip for the "I/O Sides" badge (complete 6-side Hopper / Mekanism / Pipe guide)
        if (mouseX >= leftPos + 171 && mouseX < leftPos + 227 && mouseY >= topPos + 109 && mouseY < topPos + 120) {
            List<Component> tip = List.of(
                Component.literal("Automation Sides (relative to Front)").withStyle(ChatFormatting.WHITE),
                Component.literal("Left / Top: ").withStyle(ChatFormatting.AQUA)
                    .append(Component.literal("Building Blocks Input").withStyle(ChatFormatting.GRAY)),
                Component.literal("Right: ").withStyle(ChatFormatting.GOLD)
                    .append(Component.literal("Glowstone Dust Input").withStyle(ChatFormatting.GRAY)),
                Component.literal("Back / Bottom: ").withStyle(ChatFormatting.GREEN)
                    .append(Component.literal("Crafted Output Extract").withStyle(ChatFormatting.GRAY)),
                Component.literal("Front: ").withStyle(ChatFormatting.DARK_GRAY)
                    .append(Component.literal("Player Side (no pipe attach)").withStyle(ChatFormatting.DARK_GRAY)),
                Component.literal("Supports Vanilla Hoppers, Mekanism, Create, Pipez & AE2").withStyle(ChatFormatting.YELLOW)
            );
            gfx.renderComponentTooltip(this.font, tip, mouseX, mouseY);
            return;
        }

        // Hover tooltip for empty Building Block slot or its "L / Top" label
        if ((menu.getPrimaryInput().isEmpty() && mouseX >= leftPos + 18 && mouseX < leftPos + 36 && mouseY >= topPos + 37 && mouseY < topPos + 55)
            || (mouseX >= leftPos + 8 && mouseX < leftPos + 46 && mouseY >= topPos + 25 && mouseY < topPos + 36)) {
            List<Component> tip = List.of(
                Component.literal("Building Block Slot").withStyle(ChatFormatting.WHITE),
                Component.literal("Place any full building block to shape").withStyle(ChatFormatting.GRAY),
                Component.literal("Pipes / Hoppers / Mekanism: Left or Top").withStyle(ChatFormatting.AQUA)
            );
            gfx.renderComponentTooltip(this.font, tip, mouseX, mouseY);
            return;
        }

        // Hover tooltip for empty Glowstone Dust slot or its "Right" label
        if ((menu.getGlowInput().isEmpty() && mouseX >= leftPos + 18 && mouseX < leftPos + 36 && mouseY >= topPos + 65 && mouseY < topPos + 83)
            || (mouseX >= leftPos + 10 && mouseX < leftPos + 44 && mouseY >= topPos + 84 && mouseY < topPos + 105)) {
            int reqGlow = menu.getRequiredGlowCount();
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal("Glowstone Dust Slot").withStyle(ChatFormatting.GOLD));
            if (reqGlow > 0) {
                tip.add(Component.literal("Required for selected shape: " + reqGlow + "x").withStyle(ChatFormatting.YELLOW));
            } else {
                tip.add(Component.literal("Required ONLY for Glow shapes (1x-4x)").withStyle(ChatFormatting.GRAY));
            }
            tip.add(Component.literal("Accepts Glowstone Dust only").withStyle(ChatFormatting.DARK_GRAY));
            tip.add(Component.literal("Pipes / Hoppers / Mekanism: Right Side").withStyle(ChatFormatting.GOLD));
            gfx.renderComponentTooltip(this.font, tip, mouseX, mouseY);
            return;
        }

        // Hover tooltip for empty Output slot or its "Back/Bot" label
        if ((menu.getOutputStack().isEmpty() && mouseX >= leftPos + 190 && mouseX < leftPos + 216 && mouseY >= topPos + 46 && mouseY < topPos + 72)
            || (mouseX >= leftPos + 178 && mouseX < leftPos + 228 && mouseY >= topPos + 33 && mouseY < topPos + 45)) {
            List<Component> tip = List.of(
                Component.literal("Crafted Output Slot").withStyle(ChatFormatting.WHITE),
                Component.literal("Click Craft to produce into this slot").withStyle(ChatFormatting.GRAY),
                Component.literal("Pipes / Hoppers / Mekanism Extract: Back or Bottom").withStyle(ChatFormatting.GREEN)
            );
            gfx.renderComponentTooltip(this.font, tip, mouseX, mouseY);
            return;
        }

        // Hover tooltip for shape selector tiles (reflects live JSON recipe yield & glow cost!)
        List<ArchShapeRegistry.RegisteredShape> shapes = getFilteredShapes();
        for (int i = 0; i < GRID_COLS * GRID_ROWS; i++) {
            int idx = i + scrollOffset * GRID_COLS;
            if (idx >= shapes.size()) break;
            int sx = leftPos + GRID_X_REL + (i % GRID_COLS) * CELL_W;
            int sy = topPos + GRID_Y_REL + (i / GRID_COLS) * CELL_H;
            if (mouseX >= sx && mouseX < sx + CELL_W && mouseY >= sy && mouseY < sy + CELL_H) {
                var def = shapes.get(idx).definition();
                SawbenchRecipe recipe = menu.getRecipeForShape(def.id());
                int yield = recipe.outputCount();
                int glowCost = recipe.glowCount();
                List<Component> tip = new ArrayList<>();
                tip.add(Component.literal(def.displayName()).withStyle(ChatFormatting.WHITE));
                tip.add(Component.literal(def.category().displayName()).withStyle(ChatFormatting.GRAY));
                tip.add(Component.literal("Yield: " + yield + "x per block").withStyle(yield > 1 ? ChatFormatting.GOLD : ChatFormatting.GRAY));
                if (glowCost > 0) {
                    tip.add(Component.literal("+ Requires " + glowCost + "x Glowstone Dust (Slot 2)").withStyle(ChatFormatting.YELLOW));
                }
                gfx.renderComponentTooltip(this.font, tip, mouseX, mouseY);
                return;
            }
        }

        // Hover tooltip for Craft button
        int cx = leftPos + CRAFT_X_REL;
        int cy = topPos + CRAFT_Y_REL;
        if (mouseX >= cx && mouseX < cx + CRAFT_W && mouseY >= cy && mouseY < cy + CRAFT_H) {
            if (menu.isMissingGlowInput()) {
                int reqGlow = menu.getRequiredGlowCount();
                int haveGlow = menu.getAvailableGlowCount();
                List<Component> tip = List.of(
                    Component.literal("Need " + reqGlow + "x Glowstone Dust (" + haveGlow + "/" + reqGlow + ")").withStyle(ChatFormatting.GOLD),
                    Component.literal("Place " + reqGlow + "x Glowstone Dust in Slot 2").withStyle(ChatFormatting.GRAY)
                );
                gfx.renderComponentTooltip(this.font, tip, mouseX, mouseY);
                return;
            }
            int yield = menu.getSelectedYield();
            List<Component> tip = List.of(
                Component.literal("Click: Craft " + yield + "x into Output Slot").withStyle(ChatFormatting.WHITE),
                Component.literal("Shift-Click: Fill Output Slot (up to 64)").withStyle(ChatFormatting.GRAY)
            );
            gfx.renderComponentTooltip(this.font, tip, mouseX, mouseY);
            return;
        }

        // Hover tooltip for Auto-Craft toggle button (icon status + clear explanation)
        int ax = leftPos + AUTO_X_REL;
        int ay = topPos + AUTO_Y_REL;
        if (mouseX >= ax && mouseX < ax + AUTO_W && mouseY >= ay && mouseY < ay + AUTO_H) {
            boolean autoOn = menu.isAutoCraftEnabled();
            List<Component> tip = List.of(
                Component.literal("Auto-Craft: ").withStyle(ChatFormatting.WHITE)
                    .append(Component.literal(autoOn ? "ON" : "OFF").withStyle(autoOn ? ChatFormatting.GREEN : ChatFormatting.RED)),
                autoOn
                    ? Component.literal("Automatically crafts inputs into the Output Slot.").withStyle(ChatFormatting.GRAY)
                    : Component.literal("Paused — will NOT craft until turned ON or Craft is clicked.").withStyle(ChatFormatting.GRAY),
                Component.literal("Enable for automatic Hopper, Mekanism & Pipe crafting.").withStyle(ChatFormatting.AQUA),
                Component.literal(autoOn ? "Click to disable Auto-Craft" : "Click to enable Auto-Craft").withStyle(ChatFormatting.YELLOW)
            );
            gfx.renderComponentTooltip(this.font, tip, mouseX, mouseY);
        }
    }
}
