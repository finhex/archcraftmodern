package com.archcraftmodern.client;

import com.archcraftmodern.ArchCraftModern;
import com.archcraftmodern.block.ArchBlock;
import com.archcraftmodern.block.ArchBlockEntity;
import com.archcraftmodern.block.ArchPlacement;
import com.archcraftmodern.client.model.ArchItemRenderer;
import com.archcraftmodern.client.model.ArchObjGeometryLoader;
import com.archcraftmodern.client.model.ArchQuadCache;
import com.archcraftmodern.client.model.ArchSmoothShaderRenderer;
import com.archcraftmodern.client.screen.SawbenchScreen;
import com.archcraftmodern.client.screen.ToolPouchScreen;
import com.archcraftmodern.client.screen.ToolWorkbenchScreen;
import com.archcraftmodern.config.ArchConfig;
import com.archcraftmodern.item.ArchitectsBrushItem;
import com.archcraftmodern.item.ArchitectsCopierItem;
import com.archcraftmodern.item.ArchitectsWrenchItem;
import com.archcraftmodern.item.BlockSettingsData;
import com.archcraftmodern.item.CopiedBlockData;
import com.archcraftmodern.item.ToolStorage;
import com.archcraftmodern.network.BlockPresetOrientPayload;
import com.archcraftmodern.network.BrushSettingsPayload;
import com.archcraftmodern.network.ClearCopierPayload;
import com.archcraftmodern.network.CopierOrientPayload;
import com.archcraftmodern.network.OpenToolUiPayload;
import com.archcraftmodern.network.PlacementRotationPayload;
import com.archcraftmodern.registry.ArchDataComponents;
import com.archcraftmodern.registry.ArchShapeRegistry;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.extensions.common.IClientBlockExtensions;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@EventBusSubscriber(modid = ArchCraftModern.MOD_ID, value = Dist.CLIENT)
public final class ArchClientEvents {

    /** Tap R to rotate/reverse placement preview (+90 / +180 Reversed / +270 / Auto); Shift+R resets both to Auto. */
    public static final KeyMapping KEY_ROTATE_PLACEMENT = new KeyMapping(
        "key.archcraftmodern.rotate_placement",
        InputConstants.Type.KEYSYM,
        GLFW.GLFW_KEY_R,
        "key.categories.archcraftmodern"
    );

    /** Tap G to cycle placement side/axis (or Brush Flip); Shift+G resets. */
    public static final KeyMapping KEY_CYCLE_FACE = new KeyMapping(
        "key.archcraftmodern.cycle_face",
        InputConstants.Type.KEYSYM,
        GLFW.GLFW_KEY_G,
        "key.categories.archcraftmodern"
    );

    /** Dedicated Reset button ([X]) to reset Wrench/Block orientation, Texture Brush settings, or clear Copier data. */
    public static final KeyMapping KEY_RESET_TOOL = new KeyMapping(
        "key.archcraftmodern.reset_tool",
        InputConstants.Type.KEYSYM,
        GLFW.GLFW_KEY_X,
        "key.categories.archcraftmodern"
    );

    /** Hold Shift + press [V] while holding Architect's Copier to open its 1-Stack Block Slot UI. */
    public static final KeyMapping KEY_OPEN_TOOL_UI = new KeyMapping(
        "key.archcraftmodern.open_tool_ui",
        InputConstants.Type.KEYSYM,
        GLFW.GLFW_KEY_V,
        "key.categories.archcraftmodern"
    );

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(KEY_ROTATE_PLACEMENT);
        event.register(KEY_CYCLE_FACE);
        event.register(KEY_RESET_TOOL);
        event.register(KEY_OPEN_TOOL_UI);
    }

    @SubscribeEvent
    public static void onRegisterGeometryLoaders(ModelEvent.RegisterGeometryLoaders event) {
        event.register(ArchCraftModern.rl("dynamic_obj"), ArchObjGeometryLoader.INSTANCE);
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ArchShapeRegistry.ARCH_BLOCK_ENTITY.get(), ArchSmoothShaderRenderer::new);
    }

    @SubscribeEvent
    public static void onModelBakingCompleted(ModelEvent.BakingCompleted event) {
        ArchQuadCache.invalidateAll();
    }

    @SubscribeEvent
    public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) rm -> ArchQuadCache.invalidateAll());
    }

    @SubscribeEvent
    public static void onRegisterScreens(RegisterMenuScreensEvent event) {
        event.register(ArchShapeRegistry.SAWBENCH_MENU.get(), SawbenchScreen::new);
        event.register(ArchShapeRegistry.TOOL_POUCH_MENU.get(), ToolPouchScreen::new);
        event.register(ArchShapeRegistry.TOOL_WORKBENCH_MENU.get(), ToolWorkbenchScreen::new);
    }

    @SubscribeEvent
    public static void onRegisterClientExtensions(RegisterClientExtensionsEvent event) {
        Block[] allShapes = ArchShapeRegistry.all().stream()
            .map(s -> s.block().get())
            .toArray(Block[]::new);

        event.registerBlock(new IClientBlockExtensions() {
            @Override
            public boolean addHitEffects(BlockState state, Level level, HitResult target, ParticleEngine manager) {
                if (!(level instanceof ClientLevel clientLevel) || !(target instanceof BlockHitResult bhr)) {
                    return false;
                }
                BlockPos pos = bhr.getBlockPos();
                if (!(level.getBlockEntity(pos) instanceof ArchBlockEntity be)) {
                    return false;
                }
                BlockState mimic = be.getMimicState();
                Direction side = bhr.getDirection();
                RandomSource rand = level.getRandom();
                AABB box = state.getShape(level, pos).isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : state.getShape(level, pos).bounds();
                double x = pos.getX() + rand.nextDouble() * (box.maxX - box.minX - 0.2) + 0.1 + box.minX;
                double y = pos.getY() + rand.nextDouble() * (box.maxY - box.minY - 0.2) + 0.1 + box.minY;
                double z = pos.getZ() + rand.nextDouble() * (box.maxZ - box.minZ - 0.2) + 0.1 + box.minZ;
                if (side == Direction.DOWN) y = pos.getY() + box.minY - 0.1;
                if (side == Direction.UP) y = pos.getY() + box.maxY + 0.1;
                if (side == Direction.NORTH) z = pos.getZ() + box.minZ - 0.1;
                if (side == Direction.SOUTH) z = pos.getZ() + box.maxZ + 0.1;
                if (side == Direction.WEST) x = pos.getX() + box.minX - 0.1;
                if (side == Direction.EAST) x = pos.getX() + box.maxX + 0.1;

                manager.add(new TerrainParticle(clientLevel, x, y, z, 0.0, 0.0, 0.0, mimic, pos).setPower(0.2F).scale(0.6F));
                return true;
            }

            @Override
            public boolean addDestroyEffects(BlockState state, Level level, BlockPos pos, ParticleEngine manager) {
                if (!(level instanceof ClientLevel clientLevel)) {
                    return false;
                }
                if (!(level.getBlockEntity(pos) instanceof ArchBlockEntity be)) {
                    return false;
                }
                BlockState mimic = be.getMimicState();
                VoxelShape shape = state.getShape(level, pos);
                shape.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> {
                    double dx = Math.min(1.0, maxX - minX);
                    double dy = Math.min(1.0, maxY - minY);
                    double dz = Math.min(1.0, maxZ - minZ);
                    int nx = Math.max(2, Mth.ceil(dx / 0.25));
                    int ny = Math.max(2, Mth.ceil(dy / 0.25));
                    int nz = Math.max(2, Mth.ceil(dz / 0.25));
                    for (int ix = 0; ix < nx; ix++) {
                        for (int iy = 0; iy < ny; iy++) {
                            for (int iz = 0; iz < nz; iz++) {
                                double ox = (ix + 0.5) / nx;
                                double oy = (iy + 0.5) / ny;
                                double oz = (iz + 0.5) / nz;
                                double px = ox * dx + minX;
                                double py = oy * dy + minY;
                                double pz = oz * dz + minZ;
                                manager.add(new TerrainParticle(
                                    clientLevel,
                                    pos.getX() + px,
                                    pos.getY() + py,
                                    pos.getZ() + pz,
                                    ox - 0.5,
                                    oy - 0.5,
                                    oz - 0.5,
                                    mimic,
                                    pos
                                ));
                            }
                        }
                    }
                });
                return true;
            }
        }, allShapes);

        Item[] allItems = ArchShapeRegistry.all().stream()
            .map(s -> s.item().get())
            .toArray(Item[]::new);

        event.registerItem(new IClientItemExtensions() {
            private ArchItemRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) {
                    Minecraft mc = Minecraft.getInstance();
                    renderer = new ArchItemRenderer(mc.getBlockEntityRenderDispatcher(), mc.getEntityModels());
                }
                return renderer;
            }
        }, allItems);
    }

    @SubscribeEvent
    public static void onRegisterBlockColors(RegisterColorHandlersEvent.Block event) {
        Block[] allShapes = ArchShapeRegistry.all().stream()
            .map(s -> s.block().get())
            .toArray(Block[]::new);

        event.register((state, level, pos, tintIndex) -> {
            if (level != null && pos != null && level.getBlockEntity(pos) instanceof ArchBlockEntity be) {
                return Minecraft.getInstance().getBlockColors().getColor(be.getMimicState(), level, pos, tintIndex);
            }
            return -1;
        }, allShapes);
    }

    @SubscribeEvent
    public static void onRegisterItemColors(RegisterColorHandlersEvent.Item event) {
        var allItems = ArchShapeRegistry.all().stream()
            .map(s -> s.item().get())
            .toArray(net.minecraft.world.item.Item[]::new);

        event.register((stack, tintIndex) -> {
            BlockState mimic = stack.get(ArchDataComponents.MIMIC_STATE.get());
            if (mimic != null && !mimic.isAir()) {
                int itemTint = Minecraft.getInstance().getItemColors().getColor(new ItemStack(mimic.getBlock()), tintIndex);
                if (itemTint != -1) {
                    return itemTint;
                }
                return Minecraft.getInstance().getBlockColors().getColor(mimic, null, null, tintIndex);
            }
            return -1;
        }, allItems);
    }

    @EventBusSubscriber(modid = ArchCraftModern.MOD_ID, value = Dist.CLIENT)
    public static final class GameEvents {
        private static boolean rotationConfigLoaded = false;

        private enum HeldKind { NONE, ARCH_BLOCK, WRENCH, BRUSH, COPIER }

        private record HeldTool(HeldKind kind, InteractionHand hand, ItemStack stack, ArchBlock archBlock) {}

        private static HeldTool resolveHeldTool(Player player) {
            ItemStack main = player.getMainHandItem();
            if (main.getItem() instanceof BlockItem b && b.getBlock() instanceof ArchBlock arch) {
                return new HeldTool(HeldKind.ARCH_BLOCK, InteractionHand.MAIN_HAND, main, arch);
            }
            if (main.getItem() instanceof ArchitectsWrenchItem) {
                return new HeldTool(HeldKind.WRENCH, InteractionHand.MAIN_HAND, main, null);
            }
            if (main.getItem() instanceof ArchitectsBrushItem) {
                return new HeldTool(HeldKind.BRUSH, InteractionHand.MAIN_HAND, main, null);
            }
            if (main.getItem() instanceof ArchitectsCopierItem) {
                return new HeldTool(HeldKind.COPIER, InteractionHand.MAIN_HAND, main, null);
            }
            ItemStack off = player.getOffhandItem();
            if (off.getItem() instanceof BlockItem b && b.getBlock() instanceof ArchBlock arch) {
                return new HeldTool(HeldKind.ARCH_BLOCK, InteractionHand.OFF_HAND, off, arch);
            }
            if (off.getItem() instanceof ArchitectsWrenchItem) {
                return new HeldTool(HeldKind.WRENCH, InteractionHand.OFF_HAND, off, null);
            }
            if (off.getItem() instanceof ArchitectsBrushItem) {
                return new HeldTool(HeldKind.BRUSH, InteractionHand.OFF_HAND, off, null);
            }
            if (off.getItem() instanceof ArchitectsCopierItem) {
                return new HeldTool(HeldKind.COPIER, InteractionHand.OFF_HAND, off, null);
            }
            return new HeldTool(HeldKind.NONE, InteractionHand.MAIN_HAND, ItemStack.EMPTY, null);
        }

        private static void applyAndSaveRotation(Minecraft mc, int nextSpin, int nextFace) {
            int cleanSpin = nextSpin & 3;
            int cleanFace = Math.floorMod(nextFace, 7);
            if (mc.player != null) {
                ArchPlacement.setPlayerSpinOffset(mc.player.getUUID(), cleanSpin);
                ArchPlacement.setPlayerFaceMode(mc.player.getUUID(), cleanFace);
                if (mc.getConnection() != null) {
                    PacketDistributor.sendToServer(new PlacementRotationPayload(cleanSpin, cleanFace));
                }
            }
            ArchConfig.saveRotationConfig(cleanFace, cleanSpin);
        }

        private static void applyAndSaveBrush(Minecraft mc, int nextRot, int nextFlip) {
            int cleanRot = nextRot & 3;
            int cleanFlip = Math.floorMod(nextFlip, 3);
            int packed = cleanRot | (cleanFlip << 2);
            if (mc.player != null) {
                ArchPlacement.setPlayerBrushTransform(mc.player.getUUID(), packed);
                if (mc.getConnection() != null) {
                    PacketDistributor.sendToServer(new BrushSettingsPayload(packed));
                }
            }
            ArchConfig.saveBrushConfig(cleanRot, cleanFlip);
        }

        /**
         * Pre-placement, Wrench, Texture Brush, and Copier hotkeys:
         * - [R] rotate, [G] side/flip, [X] reset/clear, [Shift+V] open 1-Stack Tool Slot UI for ANY Architect tool!
         */
        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null) return;

            // Restore saved [G]/[R] Wrench & Brush configs once on join and sync to server
            if (!rotationConfigLoaded && mc.getConnection() != null) {
                rotationConfigLoaded = true;
                int savedFace = ArchConfig.getSavedFaceMode();
                int savedSpin = ArchConfig.getSavedSpinOffset();
                ArchPlacement.setPlayerFaceMode(mc.player.getUUID(), savedFace);
                ArchPlacement.setPlayerSpinOffset(mc.player.getUUID(), savedSpin);
                PacketDistributor.sendToServer(new PlacementRotationPayload(savedSpin, savedFace));

                int savedBrush = (ArchConfig.getSavedBrushRot() & 3) | (ArchConfig.getSavedBrushFlip() << 2);
                ArchPlacement.setPlayerBrushTransform(mc.player.getUUID(), savedBrush);
                PacketDistributor.sendToServer(new BrushSettingsPayload(savedBrush));
            }

            if (mc.screen != null) return;
            HeldTool tool = resolveHeldTool(mc.player);
            boolean holdingSupported = tool.kind() != HeldKind.NONE;
            String prefix = switch (tool.kind()) {
                case WRENCH -> "Wrench";
                case BRUSH -> "Texture Brush";
                case COPIER -> "Copier";
                default -> "Placement";
            };
            boolean resetCombo = mc.player.isShiftKeyDown() || Screen.hasControlDown();

            while (KEY_OPEN_TOOL_UI.consumeClick()) {
                if (tool.kind() == HeldKind.COPIER && mc.player.isShiftKeyDown() && mc.getConnection() != null) {
                    PacketDistributor.sendToServer(new OpenToolUiPayload(tool.hand() == InteractionHand.MAIN_HAND));
                }
            }

            while (KEY_ROTATE_PLACEMENT.consumeClick()) {
                if (!holdingSupported) continue;
                if (tool.kind() == HeldKind.COPIER) {
                    CopiedBlockData copied = ArchitectsCopierItem.getCopiedData(tool.stack());
                    if (copied == null) {
                        mc.player.displayClientMessage(Component.literal("Copier: Shift+RMB an ArchBlock to copy first"), true);
                        continue;
                    }
                    Direction nextFace = resetCombo ? Direction.DOWN : copied.attachFace();
                    int nextSpin = resetCombo ? 0 : ((copied.spin() + 1) & 3);
                    CopiedBlockData updated = new CopiedBlockData(
                        copied.shapeId(),
                        copied.mimicState(),
                        copied.secondaryMimicState(),
                        nextFace,
                        nextSpin,
                        copied.textureTransform()
                    );
                    ArchitectsCopierItem.setCopiedData(tool.stack(), updated);
                    if (mc.getConnection() != null) {
                        PacketDistributor.sendToServer(new CopierOrientPayload(tool.hand() == InteractionHand.MAIN_HAND, nextFace, nextSpin));
                    }
                    mc.player.displayClientMessage(Component.literal("Copier Orientation: " + updated.orientationDisplay()), true);
                    continue;
                }
                if (tool.kind() == HeldKind.BRUSH) {
                    int curRot = ArchPlacement.getPlayerBrushRot(mc.player.getUUID());
                    int curFlip = ArchPlacement.getPlayerBrushFlip(mc.player.getUUID());
                    int nextRot = resetCombo ? 0 : ((curRot + 1) & 3);
                    int nextFlip = resetCombo ? 0 : curFlip;
                    applyAndSaveBrush(mc, nextRot, nextFlip);
                    String msg = resetCombo
                        ? "Texture Brush: Reset to 0° / Normal (saved)"
                        : ("Texture Brush: " + ArchBlockEntity.formatTextureTransform(nextRot | (nextFlip << 2)) + " (saved)");
                    mc.player.displayClientMessage(Component.literal(msg), true);
                    continue;
                }
                if (tool.kind() == HeldKind.ARCH_BLOCK) {
                    BlockSettingsData baked = tool.stack().get(ArchDataComponents.BLOCK_SETTINGS.get());
                    boolean curLock = baked != null && baked.lockOrientation();
                    Direction curFace = curLock ? baked.attachFace() : Direction.DOWN;
                    int curSpin = baked != null ? (baked.spin() & 3) : 0;
                    int curTex = baked != null ? baked.textureTransform() : 0;

                    boolean nextLock = !resetCombo && curLock;
                    Direction nextFace = nextLock ? curFace : Direction.DOWN;
                    int nextSpin = resetCombo ? 0 : ((curSpin + 1) & 3);
                    BlockSettingsData updated = new BlockSettingsData(nextLock, nextFace, nextSpin, curTex);
                    if (updated.isDefault()) {
                        tool.stack().remove(ArchDataComponents.BLOCK_SETTINGS.get());
                    } else {
                        tool.stack().set(ArchDataComponents.BLOCK_SETTINGS.get(), updated);
                    }
                    if (mc.getConnection() != null) {
                        PacketDistributor.sendToServer(new BlockPresetOrientPayload(tool.hand() == InteractionHand.MAIN_HAND, nextLock, nextFace, nextSpin));
                    }
                    String msg;
                    if (resetCombo) {
                        msg = "Block Orientation: Reset to Auto (0°)";
                    } else if (nextLock) {
                        msg = "Block Preset: " + ArchPlacement.formatDirectionShort(nextFace) + " / " + (nextSpin * 90) + "°";
                    } else {
                        msg = switch (nextSpin) {
                            case 1 -> "Block Rotation: Auto / +90°";
                            case 2 -> "Block Rotation: Auto / +180° (Reversed)";
                            case 3 -> "Block Rotation: Auto / +270°";
                            default -> "Block Rotation: Auto (0°)";
                        };
                    }
                    mc.player.displayClientMessage(Component.literal(msg), true);
                    continue;
                }
                int currentSpin = ArchPlacement.getPlayerSpinOffset(mc.player.getUUID());
                int currentFace = ArchPlacement.getPlayerFaceMode(mc.player.getUUID());
                int nextSpin = resetCombo ? 0 : ((currentSpin + 1) & 3);
                int nextFace = resetCombo ? 0 : currentFace;
                applyAndSaveRotation(mc, nextSpin, nextFace);

                String msg = resetCombo
                    ? (prefix + " Orientation: Reset to Auto (saved)")
                    : switch (nextSpin) {
                        case 1 -> prefix + " Rotation: +90 deg";
                        case 2 -> prefix + " Rotation: +180 deg (Reversed)";
                        case 3 -> prefix + " Rotation: +270 deg";
                        default -> prefix + " Rotation: Auto (0 deg)";
                    };
                mc.player.displayClientMessage(Component.literal(msg), true);
            }

            while (KEY_CYCLE_FACE.consumeClick()) {
                if (!holdingSupported) continue;
                if (tool.kind() == HeldKind.COPIER) {
                    CopiedBlockData copied = ArchitectsCopierItem.getCopiedData(tool.stack());
                    if (copied == null) {
                        mc.player.displayClientMessage(Component.literal("Copier: Shift+RMB an ArchBlock to copy first"), true);
                        continue;
                    }
                    Direction[] faces = { Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST };
                    int idx = 0;
                    for (int i = 0; i < faces.length; i++) {
                        if (faces[i] == copied.attachFace()) {
                            idx = i;
                            break;
                        }
                    }
                    Direction nextFace = resetCombo ? Direction.DOWN : faces[(idx + 1) % faces.length];
                    int nextSpin = resetCombo ? 0 : (copied.spin() & 3);
                    CopiedBlockData updated = new CopiedBlockData(
                        copied.shapeId(),
                        copied.mimicState(),
                        copied.secondaryMimicState(),
                        nextFace,
                        nextSpin,
                        copied.textureTransform()
                    );
                    ArchitectsCopierItem.setCopiedData(tool.stack(), updated);
                    if (mc.getConnection() != null) {
                        PacketDistributor.sendToServer(new CopierOrientPayload(tool.hand() == InteractionHand.MAIN_HAND, nextFace, nextSpin));
                    }
                    mc.player.displayClientMessage(Component.literal("Copier Side: " + updated.orientationDisplay()), true);
                    continue;
                }
                if (tool.kind() == HeldKind.BRUSH) {
                    int curRot = ArchPlacement.getPlayerBrushRot(mc.player.getUUID());
                    int curFlip = ArchPlacement.getPlayerBrushFlip(mc.player.getUUID());
                    int nextFlip = resetCombo ? 0 : ((curFlip + 1) % 3);
                    int nextRot = resetCombo ? 0 : curRot;
                    applyAndSaveBrush(mc, nextRot, nextFlip);
                    String msg = resetCombo
                        ? "Texture Brush: Reset to 0° / Normal (saved)"
                        : ("Texture Brush: " + ArchBlockEntity.formatTextureTransform(nextRot | (nextFlip << 2)) + " (saved)");
                    mc.player.displayClientMessage(Component.literal(msg), true);
                    continue;
                }
                if (tool.kind() == HeldKind.ARCH_BLOCK) {
                    BlockSettingsData baked = tool.stack().get(ArchDataComponents.BLOCK_SETTINGS.get());
                    boolean curLock = baked != null && baked.lockOrientation();
                    Direction curFace = curLock ? baked.attachFace() : Direction.DOWN;
                    int curSpin = baked != null ? (baked.spin() & 3) : 0;
                    int curTex = baked != null ? baked.textureTransform() : 0;

                    // 7-state side cycle: Auto -> Floor -> Ceiling -> North -> South -> East -> West -> Auto
                    Direction[] faces = { Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST };
                    boolean nextLock;
                    Direction nextFace;
                    int nextSpin;
                    if (resetCombo) {
                        nextLock = false;
                        nextFace = Direction.DOWN;
                        nextSpin = 0;
                    } else if (!curLock) {
                        nextLock = true;
                        nextFace = Direction.DOWN;
                        nextSpin = curSpin;
                    } else {
                        int idx = 0;
                        for (int i = 0; i < faces.length; i++) {
                            if (faces[i] == curFace) {
                                idx = i;
                                break;
                            }
                        }
                        if (idx == faces.length - 1) {
                            nextLock = false;
                            nextFace = Direction.DOWN;
                        } else {
                            nextLock = true;
                            nextFace = faces[idx + 1];
                        }
                        nextSpin = curSpin;
                    }

                    BlockSettingsData updated = new BlockSettingsData(nextLock, nextFace, nextSpin, curTex);
                    if (updated.isDefault()) {
                        tool.stack().remove(ArchDataComponents.BLOCK_SETTINGS.get());
                    } else {
                        tool.stack().set(ArchDataComponents.BLOCK_SETTINGS.get(), updated);
                    }
                    if (mc.getConnection() != null) {
                        PacketDistributor.sendToServer(new BlockPresetOrientPayload(tool.hand() == InteractionHand.MAIN_HAND, nextLock, nextFace, nextSpin));
                    }
                    String msg;
                    if (resetCombo) {
                        msg = "Block Orientation: Reset to Auto (0°)";
                    } else if (nextLock) {
                        msg = "Block Side: " + ArchPlacement.formatDirectionShort(nextFace) + " / " + (nextSpin * 90) + "°";
                    } else {
                        msg = nextSpin != 0
                            ? ("Block Side: Auto / +" + (nextSpin * 90) + "°")
                            : "Block Side: Auto";
                    }
                    mc.player.displayClientMessage(Component.literal(msg), true);
                    continue;
                }
                int currentSpin = ArchPlacement.getPlayerSpinOffset(mc.player.getUUID());
                int currentFace = ArchPlacement.getPlayerFaceMode(mc.player.getUUID());
                int nextFace = resetCombo ? 0 : ((currentFace + 1) % 7);
                int nextSpin = resetCombo ? 0 : currentSpin;
                applyAndSaveRotation(mc, nextSpin, nextFace);

                String msg = resetCombo
                    ? (prefix + " Orientation: Reset to Auto (saved)")
                    : switch (nextFace) {
                        case 1 -> prefix + " Side: Floor (Upright)";
                        case 2 -> prefix + " Side: Ceiling (Upside-Down)";
                        case 3 -> prefix + " Side: North Axis";
                        case 4 -> prefix + " Side: South Axis";
                        case 5 -> prefix + " Side: East Axis";
                        case 6 -> prefix + " Side: West Axis";
                        default -> prefix + " Side: Auto";
                    };
                mc.player.displayClientMessage(Component.literal(msg), true);
            }

            while (KEY_RESET_TOOL.consumeClick()) {
                if (!holdingSupported) continue;
                if (tool.kind() == HeldKind.COPIER) {
                    if (mc.getConnection() != null) {
                        PacketDistributor.sendToServer(new ClearCopierPayload(tool.hand() == InteractionHand.MAIN_HAND));
                    }
                    ArchitectsCopierItem.setCopiedData(tool.stack(), null);
                    mc.player.displayClientMessage(Component.literal("Architect's Copier: Cleared copied block data"), true);
                } else if (tool.kind() == HeldKind.BRUSH) {
                    applyAndSaveBrush(mc, 0, 0);
                    mc.player.displayClientMessage(Component.literal("Texture Brush: Reset to 0° / Normal (saved)"), true);
                } else if (tool.kind() == HeldKind.ARCH_BLOCK) {
                    BlockSettingsData baked = tool.stack().get(ArchDataComponents.BLOCK_SETTINGS.get());
                    int curTex = baked != null ? baked.textureTransform() : 0;
                    BlockSettingsData updated = new BlockSettingsData(false, Direction.DOWN, 0, curTex);
                    if (updated.isDefault()) {
                        tool.stack().remove(ArchDataComponents.BLOCK_SETTINGS.get());
                    } else {
                        tool.stack().set(ArchDataComponents.BLOCK_SETTINGS.get(), updated);
                    }
                    if (mc.getConnection() != null) {
                        PacketDistributor.sendToServer(new BlockPresetOrientPayload(tool.hand() == InteractionHand.MAIN_HAND, false, Direction.DOWN, 0));
                    }
                    mc.player.displayClientMessage(Component.literal("Block Orientation: Reset to Auto (0°)"), true);
                } else {
                    applyAndSaveRotation(mc, 0, 0);
                    mc.player.displayClientMessage(Component.literal(prefix + " Orientation: Reset to Auto (saved)"), true);
                }
            }
        }

        /**
         * Always render the REAL collision wireframe when looking at any ArchBlock — even while holding an ArchBlock
         * (whose raycast uses a clean 6-sided outer placement box so all 6 sides place effortlessly!).
         */
        @SubscribeEvent
        public static void onRenderBlockHighlight(RenderHighlightEvent.Block event) {
            if (!ArchConfig.isShowRealCollisionOutline()) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) return;
            BlockPos pos = event.getTarget().getBlockPos();
            BlockState state = mc.level.getBlockState(pos);
            if (!(state.getBlock() instanceof ArchBlock archBlock)) return;

            VoxelShape realCollision = archBlock.getCollisionShapeForState(state);
            if (realCollision.isEmpty()) return;

            PoseStack poseStack = event.getPoseStack();
            Vec3 cam = event.getCamera().getPosition();
            VertexConsumer vc = event.getMultiBufferSource().getBuffer(RenderType.lines());

            poseStack.pushPose();
            poseStack.translate(pos.getX() - cam.x, pos.getY() - cam.y, pos.getZ() - cam.z);
            PoseStack.Pose pose = poseStack.last();
            realCollision.forAllEdges((x0, y0, z0, x1, y1, z1) ->
                drawLine(pose, vc, (float) x0, (float) y0, (float) z0, (float) x1, (float) y1, (float) z1, 0.0f, 0.0f, 0.0f, 0.4f)
            );
            poseStack.popPose();
            event.setCanceled(true);
        }

        @SubscribeEvent
        public static void onClientLogin(ClientPlayerNetworkEvent.LoggingIn event) {
            rotationConfigLoaded = false;
            ArchSmoothShaderRenderer.clearPendingPlacements();
        }

        @SubscribeEvent
        public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
            rotationConfigLoaded = false;
            ArchPlacement.clearAllPlayerSpinOffsets();
            ArchSmoothShaderRenderer.clearPendingPlacements();
        }

        /**
         * Clean survival-safe client command /archhud:
         * - /archhud       : Toggle the Block/Wrench/Brush placement HUD ON/OFF (OFF by default; saved to config)
         * - /archhud on    : Show the placement HUD and save to config
         * - /archhud off   : Hide the placement HUD and save to config
         */
        @SubscribeEvent
        public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
            event.getDispatcher().register(
                Commands.literal("archhud")
                    .executes(ctx -> setPlacementStatusHud(ctx.getSource(), !ArchConfig.isShowPlacementStatus()))
                    .then(Commands.literal("on").executes(ctx -> setPlacementStatusHud(ctx.getSource(), true)))
                    .then(Commands.literal("off").executes(ctx -> setPlacementStatusHud(ctx.getSource(), false)))
            );
        }

        private static int setPlacementStatusHud(net.minecraft.commands.CommandSourceStack source, boolean enabled) {
            ArchConfig.SHOW_PLACEMENT_STATUS.set(enabled);
            ArchConfig.SHOW_PLACEMENT_STATUS.save();
            source.sendSuccess(
                () -> Component.literal("[ArchCraft] HUD: " + (enabled ? "ON" : "OFF")),
                false
            );
            return 1;
        }

        /**
         * 1. AFTER_BLOCK_ENTITIES: Frame-0 Instant Placement Bridge for freshly placed curved/sloped ArchBlocks
         *    so they appear on frame 0 without waiting for Sodium's async section BER registration!
         * 2. AFTER_TRANSLUCENT_BLOCKS: Shader-safe 3D Translucent Ghost Preview for ArchBlock, Wrench, Brush, and Copier.
         */
        @SubscribeEvent
        public static void onRenderLevelStage(RenderLevelStageEvent event) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null) return;

            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
                if (ArchSmoothShaderRenderer.hasPendingPlacements()) {
                    float pt = event.getPartialTick().getGameTimeDeltaPartialTick(false);
                    ArchSmoothShaderRenderer.renderPendingPlacements(mc, pt, event.getPoseStack(), event.getCamera().getPosition());
                }
                return;
            }

            if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;

            HeldTool tool = resolveHeldTool(mc.player);
            if (tool.kind() == HeldKind.NONE) return;
            if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;

            int spinOffset = ArchPlacement.getPlayerSpinOffset(mc.player.getUUID());
            int faceMode = ArchPlacement.getPlayerFaceMode(mc.player.getUUID());

            BlockState previewState;
            BlockPos renderPos;
            BlockState mimic;
            BlockState previewSecondary = null;
            int previewTexTransform = 0;
            float tintR;
            float tintG;
            float tintB;
            float scale;

            if (tool.kind() == HeldKind.ARCH_BLOCK) {
                ArchBlock archBlock = tool.archBlock();
                BlockPlaceContext placeCtx = new BlockPlaceContext(mc.player, tool.hand(), tool.stack(), hit);
                ArchPlacement.PlacementCheck check = ArchPlacement.checkPlacement(mc.level, placeCtx, archBlock, 0, 0);
                if (check.blockedByBlock()) return;

                previewState = archBlock.defaultBlockState()
                    .setValue(ArchBlock.FACING, check.orientation().attachFace())
                    .setValue(ArchBlock.SPIN, check.orientation().spin());
                renderPos = placeCtx.getClickedPos();
                mimic = tool.stack().get(ArchDataComponents.MIMIC_STATE.get());
                if (mimic == null || mimic.isAir()) {
                    mimic = Blocks.WHITE_CONCRETE.defaultBlockState();
                }
                previewSecondary = tool.stack().get(ArchDataComponents.SECONDARY_MIMIC_STATE.get());
                BlockSettingsData bakedSettings = tool.stack().get(ArchDataComponents.BLOCK_SETTINGS.get());
                if (bakedSettings != null) {
                    previewTexTransform = bakedSettings.textureTransform();
                }

                // Clean white preview when valid to place, red when blocked
                if (check.canPlace()) {
                    tintR = 1.0f;
                    tintG = 1.0f;
                    tintB = 1.0f;
                } else {
                    tintR = 1.0f;
                    tintG = 0.28f;
                    tintB = 0.28f;
                }
                scale = 0.998f;
            } else if (tool.kind() == HeldKind.COPIER) {
                ArchitectsCopierItem.CopierCheck cCheck = ArchitectsCopierItem.computeTarget(
                    mc.level, mc.player, tool.hand(), tool.stack(), hit
                );
                if (cCheck.targetState() == null || cCheck.finalMimic() == null) return;
                if (cCheck.kind() != ArchitectsCopierItem.ActionKind.PLACE
                    && cCheck.kind() != ArchitectsCopierItem.ActionKind.PASTE
                    && cCheck.kind() != ArchitectsCopierItem.ActionKind.NEED_MATERIAL
                    && cCheck.kind() != ArchitectsCopierItem.ActionKind.BLOCKED) {
                    return;
                }
                previewState = cCheck.targetState();
                renderPos = cCheck.targetPos();
                mimic = cCheck.finalMimic();
                previewSecondary = cCheck.finalSecondary();
                previewTexTransform = cCheck.finalTexTransform();
                if (cCheck.canExecute()) {
                    tintR = 0.85f;
                    tintG = 1.0f;
                    tintB = 0.95f;
                } else {
                    tintR = 1.0f;
                    tintG = 0.28f;
                    tintB = 0.28f;
                }
                scale = cCheck.kind() == ArchitectsCopierItem.ActionKind.PASTE ? 1.004f : 0.998f;
            } else if (tool.kind() == HeldKind.BRUSH) {
                // Architect's Texture Brush: live translucent preview of target rotated/flipped texture on ArchBlocks
                BlockPos targetPos = hit.getBlockPos();
                BlockState targetState = mc.level.getBlockState(targetPos);
                if (!(targetState.getBlock() instanceof ArchBlock)) return;
                if (!(mc.level.getBlockEntity(targetPos) instanceof ArchBlockEntity be)) return;

                int targetTex = mc.player.isShiftKeyDown() ? 0 : ArchPlacement.getPlayerBrushTransform(mc.player.getUUID());
                if (be.getTextureTransform() == targetTex) return;

                previewState = targetState;
                renderPos = targetPos;
                mimic = be.getMimicState();
                previewSecondary = be.getSecondaryMimicState();
                if (mimic == null || mimic.isAir()) {
                    mimic = Blocks.WHITE_CONCRETE.defaultBlockState();
                }
                previewTexTransform = targetTex;
                tintR = 1.0f;
                tintG = 1.0f;
                tintB = 1.0f;
                scale = 1.004f;
            } else {
                // Architect's Wrench: show white preview for [G]/[R] rotation or Off-Hand material swap on ArchBlocks
                BlockPos targetPos = hit.getBlockPos();
                BlockState targetState = mc.level.getBlockState(targetPos);
                if (!(targetState.getBlock() instanceof ArchBlock)) return;
                ArchPlacement.WrenchCheck wCheck = ArchPlacement.computeWrenchTarget(
                    mc.level,
                    mc.player,
                    targetPos,
                    hit.getDirection(),
                    hit.getLocation(),
                    targetState,
                    spinOffset,
                    faceMode
                );
                    if (wCheck == null) return;

                    boolean hasChange = wCheck.isMaterialSwap()
                        || wCheck.targetFace() != wCheck.currentFace()
                        || wCheck.targetSpin() != wCheck.currentSpin();
                    if (!hasChange) return;

                    previewState = targetState
                        .setValue(ArchBlock.FACING, wCheck.targetFace())
                        .setValue(ArchBlock.SPIN, wCheck.targetSpin());
                    renderPos = targetPos;

                    if (wCheck.isMaterialSwap() && wCheck.swapMimic() != null) {
                        mimic = wCheck.swapMimic();
                        if (mc.level.getBlockEntity(targetPos) instanceof ArchBlockEntity be) {
                            previewSecondary = be.getSecondaryMimicState();
                            previewTexTransform = be.getTextureTransform();
                        }
                    } else if (mc.level.getBlockEntity(targetPos) instanceof ArchBlockEntity be) {
                        mimic = be.getMimicState();
                        previewSecondary = be.getSecondaryMimicState();
                        previewTexTransform = be.getTextureTransform();
                    } else {
                        mimic = Blocks.WHITE_CONCRETE.defaultBlockState();
                    }
                    if (mimic == null || mimic.isAir()) {
                        mimic = Blocks.WHITE_CONCRETE.defaultBlockState();
                    }

                    if (!wCheck.canApply()) {
                        tintR = 1.0f;
                        tintG = 0.28f;
                        tintB = 0.28f;
                    } else {
                        tintR = 1.0f;
                        tintG = 1.0f;
                        tintB = 1.0f;
                    }
                    scale = 1.004f;
            }

            ModelData.Builder ghostBuilder = ModelData.builder()
                .with(ArchBlockEntity.MIMIC_PROPERTY, mimic)
                .with(ArchBlockEntity.TEXTURE_TRANSFORM_PROPERTY, previewTexTransform);
            if (previewSecondary != null && !previewSecondary.isAir()) {
                ghostBuilder.with(ArchBlockEntity.SECONDARY_MIMIC_PROPERTY, previewSecondary);
            }
            ModelData ghostData = ghostBuilder.build();
            BakedModel bakedModel = mc.getBlockRenderer().getBlockModel(previewState);
            RandomSource rand = RandomSource.create(42L);

            PoseStack poseStack = event.getPoseStack();
            Vec3 cam = event.getCamera().getPosition();
            var bufferSource = mc.renderBuffers().bufferSource();
            RenderType ghostType = Sheets.translucentCullBlockSheet();
            VertexConsumer consumer = bufferSource.getBuffer(ghostType);

            poseStack.pushPose();
            poseStack.translate(renderPos.getX() - cam.x, renderPos.getY() - cam.y, renderPos.getZ() - cam.z);
            poseStack.translate(0.5, 0.5, 0.5);
            poseStack.scale(scale, scale, scale);
            poseStack.translate(-0.5, -0.5, -0.5);

            PoseStack.Pose pose = poseStack.last();
            renderGhostQuads(mc, renderPos, mimic, pose, consumer, bakedModel.getQuads(previewState, null, rand, ghostData, null), tintR, tintG, tintB);
            for (Direction dir : Direction.values()) {
                renderGhostQuads(mc, renderPos, mimic, pose, consumer, bakedModel.getQuads(previewState, dir, rand, ghostData, null), tintR, tintG, tintB);
            }
            poseStack.popPose();
            bufferSource.endBatch(ghostType);
        }

        private static void drawLine(PoseStack.Pose p, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, float r, float g, float b, float a) {
            float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
            float len = Math.max(1e-4f, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
            vc.addVertex(p, x0, y0, z0).setColor(r, g, b, a).setNormal(p, dx / len, dy / len, dz / len);
            vc.addVertex(p, x1, y1, z1).setColor(r, g, b, a).setNormal(p, dx / len, dy / len, dz / len);
        }

        /**
         * Renders the Copier Info HUD whenever holding Architect's Copier,
         * and the optional compact [G]/[R] HUD for ArchBlocks, Wrench, and Brush when /archhud on is active.
         */
        @SubscribeEvent
        public static void onRenderGuiPost(RenderGuiEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null || mc.options.hideGui) return;
            HeldTool tool = resolveHeldTool(mc.player);
            if (tool.kind() == HeldKind.NONE) return;
            if (tool.kind() != HeldKind.COPIER && !ArchConfig.isShowPlacementStatus()) return;
            renderPlacementStatusBar(mc, event.getGuiGraphics(), tool);
        }

        private static void renderPlacementStatusBar(Minecraft mc, GuiGraphics gg, HeldTool tool) {
            if (tool.kind() == HeldKind.COPIER) {
                CopiedBlockData copied = ArchitectsCopierItem.getCopiedData(tool.stack());
                ItemStack slotStack = ToolStorage.getStoredStack(tool.stack());
                String loaded;
                if (mc.player.getAbilities().instabuild && slotStack.isEmpty()) {
                    loaded = "Creative (Exact Copy)";
                } else {
                    loaded = ToolStorage.formatLoadedSummary(mc.player, tool.hand(), tool.stack());
                }
                String line1 = "[Architect's Copier]  |  Loaded: " + loaded + "  |  [Shift+V] Slot";
                String line2 = copied != null
                    ? ("Copied: " + copied.shapeDisplayName() + " (" + copied.materialDisplayName()
                        + ")  |  [G] " + ArchPlacement.formatDirectionShort(copied.attachFace())
                        + "  |  [R] " + ((copied.spin() & 3) * 90) + "°  |  Tex " + copied.textureDisplay())
                    : "Copied: None  |  Shift + Right-Click an ArchBlock to copy";

                String line3;
                int color3 = 0xFFAAAAAA;
                if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
                    ArchitectsCopierItem.CopierCheck check = ArchitectsCopierItem.computeTarget(
                        mc.level, mc.player, tool.hand(), tool.stack(), hit
                    );
                    line3 = check.actionSummary() + " - " + check.statusText();
                    color3 = switch (check.kind()) {
                        case COPY -> 0xFF55FFFF;
                        case PASTE -> 0xFFFFDD66;
                        case PLACE -> 0xFF55FF55;
                        case NEED_COPY -> 0xFFAAAAAA;
                        case NEED_MATERIAL, BLOCKED -> 0xFFFF5555;
                    };
                } else {
                    line3 = copied != null
                        ? "[G] Side  |  [R] Rotate 90°  |  [X] Clear copied data"
                        : "Shift+RMB an ArchBlock to copy  |  [Shift+V] Tool Slot";
                }

                int w1 = mc.font.width(line1);
                int w2 = mc.font.width(line2);
                int w3 = mc.font.width(line3);
                int padX = 5;
                int padY = 3;
                int boxW = Math.max(w1, Math.max(w2, w3)) + padX * 2;
                int boxH = 30 + padY * 2;
                int x = (gg.guiWidth() - boxW) / 2;
                int y = gg.guiHeight() - 78 - boxH;

                int bg = mc.options.getBackgroundColor(0.60F);
                if (bg != 0) {
                    gg.fill(x, y, x + boxW, y + boxH, bg);
                }
                gg.drawString(mc.font, line1, x + (boxW - w1) / 2, y + padY, 0xFF55FFFF, true);
                gg.drawString(mc.font, line2, x + (boxW - w2) / 2, y + padY + 10, copied != null ? 0xFFFFFF55 : 0xFFAAAAAA, true);
                gg.drawString(mc.font, line3, x + (boxW - w3) / 2, y + padY + 20, color3, true);
                return;
            }

            int faceMode = ArchPlacement.getPlayerFaceMode(mc.player.getUUID());
            int spinOffset = ArchPlacement.getPlayerSpinOffset(mc.player.getUUID());
            String modeTag = ArchConfig.getPlacementMode().name();
            boolean manualLock = (faceMode != 0 || spinOffset != 0);

            String heldLabel;
            String gStatus;
            String rStatus;
            String targetLine;
            int color2 = 0xFFAAAAAA;

            if (tool.kind() == HeldKind.ARCH_BLOCK) {
                ArchBlock archBlock = tool.archBlock();
                heldLabel = "[Block: " + archBlock.definition().displayName() + "]";
                BlockSettingsData baked = tool.stack().get(ArchDataComponents.BLOCK_SETTINGS.get());
                boolean isPreset = (baked != null && baked.lockOrientation());
                int blockSpin = (baked != null) ? (baked.spin() & 3) : 0;
                manualLock = isPreset || blockSpin != 0;
                if (isPreset) {
                    modeTag = baked.textureTransform() != 0
                        ? ("PRESET • Tex " + ArchBlockEntity.formatTextureTransform(baked.textureTransform()))
                        : "PRESET";
                } else if (baked != null && baked.textureTransform() != 0) {
                    modeTag = modeTag + " • Tex " + ArchBlockEntity.formatTextureTransform(baked.textureTransform());
                }

                if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
                    BlockPlaceContext ctx = new BlockPlaceContext(mc.player, tool.hand(), tool.stack(), hit);
                    ArchPlacement.PlacementCheck check = ArchPlacement.checkPlacement(mc.level, ctx, archBlock, 0, 0);
                    ArchPlacement.Result res = check.orientation();
                    gStatus = isPreset
                        ? ("[G] " + ArchPlacement.formatDirectionShort(baked.attachFace()))
                        : ("[G] " + ArchPlacement.formatFaceStatus(0, res.attachFace()));
                    rStatus = isPreset
                        ? ("[R] " + (blockSpin * 90) + "°")
                        : ("[R] " + ArchPlacement.formatSpinStatus(blockSpin, res.spin()));
                    String dest = ArchPlacement.formatDirectionShort(res.attachFace()) + "/" + ((res.spin() & 3) * 90) + "°";
                    if (check.canPlace()) {
                        targetLine = "Place -> " + dest + " (" + res.stepUsed() + ") - Ready";
                        color2 = 0xFFFFFFFF;
                    } else {
                        targetLine = "Place -> " + dest + " - " + check.statusText();
                        color2 = 0xFFFF5555;
                    }
                } else if (isPreset) {
                    gStatus = "[G] " + ArchPlacement.formatDirectionShort(baked.attachFace());
                    rStatus = "[R] " + (blockSpin * 90) + "°";
                    targetLine = "[G] Side | [R] Rotate | [X] Reset Auto";
                } else {
                    gStatus = "[G] Auto";
                    rStatus = "[R] " + ArchPlacement.formatSpinOffsetShort(blockSpin);
                    targetLine = manualLock
                        ? "Shift+G/R or [X] to Reset | /archhud off"
                        : ("Aim at block to place (" + modeTag + ")");
                }
            } else if (tool.kind() == HeldKind.BRUSH) {
                int brushRot = ArchPlacement.getPlayerBrushRot(mc.player.getUUID());
                int brushFlip = ArchPlacement.getPlayerBrushFlip(mc.player.getUUID());
                int brushTarget = brushRot | (brushFlip << 2);
                manualLock = (brushTarget != 0);
                heldLabel = "[Texture Brush]";
                gStatus = "[G] " + ArchPlacement.formatBrushFlipShort(brushFlip);
                rStatus = "[R] " + (brushRot * 90) + "°";
                modeTag = "[X] Reset";

                if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
                    BlockPos targetPos = hit.getBlockPos();
                    BlockState targetState = mc.level.getBlockState(targetPos);
                    if (targetState.getBlock() instanceof ArchBlock && mc.level.getBlockEntity(targetPos) instanceof ArchBlockEntity be) {
                        int cur = be.getTextureTransform();
                        boolean resetBlock = mc.player.isShiftKeyDown();
                        int nextTex = resetBlock ? 0 : brushTarget;
                        if (cur == nextTex) {
                            targetLine = resetBlock
                                ? "Block texture is already 0°"
                                : "Press [R] rotate, [G] flip, or [X] reset";
                            color2 = 0xFFAAAAAA;
                        } else if (resetBlock) {
                            targetLine = "Reset Texture: " + ArchBlockEntity.formatTextureTransform(cur) + " -> 0° - Ready";
                            color2 = 0xFFFFDD66;
                        } else {
                            targetLine = "Apply Texture: " + ArchBlockEntity.formatTextureTransform(cur)
                                + " -> " + ArchBlockEntity.formatTextureTransform(nextTex) + " - Ready";
                            color2 = 0xFFFFFFFF;
                        }
                    } else {
                        targetLine = manualLock
                            ? "Aim at ArchBlock | [X] Reset | /archhud off"
                            : "Aim at ArchBlock (Press [R] rotate or [G] flip)";
                    }
                } else {
                    targetLine = manualLock
                        ? "[X] Reset | /archhud off"
                        : "Aim at ArchBlock (Press [R] rotate or [G] flip)";
                }
            } else {
                heldLabel = "[Wrench]";
                if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
                    BlockPos targetPos = hit.getBlockPos();
                    BlockState targetState = mc.level.getBlockState(targetPos);
                    if (targetState.getBlock() instanceof ArchBlock) {
                        ArchPlacement.WrenchCheck wCheck = ArchPlacement.computeWrenchTarget(
                            mc.level, mc.player, targetPos, hit.getDirection(), hit.getLocation(), targetState, spinOffset, faceMode
                        );
                        if (wCheck != null) {
                            gStatus = "[G] " + ArchPlacement.formatFaceStatus(faceMode, wCheck.targetFace());
                            rStatus = "[R] " + ArchPlacement.formatSpinStatus(spinOffset, wCheck.targetSpin());
                            boolean hasChange = wCheck.isMaterialSwap()
                                || wCheck.targetFace() != wCheck.currentFace()
                                || wCheck.targetSpin() != wCheck.currentSpin();
                            if (!wCheck.canApply()) {
                                targetLine = "Rotate Blocked - " + wCheck.statusText();
                                color2 = 0xFFFF5555;
                            } else if (wCheck.isMaterialSwap()) {
                                targetLine = wCheck.stepUsed() + " - Ready";
                                color2 = 0xFFFFDD66;
                            } else if (!hasChange) {
                                targetLine = "Press [R] to rotate or [G] to change side";
                                color2 = 0xFFAAAAAA;
                            } else {
                                String fromStr = ArchPlacement.formatDirectionShort(wCheck.currentFace()) + "/" + (wCheck.currentSpin() * 90) + "°";
                                String toStr = ArchPlacement.formatDirectionShort(wCheck.targetFace()) + "/" + (wCheck.targetSpin() * 90) + "°";
                                targetLine = "Rotate: " + fromStr + " -> " + toStr + " - Ready";
                                color2 = 0xFFFFFFFF;
                            }
                        } else {
                            gStatus = "[G] " + ArchPlacement.formatFaceModeShort(faceMode);
                            rStatus = "[R] " + ArchPlacement.formatSpinOffsetShort(spinOffset);
                            targetLine = "Aim at ArchBlock to rotate";
                        }
                    } else {
                        gStatus = "[G] " + ArchPlacement.formatFaceModeShort(faceMode);
                        rStatus = "[R] " + ArchPlacement.formatSpinOffsetShort(spinOffset);
                        targetLine = manualLock
                            ? "Aim at ArchBlock | [X] Reset | /archhud off"
                            : "Aim at ArchBlock (Press [R] or [G])";
                    }
                } else {
                    gStatus = "[G] " + ArchPlacement.formatFaceModeShort(faceMode);
                    rStatus = "[R] " + ArchPlacement.formatSpinOffsetShort(spinOffset);
                    targetLine = manualLock
                        ? "[X] Reset | /archhud off"
                        : "Aim at ArchBlock (Press [R] or [G])";
                }
            }

            // Exact Vanilla Actionbar / Subtitle HUD styling (native 1.0x pixel font, Vanilla options background opacity)
            String line1 = heldLabel + " | " + gStatus + " | " + rStatus + " | " + modeTag;
            int w1 = mc.font.width(line1);
            int w2 = mc.font.width(targetLine);
            int padX = 4;
            int padY = 2;
            int boxW = Math.max(w1, w2) + padX * 2;
            int boxH = 20 + padY * 2;
            int x = (gg.guiWidth() - boxW) / 2;
            int y = gg.guiHeight() - 78 - boxH;

            int bg = mc.options.getBackgroundColor(0.55F);
            if (bg != 0) {
                gg.fill(x, y, x + boxW, y + boxH, bg);
            }
            int color1 = manualLock ? 0xFFFFFF55 : 0xFFFFFFFF;
            gg.drawString(mc.font, line1, x + (boxW - w1) / 2, y + padY, color1, true);
            gg.drawString(mc.font, targetLine, x + (boxW - w2) / 2, y + padY + 10, color2, true);
        }

        private static void renderGhostQuads(
            Minecraft mc,
            BlockPos placePos,
            BlockState mimic,
            PoseStack.Pose pose,
            VertexConsumer consumer,
            List<BakedQuad> quads,
            float tintR,
            float tintG,
            float tintB
        ) {
            if (quads.isEmpty() || mc.level == null) return;
            final float ghostAlpha = 0.50f;
            final int packedLight = LevelRenderer.getLightColor(mc.level, placePos);
            final int[] lightmap = new int[]{packedLight, packedLight, packedLight, packedLight};

            for (BakedQuad quad : quads) {
                float r = tintR;
                float g = tintG;
                float b = tintB;
                if (quad.isTinted()) {
                    int color = mc.getBlockColors().getColor(mimic, mc.level, placePos, quad.getTintIndex());
                    if (color != -1) {
                        r *= ((color >> 16) & 0xFF) / 255.0f;
                        g *= ((color >> 8) & 0xFF) / 255.0f;
                        b *= (color & 0xFF) / 255.0f;
                    }
                }
                float shade = mc.level.getShade(quad.getDirection(), quad.isShade());
                float[] brightness = new float[]{shade, shade, shade, shade};
                consumer.putBulkData(
                    pose,
                    quad,
                    brightness,
                    r,
                    g,
                    b,
                    ghostAlpha,
                    lightmap,
                    OverlayTexture.NO_OVERLAY,
                    true
                );
            }
        }
    }
}
