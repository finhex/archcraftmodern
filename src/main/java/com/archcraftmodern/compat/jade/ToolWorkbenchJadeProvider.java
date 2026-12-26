package com.archcraftmodern.compat.jade;

import com.archcraftmodern.ArchCraftModern;
import com.archcraftmodern.block.ToolWorkbenchBlock;
import com.archcraftmodern.block.ToolWorkbenchBlockEntity;
import com.archcraftmodern.item.BlockSettingsData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

/**
 * Displays the Architect's Tool Workbench active preset and the live Hopper/Pipe automation role of the aimed face.
 */
public enum ToolWorkbenchJadeProvider implements IBlockComponentProvider {
    INSTANCE;

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        BlockState state = accessor.getBlockState();
        if (accessor.getBlockEntity() instanceof ToolWorkbenchBlockEntity be) {
            BlockSettingsData settings = be.getCurrentSettings();
            tooltip.add(Component.literal("Orient: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(settings.orientationDisplay()).withStyle(ChatFormatting.GREEN))
                .append(Component.literal(" | Tex: ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(settings.textureDisplay()).withStyle(ChatFormatting.AQUA)));
            tooltip.add(Component.literal("Auto-Apply: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(be.isAutoApply() ? "ON" : "OFF")
                    .withStyle(be.isAutoApply() ? ChatFormatting.GREEN : ChatFormatting.RED)));
            int toolKind = be.getInsertedToolKind();
            if (toolKind != ToolWorkbenchBlockEntity.TOOL_NONE) {
                String toolName = switch (toolKind) {
                    case ToolWorkbenchBlockEntity.TOOL_COPIER -> "Architect's Copier";
                    case ToolWorkbenchBlockEntity.TOOL_BRUSH -> "Architect's Texture Brush";
                    case ToolWorkbenchBlockEntity.TOOL_WRENCH -> "Architect's Wrench";
                    default -> "None";
                };
                tooltip.add(Component.literal("Tool: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(toolName).withStyle(ChatFormatting.GOLD)));
            }
        }
        Direction side = accessor.getSide();
        if (side != null) {
            Direction front = state.hasProperty(ToolWorkbenchBlock.FACING)
                ? state.getValue(ToolWorkbenchBlock.FACING)
                : Direction.NORTH;
            String faceName;
            Component roleText;
            if (side == Direction.UP) {
                faceName = "Top";
                roleText = Component.literal("ArchCraft Blocks In").withStyle(ChatFormatting.AQUA);
            } else if (side == Direction.DOWN) {
                faceName = "Bottom";
                roleText = Component.literal("Configured Output Out").withStyle(ChatFormatting.GREEN);
            } else if (side == front) {
                faceName = "Front";
                roleText = Component.literal("Front (Player Side)").withStyle(ChatFormatting.DARK_GRAY);
            } else if (side == front.getOpposite()) {
                faceName = "Back";
                roleText = Component.literal("Configured Output Out").withStyle(ChatFormatting.GREEN);
            } else if (side == front.getClockWise()) {
                faceName = "Left";
                roleText = Component.literal("ArchCraft Blocks In").withStyle(ChatFormatting.AQUA);
            } else {
                faceName = "Right";
                roleText = Component.literal("Architect Tool Slot").withStyle(ChatFormatting.GOLD);
            }
            tooltip.add(Component.literal("Side (" + faceName + "): ").withStyle(ChatFormatting.GRAY).append(roleText));
        }
    }

    @Override
    public ResourceLocation getUid() {
        return ArchCraftModern.rl("tool_workbench_sides");
    }
}
