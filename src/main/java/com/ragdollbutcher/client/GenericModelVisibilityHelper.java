package com.ragdollbutcher.client;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.client.render.CorpseEntityRenderer;
import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.mixin.ModelPartAccessor;
import com.raiiiden.ragdollified.GenericRig;
import com.raiiiden.ragdollified.client.ClientRagdoll;
import com.raiiiden.ragdollified.client.GenericRigExtractor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * Synchronizes {@link ModelPart#visible} flags on all models held by an entity renderer (and their
 * cloned {@link GenericRigExtractor.Rig} trees in Ragdollified 1.2.2+) right before Ragdollified
 * measures a {@code GENERIC} rig or renders one, welds sub-parts with detached pivots back into
 * their parent bone without polluting Ragdollified caches, and restores {@code skipDraw} cleanly.
 */
public final class GenericModelVisibilityHelper {
    private static final float MAX_LOCAL_PIVOT_GAP_PIXELS = 8.0f;
    private static final int MAX_MODEL_WALK_DEPTH = 16;
    private static final PartPair[] EMPTY_PAIRS = new PartPair[0];

    private static final Map<String, LivingEntity> DEFAULT_DUMMY_CACHE = new HashMap<>();
    private static final Map<Class<?>, List<Field>> RENDERER_MODEL_FIELDS = new HashMap<>();
    private static final Map<GenericRigExtractor.Rig, PartPair[]> RIG_PAIR_CACHE = new WeakHashMap<>();
    private static final Set<Class<?>> WARNED_SETUP_ANIM = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final ThreadLocal<Set<ModelPart>> TEMP_SKIPPED_PARTS =
            ThreadLocal.withInitial(() -> Collections.newSetFromMap(new IdentityHashMap<>()));

    @Nullable
    private static volatile Method cachedGetGenericRigMethod;
    private static volatile boolean getGenericRigLookedUp;

    private record NamedPart(String name, ModelPart part) {}

    private record PartPair(ModelPart live, ModelPart cloned) {}

    private GenericModelVisibilityHelper() {}

    public static void clearCache() {
        DEFAULT_DUMMY_CACHE.clear();
        synchronized (RIG_PAIR_CACHE) {
            RIG_PAIR_CACHE.clear();
        }
    }

    public static void prepareForRigMeasurement(@Nullable LivingEntity entity) {
        restoreAfterRigMeasurement(null, null);
        if (entity == null || entity.level() == null) {
            return;
        }
        EntityRenderer<?> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
        if (!(renderer instanceof LivingEntityRenderer<?, ?> living)) {
            return;
        }

        Entity created = entity.getType().create(entity.level());
        LivingEntity clean = created instanceof LivingEntity livingCreated ? livingCreated : entity;
        clean.hurtTime = 0;
        clean.deathTime = 0;
        clean.tickCount = 0;

        Set<ModelPart> skipped = TEMP_SKIPPED_PARTS.get();
        Set<ModelPart> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        for (EntityModel<?> model : collectRendererModels(living)) {
            invokeSetupAnim(model, clean);
            resetModelPoses(model);
            visitModelRoots(model, root -> markDetachedPivotChildren(root, false, skipped, visited, 0));
        }
    }

    public static void restoreAfterRigMeasurement(@Nullable LivingEntity entity,
                                                  @Nullable GenericRigExtractor.Rig rig) {
        Set<ModelPart> skipped = TEMP_SKIPPED_PARTS.get();
        if (skipped.isEmpty()) {
            return;
        }
        try {
            if (rig != null && entity != null) {
                EntityRenderer<?> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
                if (renderer instanceof LivingEntityRenderer<?, ?> living) {
                    List<EntityModel<?>> models = collectRendererModels(living);
                    PartPair[] pairs = getOrBuildRigPairs(rig, models);
                    int restoredClones = 0;
                    for (PartPair pair : pairs) {
                        if (skipped.contains(pair.live())) {
                            pair.cloned().skipDraw = false;
                            restoredClones++;
                        }
                    }
                    if (restoredClones > 0) {
                        RagdollButcher.LOGGER.info(
                                "Welded {} detached-pivot model part(s) into parent bone for {}",
                                restoredClones, BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
                    }
                }
            }
        } finally {
            for (ModelPart part : skipped) {
                part.skipDraw = false;
            }
            skipped.clear();
        }
    }

    public static void prepareForGenericRender(@Nullable ClientRagdoll ragdoll) {
        if (ragdoll == null) {
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }

        LivingEntity dummy = resolveCorpseDummy(level, ragdoll);
        if (dummy == null) {
            return;
        }

        EntityRenderer<?> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(dummy);
        if (!(renderer instanceof LivingEntityRenderer<?, ?> living)) {
            return;
        }

        List<EntityModel<?>> models = collectRendererModels(living);
        for (EntityModel<?> model : models) {
            invokeSetupAnim(model, dummy);
        }

        GenericRigExtractor.Rig rig = resolveRigForRagdoll(ragdoll);
        if (rig == null) {
            return;
        }

        PartPair[] pairs = getOrBuildRigPairs(rig, models);
        if (pairs.length > 0) {
            for (PartPair pair : pairs) {
                pair.cloned().visible = pair.live().visible;
            }
        } else {
            for (ModelPart part : rig.renderParts()) {
                part.visible = true;
            }
        }
    }

    private static void markDetachedPivotChildren(ModelPart part,
                                                  boolean hasCubeAncestor,
                                                  Set<ModelPart> skipped,
                                                  Set<ModelPart> visited,
                                                  int depth) {
        if (depth >= MAX_MODEL_WALK_DEPTH || !part.visible || !visited.add(part)) {
            return;
        }

        boolean weldedToParent = false;
        boolean hasOwnCubes = false;
        if (!part.skipDraw) {
            float[] bounds = computeOwnCubeBounds(part);
            if (bounds != null) {
                float halfX = (bounds[3] - bounds[0]) * 0.5f;
                float halfY = (bounds[4] - bounds[1]) * 0.5f;
                float halfZ = (bounds[5] - bounds[2]) * 0.5f;
                hasOwnCubes = halfX >= 0.5f || halfY >= 0.5f || halfZ >= 0.5f;
                if (hasCubeAncestor && hasOwnCubes) {
                    float cx = (bounds[0] + bounds[3]) * 0.5f;
                    float cy = (bounds[1] + bounds[4]) * 0.5f;
                    float cz = (bounds[2] + bounds[5]) * 0.5f;
                    float dx = Math.max(0.0f, Math.abs(cx) - halfX);
                    float dy = Math.max(0.0f, Math.abs(cy) - halfY);
                    float dz = Math.max(0.0f, Math.abs(cz) - halfZ);
                    float gap = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (gap > MAX_LOCAL_PIVOT_GAP_PIXELS) {
                        part.skipDraw = true;
                        skipped.add(part);
                        weldedToParent = true;
                    }
                }
            }
        }

        boolean ancestorHasCubes = hasCubeAncestor || (hasOwnCubes && !weldedToParent);
        for (ModelPart child : childrenOf(part).values()) {
            if (child != null) {
                markDetachedPivotChildren(child, ancestorHasCubes, skipped, visited, depth + 1);
            }
        }
    }

    @Nullable
    private static float[] computeOwnCubeBounds(ModelPart part) {
        List<ModelPart.Cube> cubes = ((ModelPartAccessor) (Object) part).ragdollbutcher$getCubes();
        if (cubes == null || cubes.isEmpty()) {
            return null;
        }
        float minX = Float.POSITIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY;
        float minZ = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        float maxZ = Float.NEGATIVE_INFINITY;
        for (ModelPart.Cube cube : cubes) {
            minX = Math.min(minX, cube.minX);
            minY = Math.min(minY, cube.minY);
            minZ = Math.min(minZ, cube.minZ);
            maxX = Math.max(maxX, cube.maxX);
            maxY = Math.max(maxY, cube.maxY);
            maxZ = Math.max(maxZ, cube.maxZ);
        }
        if (minX > maxX || minY > maxY || minZ > maxZ) {
            return null;
        }
        return new float[]{minX, minY, minZ, maxX, maxY, maxZ};
    }

    private static int cubeCount(ModelPart part) {
        List<ModelPart.Cube> cubes = ((ModelPartAccessor) (Object) part).ragdollbutcher$getCubes();
        return cubes != null ? cubes.size() : 0;
    }

    private static boolean sameOwnCubeBounds(ModelPart a, ModelPart b) {
        float[] boundsA = computeOwnCubeBounds(a);
        float[] boundsB = computeOwnCubeBounds(b);
        if (boundsA == null && boundsB == null) {
            return true;
        }
        if (boundsA == null || boundsB == null) {
            return false;
        }
        for (int i = 0; i < 6; i++) {
            if (Math.abs(boundsA[i] - boundsB[i]) > 1.0e-3f) {
                return false;
            }
        }
        return true;
    }

    private static Map<String, ModelPart> childrenOf(ModelPart part) {
        Map<String, ModelPart> children = ((ModelPartAccessor) (Object) part).ragdollbutcher$getChildren();
        return children != null ? children : Collections.emptyMap();
    }

    @Nullable
    private static GenericRigExtractor.Rig resolveRigForRagdoll(ClientRagdoll ragdoll) {
        if (!getGenericRigLookedUp) {
            Method resolved = null;
            try {
                resolved = ClientRagdoll.class.getMethod("getGenericRig");
            } catch (NoSuchMethodException | SecurityException ignored) {
            }
            cachedGetGenericRigMethod = resolved;
            getGenericRigLookedUp = true;
        }
        Method getter = cachedGetGenericRigMethod;
        if (getter != null) {
            try {
                if (getter.invoke(ragdoll) instanceof GenericRigExtractor.Rig rig) {
                    return rig;
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }
        return GenericRigExtractor.byMobType(ragdoll.getMobType());
    }

    private static PartPair[] getOrBuildRigPairs(GenericRigExtractor.Rig rig, List<EntityModel<?>> models) {
        synchronized (RIG_PAIR_CACHE) {
            PartPair[] cached = RIG_PAIR_CACHE.get(rig);
            if (cached != null) {
                return cached;
            }
        }
        PartPair[] built = buildRigPairs(rig, models);
        if (built.length > 0) {
            synchronized (RIG_PAIR_CACHE) {
                RIG_PAIR_CACHE.put(rig, built);
            }
        }
        return built;
    }

    private static PartPair[] buildRigPairs(GenericRigExtractor.Rig rig, List<EntityModel<?>> models) {
        List<ModelPart> renderParts = rig.renderParts();
        GenericRig genericRig = rig.rig();
        if (renderParts == null || genericRig == null || genericRig.parts == null) {
            return EMPTY_PAIRS;
        }
        int count = Math.min(renderParts.size(), genericRig.parts.size());
        if (count == 0) {
            return EMPTY_PAIRS;
        }

        List<NamedPart> bestModelParts = null;
        int bestMatched = 0;
        int bestTotalScore = Integer.MIN_VALUE;

        for (EntityModel<?> model : models) {
            List<NamedPart> candidates = collectNamedParts(model);
            if (candidates.isEmpty()) {
                continue;
            }
            int matched = 0;
            int totalScore = 0;
            for (int i = 0; i < count; i++) {
                ModelPart rigPart = renderParts.get(i);
                String partName = genericRig.parts.get(i).name();
                int bestCandidateScore = -1;
                for (NamedPart candidate : candidates) {
                    int score = scoreMatch(partName, rigPart, candidate);
                    if (score > bestCandidateScore) {
                        bestCandidateScore = score;
                    }
                }
                if (bestCandidateScore >= 0) {
                    matched++;
                    totalScore += bestCandidateScore;
                }
            }
            if (matched > bestMatched || (matched == bestMatched && totalScore > bestTotalScore)) {
                bestMatched = matched;
                bestTotalScore = totalScore;
                bestModelParts = candidates;
            }
        }

        if (bestModelParts == null || bestMatched == 0) {
            return EMPTY_PAIRS;
        }

        List<PartPair> pairs = new ArrayList<>();
        Set<ModelPart> seenClones = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int i = 0; i < count; i++) {
            ModelPart rigPart = renderParts.get(i);
            String partName = genericRig.parts.get(i).name();
            NamedPart best = findBestMatch(partName, rigPart, bestModelParts);
            if (best != null) {
                pairSubtree(best.part(), rigPart, pairs, seenClones, 0);
            }
        }
        return pairs.toArray(PartPair[]::new);
    }

    @Nullable
    private static NamedPart findBestMatch(String partName, ModelPart rigPart, List<NamedPart> candidates) {
        NamedPart best = null;
        int bestScore = -1;
        for (NamedPart candidate : candidates) {
            int score = scoreMatch(partName, rigPart, candidate);
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }

    private static int scoreMatch(String partName, ModelPart rigPart, NamedPart candidate) {
        ModelPart live = candidate.part();
        if (live == rigPart) {
            return 1000;
        }
        if (!candidate.name().equals(partName)) {
            return -1;
        }
        Map<String, ModelPart> liveChildren = childrenOf(live);
        Map<String, ModelPart> rigChildren = childrenOf(rigPart);
        boolean sameChildKeys = liveChildren.keySet().equals(rigChildren.keySet());
        boolean sameCubeCount = cubeCount(live) == cubeCount(rigPart);
        if (sameChildKeys && sameCubeCount) {
            return sameOwnCubeBounds(live, rigPart) ? 120 : 100;
        }
        if (sameChildKeys) {
            return 50;
        }
        return 10;
    }

    private static void pairSubtree(ModelPart live,
                                    ModelPart cloned,
                                    List<PartPair> out,
                                    Set<ModelPart> seenClones,
                                    int depth) {
        if (depth >= MAX_MODEL_WALK_DEPTH || live == null || cloned == null || !seenClones.add(cloned)) {
            return;
        }
        out.add(new PartPair(live, cloned));
        Map<String, ModelPart> liveChildren = childrenOf(live);
        Map<String, ModelPart> clonedChildren = childrenOf(cloned);
        for (Map.Entry<String, ModelPart> entry : clonedChildren.entrySet()) {
            ModelPart liveChild = liveChildren.get(entry.getKey());
            if (liveChild != null) {
                pairSubtree(liveChild, entry.getValue(), out, seenClones, depth + 1);
            }
        }
    }

    private static List<NamedPart> collectNamedParts(EntityModel<?> model) {
        List<NamedPart> result = new ArrayList<>();
        Set<ModelPart> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        if (model instanceof HierarchicalModel<?> hierarchical) {
            ModelPart root = hierarchical.root();
            if (root != null) {
                collectNamedPartsRecursive("root", root, result, visited, 0);
            }
            return result;
        }
        for (Class<?> cls = model.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
            for (Field field : cls.getDeclaredFields()) {
                if (field.getType() != ModelPart.class) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    if (field.get(model) instanceof ModelPart part) {
                        collectNamedPartsRecursive(field.getName(), part, result, visited, 0);
                    }
                } catch (ReflectiveOperationException | SecurityException ignored) {
                }
            }
        }
        return result;
    }

    private static void collectNamedPartsRecursive(String name,
                                                   ModelPart part,
                                                   List<NamedPart> out,
                                                   Set<ModelPart> visited,
                                                   int depth) {
        if (depth >= MAX_MODEL_WALK_DEPTH || !visited.add(part)) {
            return;
        }
        out.add(new NamedPart(name, part));
        for (Map.Entry<String, ModelPart> entry : childrenOf(part).entrySet()) {
            if (entry.getValue() != null) {
                collectNamedPartsRecursive(entry.getKey(), entry.getValue(), out, visited, depth + 1);
            }
        }
    }

    private static List<EntityModel<?>> collectRendererModels(LivingEntityRenderer<?, ?> renderer) {
        List<EntityModel<?>> models = new ArrayList<>();
        Set<EntityModel<?>> seen = Collections.newSetFromMap(new IdentityHashMap<>());

        EntityModel<?> primary = renderer.getModel();
        if (primary != null && seen.add(primary)) {
            models.add(primary);
        }

        List<Field> fields = RENDERER_MODEL_FIELDS.computeIfAbsent(renderer.getClass(), cls -> {
            List<Field> discovered = new ArrayList<>();
            for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field field : c.getDeclaredFields()) {
                    if (EntityModel.class.isAssignableFrom(field.getType())) {
                        try {
                            field.setAccessible(true);
                            discovered.add(field);
                        } catch (RuntimeException ignored) {
                        }
                    }
                }
            }
            return List.copyOf(discovered);
        });

        for (Field field : fields) {
            try {
                if (field.get(renderer) instanceof EntityModel<?> model && seen.add(model)) {
                    models.add(model);
                }
            } catch (IllegalAccessException | SecurityException ignored) {
            }
        }
        return models;
    }

    @Nullable
    private static LivingEntity resolveCorpseDummy(ClientLevel level, ClientRagdoll ragdoll) {
        Optional<Integer> corpseIdOpt = RagdollifiedClientBridge.getCorpseIdForRagdoll(ragdoll.getOriginalEntityId());
        if (corpseIdOpt.isPresent()
                && level.getEntity(corpseIdOpt.get()) instanceof CorpseEntity corpse) {
            LivingEntity corpseDummy = CorpseEntityRenderer.getOrCreateDummy(corpse);
            if (corpseDummy != null) {
                return corpseDummy;
            }
        }
        return getOrCreateDefaultDummy(level, ragdoll.getMobType());
    }

    @Nullable
    private static LivingEntity getOrCreateDefaultDummy(ClientLevel level, @Nullable String mobTypeId) {
        if (mobTypeId == null || mobTypeId.isEmpty()) {
            return null;
        }
        LivingEntity cached = DEFAULT_DUMMY_CACHE.get(mobTypeId);
        if (cached != null && cached.level() == level) {
            return cached;
        }
        ResourceLocation mobKey = ResourceLocation.tryParse(mobTypeId);
        if (mobKey == null) {
            return null;
        }
        Optional<EntityType<?>> typeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(mobKey);
        if (typeOpt.isEmpty()) {
            return null;
        }
        Entity created = typeOpt.get().create(level);
        if (!(created instanceof LivingEntity dummy)) {
            return null;
        }
        dummy.hurtTime = 0;
        dummy.deathTime = 0;
        dummy.tickCount = 0;
        DEFAULT_DUMMY_CACHE.put(mobTypeId, dummy);
        return dummy;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void invokeSetupAnim(EntityModel<?> model, LivingEntity entity) {
        try {
            ((EntityModel) model).setupAnim(entity, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
        } catch (Throwable t) {
            if (WARNED_SETUP_ANIM.add(model.getClass())) {
                RagdollButcher.LOGGER.debug(
                        "Failed to evaluate setupAnim on model {} for entity {}: {}",
                        model.getClass().getName(), BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()),
                        t.toString());
            }
        }
    }

    private static void resetModelPoses(EntityModel<?> model) {
        visitModelRoots(model, root -> root.getAllParts().forEach(ModelPart::resetPose));
    }

    private static void visitModelRoots(EntityModel<?> model, Consumer<ModelPart> consumer) {
        if (model instanceof HierarchicalModel<?> hierarchical) {
            ModelPart root = hierarchical.root();
            if (root != null) {
                consumer.accept(root);
            }
            return;
        }
        Set<ModelPart> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Class<?> cls = model.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
            for (Field field : cls.getDeclaredFields()) {
                if (field.getType() != ModelPart.class) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    if (field.get(model) instanceof ModelPart part && seen.add(part)) {
                        consumer.accept(part);
                    }
                } catch (ReflectiveOperationException | SecurityException ignored) {
                }
            }
        }
    }
}
