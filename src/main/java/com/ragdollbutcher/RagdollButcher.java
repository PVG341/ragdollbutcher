package com.ragdollbutcher;

import com.mojang.logging.LogUtils;
import com.ragdollbutcher.compat.CompatLoader;
import com.ragdollbutcher.config.RagdollButcherConfig;
import com.ragdollbutcher.data.ButcherProfileManager;
import com.ragdollbutcher.network.ModNetworking;
import com.ragdollbutcher.registry.ModBlockEntities;
import com.ragdollbutcher.registry.ModBlocks;
import com.ragdollbutcher.registry.ModCreativeTabs;
import com.ragdollbutcher.registry.ModEntities;
import com.ragdollbutcher.registry.ModItems;
import com.ragdollbutcher.registry.ModMenus;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import org.slf4j.Logger;

/**
 * Entrypoint for Ragdoll Butcher (NeoForge 1.21.1).
 */
@Mod(RagdollButcher.MOD_ID)
public final class RagdollButcher {
    public static final String MOD_ID = "ragdollbutcher";
    public static final Logger LOGGER = LogUtils.getLogger();

    public RagdollButcher(IEventBus modEventBus, ModContainer modContainer) {
        ModBlocks.BLOCKS.register(modEventBus);
        ModBlockEntities.BLOCK_ENTITIES.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModEntities.ENTITIES.register(modEventBus);
        ModMenus.MENUS.register(modEventBus);
        ModCreativeTabs.CREATIVE_MODE_TABS.register(modEventBus);

        modContainer.registerConfig(ModConfig.Type.COMMON, RagdollButcherConfig.COMMON_SPEC);
        modContainer.registerConfig(ModConfig.Type.CLIENT, RagdollButcherConfig.CLIENT_SPEC);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            com.ragdollbutcher.client.ClientConfigScreenRegistrar.register(modContainer);
        }

        modEventBus.addListener(this::onCommonSetup);
        modEventBus.addListener(ModNetworking::registerPayloads);
        NeoForge.EVENT_BUS.addListener(this::onAddReloadListeners);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    private void onCommonSetup(final FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            CompatLoader.init();
            com.ragdollbutcher.compat.diegesis.DiegesisCompatBridge.registerStations();
            com.ragdollbutcher.compat.cinematic.CinematicInteractionsCompat.registerStations();
        });
    }

    private void onAddReloadListeners(final AddReloadListenerEvent event) {
        event.addListener(ButcherProfileManager.INSTANCE);
    }
}
