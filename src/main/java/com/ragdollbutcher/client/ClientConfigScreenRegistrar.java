package com.ragdollbutcher.client;

import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/**
 * Registers NeoForge's in-game {@link ConfigurationScreen} only on the physical client so common
 * mod initialization stays free of client-only GUI class references on dedicated servers.
 */
public final class ClientConfigScreenRegistrar {
    private ClientConfigScreenRegistrar() {}

    public static void register(ModContainer modContainer) {
        modContainer.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
}
