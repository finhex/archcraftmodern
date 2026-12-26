package com.archcraftmodern.command;

import com.archcraftmodern.ArchCraftModern;
import com.archcraftmodern.config.ArchConfig;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.List;
import java.util.Locale;

/**
 * Clean Survival-safe ArchCraft command:
 * - /archmode [auto|hand] : Switch placementMode between AUTO (default) and HAND, saved to config.
 * (No debug commands are registered in-game.)
 */
@EventBusSubscriber(modid = ArchCraftModern.MOD_ID)
public final class ArchDebugCommand {
    private static final List<String> MODE_SUGGESTIONS = List.of("auto", "hand");

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
            Commands.literal("archmode")
                .executes(ctx -> showMode(ctx.getSource()))
                .then(Commands.argument("mode", StringArgumentType.word())
                    .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(MODE_SUGGESTIONS, builder))
                    .executes(ctx -> setPlacementMode(ctx.getSource(), StringArgumentType.getString(ctx, "mode")))
                )
        );
    }

    private static int showMode(CommandSourceStack src) {
        src.sendSuccess(() -> Component.literal("§b[ArchCraft] §7Placement mode: §e" + ArchConfig.getPlacementMode().name()), false);
        return 1;
    }

    private static int setPlacementMode(CommandSourceStack src, String modeStr) {
        String lower = modeStr.toLowerCase(Locale.ROOT);
        ArchConfig.PlacementMode target = switch (lower) {
            case "auto" -> ArchConfig.PlacementMode.AUTO;
            case "hand" -> ArchConfig.PlacementMode.HAND;
            default -> null;
        };
        if (target == null) {
            src.sendFailure(Component.literal("Invalid mode. Use 'auto' or 'hand'."));
            return 0;
        }
        ArchConfig.PLACEMENT_MODE.set(target);
        ArchConfig.PLACEMENT_MODE.save();
        src.sendSuccess(() -> Component.literal("§a[ArchCraft] §7Placement mode set to §e" + target.name()), false);
        return 1;
    }

    private ArchDebugCommand() {}
}
