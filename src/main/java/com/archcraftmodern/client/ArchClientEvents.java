package com.archcraftmodern.client;

import com.archcraftmodern.ArchCraftModern;
import com.archcraftmodern.block.ArchBlock;
import com.archcraftmodern.block.ArchBlockEntity;
import com.archcraftmodern.block.ArchPlacement;
import com.archcraftmodern.client.model.ArchObjGeometryLoader;
import com.archcraftmodern.client.model.ArchQuadCache;
import com.archcraftmodern.client.model.ArchSmoothShaderRenderer;
import com.archcraftmodern.client.screen.SawbenchScreen;
import com.archcraftmodern.network.PlacementRotationPayload;
import com.archcraftmodern.registry.ArchDataComponents;
import com.archcraftmodern.registry.ArchShapeRegistry;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.TerrainParticle;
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
import net.minecraft.world.item.BlockItem;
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
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.extensions.common.IClientBlockExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@EventBusSubscriber(modid = ArchCraftModern.MOD_ID, value = Dist.CLIENT)
public final class ArchClientEvents {
    /** Toggleable via /archhud (strictly OFF by default for a clean vanilla HUD). */
    public static volatile boolean DEBUG_HUD_ENABLED = false;

    /** Tap R to rotate/reverse placement preview (+90 / +180 Reversed / +270 / Auto); Shift+R resets to Auto. */
    public static final KeyMapping KEY_ROTATE_PLACEMENT = new KeyMapping(
        "key.archcraftmodern.rotate_placement",
        InputConstants.Type.KEYSYM,
        GLFW.GLFW_KEY_R,
        "key.categories.archcraftmodern"
    );

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(KEY_ROTATE_PLACEMENT);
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
        /**
         * Pre-placement R-key rotation/reversal (0 -> +90 -> +180 Reversed -> +270 -> Auto; Shift+R resets to Auto).
         * Updates the 3D ghost preview instantly and syncs to the server via PlacementRotationPayload.
         */
        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null || mc.screen != null) return;
            while (KEY_ROTATE_PLACEMENT.consumeClick()) {
                boolean holdingArch =
                    (mc.player.getMainHandItem().getItem() instanceof BlockItem b1 && b1.getBlock() instanceof ArchBlock)
                    || (mc.player.getOffhandItem().getItem() instanceof BlockItem b2 && b2.getBlock() instanceof ArchBlock);
                if (!holdingArch) continue;

                int current = ArchPlacement.getPlayerSpinOffset(mc.player.getUUID());
                int next = mc.player.isShiftKeyDown() ? 0 : ((current + 1) & 3);
                ArchPlacement.setPlayerSpinOffset(mc.player.getUUID(), next);
                PacketDistributor.sendToServer(new PlacementRotationPayload(next));

                String msg = switch (next) {
                    case 1 -> "Placement Rotation: +90 deg";
                    case 2 -> "Placement Rotation: +180 deg (Reversed)";
                    case 3 -> "Placement Rotation: +270 deg";
                    default -> "Placement Rotation: Auto (0 deg)";
                };
                mc.player.displayClientMessage(Component.literal(msg), true);
            }
        }

        @SubscribeEvent
        public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
            ArchPlacement.clearAllPlayerSpinOffsets();
        }

        /**
         * Client command /archhud — toggles live placement, 3D face quadrant/wedge guides, collision bounds, and light HUD!
         */
        @SubscribeEvent
        public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
            event.getDispatcher().register(
                Commands.literal("archhud").executes(ctx -> {
                    DEBUG_HUD_ENABLED = !DEBUG_HUD_ENABLED;
                    ctx.getSource().sendSuccess(
                        () -> Component.literal("[ArchCraft Debug] Live HUD & 3D face guides: " + (DEBUG_HUD_ENABLED ? "ON" : "OFF")),
                        false
                    );
                    return 1;
                })
            );
        }

        /**
         * Shader-safe 3D Translucent Ghost Block Preview rendered in AFTER_TRANSLUCENT_BLOCKS
         * via Sheets.translucentCullBlockSheet() with real world block/sky light (~50% opacity).
         * When /archhud is ON, also draws 3D placement wedge/quadrant guide lines on the target face!
         */
        @SubscribeEvent
        public static void onRenderLevelStage(RenderLevelStageEvent event) {
            if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;

            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null) return;
            InteractionHand hand = InteractionHand.MAIN_HAND;
            ItemStack held = mc.player.getMainHandItem();
            if (!(held.getItem() instanceof BlockItem bi1) || !(bi1.getBlock() instanceof ArchBlock)) {
                hand = InteractionHand.OFF_HAND;
                held = mc.player.getOffhandItem();
            }
            if (!(held.getItem() instanceof BlockItem bi) || !(bi.getBlock() instanceof ArchBlock archBlock)) return;
            if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;

            BlockPlaceContext placeCtx = new BlockPlaceContext(mc.player, hand, held, hit);
            if (!placeCtx.canPlace()) return;
            BlockState previewState = archBlock.getStateForPlacement(placeCtx);
            if (previewState == null) return;

            BlockPos placePos = placeCtx.getClickedPos();
            BlockState mimic = held.get(ArchDataComponents.MIMIC_STATE.get());
            if (mimic == null || mimic.isAir()) {
                mimic = Blocks.WHITE_CONCRETE.defaultBlockState();
            }

            ModelData ghostData = ModelData.builder().with(ArchBlockEntity.MIMIC_PROPERTY, mimic).build();
            BakedModel bakedModel = mc.getBlockRenderer().getBlockModel(previewState);
            RandomSource rand = RandomSource.create(42L);

            PoseStack poseStack = event.getPoseStack();
            Vec3 cam = event.getCamera().getPosition();
            var bufferSource = mc.renderBuffers().bufferSource();
            RenderType ghostType = Sheets.translucentCullBlockSheet();
            VertexConsumer consumer = bufferSource.getBuffer(ghostType);

            poseStack.pushPose();
            poseStack.translate(placePos.getX() - cam.x, placePos.getY() - cam.y, placePos.getZ() - cam.z);
            poseStack.translate(0.5, 0.5, 0.5);
            poseStack.scale(0.998f, 0.998f, 0.998f);
            poseStack.translate(-0.5, -0.5, -0.5);

            PoseStack.Pose pose = poseStack.last();
            renderGhostQuads(mc, placePos, mimic, pose, consumer, bakedModel.getQuads(previewState, null, rand, ghostData, null));
            for (Direction dir : Direction.values()) {
                renderGhostQuads(mc, placePos, mimic, pose, consumer, bakedModel.getQuads(previewState, dir, rand, ghostData, null));
            }
            poseStack.popPose();
            bufferSource.endBatch(ghostType);

            // Optional 3D debug face wedge/quadrant lines when /archhud is toggled ON
            if (DEBUG_HUD_ENABLED) {
                renderDebugFaceGuides(poseStack, bufferSource, cam, hit.getBlockPos(), hit.getDirection());
                bufferSource.endBatch(RenderType.lines());
            }
        }

        private static void renderDebugFaceGuides(
            PoseStack poseStack,
            net.minecraft.client.renderer.MultiBufferSource.BufferSource bufferSource,
            Vec3 cam,
            BlockPos targetPos,
            Direction face
        ) {
            VertexConsumer lines = bufferSource.getBuffer(RenderType.lines());
            poseStack.pushPose();
            poseStack.translate(targetPos.getX() - cam.x, targetPos.getY() - cam.y, targetPos.getZ() - cam.z);
            PoseStack.Pose p = poseStack.last();

            float eps = 0.005f;
            float r = 0.25f, g = 0.92f, b = 1.0f, a = 0.85f;
            switch (face) {
                case UP -> {
                    float y = 1.0f + eps;
                    drawLine(p, lines, 0, y, 0, 1, y, 1, r, g, b, a);
                    drawLine(p, lines, 1, y, 0, 0, y, 1, r, g, b, a);
                    drawLine(p, lines, 0.5f, y, 0, 0.5f, y, 1, 1f, 0.8f, 0.2f, 0.55f);
                    drawLine(p, lines, 0, y, 0.5f, 1, y, 0.5f, 1f, 0.8f, 0.2f, 0.55f);
                }
                case DOWN -> {
                    float y = -eps;
                    drawLine(p, lines, 0, y, 0, 1, y, 1, r, g, b, a);
                    drawLine(p, lines, 1, y, 0, 0, y, 1, r, g, b, a);
                }
                case NORTH -> {
                    float z = -eps;
                    drawLine(p, lines, 0, 0, z, 1, 1, z, r, g, b, a);
                    drawLine(p, lines, 1, 0, z, 0, 1, z, r, g, b, a);
                    drawLine(p, lines, 0, 0.5f, z, 1, 0.5f, z, 1f, 0.8f, 0.2f, 0.55f);
                }
                case SOUTH -> {
                    float z = 1.0f + eps;
                    drawLine(p, lines, 0, 0, z, 1, 1, z, r, g, b, a);
                    drawLine(p, lines, 1, 0, z, 0, 1, z, r, g, b, a);
                    drawLine(p, lines, 0, 0.5f, z, 1, 0.5f, z, 1f, 0.8f, 0.2f, 0.55f);
                }
                case WEST -> {
                    float x = -eps;
                    drawLine(p, lines, x, 0, 0, x, 1, 1, r, g, b, a);
                    drawLine(p, lines, x, 0, 1, x, 1, 0, r, g, b, a);
                    drawLine(p, lines, x, 0.5f, 0, x, 0.5f, 1, 1f, 0.8f, 0.2f, 0.55f);
                }
                case EAST -> {
                    float x = 1.0f + eps;
                    drawLine(p, lines, x, 0, 0, x, 1, 1, r, g, b, a);
                    drawLine(p, lines, x, 0, 1, x, 1, 0, r, g, b, a);
                    drawLine(p, lines, x, 0.5f, 0, x, 0.5f, 1, 1f, 0.8f, 0.2f, 0.55f);
                }
            }
            poseStack.popPose();
        }

        private static void drawLine(PoseStack.Pose p, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, float r, float g, float b, float a) {
            float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
            float len = Math.max(1e-4f, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
            vc.addVertex(p, x0, y0, z0).setColor(r, g, b, a).setNormal(p, dx / len, dy / len, dz / len);
            vc.addVertex(p, x1, y1, z1).setColor(r, g, b, a).setNormal(p, dx / len, dy / len, dz / len);
        }

        /**
         * Live in-game debug inspector HUD (toggled via /archhud; strictly OFF by default).
         */
        @SubscribeEvent
        public static void onRenderGuiPost(RenderGuiEvent.Post event) {
            if (!DEBUG_HUD_ENABLED) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null || mc.options.hideGui) return;

            List<String> lines = new ArrayList<>();
            lines.add("ArchCraft Debug Inspector (/archhud)");

            if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
                BlockPos targetPos = hit.getBlockPos();
                BlockState targetState = mc.level.getBlockState(targetPos);
                int sky = mc.level.getBrightness(LightLayer.SKY, targetPos.relative(hit.getDirection()));
                int blk = mc.level.getBrightness(LightLayer.BLOCK, targetPos.relative(hit.getDirection()));

                if (targetState.getBlock() instanceof ArchBlock archBlock) {
                    VoxelShape vs = archBlock.getCollisionShapeForState(targetState);
                    int[] boxCount = {0};
                    vs.forAllBoxes((a, b, c, d, e, f) -> boxCount[0]++);
                    AABB bounds = vs.isEmpty() ? new AABB(0, 0, 0, 0, 0, 0) : vs.bounds();
                    lines.add("Target: " + archBlock.definition().id() + " [" + archBlock.definition().symmetryMode() + "]");
                    lines.add("State: side=" + targetState.getValue(ArchBlock.FACING) + " turn=" + targetState.getValue(ArchBlock.SPIN) + " (" + (targetState.getValue(ArchBlock.SPIN) * 90) + " deg)");
                    lines.add(String.format(Locale.ROOT, "Collision: %d boxes | [%.1f..%.1f, %.1f..%.1f, %.1f..%.1f]px",
                        boxCount[0], bounds.minX * 16, bounds.maxX * 16, bounds.minY * 16, bounds.maxY * 16, bounds.minZ * 16, bounds.maxZ * 16));
                }

                ItemStack held = mc.player.getMainHandItem();
                if (held.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ArchBlock heldArch) {
                    BlockPlaceContext ctx = new BlockPlaceContext(mc.player, InteractionHand.MAIN_HAND, held, hit);
                    int spinOffset = ArchPlacement.getPlayerSpinOffset(mc.player.getUUID());
                    ArchPlacement.Result res = ArchPlacement.orient(
                        mc.level,
                        ctx.getClickedPos(),
                        ctx.getClickedFace(),
                        ctx.getClickLocation(),
                        mc.player.getDirection(),
                        mc.player.isShiftKeyDown(),
                        spinOffset,
                        heldArch.definition()
                    );
                    lines.add("Held: " + heldArch.definition().id() + " (" + heldArch.definition().symmetryMode() + ") | Shift=" + mc.player.isShiftKeyDown());
                    lines.add("ClickFace: " + hit.getDirection() + " -> " + res.stepUsed());
                    lines.add(String.format(Locale.ROOT, "Planned: side=%s turn=%d | localXZ=(%.2f, %.2f)",
                        res.attachFace(), res.spin(), res.localHitX(), res.localHitZ()));
                }
                lines.add("Light at face: Sky=" + sky + " Block=" + blk);
            } else {
                lines.add("Aim at any block or hold an ArchBlock...");
            }

            GuiGraphics gg = event.getGuiGraphics();
            int pad = 5;
            int maxW = 0;
            for (String s : lines) {
                maxW = Math.max(maxW, mc.font.width(s));
            }
            int boxW = maxW + pad * 2;
            int boxH = lines.size() * 10 + pad * 2;
            float scale = 0.80f;
            int scaledW = Math.round(boxW * scale);
            int screenW = gg.guiWidth();
            // Auto-position below Jade's top-center tooltip whenever the HUD would come close to it!
            int anchorX = 6;
            int anchorY = (anchorX + scaledW > (screenW / 2) - 120) ? 76 : 6;

            gg.pose().pushPose();
            gg.pose().translate(anchorX, anchorY, 0.0f);
            gg.pose().scale(scale, scale, 1.0f);
            gg.fill(0, 0, boxW, boxH, 0xCC0D131C);
            gg.renderOutline(0, 0, boxW, boxH, 0xFF38BDF8);
            int y = pad;
            for (int i = 0; i < lines.size(); i++) {
                gg.drawString(mc.font, lines.get(i), pad, y, i == 0 ? 0xFF38BDF8 : 0xFFE2E8F0, true);
                y += 10;
            }
            gg.pose().popPose();
        }

        private static void renderGhostQuads(
            Minecraft mc,
            BlockPos placePos,
            BlockState mimic,
            PoseStack.Pose pose,
            VertexConsumer consumer,
            List<BakedQuad> quads
        ) {
            if (quads.isEmpty() || mc.level == null) return;
            final float ghostAlpha = 0.50f;
            final int packedLight = LevelRenderer.getLightColor(mc.level, placePos);
            final int[] lightmap = new int[]{packedLight, packedLight, packedLight, packedLight};

            for (BakedQuad quad : quads) {
                float r = 1.0f;
                float g = 1.0f;
                float b = 1.0f;
                if (quad.isTinted()) {
                    int color = mc.getBlockColors().getColor(mimic, mc.level, placePos, quad.getTintIndex());
                    if (color != -1) {
                        r = ((color >> 16) & 0xFF) / 255.0f;
                        g = ((color >> 8) & 0xFF) / 255.0f;
                        b = (color & 0xFF) / 255.0f;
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
