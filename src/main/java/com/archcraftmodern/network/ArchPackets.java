package com.archcraftmodern.network;

import com.archcraftmodern.block.ArchBlock;
import com.archcraftmodern.block.ArchPlacement;
import com.archcraftmodern.client.ArchClientHooks;
import com.archcraftmodern.item.ArchitectsBrushItem;
import com.archcraftmodern.item.ArchitectsCopierItem;
import com.archcraftmodern.item.ArchitectsWrenchItem;
import com.archcraftmodern.item.BlockSettingsData;
import com.archcraftmodern.item.CopiedBlockData;
import com.archcraftmodern.item.ToolStorage;
import com.archcraftmodern.menu.SawbenchMenu;
import com.archcraftmodern.menu.ToolPouchMenu;
import com.archcraftmodern.menu.ToolWorkbenchMenu;
import com.archcraftmodern.registry.ArchDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ArchPackets {
    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(
            SelectShapePayload.TYPE,
            SelectShapePayload.STREAM_CODEC,
            ArchPackets::handleSelectShape
        );
        registrar.playToServer(
            PlacementRotationPayload.TYPE,
            PlacementRotationPayload.STREAM_CODEC,
            ArchPackets::handlePlacementRotation
        );
        registrar.playToServer(
            BrushSettingsPayload.TYPE,
            BrushSettingsPayload.STREAM_CODEC,
            ArchPackets::handleBrushSettings
        );
        registrar.playToServer(
            OpenToolUiPayload.TYPE,
            OpenToolUiPayload.STREAM_CODEC,
            ArchPackets::handleOpenToolUi
        );
        registrar.playToServer(
            ClearCopierPayload.TYPE,
            ClearCopierPayload.STREAM_CODEC,
            ArchPackets::handleClearCopier
        );
        registrar.playToServer(
            CopierOrientPayload.TYPE,
            CopierOrientPayload.STREAM_CODEC,
            ArchPackets::handleCopierOrient
        );
        registrar.playToServer(
            BlockPresetOrientPayload.TYPE,
            BlockPresetOrientPayload.STREAM_CODEC,
            ArchPackets::handleBlockPresetOrient
        );
        registrar.playToServer(
            ToolWorkbenchActionPayload.TYPE,
            ToolWorkbenchActionPayload.STREAM_CODEC,
            ArchPackets::handleToolWorkbenchAction
        );
        registrar.playToClient(
            SyncToolSettingsPayload.TYPE,
            SyncToolSettingsPayload.STREAM_CODEC,
            ArchPackets::handleSyncToolSettings
        );
    }

    private static void handleSelectShape(SelectShapePayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player().containerMenu instanceof SawbenchMenu menu) {
                menu.selectShape(payload.shapeId());
            }
        });
    }

    private static void handlePlacementRotation(PlacementRotationPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ArchPlacement.setPlayerSpinOffset(ctx.player().getUUID(), payload.spinOffset());
            ArchPlacement.setPlayerFaceMode(ctx.player().getUUID(), payload.faceMode());
            for (InteractionHand h : InteractionHand.values()) {
                ItemStack s = ctx.player().getItemInHand(h);
                if (s.getItem() instanceof ArchitectsWrenchItem) {
                    s.remove(ArchDataComponents.BLOCK_SETTINGS.get());
                }
            }
        });
    }

    private static void handleBrushSettings(BrushSettingsPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ArchPlacement.setPlayerBrushTransform(ctx.player().getUUID(), payload.textureTransform());
            for (InteractionHand h : InteractionHand.values()) {
                ItemStack s = ctx.player().getItemInHand(h);
                if (s.getItem() instanceof ArchitectsBrushItem) {
                    s.remove(ArchDataComponents.BLOCK_SETTINGS.get());
                }
            }
        });
    }

    private static void handleOpenToolUi(OpenToolUiPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer serverPlayer)) return;
            InteractionHand hand = payload.mainHand() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            ItemStack held = serverPlayer.getItemInHand(hand);
            if (!ToolStorage.hasBlockSlot(held)) {
                // Fallback: check the opposite hand in case player switched right as packet arrived
                hand = ToolStorage.oppositeHand(hand);
                held = serverPlayer.getItemInHand(hand);
                if (!ToolStorage.hasBlockSlot(held)) return;
            }
            final InteractionHand targetHand = hand;
            final Component title = held.getHoverName();
            serverPlayer.openMenu(
                new SimpleMenuProvider(
                    (id, inv, p) -> new ToolPouchMenu(id, inv, targetHand),
                    title
                ),
                buf -> buf.writeBoolean(targetHand == InteractionHand.MAIN_HAND)
            );
        });
    }

    private static void handleClearCopier(ClearCopierPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            InteractionHand hand = payload.mainHand() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            ItemStack held = ctx.player().getItemInHand(hand);
            if (!(held.getItem() instanceof ArchitectsCopierItem)) {
                hand = ToolStorage.oppositeHand(hand);
                held = ctx.player().getItemInHand(hand);
                if (!(held.getItem() instanceof ArchitectsCopierItem)) return;
            }
            ArchitectsCopierItem.setCopiedData(held, null);
            ctx.player().inventoryMenu.broadcastChanges();
            ctx.player().displayClientMessage(
                Component.literal("Architect's Copier: Cleared copied block data").withStyle(ChatFormatting.YELLOW),
                true
            );
        });
    }

    private static void handleCopierOrient(CopierOrientPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            InteractionHand hand = payload.mainHand() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            ItemStack held = ctx.player().getItemInHand(hand);
            if (!(held.getItem() instanceof ArchitectsCopierItem)) {
                hand = ToolStorage.oppositeHand(hand);
                held = ctx.player().getItemInHand(hand);
                if (!(held.getItem() instanceof ArchitectsCopierItem)) return;
            }
            CopiedBlockData cur = ArchitectsCopierItem.getCopiedData(held);
            if (cur == null) return;
            CopiedBlockData updated = new CopiedBlockData(
                cur.shapeId(),
                cur.mimicState(),
                cur.secondaryMimicState(),
                payload.attachFace(),
                payload.spin() & 3,
                cur.textureTransform()
            );
            ArchitectsCopierItem.setCopiedData(held, updated);
            ctx.player().inventoryMenu.broadcastChanges();
        });
    }

    private static void handleBlockPresetOrient(BlockPresetOrientPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            InteractionHand hand = payload.mainHand() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            ItemStack held = ctx.player().getItemInHand(hand);
            if (!(held.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ArchBlock)) {
                hand = ToolStorage.oppositeHand(hand);
                held = ctx.player().getItemInHand(hand);
                if (!(held.getItem() instanceof BlockItem bi2 && bi2.getBlock() instanceof ArchBlock)) return;
            }
            BlockSettingsData prev = held.get(ArchDataComponents.BLOCK_SETTINGS.get());
            int tex = prev != null ? prev.textureTransform() : 0;
            BlockSettingsData next = payload.lockOrientation()
                ? new BlockSettingsData(true, payload.attachFace(), payload.spin() & 3, tex)
                : new BlockSettingsData(false, Direction.DOWN, payload.spin() & 3, tex);
            if (next.isDefault()) {
                held.remove(ArchDataComponents.BLOCK_SETTINGS.get());
            } else {
                held.set(ArchDataComponents.BLOCK_SETTINGS.get(), next);
            }
            ctx.player().inventoryMenu.broadcastChanges();
        });
    }

    private static void handleToolWorkbenchAction(ToolWorkbenchActionPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player().containerMenu instanceof ToolWorkbenchMenu menu) {
                menu.handleUiAction(ctx.player(), payload.action());
            }
        });
    }

    private static void handleSyncToolSettings(SyncToolSettingsPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() ->
            ArchClientHooks.onClientSyncToolSettings(
                payload.syncRotation(),
                payload.spinOffset(),
                payload.faceMode(),
                payload.syncBrush(),
                payload.brushTransform()
            )
        );
    }

    private ArchPackets() {}
}
