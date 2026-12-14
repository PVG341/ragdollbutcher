package com.ragdollbutcher.compat.diegesis;

import com.ragdollbutcher.compat.CompatLoader;
import com.ragdollbutcher.compat.cinematic.CinematicInteractionsCompat;
import com.ragdollbutcher.config.RagdollButcherConfig;
import com.ragdollbutcher.entity.CorpseEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

/**
 * Classloader-safe boundary for Diegesis / Hands-On Delight and external workstation camera modes.
 * Contains zero direct imports from optional mods.
 */
public final class DiegesisCompatBridge {
    private DiegesisCompatBridge() {}

    public static void registerStations() {
        if (!isDiegesisAvailable()) {
            return;
        }
        ButcherTableStation.register();
        ButcherTableStation.registerGroundCorpseIfSupported();
    }

    public static boolean tryOpenButcherTable(ServerPlayer player, BlockPos tablePos) {
        if (!isDiegesisAvailable()
                || !CompatLoader.useDiegesisCarving()
                || !RagdollButcherConfig.ENABLE_DIEGESIS_BUTCHERING.get()) {
            return false;
        }
        return ButcherTableStation.openForPlayer(player, tablePos);
    }

    public static boolean tryOpenButcherTableClient(Player player, CorpseEntity corpse, Vec3 hitPos) {
        if (!isDiegesisAvailable()
                || !CompatLoader.useDiegesisCarving()
                || !RagdollButcherConfig.ENABLE_DIEGESIS_BUTCHERING.get()) {
            return false;
        }
        return DiegesisClientHooks.tryOpenButcherTable(player, corpse, hitPos);
    }

    public static boolean tryOpenGroundCorpseClient(Player player, CorpseEntity corpse) {
        if (!isDiegesisAvailable()
                || !CompatLoader.useDiegesisCarving()
                || !RagdollButcherConfig.ENABLE_DIEGESIS_BUTCHERING.get()
                || !RagdollButcherConfig.ENABLE_DIEGESIS_GROUND_BUTCHERING.get()) {
            return false;
        }
        return DiegesisClientHooks.tryOpenGroundCorpse(player, corpse);
    }

    public static void registerClientBehaviors() {
        if (!isDiegesisAvailable()) {
            return;
        }
        DiegesisClientHooks.registerBehaviors();
    }

    public static boolean isInStationView() {
        if (!isDiegesisAvailable()) {
            return false;
        }
        return DiegesisClientHooks.isInStationView();
    }

    public static boolean isExternalStationViewActive() {
        return isInStationView() || CinematicInteractionsCompat.isInCinematicView();
    }

    private static boolean isDiegesisAvailable() {
        return CompatLoader.isDiegesisLoaded() || ModList.get().isLoaded(CompatLoader.MOD_DIEGESIS);
    }
}
