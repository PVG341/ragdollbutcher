package com.ragdollbutcher.compat.cinematic;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.compat.CompatLoader;
import com.ragdollbutcher.config.RagdollButcherConfig;
import com.ragdollbutcher.entity.CorpseEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

/**
 * Classloader-safe soft-compat boundary for Cinematic Interactions ({@code modId = "cinematic"}).
 * Contains zero direct imports from {@code dev.dyslexic.cinematic.*}.
 */
public final class CinematicInteractionsCompat {
    public static final ResourceLocation TABLE_SCENE_ID = RagdollButcher.id("cinematic_butcher_table");
    public static final ResourceLocation HOOK_SCENE_ID = RagdollButcher.id("cinematic_meat_hook");

    private static volatile Boolean addonApiSupported;

    private CinematicInteractionsCompat() {}

    public static boolean hasAddonApi() {
        if (!isAvailable()) {
            return false;
        }
        Boolean cached = addonApiSupported;
        if (cached != null) {
            return cached;
        }
        boolean supported = checkAddonClasses();
        addonApiSupported = supported;
        if (!supported) {
            RagdollButcher.LOGGER.warn(
                    "Cinematic Interactions is installed without Add-on API (requires 0.18.12+); falling back gracefully for table/hook stations.");
        }
        return supported;
    }

    private static boolean checkAddonClasses() {
        ClassLoader loader = CinematicInteractionsCompat.class.getClassLoader();
        try {
            Class.forName("dev.dyslexic.cinematic.api.AddonStations", false, loader);
            Class.forName("dev.dyslexic.cinematic.api.AddonStations$Definition", false, loader);
            Class.forName("dev.dyslexic.cinematic.api.client.AddonScenes", false, loader);
            Class.forName("dev.dyslexic.cinematic.api.client.AddonMenuStation", false, loader);
            return true;
        } catch (ClassNotFoundException | LinkageError ignored) {
            return false;
        }
    }

    public static void registerStations() {
        if (!hasAddonApi()) {
            return;
        }
        CinematicStationRegistrar.registerCommon();
    }

    public static void registerClient() {
        if (!hasAddonApi()) {
            return;
        }
        CinematicClientHooks.registerClient();
    }

    public static boolean tryOpenTableClient(Player player, CorpseEntity corpse, Vec3 hitPos) {
        if (!isAvailable() || !CompatLoader.useCinematicCarving()) {
            return false;
        }
        if (hasAddonApi()) {
            return CinematicClientHooks.tryOpenTable(player, corpse, hitPos);
        }
        return CinematicGroundCarvingController.beginTable(corpse, hitPos);
    }

    public static boolean tryOpenHookClient(Player player, CorpseEntity corpse) {
        if (!isAvailable() || !CompatLoader.useCinematicCarving()) {
            return false;
        }
        if (hasAddonApi()) {
            return CinematicClientHooks.tryOpenHook(player, corpse);
        }
        return CinematicGroundCarvingController.beginHook(corpse);
    }

    public static boolean tryOpenGroundCorpseClient(Player player, CorpseEntity corpse) {
        if (!isAvailable()
                || !CompatLoader.useCinematicCarving()
                || !RagdollButcherConfig.ENABLE_CINEMATIC_GROUND_BUTCHERING.get()) {
            return false;
        }
        return CinematicGroundCarvingController.begin(corpse);
    }

    public static boolean isInCinematicView() {
        if (CinematicGroundCarvingController.isActive()) {
            return true;
        }
        return isAvailable() && CinematicSceneProbe.isSceneActive();
    }

    private static boolean isAvailable() {
        if (CompatLoader.isCinematicInteractionsLoaded()) {
            return true;
        }
        ModList modList = ModList.get();
        return modList.isLoaded(CompatLoader.MOD_CINEMATIC_INTERACTIONS)
                || modList.isLoaded(CompatLoader.MOD_CINEMATIC_INTERACTIONS_ALT);
    }
}
