package com.ragdollbutcher.compat.kubejs;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.data.ButcherProfile;
import dev.latvian.mods.kubejs.event.KubeEvent;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Event fired on server script reload ({@code RagdollButcherEvents.profiles}) allowing scripts
 * to add, customize, remove, or disable corpse/butcher profiles for vanilla and modded mobs.
 */
public class ButcherProfilesKubeEvent implements KubeEvent {
    private final Map<ResourceLocation, ButcherProfile> byEntity;
    private final List<ButcherProfile> byTag;
    private final Set<ResourceLocation> disabledEntities;

    public ButcherProfilesKubeEvent(Map<ResourceLocation, ButcherProfile> byEntity,
                                    List<ButcherProfile> byTag,
                                    Set<ResourceLocation> disabledEntities) {
        this.byEntity = byEntity;
        this.byTag = byTag;
        this.disabledEntities = disabledEntities;
    }

    public void add(String entityId, Consumer<ButcherProfileBuilder> configure) {
        ResourceLocation id = parseId(entityId);
        if (id == null || configure == null) {
            return;
        }
        ButcherProfileBuilder builder = ButcherProfileBuilder.fromEntity(id);
        configure.accept(builder);
        this.disabledEntities.remove(id);
        this.byEntity.put(id, builder.build());
    }

    public void modify(String entityId, Consumer<ButcherProfileBuilder> configure) {
        ResourceLocation id = parseId(entityId);
        if (id == null || configure == null) {
            return;
        }
        ButcherProfile existing = this.byEntity.get(id);
        ButcherProfileBuilder builder = existing != null
                ? ButcherProfileBuilder.fromExisting(id, existing)
                : ButcherProfileBuilder.fromEntity(id);
        configure.accept(builder);
        this.disabledEntities.remove(id);
        this.byEntity.put(id, builder.build());
    }

    public void addTag(String entityTagId, Consumer<ButcherProfileBuilder> configure) {
        if (entityTagId == null || entityTagId.isBlank() || configure == null) {
            return;
        }
        String normalized = entityTagId.trim();
        if (normalized.startsWith("#")) {
            normalized = normalized.substring(1);
        }
        ResourceLocation tagLoc = parseId(normalized);
        if (tagLoc == null) {
            return;
        }
        TagKey<EntityType<?>> tagKey = TagKey.create(Registries.ENTITY_TYPE, tagLoc);
        ButcherProfileBuilder builder = ButcherProfileBuilder.fromEntityTag(tagKey);
        configure.accept(builder);
        this.byTag.removeIf(p -> p.entityTag().map(tagKey::equals).orElse(false));
        this.byTag.add(builder.build());
    }

    public void remove(String entityId) {
        ResourceLocation id = parseId(entityId);
        if (id != null) {
            this.byEntity.remove(id);
        }
    }

    public void disableCorpse(String entityId) {
        ResourceLocation id = parseId(entityId);
        if (id != null) {
            this.byEntity.remove(id);
            this.disabledEntities.add(id);
        }
    }

    private static ResourceLocation parseId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        ResourceLocation parsed = ResourceLocation.tryParse(raw.trim());
        if (parsed == null) {
            RagdollButcher.LOGGER.warn("Ignoring invalid KubeJS resource id '{}'", raw);
        }
        return parsed;
    }
}
