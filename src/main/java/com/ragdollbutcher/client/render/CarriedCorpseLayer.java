package com.ragdollbutcher.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.ragdollbutcher.client.RagdollifiedClientBridge;
import com.ragdollbutcher.client.render.model.QuadrupedCarcassModel;
import com.ragdollbutcher.client.render.model.SmallCarcassModel;
import com.ragdollbutcher.entity.CorpseEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.Optional;

/**
 * Renders shoulder/back-carried corpses directly onto the player's torso transform so animation mods
 * such as Fresh Player Animations / EMF / ETF remain completely untouched without mixins.
 */
public final class CarriedCorpseLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private final QuadrupedCarcassModel quadrupedModel;
    private final SmallCarcassModel smallModel;

    public CarriedCorpseLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
                              EntityModelSet modelSet) {
        super(parent);
        this.quadrupedModel = new QuadrupedCarcassModel(modelSet.bakeLayer(QuadrupedCarcassModel.LAYER_LOCATION));
        this.smallModel = new SmallCarcassModel(modelSet.bakeLayer(SmallCarcassModel.LAYER_LOCATION));
    }

    @Override
    public void render(PoseStack poseStack,
                       MultiBufferSource bufferSource,
                       int packedLight,
                       AbstractClientPlayer player,
                       float limbSwing,
                       float limbSwingAmount,
                       float partialTick,
                       float ageInTicks,
                       float netHeadYaw,
                       float headPitch) {
        Optional<CorpseEntity> carriedOpt = RagdollifiedClientBridge.getCarriedCorpseForPlayer(player.getUUID());
        if (carriedOpt.isEmpty()) {
            return;
        }
        CorpseEntity corpse = carriedOpt.get();
        if (corpse.isRemoved()) {
            return;
        }

        LivingEntity dummy = CarcassRenderHelper.hasCustomModel(corpse.getMobTypeId())
                ? null
                : CorpseEntityRenderer.getOrCreateDummy(corpse);
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();

        poseStack.pushPose();
        try {
            this.getParentModel().body.translateAndRotate(poseStack);
            CarcassRenderHelper.renderCarriedOnShoulder(
                    corpse, dummy, dispatcher, quadrupedModel, smallModel, poseStack, bufferSource, packedLight);
        } finally {
            poseStack.popPose();
        }
    }
}
