package com.ragdollbutcher.client;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.client.render.CorpseEntityRenderer;
import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.entity.CorpseState;
import com.ragdollbutcher.network.CorpsePositionSyncPayload;
import com.raiiiden.ragdollified.MobModelHelper;
import com.raiiiden.ragdollified.RagdollPart;
import com.raiiiden.ragdollified.RagdollTransform;
import com.raiiiden.ragdollified.api.DragEnd;
import com.raiiiden.ragdollified.api.DragTarget;
import com.raiiiden.ragdollified.api.RagdollDrag;
import com.raiiiden.ragdollified.api.RagdollHandle;
import com.raiiiden.ragdollified.api.RagdollSpawnTransform;
import com.raiiiden.ragdollified.api.RagdollState;
import com.raiiiden.ragdollified.api.RagdollifiedApi;
import com.raiiiden.ragdollified.api.SpawnOptions;
import com.raiiiden.ragdollified.client.ClientMobModelHelper;
import com.raiiiden.ragdollified.client.ClientRagdoll;
import com.raiiiden.ragdollified.client.ClientRagdollManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Client-only bridge managing Ragdollified physics bodies for {@link CorpseEntity} instances.
 * Adopts fresh death ragdolls, captures/restores exact relative part poses across reloads/portals,
 * drives active drag physics via {@link RagdollifiedApi#beginDrag}, indexes shoulder-carried corpses,
 * removes physics bodies in static states (TABLE/HOOK/CART/CARRIED), and syncs torso positions.
 */
@EventBusSubscriber(modid = RagdollButcher.MOD_ID, value = Dist.CLIENT)
public final class RagdollifiedClientBridge {
    private static final int SOURCE_ADOPT_GRACE_TICKS = 20;
    private static final int RETIRED_SWEEP_TICKS = 100;
    private static final int POSITION_SYNC_INTERVAL_TICKS = 5;
    private static final int DRAG_SYNC_INTERVAL_TICKS = 3;
    private static final int INITIAL_POSE_SYNC_DELAY_TICKS = 10;
    private static final int MAX_PARTS = 64;
    private static final int INTS_PER_PART = 8;
    private static final double POSITION_SYNC_THRESHOLD_SQ = 0.0625;
    private static final double DRAG_SYNC_THRESHOLD_SQ = 0.01;

    private static final Map<Integer, CorpseEntity> TRACKED_CORPSES = new HashMap<>();
    private static final Map<Integer, CorpseBinding> BINDINGS = new HashMap<>();
    private static final Map<Integer, Integer> RAGDOLL_TO_CORPSE = new HashMap<>();
    private static final Map<Integer, Integer> RETIRED_RAGDOLL_IDS = new HashMap<>();
    private static final Map<Integer, ActiveDrag> ACTIVE_DRAGS = new HashMap<>();
    private static final Map<UUID, CorpseEntity> CARRIED_BY_PLAYER = new HashMap<>();
    private static int clientTickCounter;

    private static final class ActiveDrag {
        final int ragdollId;
        final RagdollDrag drag;
        final int partIndex;
        final boolean usesEndGroup;
        final boolean usesWholeBodyHoist;
        int pitHoistTicks;
        double trailX;
        double trailZ;
        double lastHolderX;
        double lastHolderZ;

        ActiveDrag(int ragdollId, RagdollDrag drag, int partIndex, boolean usesEndGroup,
                   boolean usesWholeBodyHoist, int pitHoistTicks,
                   double trailX, double trailZ, double lastHolderX, double lastHolderZ) {
            this.ragdollId = ragdollId;
            this.drag = drag;
            this.partIndex = partIndex;
            this.usesEndGroup = usesEndGroup;
            this.usesWholeBodyHoist = usesWholeBodyHoist;
            this.pitHoistTicks = pitHoistTicks;
            this.trailX = trailX;
            this.trailZ = trailZ;
            this.lastHolderX = lastHolderX;
            this.lastHolderZ = lastHolderZ;
        }
    }

    private RagdollifiedClientBridge() {}

    public static Optional<Integer> getCorpseIdForRagdoll(int ragdollEntityId) {
        Integer mapped = RAGDOLL_TO_CORPSE.get(ragdollEntityId);
        if (mapped != null) {
            return Optional.of(mapped);
        }
        if (ragdollEntityId > 0) {
            for (CorpseEntity corpse : TRACKED_CORPSES.values()) {
                if (!corpse.isRemoved() && corpse.getSourceRagdollId() == ragdollEntityId) {
                    return Optional.of(corpse.getId());
                }
            }
        }
        return Optional.empty();
    }

    public static Optional<Integer> getActiveRagdollId(int corpseEntityId) {
        CorpseBinding binding = BINDINGS.get(corpseEntityId);
        if (binding == null || binding.activeRagdollId == -1) {
            return Optional.empty();
        }
        return Optional.of(binding.activeRagdollId);
    }

    /**
     * Returns {@code true} when no Ragdollified physics body could be created for this corpse,
     * allowing {@link CorpseEntityRenderer} to draw and drag a static ground carcass fallback.
     */
    public static boolean usesStaticGroundFallback(int corpseEntityId) {
        CorpseBinding binding = BINDINGS.get(corpseEntityId);
        return binding != null && binding.activeRagdollId == -1 && binding.spawnAttempted;
    }

    public record LiveGroundBounds(double minPartY, double maxPartY) {}

    public static Optional<Vec3> getLiveTorsoPosition(int corpseEntityId) {
        return getActiveRagdollId(corpseEntityId)
                .flatMap(RagdollifiedApi::getState)
                .map(RagdollState::torsoPosition)
                .filter(pos -> Double.isFinite(pos.x) && Double.isFinite(pos.y) && Double.isFinite(pos.z));
    }

    public static Optional<LiveGroundBounds> getLiveGroundBounds(int corpseEntityId) {
        Optional<Integer> ragdollIdOpt = getActiveRagdollId(corpseEntityId);
        if (ragdollIdOpt.isEmpty()) {
            return Optional.empty();
        }
        ClientRagdoll ragdoll = ClientRagdollManager.get(ragdollIdOpt.get());
        if (ragdoll == null) {
            return Optional.empty();
        }
        ClientRagdoll.TransformSnapshot snap = ragdoll.getSnapshot();
        if (snap == null || snap.destroyed || snap.positions == null) {
            return Optional.empty();
        }
        double minY = Double.POSITIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        boolean found = false;
        for (javax.vecmath.Vector3f pos : snap.positions) {
            if (pos != null && Float.isFinite(pos.x) && Float.isFinite(pos.y) && Float.isFinite(pos.z)) {
                minY = Math.min(minY, pos.y);
                maxY = Math.max(maxY, pos.y);
                found = true;
            }
        }
        return found ? Optional.of(new LiveGroundBounds(minY, maxY)) : Optional.empty();
    }

    public static double computeGroundSurfaceY(CorpseEntity corpse, Vec3 torso, double baseTopOffset) {
        double topY = torso.y + baseTopOffset;
        Optional<LiveGroundBounds> boundsOpt = getLiveGroundBounds(corpse.getId());
        if (boundsOpt.isPresent()) {
            LiveGroundBounds bounds = boundsOpt.get();
            float mobWidth = Math.max(0.4f, corpse.getMobWidth());
            float mobHeight = Math.max(0.4f, corpse.getMobHeight());
            float minDim = Math.min(mobWidth, mobHeight);

            double partClearY = bounds.maxPartY() + Mth.clamp(minDim * 0.44, 0.24, 0.55);
            topY = Math.max(topY, partClearY);

            double verticalSpan = bounds.maxPartY() - bounds.minPartY();
            double torsoRise = torso.y - bounds.minPartY();
            if (verticalSpan > minDim * 0.45 || torsoRise > minDim * 0.30) {
                double estFloorY = bounds.minPartY() - Mth.clamp(minDim * 0.22, 0.12, 0.28);
                double uprightFactor = Mth.clamp(
                        Math.max(verticalSpan / Math.max(0.4, mobHeight * 0.55),
                                torsoRise / Math.max(0.3, mobHeight * 0.40)),
                        0.0, 1.0);
                double standingTopY = estFloorY + mobHeight * (0.65 + 0.37 * uprightFactor);
                topY = Math.max(topY, standingTopY);
            }
            topY = Math.min(topY, torso.y + Math.max(0.95, mobHeight * 0.68));
        }
        return topY + 0.04;
    }

    public static Optional<CorpseEntity> getCarriedCorpseForPlayer(UUID playerUuid) {
        return Optional.ofNullable(CARRIED_BY_PLAYER.get(playerUuid));
    }

    public static Optional<CorpseEntity> getLocalHeldCorpse() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return Optional.empty();
        }
        for (CorpseEntity corpse : TRACKED_CORPSES.values()) {
            if (!corpse.isRemoved() && corpse.isHeldBy(mc.player)) {
                return Optional.of(corpse);
            }
        }
        return Optional.empty();
    }

    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() || !(event.getEntity() instanceof CorpseEntity corpse)) {
            return;
        }
        TRACKED_CORPSES.put(corpse.getId(), corpse);
        BINDINGS.computeIfAbsent(corpse.getId(), id -> new CorpseBinding(clientTickCounter));
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() || !(event.getEntity() instanceof CorpseEntity corpse)) {
            return;
        }
        int corpseId = corpse.getId();
        TRACKED_CORPSES.remove(corpseId);
        CorpseEntityRenderer.evict(corpseId);
        closeActiveDrag(corpseId);
        CorpseBinding binding = BINDINGS.remove(corpseId);
        purgeAllRagdollsForCorpse(corpseId, binding);
    }

    @SubscribeEvent
    public static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clearAll();
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            if (!TRACKED_CORPSES.isEmpty() || !BINDINGS.isEmpty()) {
                clearAll();
            }
            return;
        }
        if (mc.isPaused()) {
            return;
        }
        clientTickCounter++;
        CARRIED_BY_PLAYER.clear();

        List<CorpseEntity> snapshot = new ArrayList<>(TRACKED_CORPSES.values());
        for (CorpseEntity corpse : snapshot) {
            int corpseId = corpse.getId();
            CorpseBinding binding = BINDINGS.computeIfAbsent(corpseId, id -> new CorpseBinding(clientTickCounter));

            if (corpse.isRemoved() || corpse.level() != level) {
                TRACKED_CORPSES.remove(corpseId);
                BINDINGS.remove(corpseId);
                closeActiveDrag(corpseId);
                purgeAllRagdollsForCorpse(corpseId, binding);
                continue;
            }

            // Wait until initial SynchedEntityData arrives on world load before spawning any ragdoll.
            if (corpse.getMobTypeId().isEmpty()) {
                continue;
            }

            int syncedSourceId = corpse.getSourceRagdollId();
            if (syncedSourceId > 0) {
                binding.knownSourceRagdollId = syncedSourceId;
            }

            if (corpse.getCorpseState() == CorpseState.CARRIED) {
                corpse.getHolderUuid().ifPresent(uuid -> CARRIED_BY_PLAYER.put(uuid, corpse));
            }

            if (!corpse.getCorpseState().usesPhysicsRagdoll()) {
                closeActiveDrag(corpseId);
                if (binding.pendingRemovalId != corpseId
                        || binding.activeRagdollId != -1
                        || (binding.knownSourceRagdollId > 0 && RagdollifiedApi.getHandle(binding.knownSourceRagdollId).isPresent())
                        || RagdollifiedApi.getHandle(corpseId).isPresent()) {
                    purgeAllRagdollsForCorpse(corpseId, binding);
                    binding.skipSourceAdoption = true;
                }
                binding.spawnAttempted = false;
                binding.settledSynced = false;
                continue;
            }

            if (corpse.getCorpseState() != CorpseState.DRAGGING) {
                closeActiveDrag(corpseId);
            }

            if (binding.activeRagdollId != -1) {
                if (binding.activeRagdollId == corpseId
                        && binding.knownSourceRagdollId > 0
                        && binding.knownSourceRagdollId != corpseId
                        && RagdollifiedApi.getHandle(binding.knownSourceRagdollId).isPresent()) {
                    retireRagdollId(binding.knownSourceRagdollId);
                } else if (binding.activeRagdollId != corpseId
                        && RagdollifiedApi.getHandle(corpseId).isPresent()) {
                    retireRagdollId(corpseId);
                }

                Optional<RagdollHandle> handleOpt = RagdollifiedApi.getHandle(binding.activeRagdollId);
                if (handleOpt.isPresent()) {
                    RagdollHandle handle = handleOpt.get();
                    if (!handle.isPersistent()) {
                        handle.setPersistent(true);
                    }
                    if (corpse.getCorpseState() == CorpseState.DRAGGING) {
                        updateActiveDrag(level, corpse, binding);
                    }
                    syncActiveRagdollState(level, mc.player, corpse, binding);
                    continue;
                }
                closeActiveDrag(corpseId);
                RAGDOLL_TO_CORPSE.remove(binding.activeRagdollId);
                binding.activeRagdollId = -1;
            }

            int sourceId = syncedSourceId;
            if (!binding.skipSourceAdoption && sourceId > 0) {
                Optional<RagdollHandle> sourceHandle = RagdollifiedApi.getHandle(sourceId);
                if (sourceHandle.isPresent()) {
                    unretireRagdollId(sourceId);
                    if (corpseId != sourceId && RagdollifiedApi.getHandle(corpseId).isPresent()) {
                        retireRagdollId(corpseId);
                    }
                    sourceHandle.get().setPersistent(true);
                    binding.activeRagdollId = sourceId;
                    binding.skipSourceAdoption = true;
                    binding.lastSyncTick = clientTickCounter;
                    RAGDOLL_TO_CORPSE.put(sourceId, corpseId);
                    if (corpse.getCorpseState() == CorpseState.DRAGGING) {
                        updateActiveDrag(level, corpse, binding);
                    }
                    continue;
                }
                if (canHaveClientPhysicsRagdoll(corpse) && binding.graceTicks < SOURCE_ADOPT_GRACE_TICKS) {
                    binding.graceTicks++;
                    continue;
                }
                binding.skipSourceAdoption = true;
            }

            if (binding.pendingRemovalId == corpseId) {
                unretireRagdollId(corpseId);
                if (RagdollifiedApi.getHandle(corpseId).isPresent()) {
                    binding.pendingRemovalTicks++;
                    if (binding.pendingRemovalTicks % 5 == 0) {
                        RagdollifiedApi.remove(corpseId);
                    }
                    if (binding.pendingRemovalTicks < 20) {
                        continue;
                    }
                }
                binding.pendingRemovalId = -1;
                binding.pendingRemovalTicks = 0;
            }

            if (!binding.spawnAttempted) {
                binding.spawnAttempted = true;
                unretireRagdollId(corpseId);
                if (binding.knownSourceRagdollId > 0 && binding.knownSourceRagdollId != corpseId) {
                    retireRagdollId(binding.knownSourceRagdollId);
                }
                if (RagdollifiedApi.getHandle(corpseId).isPresent()) {
                    RagdollifiedApi.getHandle(corpseId).get().setPersistent(true);
                    binding.activeRagdollId = corpseId;
                    RAGDOLL_TO_CORPSE.put(corpseId, corpseId);
                } else if (canHaveClientPhysicsRagdoll(corpse) && spawnDummyRagdoll(level, corpse)) {
                    binding.activeRagdollId = corpseId;
                    RAGDOLL_TO_CORPSE.put(corpseId, corpseId);
                }
            }
            if (binding.activeRagdollId == -1 && binding.spawnAttempted) {
                updateStaticGroundFallback(level, mc.player, corpse, binding);
            }
        }
        sweepRetiredRagdolls();
    }

    private static boolean canHaveClientPhysicsRagdoll(CorpseEntity corpse) {
        LivingEntity dummy = CorpseEntityRenderer.getOrCreateDummy(corpse);
        if (dummy == null) {
            return false;
        }
        return ClientMobModelHelper.getActualModelType(dummy) != MobModelHelper.ModelType.UNSUPPORTED;
    }

    private static void updateStaticGroundFallback(ClientLevel level,
                                                 @Nullable LocalPlayer localPlayer,
                                                 CorpseEntity corpse,
                                                 CorpseBinding binding) {
        CorpseState state = corpse.getCorpseState();
        if (state == CorpseState.DRAGGING) {
            if (localPlayer == null || !corpse.isHeldBy(localPlayer)) {
                return;
            }
            double desiredGap = computeDragGap(corpse, corpse.isTowRoped());
            Vec3 trail = computeInitialTrailDirection(corpse.position(), localPlayer);
            double targetX = localPlayer.getX() + trail.x * desiredGap;
            double targetZ = localPlayer.getZ() + trail.z * desiredGap;
            double targetY = findWalkableSurfaceY(level, targetX, localPlayer.getY(), targetZ, 3, 2);

            double nx = Mth.lerp(0.35, corpse.getX(), targetX);
            double ny = Mth.lerp(0.35, corpse.getY(), targetY);
            double nz = Mth.lerp(0.35, corpse.getZ(), targetZ);
            float yaw = (float) (Mth.atan2(localPlayer.getZ() - nz, localPlayer.getX() - nx) * Mth.RAD_TO_DEG) - 90.0f;

            corpse.setPos(nx, ny, nz);
            corpse.setYRot(yaw);
            corpse.yRotO = yaw;

            Vec3 newPos = new Vec3(nx, ny, nz);
            boolean movedEnough = binding.lastSyncedPos == null
                    || newPos.distanceToSqr(binding.lastSyncedPos) > DRAG_SYNC_THRESHOLD_SQ;
            if ((clientTickCounter - binding.lastSyncTick) >= DRAG_SYNC_INTERVAL_TICKS && movedEnough) {
                PacketDistributor.sendToServer(new CorpsePositionSyncPayload(
                        corpse.getId(), nx, ny, nz, false, new int[0]));
                binding.lastSyncedPos = newPos;
                binding.lastSyncTick = clientTickCounter;
                binding.settledSynced = false;
            }
        } else if (state == CorpseState.GROUND && isClosestLocalPlayer(level, localPlayer, corpse)) {
            if (!corpse.isPoseSettled() || !binding.settledSynced) {
                double floorY = findWalkableSurfaceY(level, corpse.getX(), corpse.getY(), corpse.getZ(), 8, 1);
                if (Math.abs(floorY - corpse.getY()) > 0.02) {
                    corpse.setPos(corpse.getX(), floorY, corpse.getZ());
                }
                PacketDistributor.sendToServer(new CorpsePositionSyncPayload(
                        corpse.getId(), corpse.getX(), floorY, corpse.getZ(), true, new int[0]));
                binding.lastSyncedPos = new Vec3(corpse.getX(), floorY, corpse.getZ());
                binding.lastSyncTick = clientTickCounter;
                binding.settledSynced = true;
            }
        }
    }

    private static double findWalkableSurfaceY(ClientLevel level,
                                                double x,
                                                double referenceY,
                                                double z,
                                                int maxDown,
                                                int maxUp) {
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int baseY = Mth.floor(referenceY);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dy = maxUp; dy >= -maxDown; dy--) {
            int y = baseY + dy;
            cursor.set(bx, y, bz);
            BlockState state = level.getBlockState(cursor);
            VoxelShape shape = state.getCollisionShape(level, cursor);
            if (shape.isEmpty()) {
                continue;
            }
            BlockPos above = cursor.above();
            if (!level.getBlockState(above).getCollisionShape(level, above).isEmpty()) {
                continue;
            }
            double topY = y + shape.max(Direction.Axis.Y);
            if (topY <= referenceY + maxUp + 0.35) {
                return topY;
            }
        }
        return referenceY;
    }

    private static void updateActiveDrag(ClientLevel level, CorpseEntity corpse, CorpseBinding binding) {
        Optional<UUID> holderOpt = corpse.getHolderUuid();
        if (holderOpt.isEmpty()) {
            closeActiveDrag(corpse.getId());
            return;
        }
        Player holder = level.getPlayerByUUID(holderOpt.get());
        if (holder == null) {
            closeActiveDrag(corpse.getId());
            return;
        }

        boolean towRoped = corpse.isTowRoped();
        double desiredGap = computeDragGap(corpse, towRoped);
        int desiredPartIndex = corpse.getDragPartIndex();
        Vec3 corpsePos = RagdollifiedApi.getState(binding.activeRagdollId)
                .map(RagdollState::torsoPosition)
                .orElse(corpse.position());
        double verticalDeficit = holder.getY() - corpsePos.y;
        double horizDist = Math.hypot(holder.getX() - corpsePos.x, holder.getZ() - corpsePos.z);
        boolean inDeepPit = verticalDeficit > 0.65 && horizDist < 5.5;

        ActiveDrag active = ACTIVE_DRAGS.get(corpse.getId());

        if (active == null
                || active.ragdollId != binding.activeRagdollId
                || active.partIndex != desiredPartIndex
                || !active.drag.isActive()) {
            closeActiveDrag(corpse.getId());

            Vec3 initialTrail = computeInitialTrailDirection(corpsePos, holder);
            DragTarget target = buildDragTarget(
                    level, holder, corpsePos, initialTrail.x, initialTrail.z,
                    desiredGap, verticalDeficit, inDeepPit, towRoped);

            DragEnd end = chooseDragEnd(binding.activeRagdollId, desiredPartIndex);
            if (end != null) {
                Optional<RagdollDrag> endDrag = RagdollifiedApi.beginDrag(binding.activeRagdollId, end, target);
                if (endDrag.isPresent()) {
                    ACTIVE_DRAGS.put(corpse.getId(), new ActiveDrag(
                            binding.activeRagdollId, endDrag.get(), desiredPartIndex, true,
                            false, inDeepPit ? 1 : 0,
                            initialTrail.x, initialTrail.z, holder.getX(), holder.getZ()));
                    return;
                }
            }

            Optional<RagdollDrag> torsoDrag = RagdollifiedApi.beginDrag(
                    binding.activeRagdollId, RagdollPart.TORSO, target.position().add(0.0, 0.42, 0.0));
            torsoDrag.ifPresent(drag -> ACTIVE_DRAGS.put(corpse.getId(), new ActiveDrag(
                    binding.activeRagdollId, drag, desiredPartIndex, false,
                    false, inDeepPit ? 1 : 0,
                    initialTrail.x, initialTrail.z, holder.getX(), holder.getZ())));
            return;
        }

        double dx = holder.getX() - active.lastHolderX;
        double dz = holder.getZ() - active.lastHolderZ;
        active.lastHolderX = holder.getX();
        active.lastHolderZ = holder.getZ();

        double moveLen = Math.hypot(dx, dz);
        if (moveLen > 0.008) {
            // Smoothly swing trail opposite player velocity; avoids async corpsePos feedback jitter.
            double wantedX = -dx / moveLen;
            double wantedZ = -dz / moveLen;
            double blend = Math.min(0.35, moveLen * 1.4);
            double nextX = active.trailX + (wantedX - active.trailX) * blend;
            double nextZ = active.trailZ + (wantedZ - active.trailZ) * blend;
            double norm = Math.hypot(nextX, nextZ);
            if (norm > 1.0E-4) {
                active.trailX = nextX / norm;
                active.trailZ = nextZ / norm;
            }
        }

        if (inDeepPit) {
            active.pitHoistTicks++;
        } else if (verticalDeficit <= 0.30 || horizDist >= 5.5) {
            active.pitHoistTicks = 0;
        }

        if (!active.usesWholeBodyHoist && inDeepPit && active.pitHoistTicks >= 10) {
            Map<RagdollPart, Vec3> hoistTargets = buildWholeBodyHoistTargets(
                    binding.activeRagdollId, level, holder, corpsePos,
                    active.trailX, active.trailZ, desiredGap);
            if (!hoistTargets.isEmpty()) {
                double prevTrailX = active.trailX;
                double prevTrailZ = active.trailZ;
                double prevHolderX = active.lastHolderX;
                double prevHolderZ = active.lastHolderZ;
                int prevPitTicks = active.pitHoistTicks;
                closeActiveDrag(corpse.getId());
                Optional<RagdollDrag> hoistDrag = RagdollifiedApi.beginDrag(binding.activeRagdollId, hoistTargets);
                if (hoistDrag.isPresent()) {
                    ACTIVE_DRAGS.put(corpse.getId(), new ActiveDrag(
                            binding.activeRagdollId, hoistDrag.get(), desiredPartIndex, false,
                            true, prevPitTicks, prevTrailX, prevTrailZ, prevHolderX, prevHolderZ));
                    return;
                }
            }
        }

        if (active.usesWholeBodyHoist && (verticalDeficit <= 0.30 || horizDist >= 5.5)) {
            double prevTrailX = active.trailX;
            double prevTrailZ = active.trailZ;
            double prevHolderX = active.lastHolderX;
            double prevHolderZ = active.lastHolderZ;
            closeActiveDrag(corpse.getId());
            DragTarget normalTarget = buildDragTarget(
                    level, holder, corpsePos, prevTrailX, prevTrailZ,
                    desiredGap, verticalDeficit, false, towRoped);
            DragEnd end = chooseDragEnd(binding.activeRagdollId, desiredPartIndex);
            if (end != null) {
                Optional<RagdollDrag> endDrag = RagdollifiedApi.beginDrag(binding.activeRagdollId, end, normalTarget);
                if (endDrag.isPresent()) {
                    ACTIVE_DRAGS.put(corpse.getId(), new ActiveDrag(
                            binding.activeRagdollId, endDrag.get(), desiredPartIndex, true,
                            false, 0, prevTrailX, prevTrailZ, prevHolderX, prevHolderZ));
                    return;
                }
            }
            Optional<RagdollDrag> torsoDrag = RagdollifiedApi.beginDrag(
                    binding.activeRagdollId, RagdollPart.TORSO, normalTarget.position().add(0.0, 0.42, 0.0));
            torsoDrag.ifPresent(drag -> ACTIVE_DRAGS.put(corpse.getId(), new ActiveDrag(
                    binding.activeRagdollId, drag, desiredPartIndex, false,
                    false, 0, prevTrailX, prevTrailZ, prevHolderX, prevHolderZ)));
            return;
        }

        if (active.usesWholeBodyHoist) {
            Map<RagdollPart, Vec3> hoistTargets = buildWholeBodyHoistTargets(
                    binding.activeRagdollId, level, holder, corpsePos,
                    active.trailX, active.trailZ, desiredGap);
            if (!hoistTargets.isEmpty()) {
                active.drag.moveTo(hoistTargets);
            }
            return;
        }

        DragTarget target = buildDragTarget(
                level, holder, corpsePos, active.trailX, active.trailZ,
                desiredGap, verticalDeficit, inDeepPit, towRoped);
        if (active.usesEndGroup) {
            active.drag.moveTo(target);
        } else {
            active.drag.moveTo(target.position().add(0.0, 0.42, 0.0));
        }
    }

    private static Map<RagdollPart, Vec3> buildWholeBodyHoistTargets(int ragdollId,
                                                                     ClientLevel level,
                                                                     Player holder,
                                                                     Vec3 corpsePos,
                                                                     double trailX,
                                                                     double trailZ,
                                                                     double desiredGap) {
        EnumMap<RagdollPart, Vec3> targets = new EnumMap<>(RagdollPart.class);
        ClientRagdoll ragdoll = ClientRagdollManager.get(ragdollId);
        if (ragdoll == null) {
            return targets;
        }
        ClientRagdoll.TransformSnapshot snap = ragdoll.getSnapshot();
        if (snap == null || snap.destroyed || snap.positions == null) {
            return targets;
        }

        BlockPos headAbove = BlockPos.containing(corpsePos.x, corpsePos.y + 1.2, corpsePos.z);
        boolean headroomClear = !level.getBlockState(headAbove).isSolidRender(level, headAbove);

        double hoistX;
        double hoistY;
        double hoistZ;
        if (corpsePos.y < holder.getY() - 0.10) {
            double blend = headroomClear ? 0.18 : 0.65;
            hoistX = Mth.lerp(blend, corpsePos.x, holder.getX());
            hoistZ = Mth.lerp(blend, corpsePos.z, holder.getZ());
            hoistY = Math.min(holder.getY() + 0.72, corpsePos.y + 0.48);
        } else {
            double targetX = holder.getX() + trailX * desiredGap;
            double targetZ = holder.getZ() + trailZ * desiredGap;
            hoistX = Mth.lerp(0.45, corpsePos.x, targetX);
            hoistZ = Mth.lerp(0.45, corpsePos.z, targetZ);
            hoistY = holder.getY() + 0.38;
        }

        putHoistPart(targets, snap, RagdollPart.TORSO, hoistX, hoistY, hoistZ);
        putHoistPart(targets, snap, RagdollPart.HEAD, hoistX, hoistY + 0.30, hoistZ);
        putHoistPart(targets, snap, RagdollPart.LEFT_ARM, hoistX + 0.22, hoistY + 0.12, hoistZ);
        putHoistPart(targets, snap, RagdollPart.RIGHT_ARM, hoistX - 0.22, hoistY + 0.12, hoistZ);
        putHoistPart(targets, snap, RagdollPart.LEFT_LEG, hoistX + 0.14, hoistY - 0.28, hoistZ);
        putHoistPart(targets, snap, RagdollPart.RIGHT_LEG, hoistX - 0.14, hoistY - 0.28, hoistZ);
        return targets;
    }

    private static void putHoistPart(EnumMap<RagdollPart, Vec3> targets,
                                     ClientRagdoll.TransformSnapshot snap,
                                     RagdollPart part,
                                     double x,
                                     double y,
                                     double z) {
        if (part.index >= 0 && part.index < snap.positions.length && snap.positions[part.index] != null) {
            targets.put(part, new Vec3(x, y, z));
        }
    }

    private static double computeDragGap(CorpseEntity corpse, boolean towRoped) {
        if (towRoped) {
            return switch (corpse.getSizeTier()) {
                case LARGE -> 2.15;
                case COLOSSAL -> 3.10;
                default -> 1.55;
            };
        }
        return switch (corpse.getSizeTier()) {
            case SMALL -> 0.65;
            case MEDIUM -> 0.85;
            default -> 0.95;
        };
    }

    private static Vec3 computeInitialTrailDirection(Vec3 corpsePos, Player holder) {
        double dx = corpsePos.x - holder.getX();
        double dz = corpsePos.z - holder.getZ();
        double dist = Math.hypot(dx, dz);
        if (dist > 0.05) {
            return new Vec3(dx / dist, 0.0, dz / dist);
        }
        Vec3 look = holder.getLookAngle();
        double backLen = Math.hypot(-look.x, -look.z);
        if (backLen > 1.0E-4) {
            return new Vec3(-look.x / backLen, 0.0, -look.z / backLen);
        }
        return new Vec3(0.0, 0.0, 1.0);
    }

    private static DragTarget buildDragTarget(ClientLevel level,
                                            Player holder,
                                            Vec3 corpsePos,
                                            double trailX,
                                            double trailZ,
                                            double gap,
                                            double verticalDeficit,
                                            boolean inDeepPit,
                                            boolean towRoped) {
        Vec3 facing = new Vec3(-trailX, 0.0, -trailZ);
        if (inDeepPit) {
            BlockPos headAbove = BlockPos.containing(corpsePos.x, corpsePos.y + 1.2, corpsePos.z);
            boolean headroomClear = !level.getBlockState(headAbove).isSolidRender(level, headAbove);
            double blend = headroomClear ? 0.22 : 0.65;
            double ax = Mth.lerp(blend, corpsePos.x, holder.getX());
            double az = Mth.lerp(blend, corpsePos.z, holder.getZ());
            double ay = Math.max(corpsePos.y + 1.35, holder.getY() + 0.65);
            return new DragTarget(
                    new Vec3(ax, ay, az),
                    facing,
                    26.0f,
                    towRoped ? 0.85f : 0.75f,
                    6.5f,
                    9.0f,
                    180.0f);
        }
        if (verticalDeficit > 0.30) {
            Vec3 stepAnchor = new Vec3(
                    holder.getX() + trailX * gap,
                    holder.getY() + 0.38,
                    holder.getZ() + trailZ * gap
            );
            return new DragTarget(
                    stepAnchor,
                    facing,
                    20.0f,
                    towRoped ? 0.58f : 0.52f,
                    7.5f,
                    5.5f,
                    180.0f);
        }
        Vec3 anchorPos = new Vec3(
                holder.getX() + trailX * gap,
                holder.getY() + 0.14,
                holder.getZ() + trailZ * gap
        );
        float liftOffset = towRoped ? 0.40f : 0.34f;
        return new DragTarget(anchorPos, facing, 16.0f, liftOffset, 7.5f, 3.5f, 180.0f);
    }

    @Nullable
    private static DragEnd chooseDragEnd(int ragdollId, int grabbedPartIndex) {
        ClientRagdoll ragdoll = ClientRagdollManager.get(ragdollId);
        if (ragdoll == null) {
            return null;
        }
        ClientRagdoll.TransformSnapshot snap = ragdoll.getSnapshot();
        if (snap == null || snap.destroyed || snap.positions == null) {
            return null;
        }
        boolean hasLegs = snap.positions.length > RagdollPart.RIGHT_LEG.index
                && snap.positions[RagdollPart.LEFT_LEG.index] != null
                && snap.positions[RagdollPart.RIGHT_LEG.index] != null;
        boolean hasArms = snap.positions.length > RagdollPart.RIGHT_ARM.index
                && snap.positions[RagdollPart.LEFT_ARM.index] != null
                && snap.positions[RagdollPart.RIGHT_ARM.index] != null;

        boolean preferArms = grabbedPartIndex == RagdollPart.HEAD.index
                || grabbedPartIndex == RagdollPart.LEFT_ARM.index
                || grabbedPartIndex == RagdollPart.RIGHT_ARM.index;
        if (preferArms && hasArms) {
            return DragEnd.ARMS;
        }
        if (hasLegs) {
            return DragEnd.LEGS;
        }
        if (hasArms) {
            return DragEnd.ARMS;
        }
        return null;
    }

    private static void closeActiveDrag(int corpseId) {
        ActiveDrag existing = ACTIVE_DRAGS.remove(corpseId);
        if (existing != null) {
            existing.drag.close();
        }
    }

    private static void syncActiveRagdollState(ClientLevel level,
                                               LocalPlayer localPlayer,
                                               CorpseEntity corpse,
                                               CorpseBinding binding) {
        Optional<RagdollState> stateOpt = RagdollifiedApi.getState(binding.activeRagdollId);
        if (stateOpt.isEmpty()) {
            return;
        }
        RagdollState state = stateOpt.get();
        Vec3 torso = state.torsoPosition();
        if (!Double.isFinite(torso.x) || !Double.isFinite(torso.y) || !Double.isFinite(torso.z)) {
            return;
        }

        corpse.setPos(torso.x, torso.y, torso.z);

        CorpseState corpseState = corpse.getCorpseState();
        boolean isDraggingOwner = corpseState == CorpseState.DRAGGING && corpse.isHeldBy(localPlayer);
        boolean isGroundAuthority = corpseState == CorpseState.GROUND && isClosestLocalPlayer(level, localPlayer, corpse);
        if (!isDraggingOwner && !isGroundAuthority) {
            return;
        }

        boolean settled = !isDraggingOwner && (state.settled() || state.frozen());
        boolean needsSettleSync = settled && !binding.settledSynced;
        double moveThresholdSq = isDraggingOwner ? DRAG_SYNC_THRESHOLD_SQ : POSITION_SYNC_THRESHOLD_SQ;
        int syncInterval = isDraggingOwner ? DRAG_SYNC_INTERVAL_TICKS : POSITION_SYNC_INTERVAL_TICKS;
        boolean movedEnough = binding.lastSyncedPos == null
                || torso.distanceToSqr(binding.lastSyncedPos) > moveThresholdSq;
        boolean periodicMoved = !settled
                && (clientTickCounter - binding.lastSyncTick) >= syncInterval
                && movedEnough;
        boolean initialPoseSync = !isDraggingOwner
                && !binding.hasSyncedPoseOnce
                && (clientTickCounter - binding.lastSyncTick) >= INITIAL_POSE_SYNC_DELAY_TICKS;

        if (needsSettleSync || periodicMoved || initialPoseSync) {
            int[] poseData = isDraggingOwner
                    ? new int[0]
                    : captureRelativePose(binding.activeRagdollId, torso);
            PacketDistributor.sendToServer(new CorpsePositionSyncPayload(
                    corpse.getId(), torso.x, torso.y, torso.z, settled, poseData));
            binding.lastSyncedPos = torso;
            binding.lastSyncTick = clientTickCounter;
            binding.settledSynced = settled;
            if (poseData.length > 0) {
                binding.hasSyncedPoseOnce = true;
            }
        } else if (!settled) {
            binding.settledSynced = false;
        }
    }

    private static int[] captureRelativePose(int ragdollEntityId, Vec3 torsoOrigin) {
        ClientRagdoll ragdoll = ClientRagdollManager.get(ragdollEntityId);
        if (ragdoll == null) {
            return new int[0];
        }
        ClientRagdoll.TransformSnapshot snap = ragdoll.getSnapshot();
        if (snap == null || snap.destroyed || snap.positions == null || snap.rotations == null) {
            return new int[0];
        }

        int partLimit = Math.min(MAX_PARTS, Math.min(snap.positions.length, snap.rotations.length));
        int validCount = 0;
        for (int i = 0; i < partLimit; i++) {
            if (isFinitePart(snap.positions[i], snap.rotations[i])) {
                validCount++;
            }
        }
        if (validCount == 0) {
            return new int[0];
        }

        int[] packed = new int[validCount * INTS_PER_PART];
        float originX = (float) torsoOrigin.x;
        float originY = (float) torsoOrigin.y;
        float originZ = (float) torsoOrigin.z;
        int cursor = 0;
        for (int i = 0; i < partLimit; i++) {
            javax.vecmath.Vector3f pos = snap.positions[i];
            javax.vecmath.Quat4f rot = snap.rotations[i];
            if (!isFinitePart(pos, rot)) {
                continue;
            }
            packed[cursor++] = i;
            packed[cursor++] = Float.floatToRawIntBits(pos.x - originX);
            packed[cursor++] = Float.floatToRawIntBits(pos.y - originY);
            packed[cursor++] = Float.floatToRawIntBits(pos.z - originZ);
            packed[cursor++] = Float.floatToRawIntBits(rot.x);
            packed[cursor++] = Float.floatToRawIntBits(rot.y);
            packed[cursor++] = Float.floatToRawIntBits(rot.z);
            packed[cursor++] = Float.floatToRawIntBits(rot.w);
        }
        return packed;
    }

    private static boolean isFinitePart(@Nullable javax.vecmath.Vector3f pos,
                                        @Nullable javax.vecmath.Quat4f rot) {
        return pos != null && rot != null
                && Float.isFinite(pos.x) && Float.isFinite(pos.y) && Float.isFinite(pos.z)
                && Float.isFinite(rot.x) && Float.isFinite(rot.y) && Float.isFinite(rot.z) && Float.isFinite(rot.w);
    }

    @Nullable
    private static RagdollTransform[] buildWorldTransforms(int[] savedPose, Vec3 origin) {
        if (savedPose == null || savedPose.length < INTS_PER_PART || savedPose.length % INTS_PER_PART != 0) {
            return null;
        }
        int maxPartId = -1;
        for (int i = 0; i < savedPose.length; i += INTS_PER_PART) {
            int partId = savedPose[i];
            if (partId >= 0 && partId < MAX_PARTS && partId > maxPartId) {
                maxPartId = partId;
            }
        }
        if (maxPartId < 0) {
            return null;
        }

        RagdollTransform[] transforms = new RagdollTransform[maxPartId + 1];
        float originX = (float) origin.x;
        float originY = (float) origin.y;
        float originZ = (float) origin.z;
        int filled = 0;

        for (int i = 0; i < savedPose.length; i += INTS_PER_PART) {
            int partId = savedPose[i];
            if (partId < 0 || partId > maxPartId) {
                continue;
            }
            float dx = Float.intBitsToFloat(savedPose[i + 1]);
            float dy = Float.intBitsToFloat(savedPose[i + 2]);
            float dz = Float.intBitsToFloat(savedPose[i + 3]);
            float qx = Float.intBitsToFloat(savedPose[i + 4]);
            float qy = Float.intBitsToFloat(savedPose[i + 5]);
            float qz = Float.intBitsToFloat(savedPose[i + 6]);
            float qw = Float.intBitsToFloat(savedPose[i + 7]);
            if (!Float.isFinite(dx) || !Float.isFinite(dy) || !Float.isFinite(dz)
                    || !Float.isFinite(qx) || !Float.isFinite(qy) || !Float.isFinite(qz) || !Float.isFinite(qw)) {
                continue;
            }
            transforms[partId] = new RagdollTransform(
                    partId, originX + dx, originY + dy, originZ + dz, qx, qy, qz, qw);
            filled++;
        }
        return filled > 0 ? transforms : null;
    }

    private static boolean isClosestLocalPlayer(ClientLevel level, LocalPlayer localPlayer, CorpseEntity corpse) {
        if (localPlayer == null) {
            return false;
        }
        double myDistSq = localPlayer.position().distanceToSqr(corpse.position());
        for (Player other : level.players()) {
            if (other != localPlayer && other.position().distanceToSqr(corpse.position()) < myDistSq) {
                return false;
            }
        }
        return true;
    }

    private static boolean spawnDummyRagdoll(ClientLevel level, CorpseEntity corpse) {
        ResourceLocation mobId = ResourceLocation.tryParse(corpse.getMobTypeId());
        if (mobId == null) {
            return false;
        }
        Optional<EntityType<?>> entityTypeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(mobId);
        if (entityTypeOpt.isEmpty()) {
            return false;
        }
        Entity created = entityTypeOpt.get().create(level);
        if (!(created instanceof LivingEntity dummy)) {
            return false;
        }

        CompoundTag appearance = corpse.getAppearanceTag();
        if (!appearance.isEmpty()) {
            try {
                dummy.load(appearance.copy());
            } catch (Exception ex) {
                RagdollButcher.LOGGER.debug("Failed to apply appearance NBT to dummy {}: {}", mobId, ex.getMessage());
            }
        }

        dummy.setHealth(dummy.getMaxHealth());
        dummy.deathTime = 0;
        dummy.hurtTime = 0;
        dummy.setPos(corpse.getX(), corpse.getY(), corpse.getZ());
        dummy.setYRot(corpse.getYRot());
        dummy.setYHeadRot(corpse.getYRot());
        dummy.yBodyRot = corpse.getYRot();
        dummy.setDeltaMovement(Vec3.ZERO);
        dummy.setId(corpse.getId());

        RagdollTransform[] restored = buildWorldTransforms(corpse.getSavedPoseData(), corpse.position());
        RagdollSpawnTransform spawnTransform = restored != null
                ? RagdollSpawnTransform.at(corpse.position(), corpse.getYRot(), 0.0f)
                : new RagdollSpawnTransform(
                        corpse.position().add(0.0, 0.2, 0.0),
                        corpse.getYRot(),
                        0.0f,
                        new Vec3(0.7, 0.4, 0.35),
                        false);

        try {
            if (restored != null) {
                ClientRagdollManager.enqueueAuthoritativeState(corpse.getId(), restored, 0, true);
            }
            SpawnOptions options = SpawnOptions.builder()
                    .persistent(true)
                    .hideEntity(false)
                    .spawnTransform(spawnTransform)
                    .build();
            RagdollifiedApi.spawn(dummy, options);
            return true;
        } catch (IllegalStateException ex) {
            if (restored != null) {
                RagdollifiedApi.remove(corpse.getId());
            }
            RagdollButcher.LOGGER.debug("Ragdollified rejected dummy ragdoll for {}: {}", mobId, ex.getMessage());
            return false;
        }
    }

    private static void retireRagdollId(int ragdollId) {
        if (ragdollId <= 0) {
            return;
        }
        RAGDOLL_TO_CORPSE.remove(ragdollId);
        RagdollifiedApi.remove(ragdollId);
        RETIRED_RAGDOLL_IDS.put(ragdollId, clientTickCounter + RETIRED_SWEEP_TICKS);
    }

    private static void unretireRagdollId(int ragdollId) {
        if (ragdollId > 0) {
            RETIRED_RAGDOLL_IDS.remove(ragdollId);
        }
    }

    private static void purgeAllRagdollsForCorpse(int corpseId, @Nullable CorpseBinding binding) {
        if (binding != null) {
            retireRagdollId(binding.activeRagdollId);
            retireRagdollId(binding.knownSourceRagdollId);
            binding.activeRagdollId = -1;
            binding.pendingRemovalId = corpseId;
            binding.pendingRemovalTicks = 0;
        }
        retireRagdollId(corpseId);
    }

    private static void sweepRetiredRagdolls() {
        if (RETIRED_RAGDOLL_IDS.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<Integer, Integer>> it = RETIRED_RAGDOLL_IDS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, Integer> entry = it.next();
            int id = entry.getKey();
            if (clientTickCounter >= entry.getValue() || RAGDOLL_TO_CORPSE.containsKey(id)) {
                it.remove();
                continue;
            }
            if (RagdollifiedApi.getHandle(id).isPresent()) {
                RagdollifiedApi.remove(id);
            }
        }
    }

    private static void clearAll() {
        for (ActiveDrag active : ACTIVE_DRAGS.values()) {
            active.drag.close();
        }
        ACTIVE_DRAGS.clear();
        CARRIED_BY_PLAYER.clear();
        TRACKED_CORPSES.clear();
        BINDINGS.clear();
        RAGDOLL_TO_CORPSE.clear();
        RETIRED_RAGDOLL_IDS.clear();
        CorpseEntityRenderer.clearCache();
        GenericModelVisibilityHelper.clearCache();
    }

    private static final class CorpseBinding {
        int activeRagdollId = -1;
        int knownSourceRagdollId = -1;
        int pendingRemovalId = -1;
        int pendingRemovalTicks = 0;
        int graceTicks;
        boolean skipSourceAdoption;
        boolean spawnAttempted;
        Vec3 lastSyncedPos;
        int lastSyncTick;
        boolean settledSynced;
        boolean hasSyncedPoseOnce;

        CorpseBinding(int currentTick) {
            this.lastSyncTick = currentTick;
        }
    }
}
