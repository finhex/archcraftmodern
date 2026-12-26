package com.archcraftmodern.client;

import com.archcraftmodern.block.ArchPlacement;
import com.archcraftmodern.client.model.ArchSmoothShaderRenderer;
import com.archcraftmodern.config.ArchConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * Dedicated-server-safe client bridge so common placement & network code can notify
 * ArchSmoothShaderRenderer and sync tool settings without ever classloading client classes on a server.
 */
public final class ArchClientHooks {
    public static void onClientArchBlockPlaced(BlockPos pos) {
        if (FMLEnvironment.dist.isClient()) {
            ClientOnly.markPlaced(pos);
        }
    }

    public static void onClientSyncToolSettings(
        boolean syncRotation,
        int spinOffset,
        int faceMode,
        boolean syncBrush,
        int brushTransform
    ) {
        if (FMLEnvironment.dist.isClient()) {
            ClientOnly.syncToolSettings(syncRotation, spinOffset, faceMode, syncBrush, brushTransform);
        }
    }

    private static final class ClientOnly {
        private static void markPlaced(BlockPos pos) {
            ArchSmoothShaderRenderer.markRecentlyPlaced(pos);
        }

        private static void syncToolSettings(
            boolean syncRotation,
            int spinOffset,
            int faceMode,
            boolean syncBrush,
            int brushTransform
        ) {
            Minecraft mc = Minecraft.getInstance();
            if (syncRotation) {
                int cleanSpin = spinOffset & 3;
                int cleanFace = Math.floorMod(faceMode, 7);
                if (mc.player != null) {
                    ArchPlacement.setPlayerSpinOffset(mc.player.getUUID(), cleanSpin);
                    ArchPlacement.setPlayerFaceMode(mc.player.getUUID(), cleanFace);
                }
                ArchConfig.saveRotationConfig(cleanFace, cleanSpin);
            }
            if (syncBrush) {
                int cleanRot = brushTransform & 3;
                int cleanFlip = (brushTransform >> 2) & 3;
                if (cleanFlip > 2) cleanFlip = 0;
                int packed = cleanRot | (cleanFlip << 2);
                if (mc.player != null) {
                    ArchPlacement.setPlayerBrushTransform(mc.player.getUUID(), packed);
                }
                ArchConfig.saveBrushConfig(cleanRot, cleanFlip);
            }
        }
    }

    private ArchClientHooks() {}
}
