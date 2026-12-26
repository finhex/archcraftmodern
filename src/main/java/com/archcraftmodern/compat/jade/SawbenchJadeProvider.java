package com.archcraftmodern.compat.jade;

import com.archcraftmodern.ArchCraftModern;
import com.archcraftmodern.block.SawbenchBlockEntity;
import com.archcraftmodern.registry.ArchShapeRegistry;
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
 * Displays the Sawbench's selected shape and the live automation role of the exact block face
 * you are aiming at (making Hopper & Mekanism Logistical Transporter setup effortless).
 */
public enum SawbenchJadeProvider implements IBlockComponentProvider {
    INSTANCE;

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        BlockState state = accessor.getBlockState();
        if (accessor.getBlockEntity() instanceof SawbenchBlockEntity be) {
            var entry = ArchShapeRegistry.get(be.getSelectedShapeId());
            if (entry != null) {
                tooltip.add(Component.literal("Shape: ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(entry.definition().displayName()).withStyle(ChatFormatting.WHITE)));
            }
            tooltip.add(Component.literal("Auto-Craft: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(be.isAutoCraft() ? "ON" : "OFF")
                    .withStyle(be.isAutoCraft() ? ChatFormatting.GREEN : ChatFormatting.RED)));
        }
        Direction side = accessor.getSide();
        if (side != null) {
            String faceName = SawbenchBlockEntity.getRelativeFaceName(state, side);
            SawbenchBlockEntity.SideRole role = SawbenchBlockEntity.getRoleForSide(state, side);
            Component roleText = switch (role) {
                case MATERIAL -> Component.literal("Building Blocks In").withStyle(ChatFormatting.AQUA);
                case GLOW -> Component.literal("Glowstone Dust In").withStyle(ChatFormatting.GOLD);
                case OUTPUT -> Component.literal("Crafted Output Out").withStyle(ChatFormatting.GREEN);
                default -> Component.literal("Front (Player Side)").withStyle(ChatFormatting.DARK_GRAY);
            };
            tooltip.add(Component.literal("Side (" + faceName + "): ").withStyle(ChatFormatting.GRAY).append(roleText));
        }
    }

    @Override
    public ResourceLocation getUid() {
        return ArchCraftModern.rl("sawbench_sides");
    }
}
