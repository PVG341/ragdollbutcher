package com.ragdollbutcher.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.compat.kubejs.KubeJSCompatBridge;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.EntityType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Loads datapack butcher profiles from {@code data/<namespace>/ragdollbutcher/butcher_profiles/*.json}
 * and exposes resolution with tag and dimension fallbacks + programmatic overrides for KubeJS.
 */
public final class ButcherProfileManager extends SimpleJsonResourceReloadListener {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final String DIRECTORY = "ragdollbutcher/butcher_profiles";
    public static final ButcherProfileManager INSTANCE = new ButcherProfileManager();

    private volatile Map<ResourceLocation, ButcherProfile> baseByEntity = Map.of();
    private volatile List<ButcherProfile> baseByEntityTag = List.of();
    private volatile Map<ResourceLocation, ButcherProfile> byEntity = Map.of();
    private volatile List<ButcherProfile> byEntityTag = List.of();
    private volatile Set<ResourceLocation> disabledEntities = Set.of();
    private final Map<ResourceLocation, ButcherProfile> scriptOverrides = new HashMap<>();

    private ButcherProfileManager() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects,
                         ResourceManager resourceManager,
                         ProfilerFiller profiler) {
        Map<ResourceLocation, ButcherProfile> loadedByEntity = new HashMap<>();
        List<ButcherProfile> loadedByTag = new ArrayList<>();

        for (Map.Entry<ResourceLocation, JsonElement> entry : objects.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            ButcherProfile.CODEC.parse(JsonOps.INSTANCE, entry.getValue())
                    .resultOrPartial(err -> RagdollButcher.LOGGER.error(
                            "Failed to parse butcher profile {}: {}", fileId, err))
                    .ifPresent(profile -> {
                        if (profile.entity().isPresent()) {
                            loadedByEntity.put(profile.entity().get(), profile);
                        } else if (profile.entityTag().isPresent()) {
                            loadedByTag.add(profile);
                        } else {
                            RagdollButcher.LOGGER.warn(
                                    "Ignoring butcher profile {} without 'entity' or 'entity_tag'", fileId);
                        }
                    });
        }

        synchronized (this) {
            this.baseByEntity = Map.copyOf(loadedByEntity);
            this.baseByEntityTag = List.copyOf(loadedByTag);
        }
        reapplyScriptProfiles();
    }

    public synchronized void reapplyScriptProfiles() {
        Map<ResourceLocation, ButcherProfile> mergedByEntity = new HashMap<>(this.baseByEntity);
        List<ButcherProfile> mergedByTag = new ArrayList<>(this.baseByEntityTag);
        mergedByEntity.putAll(this.scriptOverrides);

        Set<ResourceLocation> scriptDisabled = new HashSet<>();
        KubeJSCompatBridge.fireProfilesEvent(mergedByEntity, mergedByTag, scriptDisabled);

        this.byEntity = Map.copyOf(mergedByEntity);
        this.byEntityTag = List.copyOf(mergedByTag);
        this.disabledEntities = Set.copyOf(scriptDisabled);

        RagdollButcher.LOGGER.info(
                "Loaded {} entity butcher profiles and {} tag profiles ({} script-disabled)",
                this.byEntity.size(), this.byEntityTag.size(), this.disabledEntities.size());
    }

    public boolean isScriptDisabled(EntityType<?> entityType) {
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(entityType);
        return this.disabledEntities.contains(key);
    }

    public ButcherProfile resolve(EntityType<?> entityType) {
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(entityType);
        ButcherProfile direct = byEntity.get(key);
        if (direct != null) {
            return direct;
        }
        for (ButcherProfile tagProfile : byEntityTag) {
            if (tagProfile.entityTag().isPresent() && entityType.is(tagProfile.entityTag().get())) {
                return tagProfile;
            }
        }
        return ButcherProfile.defaultFor(entityType);
    }

    public synchronized void registerScriptOverride(ResourceLocation entityId, ButcherProfile profile) {
        scriptOverrides.put(entityId, profile);
    }

    public synchronized void clearScriptOverrides() {
        scriptOverrides.clear();
    }
}
