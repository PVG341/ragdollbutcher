package com.ragdollbutcher.client;

import com.ragdollbutcher.config.RagdollButcherConfig;
import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.registry.ModItems;
import com.raiiiden.ragdollified.api.RagdollHit;
import com.raiiiden.ragdollified.api.RagdollifiedApi;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * Resolves which {@link CorpseEntity} (if any) the player is currently aiming at within tight interaction range,
 * checking both direct CorpseEntity bounding-box hits and articulated Ragdollified limb raycasts.
 */
public final class CorpseClientTargeting {
    private CorpseClientTargeting() {}

    public record TargetedCorpse(CorpseEntity corpse, Vec3 hitPos, int partIndex) {}

    public static boolean isWithinTargetReach(Player player, CorpseEntity corpse, boolean holdingTowRope) {
        if (player == null || corpse == null || player.isRemoved() || corpse.isRemoved() || player.level() != corpse.level()) {
            return false;
        }
        if (!holdingTowRope) {
            return corpse.isWithinReach(player);
        }
        double maxReach = corpse.getBaseInteractionRange() + 2.5;
        return player.position().distanceToSqr(corpse.position()) <= maxReach * maxReach;
    }

    public static Optional<TargetedCorpse> findLookedAtCorpse(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.player.isSpectator()) {
            return Optional.empty();
        }

        boolean holdingTowRope = mc.player.getMainHandItem().is(ModItems.TOW_ROPE.get());

        if (mc.hitResult instanceof EntityHitResult entityHit
                && entityHit.getEntity() instanceof CorpseEntity directCorpse) {
            return isWithinTargetReach(mc.player, directCorpse, holdingTowRope)
                    ? Optional.of(new TargetedCorpse(directCorpse, entityHit.getLocation(), 0))
                    : Optional.empty();
        }

        // Never steal crosshair focus when pointing at a living mob or another entity.
        if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.ENTITY) {
            return Optional.empty();
        }

        double extraReach = holdingTowRope ? 2.5 : 0.65;
        double eyeReach = Math.min(
                mc.player.entityInteractionRange(),
                RagdollButcherConfig.CORPSE_INTERACTION_RANGE.get() + extraReach
        );
        Vec3 eyePos = mc.player.getEyePosition();
        Vec3 look = mc.player.getLookAngle();
        Vec3 endPos = eyePos.add(look.scale(eyeReach));

        BlockHitResult blockHit = mc.level.clip(new ClipContext(
                eyePos, endPos, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (blockHit.getType() == HitResult.Type.BLOCK) {
            endPos = blockHit.getLocation();
        }

        Optional<RagdollHit> hitOpt = RagdollifiedApi.raycast(eyePos, endPos);
        if (hitOpt.isEmpty()) {
            return Optional.empty();
        }

        RagdollHit hit = hitOpt.get();
        Optional<Integer> corpseIdOpt = RagdollifiedClientBridge.getCorpseIdForRagdoll(hit.entityId());
        if (corpseIdOpt.isEmpty()) {
            return Optional.empty();
        }

        if (!(mc.level.getEntity(corpseIdOpt.get()) instanceof CorpseEntity corpse) || corpse.isRemoved()) {
            return Optional.empty();
        }
        if (!isWithinTargetReach(mc.player, corpse, holdingTowRope)) {
            return Optional.empty();
        }
        int partIdx = hit.part() != null ? hit.part().index : 0;
        return Optional.of(new TargetedCorpse(corpse, hit.position(), partIdx));
    }
}
