package com.ragdollbutcher.compat.kubejs;

import dev.latvian.mods.kubejs.event.EventGroup;
import dev.latvian.mods.kubejs.event.EventHandler;

/**
 * KubeJS event group {@code RagdollButcherEvents} exposed to {@code server_scripts}.
 */
public final class RagdollButcherKubeEvents {
    private RagdollButcherKubeEvents() {}

    public static final EventGroup GROUP = EventGroup.of("RagdollButcherEvents");

    public static final EventHandler PROFILES = GROUP.server("profiles", () -> ButcherProfilesKubeEvent.class);
    public static final EventHandler CORPSE_SPAWN = GROUP.server("corpseSpawn", () -> CorpseSpawnKubeEvent.class).hasResult();
    public static final EventHandler BUTCHER_STEP = GROUP.server("butcherStep", () -> ButcherStepKubeEvent.class).hasResult();
    public static final EventHandler BUTCHER_COMPLETE = GROUP.server("butcherComplete", () -> ButcherCompleteKubeEvent.class);
}
