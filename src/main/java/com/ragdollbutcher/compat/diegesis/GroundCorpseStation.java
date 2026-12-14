package com.ragdollbutcher.compat.diegesis;

import com.pockyl.diegesis.api.Diegesis;
import com.pockyl.diegesis.api.state.StationSchema;
import com.pockyl.diegesis.api.station.StationType;
import com.pockyl.diegesis.impl.client.DiegesisClientRuntime;
import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.compat.CompatLoader;
import com.ragdollbutcher.config.RagdollButcherConfig;
import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.entity.CorpseState;
import com.ragdollbutcher.registry.ModEntities;
import com.ragdollbutcher.registry.ModTags;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Diegesis Entity Station for carving ground corpses (requires Diegesis 1.0.0-beta.26+).
 * Loaded lazily only after {@link ButcherTableStation#supportsEntityStations()} returns {@code true}.
 */
final class GroundCorpseStation {
    static final ResourceLocation ID = ButcherTableStation.GROUND_CORPSE_ID;

    private static boolean registered;

    private GroundCorpseStation() {}

    static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        StationType type = Diegesis.station(ID)
                .entity(ModEntities.CORPSE)
                .schema(StationSchema.EMPTY)
                .scene(ID)
                .logic(GroundCorpseStationLogic::new)
                .orientation(StationType.Orientation.PLAYER)
                .openWhenEntity(GroundCorpseStation::opens)
                .reach(5.5)
                .leaveWhenHurt()
                .build();
        Diegesis.register(type);
        RagdollButcher.LOGGER.info("Registered Diegesis Entity Station {} for ground corpse carving", ID);
    }

    static boolean openClient(LocalPlayer player, CorpseEntity corpse) {
        return DiegesisClientRuntime.openEntity(player, corpse, ID);
    }

    private static boolean opens(Player player, Entity entity) {
        if (!CompatLoader.useDiegesisCarving()) {
            return false;
        }
        if (!RagdollButcherConfig.ENABLE_DIEGESIS_BUTCHERING.get()
                || !RagdollButcherConfig.ENABLE_DIEGESIS_GROUND_BUTCHERING.get()) {
            return false;
        }
        if (player.isSecondaryUseActive() || !(entity instanceof CorpseEntity corpse)) {
            return false;
        }
        if (corpse.getCorpseState() != CorpseState.GROUND || corpse.getRemainingSteps() <= 0) {
            return false;
        }
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) {
            return false;
        }
        if (!player.level().isClientSide()) {
            return corpse.canBeCarvedWith(held);
        }
        return corpse.canBeCarvedWith(held) || held.is(ModTags.Items.BUTCHER_KNIVES);
    }
}
