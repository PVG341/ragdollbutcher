package com.ragdollbutcher.compat;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.config.RagdollButcherConfig;
import net.neoforged.fml.ModList;

/**
 * Central soft-compatibility detector for optional modpack integrations.
 */
public final class CompatLoader {
    private CompatLoader() {}

    public static final String MOD_RAGDOLLIFIED = "ragdollified";
    public static final String MOD_ASTIKORCARTS = "astikorcarts";
    public static final String MOD_ASTIKORCARTS_REDUX = "astikorcartsredux";
    public static final String MOD_FARMERS_DELIGHT = "farmersdelight";
    public static final String MOD_HANDSON_DELIGHT = "handson_delight";
    public static final String MOD_JADE = "jade";
    public static final String MOD_KUBEJS = "kubejs";
    public static final String MOD_DIEGESIS = "diegesis";
    public static final String MOD_CINEMATIC_INTERACTIONS = "cinematic";
    public static final String MOD_CINEMATIC_INTERACTIONS_ALT = "cinematic_interactions";

    private static boolean astikorCartsLoaded;
    private static boolean farmersDelightLoaded;
    private static boolean handsOnDelightLoaded;
    private static boolean jadeLoaded;
    private static boolean kubeJSLoaded;
    private static boolean diegesisLoaded;
    private static boolean cinematicInteractionsLoaded;

    public static void init() {
        ModList modList = ModList.get();
        astikorCartsLoaded = modList.isLoaded(MOD_ASTIKORCARTS) || modList.isLoaded(MOD_ASTIKORCARTS_REDUX);
        farmersDelightLoaded = modList.isLoaded(MOD_FARMERS_DELIGHT);
        handsOnDelightLoaded = modList.isLoaded(MOD_HANDSON_DELIGHT);
        jadeLoaded = modList.isLoaded(MOD_JADE);
        kubeJSLoaded = modList.isLoaded(MOD_KUBEJS);
        diegesisLoaded = modList.isLoaded(MOD_DIEGESIS);
        cinematicInteractionsLoaded = modList.isLoaded(MOD_CINEMATIC_INTERACTIONS)
                || modList.isLoaded(MOD_CINEMATIC_INTERACTIONS_ALT);

        RagdollButcher.LOGGER.info(
                "Ragdoll Butcher compat initialized [astikorcarts={}, farmersdelight={}, handson_delight={}, jade={}, kubejs={}, diegesis={}, cinematic={}]",
                astikorCartsLoaded, farmersDelightLoaded, handsOnDelightLoaded, jadeLoaded, kubeJSLoaded,
                diegesisLoaded, cinematicInteractionsLoaded
        );
    }

    public static boolean isAstikorCartsLoaded() {
        return astikorCartsLoaded;
    }

    public static boolean isFarmersDelightLoaded() {
        return farmersDelightLoaded;
    }

    public static boolean isHandsOnDelightLoaded() {
        return handsOnDelightLoaded;
    }

    public static boolean isJadeLoaded() {
        return jadeLoaded;
    }

    public static boolean isKubeJSLoaded() {
        return kubeJSLoaded;
    }

    public static boolean isDiegesisLoaded() {
        return diegesisLoaded || ModList.get().isLoaded(MOD_DIEGESIS);
    }

    public static boolean isCinematicInteractionsLoaded() {
        if (cinematicInteractionsLoaded) {
            return true;
        }
        ModList modList = ModList.get();
        return modList.isLoaded(MOD_CINEMATIC_INTERACTIONS) || modList.isLoaded(MOD_CINEMATIC_INTERACTIONS_ALT);
    }

    public static RagdollButcherConfig.CarvingAnimationProvider resolveCarvingProvider() {
        RagdollButcherConfig.CarvingAnimationProvider configured = RagdollButcherConfig.CARVING_ANIMATION_PROVIDER.get();
        boolean hasCinematic = isCinematicInteractionsLoaded();
        boolean hasDiegesis = isDiegesisLoaded();

        return switch (configured) {
            case CINEMATIC -> hasCinematic
                    ? RagdollButcherConfig.CarvingAnimationProvider.CINEMATIC
                    : RagdollButcherConfig.CarvingAnimationProvider.VANILLA;
            case DIEGESIS -> hasDiegesis
                    ? RagdollButcherConfig.CarvingAnimationProvider.DIEGESIS
                    : RagdollButcherConfig.CarvingAnimationProvider.VANILLA;
            case VANILLA -> RagdollButcherConfig.CarvingAnimationProvider.VANILLA;
            case AUTO -> {
                if (hasCinematic) {
                    yield RagdollButcherConfig.CarvingAnimationProvider.CINEMATIC;
                }
                if (hasDiegesis) {
                    yield RagdollButcherConfig.CarvingAnimationProvider.DIEGESIS;
                }
                yield RagdollButcherConfig.CarvingAnimationProvider.VANILLA;
            }
        };
    }

    public static boolean useCinematicCarving() {
        return resolveCarvingProvider() == RagdollButcherConfig.CarvingAnimationProvider.CINEMATIC;
    }

    public static boolean useDiegesisCarving() {
        return resolveCarvingProvider() == RagdollButcherConfig.CarvingAnimationProvider.DIEGESIS;
    }
}
