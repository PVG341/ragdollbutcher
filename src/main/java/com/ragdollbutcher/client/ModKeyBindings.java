package com.ragdollbutcher.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.ragdollbutcher.RagdollButcher;
import net.minecraft.client.KeyMapping;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

/**
 * Optional keybindings for dragging and carrying corpses. Both default to UNBOUND so mouse-only
 * Shift+Right-Click controls incur zero keybind conflicts in modpacks until the user binds them.
 */
@EventBusSubscriber(modid = RagdollButcher.MOD_ID, value = Dist.CLIENT)
public final class ModKeyBindings {
    private ModKeyBindings() {}

    public static final String CATEGORY = "key.categories." + RagdollButcher.MOD_ID;

    public static final KeyMapping DRAG_CORPSE = new KeyMapping(
            "key." + RagdollButcher.MOD_ID + ".drag_corpse",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            CATEGORY
    );

    public static final KeyMapping CARRY_CORPSE = new KeyMapping(
            "key." + RagdollButcher.MOD_ID + ".carry_corpse",
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            CATEGORY
    );

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(DRAG_CORPSE);
        event.register(CARRY_CORPSE);
    }
}
