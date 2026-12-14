package com.ragdollbutcher.client;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.client.hud.CorpseHudOverlay;
import com.ragdollbutcher.client.render.CarriedCorpseLayer;
import com.ragdollbutcher.client.render.CorpseEntityRenderer;
import com.ragdollbutcher.client.render.model.QuadrupedCarcassModel;
import com.ragdollbutcher.client.render.model.SmallCarcassModel;
import com.ragdollbutcher.client.screen.ButcherStationScreen;
import com.ragdollbutcher.client.screen.CorpseLootScreen;
import com.ragdollbutcher.compat.cinematic.CinematicInteractionsCompat;
import com.ragdollbutcher.registry.ModEntities;
import com.ragdollbutcher.registry.ModMenus;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Client-side entity renderer, model layer definitions, shoulder-carry layer, screen, and HUD registrations.
 */
@EventBusSubscriber(modid = RagdollButcher.MOD_ID, value = Dist.CLIENT)
public final class ClientSetup {
    private ClientSetup() {}

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.CORPSE.get(), CorpseEntityRenderer::new);
    }

    @SubscribeEvent
    public static void onRegisterLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(QuadrupedCarcassModel.LAYER_LOCATION, QuadrupedCarcassModel::createBodyLayer);
        event.registerLayerDefinition(SmallCarcassModel.LAYER_LOCATION, SmallCarcassModel::createBodyLayer);
    }

    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            EntityRenderer<?> renderer = event.getSkin(skin);
            if (renderer instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new CarriedCorpseLayer(playerRenderer, event.getEntityModels()));
            }
        }
    }

    @SubscribeEvent
    public static void onRegisterMenuScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.CORPSE_LOOT.get(), CorpseLootScreen::new);
        event.register(ModMenus.BUTCHER_STATION.get(), ButcherStationScreen::new);
    }

    @SubscribeEvent
    public static void onClientSetup(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            com.ragdollbutcher.compat.diegesis.DiegesisCompatBridge.registerClientBehaviors();
            CinematicInteractionsCompat.registerClient();
        });
    }

    @SubscribeEvent
    public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, RagdollButcher.id("corpse_hud"), CorpseHudOverlay::render);
    }
}
