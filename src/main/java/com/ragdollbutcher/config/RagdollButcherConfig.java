package com.ragdollbutcher.config;

import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.TranslatableEnum;

import java.util.Locale;

/**
 * Common and Client configuration specs for Ragdoll Butcher.
 */
public final class RagdollButcherConfig {
    private RagdollButcherConfig() {}

    public static final ModConfigSpec COMMON_SPEC;
    public static final ModConfigSpec CLIENT_SPEC;

    public enum CarvingAnimationProvider implements TranslatableEnum {
        AUTO,
        CINEMATIC,
        DIEGESIS,
        VANILLA;

        @Override
        public Component getTranslatedName() {
            return Component.translatable(
                    "ragdollbutcher.configuration.carvingAnimationProvider." + name().toLowerCase(Locale.ROOT));
        }
    }

    // Common / Server settings
    public static final ModConfigSpec.BooleanValue PLAYER_KILL_ONLY;
    public static final ModConfigSpec.BooleanValue ENABLE_PLAYER_CORPSES;
    public static final ModConfigSpec.BooleanValue ALLOW_PORTAL_TRANSPORT;
    public static final ModConfigSpec.BooleanValue ALLOW_MODDED_MOBS_WITHOUT_BUILTIN_RAGDOLL;
    public static final ModConfigSpec.BooleanValue ENABLE_GENERIC_MODDED_RAGDOLLS;
    public static final ModConfigSpec.IntValue CORPSE_LIFETIME_TICKS;
    public static final ModConfigSpec.IntValue EMPTY_CORPSE_LIFETIME_TICKS;
    public static final ModConfigSpec.IntValue MAX_CORPSES_PER_AREA;
    public static final ModConfigSpec.IntValue AREA_CAP_RADIUS;
    public static final ModConfigSpec.DoubleValue STATION_BONUS_MULTIPLIER;
    public static final ModConfigSpec.BooleanValue ENABLE_BOSS_VANILLA_BONUSES;
    public static final ModConfigSpec.DoubleValue CORPSE_INTERACTION_RANGE;
    public static final ModConfigSpec.BooleanValue ENABLE_WEIGHT_PENALTY;
    public static final ModConfigSpec.BooleanValue ALLOW_TOW_ROPE_LARGE_CORPSES;
    public static final ModConfigSpec.EnumValue<CarvingAnimationProvider> CARVING_ANIMATION_PROVIDER;
    public static final ModConfigSpec.BooleanValue ENABLE_DIEGESIS_BUTCHERING;
    public static final ModConfigSpec.BooleanValue ENABLE_DIEGESIS_GROUND_BUTCHERING;
    public static final ModConfigSpec.BooleanValue ENABLE_CINEMATIC_GROUND_BUTCHERING;

    // Client settings
    public static final ModConfigSpec.BooleanValue ALLOW_SHIFT_RIGHT_CLICK_MOVE;
    public static final ModConfigSpec.IntValue CARRY_HOLD_TICKS;
    public static final ModConfigSpec.BooleanValue HIDE_STATIC_HUD_WHEN_JADE_PRESENT;

    static {
        ModConfigSpec.Builder common = new ModConfigSpec.Builder();

        common.push("spawning");
        PLAYER_KILL_ONLY = common
                .comment("Only create interactive corpses when killed by a player, preserving vanilla mob farms.")
                .define("playerKillOnly", true);
        ENABLE_PLAYER_CORPSES = common
                .comment("Also create Ragdoll Butcher corpses when players die. Disabled by default to avoid conflicts with grave/corpse mods.")
                .define("enablePlayerCorpses", false);
        ALLOW_PORTAL_TRANSPORT = common
                .comment("Allow CorpseEntity instances (including carried or cart-loaded corpses) to travel through Nether/End portals.")
                .define("allowPortalTransport", true);
        ALLOW_MODDED_MOBS_WITHOUT_BUILTIN_RAGDOLL = common
                .comment("Allow non-vanilla (modded) mobs without a built-in Ragdollified skeleton (such as Naturalist wildlife) to spawn interactive corpses.")
                .define("allowModdedMobsWithoutBuiltInRagdoll", true);
        ENABLE_GENERIC_MODDED_RAGDOLLS = common
                .comment("Automatically enable Ragdollified's generic model-measured physics ragdolls for compatible modded mobs (such as Naturalist) even if enableGenericMobRagdolls is off in Ragdollified. Mobs whose models cannot be measured fall back to a static lying corpse.")
                .define("enableGenericModdedRagdolls", true);
        common.pop();

        common.push("lifecycle");
        CORPSE_LIFETIME_TICKS = common
                .comment("Fixed lifetime in ticks before an unpreserved ground corpse despawns (6000 = 5 minutes).")
                .defineInRange("corpseLifetimeTicks", 6000, 20, 72000);
        EMPTY_CORPSE_LIFETIME_TICKS = common
                .comment("Fast despawn lifetime in ticks for ground corpses that have no loot and cannot be butchered (300 = 15 seconds).")
                .defineInRange("emptyCorpseLifetimeTicks", 300, 20, 72000);
        MAX_CORPSES_PER_AREA = common
                .comment("Maximum number of ground corpses allowed within areaCapRadius before oldest corpses are cleaned up.")
                .defineInRange("maxCorpsesPerArea", 24, 1, 256);
        AREA_CAP_RADIUS = common
                .comment("Radius in blocks used for maxCorpsesPerArea enforcement.")
                .defineInRange("areaCapRadius", 32, 8, 128);
        common.pop();

        common.push("butchering");
        CORPSE_INTERACTION_RANGE = common
                .comment("Horizontal interaction distance (in blocks) for looting and carving corpses (1.5-2.0 recommended). Larger tiers add a small edge offset.")
                .defineInRange("corpseInteractionRange", 2.0, 1.0, 6.0);
        STATION_BONUS_MULTIPLIER = common
                .comment("Default yield multiplier when butchering a corpse on a Modular Butcher Table or Meat Hook.")
                .defineInRange("stationBonusMultiplier", 2.0, 1.0, 5.0);
        ENABLE_BOSS_VANILLA_BONUSES = common
                .comment("Grant sensible vanilla bonus resources when carving large/boss mobs without custom meat on a large table.")
                .define("enableBossVanillaBonuses", true);
        CARVING_ANIMATION_PROVIDER = common
                .comment("Preferred 3D carving animation backend when optional compatibility mods are installed (AUTO prioritizes Cinematic Interactions, then Diegesis / Hands-On Delight, else Vanilla).")
                .defineEnum("carvingAnimationProvider", CarvingAnimationProvider.AUTO);
        ENABLE_DIEGESIS_BUTCHERING = common
                .comment("Enable Hands-On Delight / Diegesis 3D in-world carving view when right-clicking a mounted corpse on a Modular Butcher Table with a knife.")
                .define("enableDiegesisButchering", true);
        ENABLE_DIEGESIS_GROUND_BUTCHERING = common
                .comment("Enable Diegesis 3D in-world carving view when right-clicking a ground corpse with a knife (requires Diegesis 1.0.0-beta.26+).")
                .define("enableDiegesisGroundButchering", true);
        ENABLE_CINEMATIC_GROUND_BUTCHERING = common
                .comment("Enable Cinematic Interactions-style 3D first-person carving view when right-clicking a ground corpse with a knife.")
                .define("enableCinematicGroundButchering", true);
        common.pop();

        common.push("movement");
        ENABLE_WEIGHT_PENALTY = common
                .comment("Apply movement speed slowness proportional to corpse weight while dragging, towing, or carrying a corpse.")
                .define("enableWeightPenalty", true);
        ALLOW_TOW_ROPE_LARGE_CORPSES = common
                .comment("Allow using a Tow Rope to drag Large and Colossal corpses (such as Warden, Sniffer, or Ender Dragon).")
                .define("allowTowRopeLargeCorpses", true);
        common.pop();

        COMMON_SPEC = common.build();

        ModConfigSpec.Builder client = new ModConfigSpec.Builder();

        client.push("controls");
        ALLOW_SHIFT_RIGHT_CLICK_MOVE = client
                .comment("Enable default Shift+Right-Click mouse actions for dragging (tap) and carrying (hold). Turn off if using custom keybinds exclusively.")
                .define("allowShiftRightClickMove", true);
        CARRY_HOLD_TICKS = client
                .comment("Hold duration in ticks (~12 = 0.6s) required to lift a corpse onto your shoulder via Shift+Right-Click.")
                .defineInRange("carryHoldTicks", 12, 2, 60);
        client.pop();

        client.push("hud");
        HIDE_STATIC_HUD_WHEN_JADE_PRESENT = client
                .comment("Hide Ragdoll Butcher's static crosshair info box when Jade is installed, keeping only active knife/carry progress HUDs.")
                .define("hideStaticHudWhenJadePresent", true);
        client.pop();

        CLIENT_SPEC = client.build();
    }
}
