package com.archcraftmodern.client.screen;

import com.archcraftmodern.block.ArchPlacement;
import com.archcraftmodern.block.ToolWorkbenchBlockEntity;
import com.archcraftmodern.item.ArchitectsCopierItem;
import com.archcraftmodern.item.CopiedBlockData;
import com.archcraftmodern.menu.ToolWorkbenchMenu;
import com.archcraftmodern.network.ToolWorkbenchActionPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure Vanilla-styled GUI for the Architect's Tool Workbench:
 * - Left:   ArchCraft Block Shape Slot + Tool Slot (Copier / Brush / Wrench) with "From Tool" & "To Tool" sync buttons.
 * - Center: Interactive Block Settings panel (Orient Auto/Preset, Side, Spin, Tex Rot, Tex Flip, Reset).
 * - Right:  Live 3D ArchCraft Block Preview + green Apply button + Auto-Apply toggle button + Configured Output Slot.
 * - Bottom: Standard Vanilla 3x9 Player Inventory + Hotbar.
 */
public class ToolWorkbenchScreen extends AbstractContainerScreen<ToolWorkbenchMenu> {
    private Button fromToolBtn;
    private Button toToolBtn;
    private Button orientLockBtn;
    private Button sideBtn;
    private Button spinBtn;
    private Button texRotBtn;
    private Button texFlipBtn;
    private Button resetBtn;
    private Button applyBtn;
    private Button autoApplyBtn;

    public ToolWorkbenchScreen(ToolWorkbenchMenu menu, Inventory playerInv, Component title) {
        super(menu, playerInv, title);
        this.imageWidth = 256;
        this.imageHeight = 232;
        this.titleLabelX = 8;
        this.titleLabelY = 6;
        this.inventoryLabelX = 48;
        this.inventoryLabelY = 140;
    }

    private void sendAction(int action) {
        PacketDistributor.sendToServer(new ToolWorkbenchActionPayload(action));
    }

    @Override
    protected void init() {
        super.init();
        int x = this.leftPos;
        int y = this.topPos;

        // Left column: Tool sync buttons
        this.fromToolBtn = this.addRenderableWidget(
            Button.builder(Component.literal("From Tool"), btn -> sendAction(ToolWorkbenchBlockEntity.ACTION_APPLY_FROM_TOOL))
                .bounds(x + 8, y + 96, 64, 18)
                .build()
        );
        this.toToolBtn = this.addRenderableWidget(
            Button.builder(Component.literal("To Tool"), btn -> sendAction(ToolWorkbenchBlockEntity.ACTION_SAVE_TO_TOOL))
                .bounds(x + 8, y + 116, 64, 16)
                .build()
        );

        // Center column: Interactive Block Settings buttons
        this.orientLockBtn = this.addRenderableWidget(
            Button.builder(Component.empty(), btn -> sendAction(ToolWorkbenchBlockEntity.ACTION_TOGGLE_LOCK))
                .bounds(x + 80, y + 31, 94, 15)
                .build()
        );
        this.sideBtn = this.addRenderableWidget(
            Button.builder(Component.empty(), btn -> sendAction(ToolWorkbenchBlockEntity.ACTION_CYCLE_FACE))
                .bounds(x + 80, y + 48, 94, 15)
                .build()
        );
        this.spinBtn = this.addRenderableWidget(
            Button.builder(Component.empty(), btn -> sendAction(ToolWorkbenchBlockEntity.ACTION_CYCLE_SPIN))
                .bounds(x + 80, y + 65, 94, 15)
                .build()
        );
        this.texRotBtn = this.addRenderableWidget(
            Button.builder(Component.empty(), btn -> sendAction(ToolWorkbenchBlockEntity.ACTION_CYCLE_TEX_ROT))
                .bounds(x + 80, y + 82, 94, 15)
                .build()
        );
        this.texFlipBtn = this.addRenderableWidget(
            Button.builder(Component.empty(), btn -> sendAction(ToolWorkbenchBlockEntity.ACTION_CYCLE_TEX_FLIP))
                .bounds(x + 80, y + 99, 94, 15)
                .build()
        );
        this.resetBtn = this.addRenderableWidget(
            Button.builder(Component.literal("Reset Settings"), btn -> sendAction(ToolWorkbenchBlockEntity.ACTION_RESET))
                .bounds(x + 80, y + 116, 94, 15)
                .build()
        );

        // Right column: Apply + Auto-Apply buttons above Output Slot
        this.applyBtn = this.addRenderableWidget(
            Button.builder(Component.literal("Apply"), btn ->
                sendAction(Screen.hasShiftDown() ? ToolWorkbenchBlockEntity.ACTION_APPLY_STACK : ToolWorkbenchBlockEntity.ACTION_APPLY_ONE)
            )
                .bounds(x + 184, y + 83, 42, 18)
                .build()
        );
        this.autoApplyBtn = this.addRenderableWidget(
            Button.builder(Component.empty(), btn -> sendAction(ToolWorkbenchBlockEntity.ACTION_TOGGLE_AUTO))
                .bounds(x + 228, y + 83, 20, 18)
                .build()
        );

        syncButtonState();
    }

    private void syncButtonState() {
        int toolKind = this.menu.getInsertedToolKind();
        boolean hasTool = toolKind != ToolWorkbenchBlockEntity.TOOL_NONE;
        boolean hasCopierData = toolKind != ToolWorkbenchBlockEntity.TOOL_COPIER
            || ArchitectsCopierItem.getCopiedData(this.menu.getToolStack()) != null;

        this.fromToolBtn.active = hasTool && hasCopierData;
        this.toToolBtn.active = hasTool && (hasCopierData || ToolWorkbenchBlockEntity.isArchBlockStack(this.menu.getInputBlockStack()));

        boolean locked = this.menu.isOrientationLocked();
        String sideLabel = ArchPlacement.formatDirectionShort(this.menu.getAttachFace());
        int spinDeg = (this.menu.getSpin() & 3) * 90;
        int tex = this.menu.getTextureTransform();
        int texRotDeg = (tex & 3) * 90;
        int texFlip = (tex >> 2) & 3;

        this.orientLockBtn.setMessage(Component.literal("Orient: " + (locked ? "Preset" : "Auto")));
        this.sideBtn.setMessage(Component.literal("Side: " + sideLabel));
        this.spinBtn.setMessage(Component.literal("Spin: " + spinDeg + "°"));
        this.texRotBtn.setMessage(Component.literal("Tex Rot: " + texRotDeg + "°"));
        this.texFlipBtn.setMessage(Component.literal("Tex: " + ArchPlacement.formatBrushFlipShort(texFlip)));
        this.resetBtn.active = !this.menu.getCurrentSettings().isDefault();

        this.applyBtn.active = this.menu.canApplyOneClient();
    }

    @Override
    public void render(GuiGraphics gfx, int mouseX, int mouseY, float partialTick) {
        syncButtonState();
        super.render(gfx, mouseX, mouseY, partialTick);
        renderButtonAccents(gfx);
        renderTooltipsAndCustomHints(gfx, mouseX, mouseY);
    }

    private void renderButtonAccents(GuiGraphics gfx) {
        // Green Vanilla accent strips on Apply & From Tool when active
        if (this.fromToolBtn.active) {
            drawGreenAccentBorder(gfx, this.fromToolBtn.getX(), this.fromToolBtn.getY(), this.fromToolBtn.getWidth(), this.fromToolBtn.getHeight());
        }
        if (this.applyBtn.active) {
            drawGreenAccentBorder(gfx, this.applyBtn.getX(), this.applyBtn.getY(), this.applyBtn.getWidth(), this.applyBtn.getHeight());
        }

        // Auto-Apply toggle button icon (matching Sawbench Auto-Craft styling!)
        boolean autoOn = this.menu.isAutoApply();
        int ax = this.autoApplyBtn.getX();
        int ay = this.autoApplyBtn.getY();
        if (autoOn) {
            drawGreenAccentBorder(gfx, ax, ay, 20, 18);
        }
        int iconColor = autoOn ? 0xFF55FF55 : 0xFFBBBBBB;
        // Crisp 10x10 pixel-art cycle/auto icon centered inside the 20x18 Auto button
        int cx = ax + 5;
        int cy = ay + 4;
        // Top arc + right arrowhead
        gfx.fill(cx + 2, cy, cx + 8, cy + 1, iconColor);
        gfx.fill(cx + 1, cy + 1, cx + 3, cy + 2, iconColor);
        gfx.fill(cx + 7, cy + 1, cx + 9, cy + 3, iconColor);
        gfx.fill(cx + 6, cy + 2, cx + 10, cy + 3, iconColor);
        gfx.fill(cx + 8, cy + 3, cx + 9, cy + 4, iconColor);
        // Bottom arc + left arrowhead
        gfx.fill(cx + 2, cy + 9, cx + 8, cy + 10, iconColor);
        gfx.fill(cx + 7, cy + 8, cx + 9, cy + 9, iconColor);
        gfx.fill(cx + 1, cy + 7, cx + 3, cy + 9, iconColor);
        gfx.fill(cx, cy + 7, cx + 4, cy + 8, iconColor);
        gfx.fill(cx + 1, cy + 6, cx + 2, cy + 7, iconColor);
        // Center indicator dot
        gfx.fill(cx + 4, cy + 4, cx + 6, cy + 6, autoOn ? 0xFF55FF55 : 0xFF666666);
    }

    private static void drawGreenAccentBorder(GuiGraphics gfx, int x, int y, int w, int h) {
        int color = 0xCC22C55E;
        gfx.fill(x + 1, y + 1, x + w - 1, y + 2, color);
        gfx.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, color);
        gfx.fill(x + 1, y + 2, x + 2, y + h - 2, color);
        gfx.fill(x + w - 2, y + 2, x + w - 1, y + h - 2, color);
    }

    @Override
    protected void renderBg(GuiGraphics gfx, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        // Main Vanilla Minecraft raised panel
        SawbenchScreen.drawVanillaPanel(gfx, x, y, this.imageWidth, this.imageHeight);

        // Left Column: Block Shape Slot (Left / Top) & Tool Slot (Right)
        String shapeSide = "L / Top";
        gfx.drawString(this.font, shapeSide, x + 35 - this.font.width(shapeSide) / 2, y + 18, 0xFF1B5599, false);
        SawbenchScreen.drawVanillaRecessedBox(gfx, x + 26, y + 28, 18, 18);
        SawbenchScreen.drawVanillaArrow(gfx, x + 51, y + 31, true);

        String toolSide = "Right";
        gfx.drawString(this.font, toolSide, x + 35 - this.font.width(toolSide) / 2, y + 54, 0xFF9E5A00, false);
        SawbenchScreen.drawVanillaRecessedBox(gfx, x + 26, y + 64, 18, 18);

        int toolKind = this.menu.getInsertedToolKind();
        String toolTag = switch (toolKind) {
            case ToolWorkbenchBlockEntity.TOOL_COPIER -> "Copier";
            case ToolWorkbenchBlockEntity.TOOL_BRUSH -> "Brush";
            case ToolWorkbenchBlockEntity.TOOL_WRENCH -> "Wrench";
            default -> "No Tool";
        };
        int tagColor = toolKind != ToolWorkbenchBlockEntity.TOOL_NONE ? 0xFF1E5631 : 0xFF666666;
        gfx.drawString(this.font, toolTag, x + 35 - this.font.width(toolTag) / 2, y + 85, tagColor, false);

        // Center Column: Recessed Block Settings Container
        SawbenchScreen.drawVanillaRecessedBox(gfx, x + 76, y + 17, 102, 118);
        gfx.drawString(this.font, "Block Settings", x + 89, y + 20, 0xFF333333, false);

        // Right Column: Live 3D ArchCraft Block Preview Box
        gfx.drawString(this.font, "Preview", x + 196, y + 18, 0xFF404040, false);
        SawbenchScreen.drawVanillaRecessedBox(gfx, x + 184, y + 28, 64, 52);
        // Dark crisp viewport backdrop inside preview box
        gfx.fill(x + 185, y + 29, x + 247, y + 79, 0xFF383C44);

        ItemStack previewStack = this.menu.buildPreviewStack();
        if (!previewStack.isEmpty()) {
            // Live 3D isometric ArchBlock preview scaled 2.4x showing real material, orientation & texture transform!
            gfx.pose().pushPose();
            gfx.pose().translate(x + 197.0f, y + 34.0f, 0.0f);
            gfx.pose().scale(2.4f, 2.4f, 2.4f);
            gfx.renderItem(previewStack, 0, 0);
            gfx.pose().popPose();
        } else {
            String hint1 = "Insert";
            String hint2 = "ArchBlock";
            gfx.drawString(this.font, hint1, x + 216 - this.font.width(hint1) / 2, y + 44, 0xFF9CA3AF, false);
            gfx.drawString(this.font, hint2, x + 216 - this.font.width(hint2) / 2, y + 55, 0xFF9CA3AF, false);
        }

        // Output Slot below Apply & Auto buttons (Back / Bottom)
        String outSide = "Back/Bot";
        gfx.drawString(this.font, outSide, x + 216 - this.font.width(outSide) / 2, y + 104, 0xFF196E2E, false);
        SawbenchScreen.drawVanillaRecessedBox(gfx, x + 207, y + 114, 18, 18);

        // Compact hoverable Pipe/Hopper Side Guide badge aligned right of "Inventory" (matching SawbenchScreen)
        int ioX = x + 152;
        int ioY = y + 137;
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

        // Standard Vanilla Player Inventory & Hotbar frames (centered at x + 47)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                SawbenchScreen.drawVanillaRecessedBox(gfx, x + 47 + col * 18, y + 149 + row * 18, 18, 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            SawbenchScreen.drawVanillaRecessedBox(gfx, x + 47 + col * 18, y + 207, 18, 18);
        }
    }

    private void renderTooltipsAndCustomHints(GuiGraphics gfx, int mouseX, int mouseY) {
        if (this.fromToolBtn.isHovered()) {
            List<Component> tip = new ArrayList<>();
            int toolKind = this.menu.getInsertedToolKind();
            tip.add(Component.literal("Copy Stats from Tool").withStyle(ChatFormatting.GREEN));
            if (toolKind == ToolWorkbenchBlockEntity.TOOL_COPIER) {
                CopiedBlockData data = ArchitectsCopierItem.getCopiedData(this.menu.getToolStack());
                if (data != null) {
                    tip.add(Component.literal("Copier: " + data.orientationDisplay() + " | Tex " + data.textureDisplay()).withStyle(ChatFormatting.AQUA));
                } else {
                    tip.add(Component.literal("Copier has no copied block yet.").withStyle(ChatFormatting.YELLOW));
                }
            } else if (toolKind == ToolWorkbenchBlockEntity.TOOL_BRUSH) {
                tip.add(Component.literal("Loads Brush texture rotation & flip.").withStyle(ChatFormatting.GRAY));
            } else if (toolKind == ToolWorkbenchBlockEntity.TOOL_WRENCH) {
                tip.add(Component.literal("Loads Wrench side & spin orientation.").withStyle(ChatFormatting.GRAY));
            } else {
                tip.add(Component.literal("Insert Copier, Brush, or Wrench into Tool Slot.").withStyle(ChatFormatting.GRAY));
            }
            gfx.renderComponentTooltip(this.font, tip, mouseX, mouseY);
            return;
        }
        if (this.toToolBtn.isHovered()) {
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal("Save Settings to Tool").withStyle(ChatFormatting.AQUA));
            tip.add(Component.literal("Writes workbench settings back into the inserted").withStyle(ChatFormatting.GRAY));
            tip.add(Component.literal("Copier, Texture Brush, or Wrench.").withStyle(ChatFormatting.GRAY));
            gfx.renderComponentTooltip(this.font, tip, mouseX, mouseY);
            return;
        }
        if (this.applyBtn.isHovered()) {
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal("Apply Settings to Block").withStyle(ChatFormatting.GREEN));
            tip.add(Component.literal("Click: Apply to 1 block -> Output Slot").withStyle(ChatFormatting.GRAY));
            tip.add(Component.literal("Shift + Click: Apply full stack (up to 64)").withStyle(ChatFormatting.YELLOW));
            gfx.renderComponentTooltip(this.font, tip, mouseX, mouseY);
            return;
        }
        if (this.autoApplyBtn.isHovered()) {
            boolean autoOn = this.menu.isAutoApply();
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal("Auto-Apply: " + (autoOn ? "ON" : "OFF"))
                .withStyle(autoOn ? ChatFormatting.GREEN : ChatFormatting.RED));
            tip.add(Component.literal("When ON: automatically applies settings and").withStyle(ChatFormatting.GRAY));
            tip.add(Component.literal("moves blocks into Output (supports Hoppers/Pipes).").withStyle(ChatFormatting.GRAY));
            tip.add(Component.literal("When OFF: only applies when Apply is pressed.").withStyle(ChatFormatting.DARK_GRAY));
            gfx.renderComponentTooltip(this.font, tip, mouseX, mouseY);
            return;
        }
        // Hover tooltip for the "I/O Sides" badge (complete 6-side Hopper / Mekanism / Pipe guide)
        if (mouseX >= this.leftPos + 152 && mouseX < this.leftPos + 208 && mouseY >= this.topPos + 137 && mouseY < this.topPos + 148) {
            List<Component> tip = List.of(
                Component.literal("Automation Sides (relative to Front)").withStyle(ChatFormatting.WHITE),
                Component.literal("Left / Top: ").withStyle(ChatFormatting.AQUA)
                    .append(Component.literal("ArchCraft Blocks Input").withStyle(ChatFormatting.GRAY)),
                Component.literal("Right: ").withStyle(ChatFormatting.GOLD)
                    .append(Component.literal("Architect Tool Input (Copier / Brush / Wrench)").withStyle(ChatFormatting.GRAY)),
                Component.literal("Back / Bottom: ").withStyle(ChatFormatting.GREEN)
                    .append(Component.literal("Configured Output Extract").withStyle(ChatFormatting.GRAY)),
                Component.literal("Front: ").withStyle(ChatFormatting.DARK_GRAY)
                    .append(Component.literal("Player Side (no pipe attach)").withStyle(ChatFormatting.DARK_GRAY)),
                Component.literal("Supports Vanilla Hoppers, Mekanism, Create, Pipez & AE2").withStyle(ChatFormatting.YELLOW)
            );
            gfx.renderComponentTooltip(this.font, tip, mouseX, mouseY);
            return;
        }
        // Hover tooltip for empty Block Shape slot or its "L / Top" label
        if ((this.menu.getInputBlockStack().isEmpty() && mouseX >= this.leftPos + 26 && mouseX < this.leftPos + 44 && mouseY >= this.topPos + 28 && mouseY < this.topPos + 46)
            || (mouseX >= this.leftPos + 12 && mouseX < this.leftPos + 58 && mouseY >= this.topPos + 16 && mouseY < this.topPos + 27)) {
            List<Component> tip = List.of(
                Component.literal("ArchCraft Block Shape Slot").withStyle(ChatFormatting.WHITE),
                Component.literal("Insert any carved ArchCraft block to configure").withStyle(ChatFormatting.GRAY),
                Component.literal("Pipes / Hoppers / Mekanism: Left or Top").withStyle(ChatFormatting.AQUA)
            );
            gfx.renderComponentTooltip(this.font, tip, mouseX, mouseY);
            return;
        }
        // Hover tooltip for empty Tool slot or its "Right" label
        if ((this.menu.getToolStack().isEmpty() && mouseX >= this.leftPos + 26 && mouseX < this.leftPos + 44 && mouseY >= this.topPos + 64 && mouseY < this.topPos + 82)
            || (mouseX >= this.leftPos + 12 && mouseX < this.leftPos + 58 && mouseY >= this.topPos + 52 && mouseY < this.topPos + 63)) {
            List<Component> tip = List.of(
                Component.literal("Architect Tool Slot").withStyle(ChatFormatting.GOLD),
                Component.literal("Insert Copier, Texture Brush, or Wrench to sync stats").withStyle(ChatFormatting.GRAY),
                Component.literal("Pipes / Hoppers / Mekanism: Right Side").withStyle(ChatFormatting.GOLD)
            );
            gfx.renderComponentTooltip(this.font, tip, mouseX, mouseY);
            return;
        }
        // Hover tooltip for empty Output slot or its "Back/Bot" label
        if ((this.menu.getOutputStack().isEmpty() && mouseX >= this.leftPos + 207 && mouseX < this.leftPos + 225 && mouseY >= this.topPos + 114 && mouseY < this.topPos + 132)
            || (mouseX >= this.leftPos + 190 && mouseX < this.leftPos + 242 && mouseY >= this.topPos + 102 && mouseY < this.topPos + 113)) {
            List<Component> tip = List.of(
                Component.literal("Configured Output Slot").withStyle(ChatFormatting.WHITE),
                Component.literal("Click Apply (or enable Auto-Apply) to output here").withStyle(ChatFormatting.GRAY),
                Component.literal("Pipes / Hoppers / Mekanism Extract: Back or Bottom").withStyle(ChatFormatting.GREEN)
            );
            gfx.renderComponentTooltip(this.font, tip, mouseX, mouseY);
            return;
        }
        this.renderTooltip(gfx, mouseX, mouseY);
    }

    @Override
    protected void renderLabels(GuiGraphics gfx, int mouseX, int mouseY) {
        gfx.drawString(this.font, this.title, this.titleLabelX, this.titleLabelY, 0xFF404040, false);
        gfx.drawString(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, 0xFF404040, false);
    }
}
