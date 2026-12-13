package com.ragdollbutcher.registry;

import com.ragdollbutcher.RagdollButcher;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;

/**
 * Shared item and entity tags for data-driven looting and butchering.
 */
public final class ModTags {
    private ModTags() {}

    public static final class Items {
        private Items() {}

        /** Tools capable of carving corpses (includes mod knife, #c:tools/knives, #farmersdelight:tools/knives). */
        public static final TagKey<Item> BUTCHER_KNIVES = TagKey.create(
                Registries.ITEM, RagdollButcher.id("butcher_knives"));

        /** Drops held back from the Loot UI that require butchering to harvest. */
        public static final TagKey<Item> BUTCHER_ONLY = TagKey.create(
                Registries.ITEM, RagdollButcher.id("butcher_only"));
    }

    public static final class EntityTypes {
        private EntityTypes() {}

        /** Entities that should always drop vanilla loot instead of spawning a corpse. */
        public static final TagKey<EntityType<?>> CORPSE_DENYLIST = TagKey.create(
                Registries.ENTITY_TYPE, RagdollButcher.id("corpse_denylist"));

        /** Entities explicitly enabled for butchering regardless of automatic heuristics. */
        public static final TagKey<EntityType<?>> FORCE_BUTCHERABLE = TagKey.create(
                Registries.ENTITY_TYPE, RagdollButcher.id("force_butcherable"));

        /** Cart entities capable of hauling Ragdoll Butcher corpses. */
        public static final TagKey<EntityType<?>> CORPSE_CARTS = TagKey.create(
                Registries.ENTITY_TYPE, RagdollButcher.id("corpse_carts"));
    }
}
