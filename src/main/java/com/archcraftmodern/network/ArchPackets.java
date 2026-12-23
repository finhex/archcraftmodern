package com.archcraftmodern.network;

import com.archcraftmodern.block.ArchPlacement;
import com.archcraftmodern.menu.SawbenchMenu;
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
    }

    private static void handleSelectShape(SelectShapePayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player().containerMenu instanceof SawbenchMenu menu) {
                menu.selectShape(payload.shapeId());
            }
        });
    }

    private static void handlePlacementRotation(PlacementRotationPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ArchPlacement.setPlayerSpinOffset(ctx.player().getUUID(), payload.spinOffset()));
    }

    private ArchPackets() {}
}
