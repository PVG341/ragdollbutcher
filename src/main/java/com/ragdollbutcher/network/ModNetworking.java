package com.ragdollbutcher.network;

import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.entity.CorpseMovementManager;
import com.ragdollbutcher.entity.CorpseState;
import com.ragdollbutcher.integration.ragdollified.RagdollifiedBridge;
import com.ragdollbutcher.registry.ModItems;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Registers and validates Ragdoll Butcher network payloads.
 */
public final class ModNetworking {
    private ModNetworking() {}

    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(
                CorpsePositionSyncPayload.TYPE,
                CorpsePositionSyncPayload.STREAM_CODEC,
                ModNetworking::handleCorpsePositionSync
        );
        registrar.playToServer(
                CorpseInteractPayload.TYPE,
                CorpseInteractPayload.STREAM_CODEC,
                ModNetworking::handleCorpseInteract
        );
        registrar.playToServer(
                CorpseActionPayload.TYPE,
                CorpseActionPayload.STREAM_CODEC,
                ModNetworking::handleCorpseAction
        );
        registrar.playToServer(
                StationCarvePayload.TYPE,
                StationCarvePayload.STREAM_CODEC,
                ModNetworking::handleStationCarve
        );
    }

    private static void handleCorpsePositionSync(CorpsePositionSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sender)) {
                return;
            }
            if (!Double.isFinite(payload.x()) || !Double.isFinite(payload.y()) || !Double.isFinite(payload.z())) {
                return;
            }
            ServerLevel level = sender.serverLevel();
            Entity target = level.getEntity(payload.corpseEntityId());
            if (!(target instanceof CorpseEntity corpse) || corpse.isRemoved()) {
                return;
            }
            CorpseState state = corpse.getCorpseState();
            if (state != CorpseState.GROUND && !(state == CorpseState.DRAGGING && corpse.isHeldBy(sender))) {
                return;
            }

            double maxPlayerDistance = Math.max(48.0, RagdollifiedBridge.getPhysicsDistance() + 16.0);
            if (sender.position().distanceToSqr(corpse.position()) > maxPlayerDistance * maxPlayerDistance) {
                return;
            }
            if (corpse.position().distanceToSqr(payload.x(), payload.y(), payload.z()) > 48.0 * 48.0) {
                return;
            }

            corpse.setPos(payload.x(), payload.y(), payload.z());
            corpse.setPoseSettled(payload.settled());

            int[] poseData = payload.poseData();
            if (poseData != null && isValidPoseData(poseData)) {
                corpse.setSavedPoseData(poseData);
            }
        });
    }

    private static void handleCorpseInteract(CorpseInteractPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sender)) {
                return;
            }
            ServerLevel level = sender.serverLevel();
            Entity target = level.getEntity(payload.corpseEntityId());
            if (!(target instanceof CorpseEntity corpse) || corpse.isRemoved()) {
                return;
            }
            Vec3 hitPos = payload.hasHitPos()
                    ? new Vec3(payload.hitX(), payload.hitY(), payload.hitZ())
                    : null;
            corpse.handlePlayerInteract(
                    sender,
                    payload.mainHand() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND,
                    hitPos
            );
        });
    }

    private static void handleCorpseAction(CorpseActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sender) || sender.isSpectator()) {
                return;
            }
            if (payload.action() == CorpseActionPayload.Action.RELEASE) {
                CorpseMovementManager.releaseHeldCorpse(sender);
                return;
            }
            ServerLevel level = sender.serverLevel();
            Entity target = level.getEntity(payload.corpseEntityId());
            if (!(target instanceof CorpseEntity corpse) || corpse.isRemoved()) {
                return;
            }
            boolean inReach = payload.action() == CorpseActionPayload.Action.TOW_TOGGLE
                    ? sender.position().distanceToSqr(corpse.position())
                            <= Math.pow(corpse.getBaseInteractionRange() + 2.5, 2)
                    : corpse.isWithinReach(sender);
            if (!inReach) {
                return;
            }
            switch (payload.action()) {
                case START_DRAG -> CorpseMovementManager.startDrag(sender, corpse, payload.partIndex(), false);
                case START_CARRY -> CorpseMovementManager.startCarry(sender, corpse);
                case TOW_TOGGLE -> {
                    ItemStack held = sender.getMainHandItem();
                    if (held.is(ModItems.TOW_ROPE.get())) {
                        CorpseMovementManager.handleTowRopeInteract(sender, corpse, held);
                    }
                }
                case RELEASE -> CorpseMovementManager.releaseHeldCorpse(sender);
            }
        });
    }

    private static void handleStationCarve(StationCarvePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sender) || sender.isSpectator()) {
                return;
            }
            if (!Double.isFinite(payload.hitX())
                    || !Double.isFinite(payload.hitY())
                    || !Double.isFinite(payload.hitZ())) {
                return;
            }
            ServerLevel level = sender.serverLevel();
            Entity target = level.getEntity(payload.corpseEntityId());
            if (!(target instanceof CorpseEntity corpse) || corpse.isRemoved() || corpse.getRemainingSteps() <= 0) {
                return;
            }
            boolean nearCorpse = sender.position().distanceToSqr(corpse.position()) <= 6.5 * 6.5;
            boolean nearStation = corpse.isOnButcherStation()
                    && sender.position().distanceToSqr(payload.hitX(), payload.hitY(), payload.hitZ()) <= 6.5 * 6.5;
            if (!nearCorpse && !nearStation) {
                return;
            }

            ItemStack knife = sender.getMainHandItem();
            if (!corpse.canBeCarvedWith(knife)) {
                return;
            }

            AABB clampBounds = corpse.getBoundingBox().inflate(1.5);
            Vec3 clampedHit = new Vec3(
                    Mth.clamp(payload.hitX(), clampBounds.minX, clampBounds.maxX),
                    Mth.clamp(payload.hitY(), clampBounds.minY, clampBounds.maxY),
                    Mth.clamp(payload.hitZ(), clampBounds.minZ, clampBounds.maxZ)
            );
            corpse.carveFromDiegesis(sender, knife, clampedHit, corpse.isOnButcherStation());
        });
    }

    private static boolean isValidPoseData(int[] poseData) {
        if (poseData.length == 0 || poseData.length > CorpsePositionSyncPayload.MAX_POSE_INTS || poseData.length % 8 != 0) {
            return false;
        }
        for (int i = 0; i < poseData.length; i += 8) {
            int partId = poseData[i];
            if (partId < 0 || partId >= 64) {
                return false;
            }
            for (int j = 1; j < 8; j++) {
                if (!Float.isFinite(Float.intBitsToFloat(poseData[i + j]))) {
                    return false;
                }
            }
        }
        return true;
    }
}
