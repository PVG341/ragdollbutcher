package com.ragdollbutcher.integration.ragdollified;

import com.raiiiden.ragdollified.MobModelHelper;
import com.raiiiden.ragdollified.api.RagdollifiedServerApi;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * Common/server isolation boundary between Ragdoll Butcher and Ragdollified 1.1.1-RELEASE (NeoForge 1.21.1).
 * Client-only RagdollifiedApi calls live exclusively in {@code RagdollifiedClientBridge}.
 */
public final class RagdollifiedBridge {
    private RagdollifiedBridge() {}

    public static boolean canHaveRagdoll(LivingEntity entity) {
        return entity != null && MobModelHelper.shouldHaveRagdoll(entity);
    }

    public static double getPhysicsDistance() {
        return RagdollifiedServerApi.getPhysicsDistance();
    }

    public static void stopRagdoll(int entityId) {
        if (entityId > 0) {
            RagdollifiedServerApi.stopRagdoll(entityId);
        }
    }

    public static boolean isStreamOwner(ServerPlayer player, int ragdollEntityId) {
        return RagdollifiedServerApi.isStreamOwner(player, ragdollEntityId);
    }
}
