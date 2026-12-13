package com.ragdollbutcher.compat.kubejs;

import com.ragdollbutcher.data.ButcherProfile;
import com.ragdollbutcher.entity.CorpseEntity;
import dev.latvian.mods.kubejs.level.KubeLevelEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Cancellable event fired right before a killed mob's drops are transferred into a {@link CorpseEntity}.
 */
public class CorpseSpawnKubeEvent implements KubeLevelEvent {
    private final ServerLevel level;
    private final LivingEntity victim;
    private final CorpseEntity corpse;
    private final ButcherProfile profile;
    private final String mobTypeId;
    private final List<ItemStack> nonMeatLoot;
    private final List<ItemStack> meatDrops;

    public CorpseSpawnKubeEvent(ServerLevel level,
                                LivingEntity victim,
                                CorpseEntity corpse,
                                ButcherProfile profile,
                                List<ItemStack> nonMeatLoot,
                                List<ItemStack> meatDrops) {
        this.level = level;
        this.victim = victim;
        this.corpse = corpse;
        this.profile = profile;
        this.mobTypeId = BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()).toString();
        this.nonMeatLoot = nonMeatLoot;
        this.meatDrops = meatDrops;
    }

    @Override
    public ServerLevel getLevel() {
        return this.level;
    }

    public LivingEntity getVictim() {
        return this.victim;
    }

    public String getMobTypeId() {
        return this.mobTypeId;
    }

    public CorpseEntity getCorpse() {
        return this.corpse;
    }

    public ButcherProfile getProfile() {
        return this.profile;
    }

    public void addLoot(ItemStack stack) {
        if (stack != null && !stack.isEmpty()) {
            this.nonMeatLoot.add(stack.copy());
        }
    }

    public void addButcherDrop(ItemStack stack) {
        if (stack != null && !stack.isEmpty()) {
            this.meatDrops.add(stack.copy());
        }
    }
}
