package com.archcraftmodern.compat.jade;

import com.archcraftmodern.ArchCraftModern;
import com.archcraftmodern.block.ArchBlock;
import com.archcraftmodern.block.ArchBlockEntity;
import com.archcraftmodern.block.ArchPlacement;
import com.archcraftmodern.config.ArchConfig;
import com.archcraftmodern.item.ArchitectsBrushItem;
import com.archcraftmodern.item.ArchitectsCopierItem;
import com.archcraftmodern.item.ArchitectsWrenchItem;
import com.archcraftmodern.item.BlockSettingsData;
import com.archcraftmodern.item.CopiedBlockData;
import com.archcraftmodern.item.ToolStorage;
import com.archcraftmodern.registry.ArchDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

/**
 * Displays live held tool (ArchBlock, Architect's Wrench, Architect's Texture Brush, or Architect's Copier),
 * loaded 1-stack Tool Slot / Off-Hand item, copied block info, [G] Side, [R] Spin, and live status in Jade's HUD!
 */
public enum ArchPlacementJadeProvider implements IBlockComponentProvider {
    INSTANCE;

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        Player player = accessor.getPlayer();
        if (player == null || accessor.getLevel() == null) return;

        InteractionHand hand = InteractionHand.MAIN_HAND;
        ItemStack held = player.getMainHandItem();
        boolean isArchBlock = held.getItem() instanceof BlockItem b1 && b1.getBlock() instanceof ArchBlock;
        boolean isWrench = held.getItem() instanceof ArchitectsWrenchItem;
        boolean isBrush = held.getItem() instanceof ArchitectsBrushItem;
        boolean isCopier = held.getItem() instanceof ArchitectsCopierItem;
        if (!isArchBlock && !isWrench && !isBrush && !isCopier) {
            hand = InteractionHand.OFF_HAND;
            held = player.getOffhandItem();
            isArchBlock = held.getItem() instanceof BlockItem b2 && b2.getBlock() instanceof ArchBlock;
            isWrench = held.getItem() instanceof ArchitectsWrenchItem;
            isBrush = held.getItem() instanceof ArchitectsBrushItem;
            isCopier = held.getItem() instanceof ArchitectsCopierItem;
        }
        if (!isArchBlock && !isWrench && !isBrush && !isCopier) {
            return;
        }

        if (isCopier) {
            ItemStack slotStack = ToolStorage.getStoredStack(held);
            String loaded = (player.getAbilities().instabuild && slotStack.isEmpty())
                ? "Creative (Exact Copy)"
                : ToolStorage.formatLoadedSummary(player, hand, held);
            tooltip.add(
                Component.literal("Held Tool: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal("Architect's Copier").withStyle(ChatFormatting.AQUA))
                    .append(Component.literal("  |  ").withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.literal("Loaded: ").withStyle(ChatFormatting.GRAY))
                    .append(Component.literal(loaded).withStyle(ChatFormatting.YELLOW))
            );
            CopiedBlockData copied = ArchitectsCopierItem.getCopiedData(held);
            if (copied != null) {
                tooltip.add(
                    Component.literal("Copied: ").withStyle(ChatFormatting.GRAY)
                        .append(Component.literal(copied.shapeDisplayName()).withStyle(ChatFormatting.WHITE))
                        .append(Component.literal(" (" + copied.materialDisplayName() + ")").withStyle(ChatFormatting.YELLOW))
                );
                tooltip.add(
                    Component.literal("Data: ").withStyle(ChatFormatting.GRAY)
                        .append(Component.literal(copied.orientationDisplay()).withStyle(ChatFormatting.GREEN))
                        .append(Component.literal("  |  Tex ").withStyle(ChatFormatting.GRAY))
                        .append(Component.literal(copied.textureDisplay()).withStyle(ChatFormatting.AQUA))
                );
            } else {
                tooltip.add(
                    Component.literal("Copied: ").withStyle(ChatFormatting.GRAY)
                        .append(Component.literal("None (Shift+RMB an ArchBlock)").withStyle(ChatFormatting.DARK_GRAY))
                );
            }
            BlockHitResult hit = accessor.getHitResult();
            if (hit != null) {
                ArchitectsCopierItem.CopierCheck check = ArchitectsCopierItem.computeTarget(
                    accessor.getLevel(), player, hand, held, hit
                );
                ChatFormatting col = switch (check.kind()) {
                    case COPY -> ChatFormatting.AQUA;
                    case PASTE -> ChatFormatting.GOLD;
                    case PLACE -> ChatFormatting.GREEN;
                    case NEED_COPY -> ChatFormatting.GRAY;
                    case NEED_MATERIAL, BLOCKED -> ChatFormatting.RED;
                };
                tooltip.add(
                    Component.literal("Action: ").withStyle(ChatFormatting.GRAY)
                        .append(Component.literal(check.actionSummary() + " • " + check.statusText()).withStyle(col))
                );
            }
            return;
        }

        if (isBrush) {
            int brushRot = ArchPlacement.getPlayerBrushRot(player.getUUID());
            int brushFlip = ArchPlacement.getPlayerBrushFlip(player.getUUID());
            int brushTarget = brushRot | (brushFlip << 2);
            ChatFormatting bgColor = brushFlip != 0 ? ChatFormatting.GOLD : ChatFormatting.AQUA;
            ChatFormatting brColor = brushRot != 0 ? ChatFormatting.GOLD : ChatFormatting.AQUA;

            tooltip.add(
                Component.literal("Held Tool: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal("Architect's Texture Brush").withStyle(ChatFormatting.AQUA))
            );
            tooltip.add(
                Component.literal("[G] ").withStyle(ChatFormatting.YELLOW)
                    .append(Component.literal(ArchPlacement.formatBrushFlipShort(brushFlip)).withStyle(bgColor))
                    .append(Component.literal("  |  ").withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.literal("[R] ").withStyle(ChatFormatting.YELLOW))
                    .append(Component.literal((brushRot * 90) + "°").withStyle(brColor))
                    .append(Component.literal("  |  ").withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.literal("[X] ").withStyle(ChatFormatting.YELLOW))
                    .append(Component.literal("Reset").withStyle(ChatFormatting.GRAY))
            );

            if (accessor.getBlockState().getBlock() instanceof ArchBlock
                && accessor.getBlockEntity() instanceof ArchBlockEntity be) {
                int cur = be.getTextureTransform();
                boolean resetBlock = player.isShiftKeyDown();
                int nextTex = resetBlock ? 0 : brushTarget;
                if (cur == nextTex) {
                    tooltip.add(
                        Component.literal("Brush: ").withStyle(ChatFormatting.GRAY)
                            .append(Component.literal(
                                resetBlock
                                    ? "Block texture is already 0° (Normal)"
                                    : "Press [R] rotate, [G] flip, or [X] reset"
                            ).withStyle(ChatFormatting.WHITE))
                    );
                } else if (resetBlock) {
                    tooltip.add(
                        Component.literal("Brush: ").withStyle(ChatFormatting.GRAY)
                            .append(Component.literal(
                                ArchBlockEntity.formatTextureTransform(cur) + " -> 0° (Reset) • Ready"
                            ).withStyle(ChatFormatting.GOLD))
                    );
                } else {
                    tooltip.add(
                        Component.literal("Brush: ").withStyle(ChatFormatting.GRAY)
                            .append(Component.literal(
                                ArchBlockEntity.formatTextureTransform(cur)
                                    + " -> " + ArchBlockEntity.formatTextureTransform(nextTex)
                                    + " • Ready"
                            ).withStyle(ChatFormatting.GREEN))
                    );
                }
            } else {
                tooltip.add(
                    Component.literal("Brush: ").withStyle(ChatFormatting.GRAY)
                        .append(Component.literal(
                            "Aim at ArchBlock to apply " + ArchBlockEntity.formatTextureTransform(brushTarget)
                        ).withStyle(ChatFormatting.WHITE))
                );
            }
            return;
        }

        BlockHitResult hit = accessor.getHitResult();
        if (hit == null) return;

        int faceMode = ArchPlacement.getPlayerFaceMode(player.getUUID());
        int spinOffset = ArchPlacement.getPlayerSpinOffset(player.getUUID());
        ChatFormatting gColor = faceMode != 0 ? ChatFormatting.GOLD : ChatFormatting.AQUA;
        ChatFormatting rColor = spinOffset != 0 ? ChatFormatting.GOLD : ChatFormatting.AQUA;
        String modeLabel = ArchConfig.getPlacementMode().name();

        if (isArchBlock) {
            ArchBlock archBlock = (ArchBlock) ((BlockItem) held.getItem()).getBlock();
            BlockSettingsData baked = held.get(ArchDataComponents.BLOCK_SETTINGS.get());
            boolean isPreset = (baked != null && baked.lockOrientation());
            int blockSpin = (baked != null) ? (baked.spin() & 3) : 0;
            BlockPlaceContext placeCtx = new BlockPlaceContext(player, hand, held, hit);
            ArchPlacement.PlacementCheck check = ArchPlacement.checkPlacement(accessor.getLevel(), placeCtx, archBlock, 0, 0);
            ArchPlacement.Result res = check.orientation();

            String gText = isPreset
                ? ArchPlacement.formatDirectionShort(baked.attachFace())
                : ArchPlacement.formatFaceStatus(0, res.attachFace());
            String rText = isPreset
                ? ((blockSpin * 90) + "°")
                : ArchPlacement.formatSpinStatus(blockSpin, res.spin());
            ChatFormatting blockGColor = isPreset ? ChatFormatting.GOLD : ChatFormatting.AQUA;
            ChatFormatting blockRColor = (isPreset || blockSpin != 0) ? ChatFormatting.GOLD : ChatFormatting.AQUA;
            String dest = ArchPlacement.formatDirectionShort(res.attachFace()) + "/" + ((res.spin() & 3) * 90) + "°";

            tooltip.add(
                Component.literal("Held Block: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(archBlock.definition().displayName()).withStyle(ChatFormatting.WHITE))
            );
            var orientLine = Component.literal("[G] ").withStyle(ChatFormatting.YELLOW)
                .append(Component.literal(gText).withStyle(blockGColor))
                .append(Component.literal("  |  ").withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.literal("[R] ").withStyle(ChatFormatting.YELLOW))
                .append(Component.literal(rText).withStyle(blockRColor));
            if (baked != null && baked.textureTransform() != 0) {
                orientLine.append(Component.literal("  |  Tex ").withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.literal(ArchBlockEntity.formatTextureTransform(baked.textureTransform())).withStyle(ChatFormatting.AQUA));
            }
            tooltip.add(orientLine);

            ChatFormatting stateColor = check.canPlace() ? ChatFormatting.GREEN : ChatFormatting.RED;
            String header = isPreset ? "Place [PRESET]: " : ("Place [" + modeLabel + "]: ");
            tooltip.add(
                Component.literal(header).withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(dest + " (" + res.stepUsed() + ") • " + check.statusText()).withStyle(stateColor))
            );
        } else {
            BlockState targetState = accessor.getBlockState();
            if (!(targetState.getBlock() instanceof ArchBlock)) return;

            ArchPlacement.WrenchCheck wCheck = ArchPlacement.computeWrenchTarget(
                accessor.getLevel(),
                player,
                accessor.getPosition(),
                hit.getDirection(),
                hit.getLocation(),
                targetState,
                spinOffset,
                faceMode
            );
            if (wCheck == null) return;

            String gText = ArchPlacement.formatFaceStatus(faceMode, wCheck.targetFace());
            String rText = ArchPlacement.formatSpinStatus(spinOffset, wCheck.targetSpin());

            tooltip.add(
                Component.literal("Held Tool: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal("Architect's Wrench").withStyle(ChatFormatting.AQUA))
            );
            tooltip.add(
                Component.literal("[G] ").withStyle(ChatFormatting.YELLOW)
                    .append(Component.literal(gText).withStyle(gColor))
                    .append(Component.literal("  |  ").withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.literal("[R] ").withStyle(ChatFormatting.YELLOW))
                    .append(Component.literal(rText).withStyle(rColor))
            );

            boolean hasChange = wCheck.isMaterialSwap()
                || wCheck.targetFace() != wCheck.currentFace()
                || wCheck.targetSpin() != wCheck.currentSpin();

            if (!wCheck.canApply()) {
                tooltip.add(
                    Component.literal("Wrench: ").withStyle(ChatFormatting.GRAY)
                        .append(Component.literal(wCheck.statusText()).withStyle(ChatFormatting.RED))
                );
            } else if (wCheck.isMaterialSwap()) {
                tooltip.add(
                    Component.literal("Wrench: ").withStyle(ChatFormatting.GRAY)
                        .append(Component.literal(wCheck.stepUsed() + " • Ready").withStyle(ChatFormatting.GOLD))
                );
            } else if (!hasChange) {
                tooltip.add(
                    Component.literal("Wrench: ").withStyle(ChatFormatting.GRAY)
                        .append(Component.literal("Press [R] to rotate or [G] to change side").withStyle(ChatFormatting.WHITE))
                );
            } else {
                String fromStr = ArchPlacement.formatDirectionShort(wCheck.currentFace()) + "/" + (wCheck.currentSpin() * 90) + "°";
                String toStr = ArchPlacement.formatDirectionShort(wCheck.targetFace()) + "/" + (wCheck.targetSpin() * 90) + "°";
                tooltip.add(
                    Component.literal("Wrench: ").withStyle(ChatFormatting.GRAY)
                        .append(Component.literal(fromStr + " -> " + toStr + " • Ready").withStyle(ChatFormatting.WHITE))
                );
            }
        }
    }

    @Override
    public ResourceLocation getUid() {
        return ArchCraftModern.rl("arch_placement_status");
    }
}
