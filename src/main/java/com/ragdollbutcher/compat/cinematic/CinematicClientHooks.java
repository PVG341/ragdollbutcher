package com.ragdollbutcher.compat.cinematic;

import com.ragdollbutcher.block.entity.ButcherTableBlockEntity;
import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.entity.CorpseState;
import dev.dyslexic.cinematic.api.client.AddonScenes;
import dev.dyslexic.cinematic.client.Scene;
import dev.dyslexic.cinematic.station.StationKind;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Client-side Cinematic Interactions hook isolated behind {@link CinematicInteractionsCompat}.
 */
final class CinematicClientHooks {
    private static boolean registered;

    private CinematicClientHooks() {}

    static void registerClient() {
        if (registered) {
            return;
        }
        registered = true;

        AddonScenes.register(
                CinematicInteractionsCompat.TABLE_SCENE_ID,
                (pos, state, player, side) -> new CinematicButcherTableScene(pos, side)
        );
        AddonScenes.register(
                CinematicInteractionsCompat.HOOK_SCENE_ID,
                (pos, state, player, side) -> new CinematicMeatHookScene(pos, side)
        );
    }

    static boolean isSceneActive() {
        return Scene.active();
    }

    static boolean tryOpenTable(Player player, CorpseEntity corpse, Vec3 hitPos) {
        if (corpse.getCorpseState() != CorpseState.TABLE) {
            return false;
        }
        Level level = player.level();
        BlockPos stationPos = corpse.getStationPos().orElseGet(corpse::blockPosition);
        if (level.getBlockEntity(stationPos) instanceof ButcherTableBlockEntity tableBe) {
            stationPos = tableBe.findNearestOccupiedTile(level, hitPos);
        }
        BlockState state = level.getBlockState(stationPos);
        if (!AddonScenes.available(state)) {
            return false;
        }
        Scene.begin(stationPos, StationKind.ADDON);
        return true;
    }

    static boolean tryOpenHook(Player player, CorpseEntity corpse) {
        if (corpse.getCorpseState() != CorpseState.HOOK) {
            return false;
        }
        BlockPos hookPos = corpse.getStationPos().orElse(null);
        if (hookPos == null) {
            return false;
        }
        BlockState state = player.level().getBlockState(hookPos);
        if (!AddonScenes.available(state)) {
            return false;
        }
        Scene.begin(hookPos, StationKind.ADDON);
        return true;
    }
}
