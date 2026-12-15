package com.ragdollbutcher.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.ragdollbutcher.client.render.model.QuadrupedCarcassModel;
import com.ragdollbutcher.client.render.model.SmallCarcassModel;
import com.ragdollbutcher.entity.CorpseEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * Shared Hybrid carcass rendering logic: custom slaughterhouse models with 3 carving stages for vanilla animals,
 * plus fixed non-clipping auto-pose rendering for modded mobs across Hook, Table, and Shoulder Carry states.
 */
public final class CarcassRenderHelper {
    private CarcassRenderHelper() {}

    public static boolean hasCustomModel(String mobTypeId) {
        return QuadrupedCarcassModel.supports(mobTypeId) || SmallCarcassModel.supports(mobTypeId);
    }

    public static void renderOnHook(CorpseEntity corpse,
                                    LivingEntity dummy,
                                    EntityRenderDispatcher dispatcher,
                                    QuadrupedCarcassModel quadrupedModel,
                                    SmallCarcassModel smallModel,
                                    PoseStack poseStack,
                                    MultiBufferSource bufferSource,
                                    int packedLight) {
        String mobType = corpse.getMobTypeId();
        boolean baby = corpse.isBabyCorpse();
        int stage = corpse.getCarvingStage();

        if (QuadrupedCarcassModel.supports(mobType)) {
            float scale = QuadrupedCarcassModel.getHookScale(mobType, baby);
            poseStack.scale(-scale, -scale, scale);
            quadrupedModel.renderCarcass(poseStack, bufferSource, packedLight, mobType, corpse.getAppearanceTag(), stage, true);
            return;
        }
        if (SmallCarcassModel.supports(mobType)) {
            float scale = SmallCarcassModel.getHookScale(baby);
            poseStack.scale(-scale, -scale, scale);
            smallModel.renderCarcass(poseStack, bufferSource, packedLight, mobType, stage, true);
            return;
        }

        if (dummy == null) {
            return;
        }
        float mobW = Math.max(0.45f, corpse.getMobWidth());
        float mobH = Math.max(0.45f, corpse.getMobHeight());
        boolean bipedLike = (mobH / mobW) > 1.75f;

        if (bipedLike) {
            // Feet sit just below hook pin; RotateZ(180) points head straight downward.
            poseStack.translate(0.0, -0.05, 0.0);
            poseStack.mulPose(Axis.ZP.rotationDegrees(180.0f));
        } else {
            // Quadruped / wide modded mob pitches nose-down so nothing rises above the hook.
            float bodySpan = Math.max(mobW, mobH * 0.9f);
            poseStack.translate(0.0, -bodySpan * 0.48 - 0.05, -mobH * 0.42);
            poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
        }
        renderDummy(dispatcher, dummy, poseStack, bufferSource, packedLight);
    }

    public static void renderOnTable(CorpseEntity corpse,
                                     LivingEntity dummy,
                                     EntityRenderDispatcher dispatcher,
                                     QuadrupedCarcassModel quadrupedModel,
                                     SmallCarcassModel smallModel,
                                     PoseStack poseStack,
                                     MultiBufferSource bufferSource,
                                     int packedLight) {
        if (renderLyingCustomModel(corpse, quadrupedModel, smallModel, poseStack, bufferSource, packedLight)) {
            return;
        }
        if (dummy == null) {
            return;
        }
        float span = Math.max(1, corpse.getTableSpan());
        float mobWidth = Math.max(0.5f, corpse.getMobWidth());
        float fitScale = Math.min(1.0f, (span * 0.92f) / Math.max(1.0f, mobWidth));
        float halfWidth = (mobWidth * fitScale) * 0.5f;

        poseStack.translate(0.0, Math.min(0.45, halfWidth * 0.65) + 0.04, 0.0);
        poseStack.mulPose(Axis.ZP.rotationDegrees(90.0f));
        poseStack.translate(0.0, -corpse.getMobHeight() * fitScale * 0.45, 0.0);
        poseStack.scale(fitScale, fitScale, fitScale);
        renderDummy(dispatcher, dummy, poseStack, bufferSource, packedLight);
    }

    /**
     * Fallback renderer for corpses on the ground when Ragdollified cannot measure a physics rig.
     */
    public static void renderOnGround(CorpseEntity corpse,
                                      LivingEntity dummy,
                                      EntityRenderDispatcher dispatcher,
                                      QuadrupedCarcassModel quadrupedModel,
                                      SmallCarcassModel smallModel,
                                      PoseStack poseStack,
                                      MultiBufferSource bufferSource,
                                      int packedLight) {
        if (renderLyingCustomModel(corpse, quadrupedModel, smallModel, poseStack, bufferSource, packedLight)) {
            return;
        }
        if (dummy == null) {
            return;
        }
        float mobWidth = Math.max(0.45f, corpse.getMobWidth());
        poseStack.translate(0.0, Math.min(0.45, mobWidth * 0.35) + 0.02, 0.0);
        poseStack.mulPose(Axis.ZP.rotationDegrees(90.0f));
        poseStack.translate(0.0, -corpse.getMobHeight() * 0.45, 0.0);
        renderDummy(dispatcher, dummy, poseStack, bufferSource, packedLight);
    }

    private static boolean renderLyingCustomModel(CorpseEntity corpse,
                                                  QuadrupedCarcassModel quadrupedModel,
                                                  SmallCarcassModel smallModel,
                                                  PoseStack poseStack,
                                                  MultiBufferSource bufferSource,
                                                  int packedLight) {
        String mobType = corpse.getMobTypeId();
        boolean baby = corpse.isBabyCorpse();
        int stage = corpse.getCarvingStage();

        if (QuadrupedCarcassModel.supports(mobType)) {
            float scale = QuadrupedCarcassModel.getHookScale(mobType, baby);
            poseStack.translate(0.0, 0.27 * scale, (11.0 / 16.0) * scale);
            poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
            poseStack.scale(-scale, -scale, scale);
            quadrupedModel.renderCarcass(poseStack, bufferSource, packedLight, mobType, corpse.getAppearanceTag(), stage, false);
            return true;
        }
        if (SmallCarcassModel.supports(mobType)) {
            float scale = SmallCarcassModel.getHookScale(baby);
            poseStack.translate(0.0, 0.17 * scale, (7.0 / 16.0) * scale);
            poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
            poseStack.scale(-scale, -scale, scale);
            smallModel.renderCarcass(poseStack, bufferSource, packedLight, mobType, stage, false);
            return true;
        }
        return false;
    }

    public static void renderOnCart(CorpseEntity corpse,
                                    LivingEntity dummy,
                                    EntityRenderDispatcher dispatcher,
                                    QuadrupedCarcassModel quadrupedModel,
                                    SmallCarcassModel smallModel,
                                    PoseStack poseStack,
                                    MultiBufferSource bufferSource,
                                    int packedLight) {
        String mobType = corpse.getMobTypeId();
        boolean baby = corpse.isBabyCorpse();
        int stage = corpse.getCarvingStage();

        if (QuadrupedCarcassModel.supports(mobType)) {
            float scale = QuadrupedCarcassModel.getHookScale(mobType, baby) * 0.66f;
            poseStack.translate(0.0, 0.24 * scale, (11.0 / 16.0) * scale);
            poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
            poseStack.scale(-scale, -scale, scale);
            quadrupedModel.renderCarcass(poseStack, bufferSource, packedLight, mobType, corpse.getAppearanceTag(), stage, false);
            return;
        }
        if (SmallCarcassModel.supports(mobType)) {
            float scale = SmallCarcassModel.getHookScale(baby) * 0.72f;
            poseStack.translate(0.0, 0.16 * scale, (7.0 / 16.0) * scale);
            poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
            poseStack.scale(-scale, -scale, scale);
            smallModel.renderCarcass(poseStack, bufferSource, packedLight, mobType, stage, false);
            return;
        }

        if (dummy == null) {
            return;
        }
        float mobWidth = Math.max(0.5f, corpse.getMobWidth());
        float fitScale = Math.min(0.75f, 1.35f / Math.max(1.0f, mobWidth));
        float halfWidth = (mobWidth * fitScale) * 0.5f;

        poseStack.translate(0.0, Math.min(0.32, halfWidth * 0.55) + 0.02, 0.0);
        poseStack.mulPose(Axis.ZP.rotationDegrees(90.0f));
        poseStack.translate(0.0, -corpse.getMobHeight() * fitScale * 0.45, 0.0);
        poseStack.scale(fitScale, fitScale, fitScale);
        renderDummy(dispatcher, dummy, poseStack, bufferSource, packedLight);
    }

    public static void renderCarriedOnShoulder(CorpseEntity corpse,
                                               LivingEntity dummy,
                                               EntityRenderDispatcher dispatcher,
                                               QuadrupedCarcassModel quadrupedModel,
                                               SmallCarcassModel smallModel,
                                               PoseStack poseStack,
                                               MultiBufferSource bufferSource,
                                               int packedLight) {
        String mobType = corpse.getMobTypeId();
        boolean baby = corpse.isBabyCorpse();
        int stage = corpse.getCarvingStage();

        if (QuadrupedCarcassModel.supports(mobType)) {
            float scale = Mth.clamp(QuadrupedCarcassModel.getHookScale(mobType, baby) * 0.72f, 0.4f, 0.76f);
            poseStack.translate(0.0, 0.12, 0.25);
            poseStack.mulPose(Axis.ZP.rotationDegrees(70.0f));
            poseStack.mulPose(Axis.XP.rotationDegrees(12.0f));
            poseStack.scale(scale, scale, scale);
            poseStack.translate(0.0, -0.45, 0.0);
            quadrupedModel.renderCarcass(poseStack, bufferSource, packedLight, mobType, corpse.getAppearanceTag(), stage, false);
            return;
        }
        if (SmallCarcassModel.supports(mobType)) {
            float scale = SmallCarcassModel.getHookScale(baby) * 0.85f;
            poseStack.translate(0.18, 0.04, 0.20);
            poseStack.mulPose(Axis.ZP.rotationDegrees(45.0f));
            poseStack.scale(scale, scale, scale);
            smallModel.renderCarcass(poseStack, bufferSource, packedLight, mobType, stage, false);
            return;
        }

        if (dummy == null) {
            return;
        }
        float fit = Mth.clamp(0.75f / Math.max(0.6f, corpse.getMobHeight()), 0.45f, 0.85f);
        // Flip from PlayerModel (+Y down) into world (+Y up) before laying sideways over shoulders.
        poseStack.translate(0.0, 0.16, 0.26);
        poseStack.mulPose(Axis.XP.rotationDegrees(180.0f));
        poseStack.mulPose(Axis.ZP.rotationDegrees(88.0f));
        poseStack.scale(fit, fit, fit);
        poseStack.translate(0.0, -corpse.getMobHeight() * 0.48, 0.0);
        renderDummy(dispatcher, dummy, poseStack, bufferSource, packedLight);
    }

    private static void renderDummy(EntityRenderDispatcher dispatcher,
                                    LivingEntity dummy,
                                    PoseStack poseStack,
                                    MultiBufferSource bufferSource,
                                    int packedLight) {
        dummy.tickCount = 0;
        dummy.hurtTime = 0;
        dummy.deathTime = 0;
        dummy.yBodyRot = 0.0f;
        dummy.yBodyRotO = 0.0f;
        dummy.yHeadRot = 0.0f;
        dummy.yHeadRotO = 0.0f;
        dummy.setYRot(0.0f);
        dummy.yRotO = 0.0f;
        dummy.setXRot(0.0f);
        dummy.xRotO = 0.0f;

        dispatcher.setRenderShadow(false);
        try {
            dispatcher.render(dummy, 0.0, 0.0, 0.0, 0.0f, 0.0f, poseStack, bufferSource, packedLight);
        } finally {
            dispatcher.setRenderShadow(true);
        }
    }
}
