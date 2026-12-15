package com.ragdollbutcher.event;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.compat.kubejs.KubeJSCompatBridge;
import com.ragdollbutcher.config.RagdollButcherConfig;
import com.ragdollbutcher.data.ButcherProfile;
import com.ragdollbutcher.data.ButcherProfileManager;
import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.entity.CorpseState;
import com.ragdollbutcher.integration.ragdollified.RagdollifiedBridge;
import com.ragdollbutcher.registry.ModEntities;
import com.ragdollbutcher.registry.ModTags;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Intercepts eligible mob deaths on {@link LivingDropsEvent} (LOWEST) so Ragdollified's death hooks
 * and vanilla boss events run uninterrupted while drops split cleanly into non-meat loot vs butcher meat.
 */
@EventBusSubscriber(modid = RagdollButcher.MOD_ID)
public final class CorpseDeathHandler {
    private CorpseDeathHandler() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDrops(LivingDropsEvent event) {
        if (event.isCanceled()) {
            return;
        }
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level)) {
            return;
        }
        if (!shouldCreateCorpse(victim, event.getSource(), event.isRecentlyHit())) {
            return;
        }

        CorpseEntity corpse = ModEntities.CORPSE.get().create(level);
        if (corpse == null) {
            return;
        }

        ButcherProfile profile = ButcherProfileManager.INSTANCE.resolve(victim.getType());

        List<ItemStack> nonMeatLoot = new ArrayList<>();
        List<ItemStack> meatDrops = new ArrayList<>();
        for (ItemEntity dropEntity : event.getDrops()) {
            ItemStack stack = dropEntity.getItem().copy();
            if (stack.isEmpty()) {
                continue;
            }
            if (profile.autoSplitMobLoot() && stack.is(ModTags.Items.BUTCHER_ONLY)) {
                meatDrops.add(stack);
            } else {
                nonMeatLoot.add(stack);
            }
        }

        if (profile.fieldLootTable().isPresent()) {
            ResourceKey<LootTable> tableKey = ResourceKey.create(
                    Registries.LOOT_TABLE, profile.fieldLootTable().get());
            LootTable fieldTable = level.getServer().reloadableRegistries().getLootTable(tableKey);
            Player creditPlayer = victim.getKillCredit() instanceof Player kp
                    ? kp
                    : (event.getSource().getEntity() instanceof Player sp ? sp : null);
            LootParams params = new LootParams.Builder(level)
                    .withParameter(LootContextParams.THIS_ENTITY, victim)
                    .withParameter(LootContextParams.ORIGIN, victim.position())
                    .withParameter(LootContextParams.DAMAGE_SOURCE, event.getSource())
                    .withOptionalParameter(LootContextParams.ATTACKING_ENTITY, event.getSource().getEntity())
                    .withOptionalParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, event.getSource().getDirectEntity())
                    .withOptionalParameter(LootContextParams.LAST_DAMAGE_PLAYER, creditPlayer)
                    .create(LootContextParamSets.ENTITY);
            for (ItemStack extra : fieldTable.getRandomItems(params)) {
                if (!extra.isEmpty()) {
                    meatDrops.add(extra);
                }
            }
        }

        if (!KubeJSCompatBridge.fireCorpseSpawn(level, victim, corpse, profile, nonMeatLoot, meatDrops)) {
            return;
        }

        enforceAreaCap(level, victim.position());

        corpse.moveTo(victim.getX(), victim.getY(), victim.getZ(), victim.yBodyRot, 0.0f);
        corpse.initializeFromVictim(victim, profile, nonMeatLoot, meatDrops);
        if (level.addFreshEntity(corpse)) {
            event.getDrops().clear();
        }
    }

    private static boolean shouldCreateCorpse(LivingEntity victim, DamageSource source, boolean recentlyHit) {
        if (victim instanceof ArmorStand) {
            return false;
        }
        if (victim instanceof Player && !RagdollButcherConfig.ENABLE_PLAYER_CORPSES.get()) {
            return false;
        }
        if (victim instanceof Slime slime && slime.getSize() > 1) {
            return false;
        }
        if (victim.getType().is(ModTags.EntityTypes.CORPSE_DENYLIST)
                || ButcherProfileManager.INSTANCE.isScriptDisabled(victim.getType())) {
            return false;
        }
        if (RagdollButcherConfig.PLAYER_KILL_ONLY.get() && !isPlayerKill(victim, source, recentlyHit)) {
            return false;
        }
        if (RagdollifiedBridge.canHaveRagdoll(victim)) {
            return true;
        }
        if (!RagdollButcherConfig.ALLOW_MODDED_MOBS_WITHOUT_BUILTIN_RAGDOLL.get()) {
            return false;
        }
        ResourceLocation entityId = BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType());
        return !"minecraft".equals(entityId.getNamespace());
    }

    private static boolean isPlayerKill(LivingEntity victim, DamageSource source, boolean recentlyHit) {
        return source.getEntity() instanceof Player
                || source.getDirectEntity() instanceof Player
                || (recentlyHit && victim.getKillCredit() instanceof Player);
    }

    private static void enforceAreaCap(ServerLevel level, Vec3 center) {
        int maxCap = RagdollButcherConfig.MAX_CORPSES_PER_AREA.get();
        double radius = RagdollButcherConfig.AREA_CAP_RADIUS.get();
        double radiusSq = radius * radius;
        AABB searchBox = AABB.ofSize(center, radius * 2.0, radius * 2.0, radius * 2.0);

        List<CorpseEntity> nearbyGround = new ArrayList<>(level.getEntitiesOfClass(
                CorpseEntity.class,
                searchBox,
                c -> !c.isRemoved()
                        && c.getCorpseState() == CorpseState.GROUND
                        && c.position().distanceToSqr(center) <= radiusSq));
        if (nearbyGround.size() < maxCap) {
            return;
        }

        nearbyGround.sort(Comparator
                .comparingInt((CorpseEntity c) -> c.isEmptyCorpse() ? 0 : 1)
                .thenComparingInt(CorpseEntity::getDespawnTicks));

        while (nearbyGround.size() >= maxCap && !nearbyGround.isEmpty()) {
            CorpseEntity oldest = nearbyGround.remove(0);
            oldest.discard();
        }
    }
}
