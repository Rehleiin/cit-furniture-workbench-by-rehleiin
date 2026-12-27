package de.rehleiin.furniture.client;

import de.rehleiin.furniture.CozyFurniture;
import de.rehleiin.furniture.Sleeping;
import de.rehleiin.furniture.SuppliesPayload;
import de.rehleiin.furniture.WorkbenchBlock;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import net.minecraft.server.packs.PackType;

public class CozyFurnitureClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(Catalog.ID, new Catalog());
        SpecialModelRenderers.ID_MAPPER.put(CozyFurniture.id("piece"), PieceItemRenderer.Unbaked.CODEC);
        SpecialModelRenderers.ID_MAPPER.put(CozyFurniture.id("worn_piece"), WornPieceRenderer.Unbaked.CODEC);
        EntityRendererRegistry.register(CozyFurniture.PIECE_ENTITY, PieceRenderer::new);
        EntityRendererRegistry.register(CozyFurniture.SEAT_ENTITY, NoopRenderer::new);
        LevelRenderEvents.COLLECT_SUBMITS.register(Placer::preview);
        UseBlockCallback.EVENT.register(Placer::onBlock);
        UseEntityCallback.EVENT.register(Placer::onEntity);
        UseEntityCallback.EVENT.register(Uses::onEntity);
        Sleeping.height = Uses::mattress;
        Nudger.register();
        ClientTickEvents.END_CLIENT_TICK.register(Placer::tick);
        ClientPlayNetworking.registerGlobalReceiver(SuppliesPayload.TYPE, (payload, context) -> {
            if (context.client().gui.screen() instanceof WorkbenchScreen screen) {
                screen.show(payload);
            }
        });
        WorkbenchBlock.openScreen = pos -> Minecraft.getInstance().gui.setScreen(new WorkbenchScreen(pos));
    }
}
