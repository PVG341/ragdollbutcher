package com.ragdollbutcher.compat.kubejs;

import com.ragdollbutcher.data.ButcherProfileManager;
import dev.latvian.mods.kubejs.event.EventGroupRegistry;
import dev.latvian.mods.kubejs.plugin.KubeJSPlugin;
import dev.latvian.mods.kubejs.script.ScriptManager;
import dev.latvian.mods.kubejs.script.ScriptType;

/**
 * KubeJS 1.21.1 NeoForge plugin entry point discovered via {@code kubejs.plugins.txt}.
 */
public final class RagdollButcherKubeJSPlugin implements KubeJSPlugin {
    @Override
    public void registerEvents(EventGroupRegistry registry) {
        registry.register(RagdollButcherKubeEvents.GROUP);
    }

    @Override
    public void afterScriptsLoaded(ScriptManager manager) {
        if (manager.scriptType == ScriptType.SERVER) {
            ButcherProfileManager.INSTANCE.reapplyScriptProfiles();
        }
    }
}
