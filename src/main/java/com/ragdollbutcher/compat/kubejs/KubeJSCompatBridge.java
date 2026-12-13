package com.ragdollbutcher.compat.kubejs;

import com.ragdollbutcher.compat.CompatLoader;
import com.ragdollbutcher.data.ButcherProfile;
import com.ragdollbutcher.entity.CorpseEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Classloader-safe boundary guarding KubeJS integration behind {@link CompatLoader#isKubeJSLoaded()}.
 * Contains zero references to KubeJS classes so Ragdoll Butcher runs cleanly without KubeJS installed.
 */
public final class KubeJSCompatBridge {
    private KubeJSCompatBridge() {}

    public static void fireProfilesEvent(Map<ResourceLocation, ButcherProfile> byEntity,
                                         List<ButcherProfile> byTag,
                                         Set<ResourceLocation> disabledEntities) {
        if (!CompatLoader.isKubeJSLoaded()) {
            return;
        }
        RagdollButcherKubeHooks.fireProfilesEvent(byEntity, byTag, disabledEntities);
    }

    public static boolean fireCorpseSpawn(ServerLevel level,
                                          LivingEntity victim,
                                          CorpseEntity corpse,
                                          ButcherProfile profile,
                                          List<ItemStack> nonMeatLoot,
                                          List<ItemStack> meatDrops) {
        if (!CompatLoader.isKubeJSLoaded()) {
            return true;
        }
        return RagdollButcherKubeHooks.fireCorpseSpawn(level, victim, corpse, profile, nonMeatLoot, meatDrops);
    }

    public static boolean fireButcherStep(ServerLevel level,
                                          ServerPlayer player,
                                          CorpseEntity corpse,
                                          ItemStack tool,
                                          boolean onStation,
                                          List<ItemStack> bonusDrops) {
        if (!CompatLoader.isKubeJSLoaded()) {
            return true;
        }
        return RagdollButcherKubeHooks.fireButcherStep(level, player, corpse, tool, onStation, bonusDrops);
    }

    public static void fireButcherComplete(ServerLevel level,
                                           ServerPlayer player,
                                           CorpseEntity corpse,
                                           ItemStack tool,
                                           boolean onStation,
                                           List<ItemStack> bonusDrops) {
        if (!CompatLoader.isKubeJSLoaded()) {
            return;
        }
        RagdollButcherKubeHooks.fireButcherComplete(level, player, corpse, tool, onStation, bonusDrops);
    }
}
