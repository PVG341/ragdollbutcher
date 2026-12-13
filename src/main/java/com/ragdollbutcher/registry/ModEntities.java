package com.ragdollbutcher.registry;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.entity.CorpseEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Entity type registry for Ragdoll Butcher.
 */
public final class ModEntities {
    private ModEntities() {}

    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, RagdollButcher.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<CorpseEntity>> CORPSE = ENTITIES.register(
            "corpse",
            () -> EntityType.Builder.<CorpseEntity>of(CorpseEntity::new, MobCategory.MISC)
                    .sized(0.9f, 0.5f)
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build("corpse")
    );
}
