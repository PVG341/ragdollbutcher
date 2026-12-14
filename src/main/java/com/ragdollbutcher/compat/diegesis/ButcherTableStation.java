package com.ragdollbutcher.compat.diegesis;

import com.pockyl.diegesis.api.Diegesis;
import com.pockyl.diegesis.api.state.StationSchema;
import com.pockyl.diegesis.api.station.StationType;
import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.block.entity.ButcherTableBlockEntity;
import com.ragdollbutcher.compat.CompatLoader;
import com.ragdollbutcher.config.RagdollButcherConfig;
import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.registry.ModBlocks;
import com.ragdollbutcher.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Supplier;

/**
 * Registers the Modular Butcher Table as a Diegesis workstation when Diegesis / Hands-On Delight is loaded,
 * and checks runtime Entity Station support (Diegesis 1.0.0-beta.26+) for ground corpse carving.
 */
public final class ButcherTableStation {
    public static final ResourceLocation ID = RagdollButcher.id("butcher_table");
    public static final ResourceLocation GROUND_CORPSE_ID = RagdollButcher.id("ground_corpse");
    public static final ResourceLocation EFFECT_CUT = RagdollButcher.id("butcher_cut");
    public static final String ACTION_CUT = "butcher_cut";

    static final String KEY_ACTIVE = "Active";
    static final String KEY_CORPSE_ID = "CorpseId";
    static final String KEY_REMAINING_STEPS = "RemainingSteps";
    static final String KEY_MAX_STEPS = "MaxSteps";
    static final String KEY_SIZE_TIER = "SizeTier";
    static final String KEY_TABLE_SPAN = "TableSpan";
    static final String KEY_BLOOD_COLOR = "BloodColor";
    static final String KEY_POS_X = "PosX";
    static final String KEY_POS_Y = "PosY";
    static final String KEY_POS_Z = "PosZ";
    static final String KEY_YAW = "Yaw";
    static final String KEY_WIDTH = "Width";
    static final String KEY_HEIGHT = "Height";

    static final String KEY_CUT_X = "CutX";
    static final String KEY_CUT_Y = "CutY";
    static final String KEY_CUT_Z = "CutZ";
    static final String KEY_CUT_INDEX = "CutIndex";
    static final String KEY_FINISHED = "Finished";

    private static boolean registered;
    private static boolean groundRegistered;
    private static volatile Boolean entityStationsSupported;

    private ButcherTableStation() {}

    public static boolean supportsEntityStations() {
        Boolean cached = entityStationsSupported;
        if (cached != null) {
            return cached;
        }
        boolean supported = false;
        try {
            StationType.Builder.class.getMethod("entity", Supplier.class);
            Diegesis.class.getMethod("openEntity", ServerPlayer.class, Entity.class, ResourceLocation.class);
            supported = true;
        } catch (NoSuchMethodException | SecurityException | LinkageError ignored) {
            supported = false;
        }
        entityStationsSupported = supported;
        return supported;
    }

    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        StationType type = Diegesis.station(ID)
                .block(ModBlocks.BUTCHER_TABLE)
                .schema(StationSchema.EMPTY)
                .scene(ID)
                .logic(ButcherTableStationLogic::new)
                .orientation(StationType.Orientation.PLAYER)
                .openWhen(ButcherTableStation::opens)
                .reach(8.5)
                .build();
        Diegesis.register(type);
        RagdollButcher.LOGGER.info("Registered Diegesis station {} for Modular Butcher Table", ID);
    }

    public static synchronized void registerGroundCorpseIfSupported() {
        if (groundRegistered) {
            return;
        }
        groundRegistered = true;
        if (!supportsEntityStations()) {
            RagdollButcher.LOGGER.info(
                    "Installed Diegesis version does not expose Entity Stations; ground 3D carving requires Diegesis 1.0.0-beta.26+ (Butcher Table 3D carving remains enabled)."
            );
            return;
        }
        GroundCorpseStation.register();
    }

    static boolean openForPlayer(ServerPlayer player, BlockPos pos) {
        return Diegesis.open(player, pos);
    }

    public static boolean opens(Player player, BlockPos pos, BlockState state) {
        if (!CompatLoader.useDiegesisCarving()) {
            return false;
        }
        if (!RagdollButcherConfig.ENABLE_DIEGESIS_BUTCHERING.get()) {
            return false;
        }
        if (player.isSecondaryUseActive()) {
            return false;
        }
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) {
            return false;
        }
        if (!(player.level().getBlockEntity(pos) instanceof ButcherTableBlockEntity tableBe)) {
            return false;
        }
        CorpseEntity corpse = tableBe.findMountedCorpse(player.level());
        if (corpse == null || corpse.getRemainingSteps() <= 0) {
            return false;
        }
        if (!player.level().isClientSide()) {
            return corpse.canBeCarvedWith(held);
        }
        return corpse.canBeCarvedWith(held) || held.is(ModTags.Items.BUTCHER_KNIVES);
    }
}
