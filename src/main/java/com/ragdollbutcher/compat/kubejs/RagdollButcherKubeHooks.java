package com.ragdollbutcher.compat.kubejs;

import com.ragdollbutcher.data.ButcherProfile;
import com.ragdollbutcher.entity.CorpseEntity;
import dev.latvian.mods.kubejs.event.EventResult;
import dev.latvian.mods.kubejs.script.ScriptType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Runtime dispatcher for {@link RagdollButcherKubeEvents}. Every method performs a zero-allocation
 * {@code hasListeners()} short-circuit before instantiating any event object.
 */
final class RagdollButcherKubeHooks {
    private RagdollButcherKubeHooks() {}

    static void fireProfilesEvent(Map<ResourceLocation, ButcherProfile> byEntity,
                                  List<ButcherProfile> byTag,
                                  Set<ResourceLocation> disabledEntities) {
        if (!RagdollButcherKubeEvents.PROFILES.hasListeners()) {
            return;
        }
        RagdollButcherKubeEvents.PROFILES.post(
                ScriptType.SERVER,
                new ButcherProfilesKubeEvent(byEntity, byTag, disabledEntities)
        );
    }

    static boolean fireCorpseSpawn(ServerLevel level,
                                   LivingEntity victim,
                                   CorpseEntity corpse,
                                   ButcherProfile profile,
                                   List<ItemStack> nonMeatLoot,
                                   List<ItemStack> meatDrops) {
        if (!RagdollButcherKubeEvents.CORPSE_SPAWN.hasListeners()) {
            return true;
        }
        EventResult result = RagdollButcherKubeEvents.CORPSE_SPAWN.post(
                ScriptType.SERVER,
                new CorpseSpawnKubeEvent(level, victim, corpse, profile, nonMeatLoot, meatDrops)
        );
        return !result.interruptFalse();
    }

    static boolean fireButcherStep(ServerLevel level,
                                   ServerPlayer player,
                                   CorpseEntity corpse,
                                   ItemStack tool,
                                   boolean onStation,
                                   List<ItemStack> bonusDrops) {
        if (!RagdollButcherKubeEvents.BUTCHER_STEP.hasListeners()) {
            return true;
        }
        EventResult result = RagdollButcherKubeEvents.BUTCHER_STEP.post(
                ScriptType.SERVER,
                new ButcherStepKubeEvent(level, player, corpse, tool, onStation, bonusDrops)
        );
        return !result.interruptFalse();
    }

    static void fireButcherComplete(ServerLevel level,
                                    ServerPlayer player,
                                    CorpseEntity corpse,
                                    ItemStack tool,
                                    boolean onStation,
                                    List<ItemStack> bonusDrops) {
        if (!RagdollButcherKubeEvents.BUTCHER_COMPLETE.hasListeners()) {
            return;
        }
        RagdollButcherKubeEvents.BUTCHER_COMPLETE.post(
                ScriptType.SERVER,
                new ButcherCompleteKubeEvent(level, player, corpse, tool, onStation, bonusDrops)
        );
    }
}
