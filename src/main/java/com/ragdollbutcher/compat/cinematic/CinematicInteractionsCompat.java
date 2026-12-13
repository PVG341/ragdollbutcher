package com.ragdollbutcher.compat.cinematic;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.compat.CompatLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.Optional;

/**
 * Lightweight soft-compat guard for Cinematic Interactions ({@code cinematic_interactions}).
 * Prevents Ragdoll Butcher crosshair HUD and corpse input handlers from interfering while a
 * cinematic workstation camera/interaction sequence is active.
 */
public final class CinematicInteractionsCompat {
    private static final String[] CANDIDATE_CONTROLLER_CLASSES = {
            "com.neoldev.cinematicinteractions.client.CinematicCameraHandler",
            "com.neoldev.cinematicinteractions.client.CinematicInteractionManager",
            "com.neoldev.cinematicinteractions.client.CinematicClient",
            "dev.neol.cinematicinteractions.client.CinematicClient",
            "net.neoldev.cinematicinteractions.client.CinematicClient"
    };
    private static final String[] CANDIDATE_METHODS = {
            "isActive", "isInCinematic", "isInteracting", "hasActiveSession", "getActiveSession"
    };

    private static boolean initialized;
    @Nullable
    private static Method activeMethod;
    private static boolean returnsBoolean;
    private static boolean returnsOptional;

    private CinematicInteractionsCompat() {}

    public static boolean isInCinematicView() {
        if (!CompatLoader.isCinematicInteractionsLoaded()) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        Screen screen = mc.screen;
        if (screen != null && screen.getClass().getName().toLowerCase(Locale.ROOT).contains("cinematic")) {
            return true;
        }

        initOnce();
        if (activeMethod == null) {
            return false;
        }
        try {
            Object result = activeMethod.invoke(null);
            if (returnsBoolean && result instanceof Boolean flag) {
                return flag;
            }
            if (returnsOptional && result instanceof Optional<?> opt) {
                return opt.isPresent();
            }
            return result != null && !returnsBoolean && !returnsOptional;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void initOnce() {
        if (initialized) {
            return;
        }
        initialized = true;
        for (String className : CANDIDATE_CONTROLLER_CLASSES) {
            try {
                Class<?> cls = Class.forName(className);
                for (String methodName : CANDIDATE_METHODS) {
                    try {
                        Method m = cls.getMethod(methodName);
                        Class<?> ret = m.getReturnType();
                        if (ret == boolean.class || ret == Boolean.class) {
                            activeMethod = m;
                            returnsBoolean = true;
                            return;
                        }
                        if (ret == Optional.class) {
                            activeMethod = m;
                            returnsOptional = true;
                            return;
                        }
                        if (ret != void.class && !ret.isPrimitive()) {
                            activeMethod = m;
                            return;
                        }
                    } catch (NoSuchMethodException ignored) {
                        // Try next candidate
                    }
                }
            } catch (ClassNotFoundException ignored) {
                // Try next class name
            } catch (Throwable ex) {
                RagdollButcher.LOGGER.debug("Cinematic Interactions reflective probe skipped: {}", ex.getMessage());
            }
        }
    }
}
