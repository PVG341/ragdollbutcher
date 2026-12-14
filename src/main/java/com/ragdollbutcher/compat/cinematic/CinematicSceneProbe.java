package com.ragdollbutcher.compat.cinematic;

import dev.dyslexic.cinematic.client.Scene;

/**
 * Minimal client-side scene probe isolated from Add-on API classes so older Cinematic Interactions
 * releases (&lt; 0.18.12, without {@code AddonStations}/{@code AddonScenes}) remain safely detectable.
 */
final class CinematicSceneProbe {
    private CinematicSceneProbe() {}

    static boolean isSceneActive() {
        try {
            return Scene.active();
        } catch (Throwable ignored) {
            return false;
        }
    }
}
