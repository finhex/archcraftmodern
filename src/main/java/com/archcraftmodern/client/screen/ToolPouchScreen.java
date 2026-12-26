package com.archcraftmodern.client.screen;

import com.archcraftmodern.item.ArchitectsCopierItem;
import com.archcraftmodern.item.BlockSettingsData;
import com.archcraftmodern.item.CopiedBlockData;
import com.archcraftmodern.menu.ToolPouchMenu;
import com.archcraftmodern.network.ClearCopierPayload;
import com.archcraftmodern.registry.ArchDataComponents;
import com.archcraftmodern.registry.ArchShapeRegistry;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Clean Vanilla-styled 1-Stack Block Slot UI for Architect's Copier (opened with Shift + V).
 * Displays the Copier icon, 1-stack block supply slot (Off-Hand fallback when empty), and
 * a live Copied Block Data card with rendered 3D block preview & Clear button.
 */
public class ToolPouchScreen extends AbstractContainerScreen<ToolPouchMenu> {
    private Button clearButton;

    public ToolPouchScreen(ToolPouchMenu menu, Inventory playerInv, Component title) {
        super(menu, playerInv, title);
        this.imageWidth = 176;
        this.imageHeight = menu.isCopierMode() ? 216 : 170;
        this.titleLabelX = 28;
        this.titleLabelY = 10;
        this.inventoryLabelX = 8;
        this.inventoryLabelY = menu.isCopierMode() ? 123 : 77;
    }

    @Override
    protected void init() {
        super.init();
        if (this.menu.isCopierMode()) {
            this.clearButton = this.addRenderableWidget(
                Button.builder(Component.literal("Clear"), btn -> {
                    boolean mainHand = this.menu.getToolHand() == InteractionHand.MAIN_HAND;
                    PacketDistributor.sendToServer(new ClearCopierPayload(mainHand));
                    ArchitectsCopierItem.setCopiedData(this.menu.getHeldToolStack(), null);
                })
                    .bounds(this.leftPos + 124, this.topPos + 39, 44, 18)
                    .build()
            );
        }
    }

    @Override
    public void render(GuiGraphics gfx, int mouseX, int mouseY, float partialTick) {
        if (this.clearButton != null) {
            this.clearButton.active = ArchitectsCopierItem.getCopiedData(this.menu.getHeldToolStack()) != null;
        }
        super.render(gfx, mouseX, mouseY, partialTick);
        this.renderTooltip(gfx, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics gfx, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        int w = this.imageWidth;
        int h = this.imageHeight;

        // Classic Vanilla raised panel frame
        SawbenchScreen.drawVanillaPanel(gfx, x, y, w, h);

        // Header divider & tool icon
        ItemStack toolStack = this.menu.getHeldToolStack();
        if (!toolStack.isEmpty()) {
            gfx.renderItem(toolStack, x + 8, y + 6);
        }
        gfx.fill(x + 6, y + 24, x + w - 6, y + 25, 0xFF8B8B8B);
        gfx.fill(x + 6, y + 25, x + w - 6, y + 26, 0xFFFFFFFF);

        // Subtitle explaining Copier 1-stack supply slot behavior (fits cleanly inside 176px panel)
        String hint = "Block Slot (Off-Hand if empty)";
        drawCenteredFitted(gfx, hint, x + w / 2, y + 28, w - 16, 0xFF4A4A4A, false);

        // Dedicated 1-Stack Tool Slot bevelled box (centered at x+79, y+39)
        SawbenchScreen.drawVanillaRecessedBox(gfx, x + 79, y + 39, 18, 18);
        // Subtle "1 Stack" label on the left of the slot
        drawLeftFitted(gfx, "1 Stack", x + 36, y + 44, 38, 0xFF555555, false);

        // Dedicated Copied Block Data info panel for Architect's Copier
        if (this.menu.isCopierMode()) {
            int bx = x + 7;
            int by = y + 63;
            int bw = w - 14;
            int bh = 55;
            gfx.fill(bx, by, bx + bw, by + bh, 0xFF232834);
            gfx.fill(bx, by, bx + bw, by + 1, 0xFF141821);
            gfx.fill(bx, by, bx + 1, by + bh, 0xFF141821);
            gfx.fill(bx, by + bh - 1, bx + bw, by + bh, 0xFF475569);
            gfx.fill(bx + bw - 1, by, bx + bw, by + bh, 0xFF475569);

            drawLeftFitted(gfx, "Copied Block Info", bx + 6, by + 4, bw - 12, 0xFF55FFFF, true);

            CopiedBlockData copied = ArchitectsCopierItem.getCopiedData(toolStack);
            if (copied != null) {
                // Render real mimicked 3D item preview of the copied ArchBlock!
                var reg = ArchShapeRegistry.get(copied.shapeId());
                if (reg != null) {
                    ItemStack preview = new ItemStack(reg.item().get());
                    preview.set(ArchDataComponents.MIMIC_STATE.get(), copied.mimicState());
                    copied.secondaryMimicState().ifPresent(sec ->
                        preview.set(ArchDataComponents.SECONDARY_MIMIC_STATE.get(), sec)
                    );
                    preview.set(
                        ArchDataComponents.BLOCK_SETTINGS.get(),
                        new BlockSettingsData(true, copied.attachFace(), copied.spin() & 3, copied.textureTransform())
                    );
                    SawbenchScreen.drawVanillaRecessedBox(gfx, bx + 5, by + 17, 22, 22);
                    gfx.renderItem(preview, bx + 8, by + 20);
                }

                int tx = bx + 32;
                int maxW = bw - 36;
                String shapeTxt = trimToWidth(copied.shapeDisplayName(), maxW);
                String matTxt = trimToWidth("Mat: " + copied.materialDisplayName(), maxW);
                String orientTxt = trimToWidth(copied.orientationDisplay() + " | Tex " + copied.textureDisplay(), maxW);

                gfx.drawString(this.font, shapeTxt, tx, by + 16, 0xFFFFFFFF, true);
                gfx.drawString(this.font, matTxt, tx, by + 27, 0xFFFFDD66, true);
                gfx.drawString(this.font, orientTxt, tx, by + 38, 0xFF93C5FD, true);
            } else {
                int infoMaxW = bw - 12;
                drawLeftFitted(gfx, "No block copied yet.", bx + 6, by + 20, infoMaxW, 0xFF9CA3AF, false);
                drawLeftFitted(gfx, "Shift+Right-Click an ArchBlock", bx + 6, by + 32, infoMaxW, 0xFFCBD5E1, false);
                drawLeftFitted(gfx, "to copy its shape & data.", bx + 6, by + 42, infoMaxW, 0xFFCBD5E1, false);
            }
        }

        // Player Inventory & Hotbar slot frames
        int invStartY = this.menu.isCopierMode() ? 134 : 88;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                SawbenchScreen.drawVanillaRecessedBox(gfx, x + 7 + col * 18, y + invStartY - 1 + row * 18, 18, 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            SawbenchScreen.drawVanillaRecessedBox(gfx, x + 7 + col * 18, y + invStartY + 57, 18, 18);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics gfx, int mouseX, int mouseY) {
        drawLeftFitted(gfx, this.title.getString(), this.titleLabelX, this.titleLabelY, this.imageWidth - this.titleLabelX - 8, 0xFF404040, false);
        gfx.drawString(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, 0xFF404040, false);
    }

    private void drawCenteredFitted(GuiGraphics gfx, String text, int centerX, int y, int maxWidth, int color, boolean shadow) {
        int tw = this.font.width(text);
        if (tw <= maxWidth || tw <= 0) {
            gfx.drawString(this.font, text, centerX - tw / 2, y, color, shadow);
            return;
        }
        float scale = (float) maxWidth / (float) tw;
        float lineH = this.font.lineHeight;
        gfx.pose().pushPose();
        gfx.pose().translate(centerX, y + lineH * (1.0f - scale) * 0.5f, 0.0f);
        gfx.pose().scale(scale, scale, 1.0f);
        gfx.drawString(this.font, text, -tw / 2, 0, color, shadow);
        gfx.pose().popPose();
    }

    private void drawLeftFitted(GuiGraphics gfx, String text, int x, int y, int maxWidth, int color, boolean shadow) {
        int tw = this.font.width(text);
        if (tw <= maxWidth || tw <= 0) {
            gfx.drawString(this.font, text, x, y, color, shadow);
            return;
        }
        float scale = (float) maxWidth / (float) tw;
        float lineH = this.font.lineHeight;
        gfx.pose().pushPose();
        gfx.pose().translate(x, y + lineH * (1.0f - scale) * 0.5f, 0.0f);
        gfx.pose().scale(scale, scale, 1.0f);
        gfx.drawString(this.font, text, 0, 0, color, shadow);
        gfx.pose().popPose();
    }

    private String trimToWidth(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) return text;
        String ellipsis = "...";
        int ew = this.font.width(ellipsis);
        String trimmed = this.font.plainSubstrByWidth(text, Math.max(8, maxWidth - ew));
        return trimmed + ellipsis;
    }
}
