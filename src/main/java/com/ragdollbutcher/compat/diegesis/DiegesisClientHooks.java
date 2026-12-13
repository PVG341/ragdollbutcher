package com.ragdollbutcher.compat.diegesis;

import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.impl.client.DiegesisClientRuntime;
import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.block.entity.ButcherTableBlockEntity;
import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.registry.ModBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Client-only bridge hooks for Diegesis workstation focus checks, behavior registration,
 * and client-initiated opening when raycasting a corpse entity.
 */
final class DiegesisClientHooks {
    private DiegesisClientHooks() {}

    static void registerBehaviors() {
        DiegesisClient.registerBehavior(ButcherTableStation.ID, view -> new ButcherTableBehavior(view, false));
        RagdollButcher.LOGGER.info("Registered Diegesis client behavior for {}", ButcherTableStation.ID);

        if (ButcherTableStation.supportsEntityStations()) {
            DiegesisClient.registerBehavior(
                    ButcherTableStation.GROUND_CORPSE_ID,
                    view -> new ButcherTableBehavior(view, true)
            );
            RagdollButcher.LOGGER.info("Registered Diegesis ground corpse client behavior for {}",
                    ButcherTableStation.GROUND_CORPSE_ID);
        }
    }

    static boolean tryOpenButcherTable(Player player, CorpseEntity corpse, Vec3 hitPos) {
        if (!(player instanceof LocalPlayer localPlayer)) {
            return false;
        }
        BlockPos stationPos = corpse.getStationPos().orElse(null);
        if (stationPos == null) {
            return false;
        }
        BlockPos targetPos = stationPos;
        if (localPlayer.level().getBlockEntity(stationPos) instanceof ButcherTableBlockEntity tableBe) {
            targetPos = tableBe.findNearestOccupiedTile(localPlayer.level(), localPlayer.position());
        }
        if (!localPlayer.level().getBlockState(targetPos).is(ModBlocks.BUTCHER_TABLE.get())) {
            return false;
        }
        BlockHitResult blockHit = new BlockHitResult(hitPos, Direction.UP, targetPos, false);
        return DiegesisClientRuntime.onUseBlock(localPlayer, InteractionHand.MAIN_HAND, blockHit) != null;
    }

    static boolean tryOpenGroundCorpse(Player player, CorpseEntity corpse) {
        if (!ButcherTableStation.supportsEntityStations() || !(player instanceof LocalPlayer localPlayer)) {
            return false;
        }
        return GroundCorpseStation.openClient(localPlayer, corpse);
    }

    static boolean isInStationView() {
        if (DiegesisClient.isFocused()) {
            return true;
        }
        Screen screen = Minecraft.getInstance().screen;
        return screen != null && DiegesisClient.isStationScreen(screen);
    }
}
