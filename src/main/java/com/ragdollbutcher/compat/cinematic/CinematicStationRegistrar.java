package com.ragdollbutcher.compat.cinematic;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.block.MeatHookBlock;
import com.ragdollbutcher.block.ModularButcherTableBlock;
import com.ragdollbutcher.block.entity.ButcherTableBlockEntity;
import com.ragdollbutcher.block.entity.MeatHookBlockEntity;
import com.ragdollbutcher.compat.CompatLoader;
import com.ragdollbutcher.compat.diegesis.DiegesisCompatBridge;
import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.menu.ButcherStationMenu;
import com.ragdollbutcher.network.CorpseInteractPayload;
import dev.dyslexic.cinematic.api.AddonStations;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Registers Modular Butcher Table and Meat Hook with Cinematic Interactions' official add-on API,
 * and guards block right-clicks so non-knife / empty-hand / non-cinematic clicks route cleanly
 * to Loot UI or Diegesis without opening an unintended cinematic scene.
 */
final class CinematicStationRegistrar {
    static final List<Direction> HORIZONTAL_SIDES = List.of(
            Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);

    private static boolean registered;

    private CinematicStationRegistrar() {}

    static void registerCommon() {
        if (registered) {
            return;
        }
        registered = true;

        AddonStations.register(new AddonStations.Definition(
                CinematicInteractionsCompat.TABLE_SCENE_ID,
                RagdollButcher.id("butcher_table"),
                ButcherStationMenu.class,
                state -> state.hasProperty(ModularButcherTableBlock.OCCUPIED)
                        && state.getValue(ModularButcherTableBlock.OCCUPIED)
                        ? HORIZONTAL_SIDES
                        : List.of()
        ));

        AddonStations.register(new AddonStations.Definition(
                CinematicInteractionsCompat.HOOK_SCENE_ID,
                RagdollButcher.id("meat_hook"),
                ButcherStationMenu.class,
                state -> state.hasProperty(MeatHookBlock.OCCUPIED)
                        && state.getValue(MeatHookBlock.OCCUPIED)
                        ? HORIZONTAL_SIDES
                        : List.of()
        ));

        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, CinematicStationRegistrar::onRightClickBlock);
    }

    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        Player player = event.getEntity();
        if (player.isSecondaryUseActive() || player.isSpectator()) {
            return;
        }
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        boolean isTable = state.getBlock() instanceof ModularButcherTableBlock;
        boolean isHook = state.getBlock() instanceof MeatHookBlock;
        if (!isTable && !isHook) {
            return;
        }
        boolean occupied = isTable
                ? state.hasProperty(ModularButcherTableBlock.OCCUPIED) && state.getValue(ModularButcherTableBlock.OCCUPIED)
                : state.hasProperty(MeatHookBlock.OCCUPIED) && state.getValue(MeatHookBlock.OCCUPIED);
        if (!occupied) {
            return;
        }

        CorpseEntity mounted = resolveMounted(level, pos, isTable);
        ItemStack mainHand = player.getMainHandItem();
        boolean shouldOpenCinematic = CompatLoader.useCinematicCarving()
                && mounted != null
                && mounted.getRemainingSteps() > 0
                && mounted.canBeCarvedWith(mainHand);
        if (shouldOpenCinematic) {
            // Let Cinematic Interactions' StationEvents intercept and start the scene cleanly.
            return;
        }

        // Prevent CI StationEvents from hijacking loot/inspection/Diegesis interactions on occupied stations.
        Vec3 hitPos = event.getHitVec().getLocation();
        if (level.isClientSide()) {
            if (isTable
                    && CompatLoader.useDiegesisCarving()
                    && mounted != null
                    && mounted.canBeCarvedWith(mainHand)
                    && DiegesisCompatBridge.tryOpenButcherTableClient(player, mounted, hitPos)) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
                return;
            }
            if (mounted != null) {
                PacketDistributor.sendToServer(new CorpseInteractPayload(
                        mounted.getId(), true, false, hitPos.x, hitPos.y, hitPos.z));
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
            }
            return;
        }

        if (level instanceof ServerLevel && player instanceof ServerPlayer serverPlayer && mounted != null) {
            if (isTable
                    && CompatLoader.useDiegesisCarving()
                    && mounted.canBeCarvedWith(mainHand)
                    && DiegesisCompatBridge.tryOpenButcherTable(serverPlayer, pos)) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.CONSUME);
                return;
            }
            mounted.handlePlayerInteract(serverPlayer, InteractionHand.MAIN_HAND, hitPos);
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.CONSUME);
        }
    }

    @Nullable
    private static CorpseEntity resolveMounted(Level level, BlockPos pos, boolean isTable) {
        if (isTable && level.getBlockEntity(pos) instanceof ButcherTableBlockEntity tableBe) {
            return tableBe.findMountedCorpse(level);
        }
        if (!isTable && level.getBlockEntity(pos) instanceof MeatHookBlockEntity hookBe) {
            return hookBe.findMountedCorpse(level);
        }
        return null;
    }
}
