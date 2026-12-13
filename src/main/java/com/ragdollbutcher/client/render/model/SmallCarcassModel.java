package com.ragdollbutcher.client.render.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ragdollbutcher.RagdollButcher;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/**
 * Custom compact upside-down hanging carcass model for Small vanilla animals (chicken, rabbit)
 * with 3 progressive carving stages.
 */
public final class SmallCarcassModel {
    public static final ModelLayerLocation LAYER_LOCATION =
            new ModelLayerLocation(RagdollButcher.id("small_carcass"), "main");

    private static final Map<String, ResourceLocation> TEXTURES = Map.of(
            "minecraft:chicken", RagdollButcher.id("textures/entity/carcass/chicken_carcass.png"),
            "minecraft:rabbit", RagdollButcher.id("textures/entity/carcass/rabbit_carcass.png")
    );

    private final ModelPart root;
    private final ModelPart ropeTie;
    private final ModelPart legs;
    private final ModelPart bodyIntact;
    private final ModelPart bodySkinned;
    private final ModelPart bodySkeleton;
    private final ModelPart wings;
    private final ModelPart head;
    private final ModelPart beakComb;
    private final ModelPart ears;

    public SmallCarcassModel(ModelPart root) {
        this.root = root;
        this.ropeTie = root.getChild("rope_tie");
        this.legs = root.getChild("legs");
        this.bodyIntact = root.getChild("body_intact");
        this.bodySkinned = root.getChild("body_skinned");
        this.bodySkeleton = root.getChild("body_skeleton");
        this.wings = root.getChild("wings");
        this.head = root.getChild("head");
        this.beakComb = this.head.getChild("beak_comb");
        this.ears = this.head.getChild("ears");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        root.addOrReplaceChild("rope_tie",
                CubeListBuilder.create().texOffs(6, 0).addBox(-2.0f, 0.8f, -1.0f, 4, 1, 2),
                PartPose.ZERO);

        PartDefinition legs = root.addOrReplaceChild("legs", CubeListBuilder.create(), PartPose.ZERO);
        legs.addOrReplaceChild("left_leg",
                CubeListBuilder.create().texOffs(0, 0).addBox(-0.5f, 0.0f, -0.5f, 1, 4, 1),
                PartPose.offsetAndRotation(-1.1f, 0.2f, 0.0f, 0.0f, 0.0f, -0.15f));
        legs.addOrReplaceChild("right_leg",
                CubeListBuilder.create().texOffs(0, 0).addBox(-0.5f, 0.0f, -0.5f, 1, 4, 1),
                PartPose.offsetAndRotation(1.1f, 0.2f, 0.0f, 0.0f, 0.0f, 0.15f));

        root.addOrReplaceChild("body_intact",
                CubeListBuilder.create().texOffs(0, 8).addBox(-3.0f, 3.5f, -2.5f, 6, 7, 5),
                PartPose.ZERO);

        root.addOrReplaceChild("body_skinned",
                CubeListBuilder.create().texOffs(0, 22).addBox(-2.5f, 3.5f, -2.0f, 5, 7, 4),
                PartPose.ZERO);

        root.addOrReplaceChild("body_skeleton",
                CubeListBuilder.create().texOffs(20, 22).addBox(-2.0f, 3.5f, -1.5f, 4, 7, 3),
                PartPose.ZERO);

        PartDefinition wings = root.addOrReplaceChild("wings", CubeListBuilder.create(), PartPose.ZERO);
        wings.addOrReplaceChild("left_wing",
                CubeListBuilder.create().texOffs(24, 8).addBox(-1.0f, 0.0f, -2.0f, 1, 5, 4),
                PartPose.offsetAndRotation(-3.0f, 4.4f, 0.0f, 0.0f, 0.0f, 0.14f));
        wings.addOrReplaceChild("right_wing",
                CubeListBuilder.create().texOffs(24, 8).mirror().addBox(0.0f, 0.0f, -2.0f, 1, 5, 4),
                PartPose.offsetAndRotation(3.0f, 4.4f, 0.0f, 0.0f, 0.0f, -0.14f));

        PartDefinition head = root.addOrReplaceChild("head",
                CubeListBuilder.create().texOffs(36, 8).addBox(-2.0f, 0.0f, -2.0f, 4, 4, 4),
                PartPose.offsetAndRotation(0.0f, 10.1f, -0.4f, 0.18f, 0.0f, 0.0f));

        head.addOrReplaceChild("beak_comb",
                CubeListBuilder.create().texOffs(20, 0).addBox(-1.0f, 1.5f, -3.5f, 2, 2, 2),
                PartPose.ZERO);

        PartDefinition ears = head.addOrReplaceChild("ears", CubeListBuilder.create(), PartPose.ZERO);
        ears.addOrReplaceChild("left_ear",
                CubeListBuilder.create().texOffs(30, 0).addBox(-1.7f, 3.0f, -0.5f, 1, 4, 1),
                PartPose.ZERO);
        ears.addOrReplaceChild("right_ear",
                CubeListBuilder.create().texOffs(30, 0).addBox(0.7f, 3.0f, -0.5f, 1, 4, 1),
                PartPose.ZERO);

        return LayerDefinition.create(mesh, 64, 64);
    }

    public static boolean supports(String mobTypeId) {
        return TEXTURES.containsKey(mobTypeId);
    }

    public static float getHookScale(boolean baby) {
        return baby ? 0.58f : 0.90f;
    }

    public void renderCarcass(PoseStack poseStack,
                              MultiBufferSource bufferSource,
                              int packedLight,
                              String mobTypeId,
                              int carvingStage,
                              boolean showRopeTie) {
        ResourceLocation texture = TEXTURES.get(mobTypeId);
        if (texture == null) {
            return;
        }
        this.ropeTie.visible = showRopeTie;
        this.legs.visible = true;
        this.bodyIntact.visible = carvingStage == 0;
        this.bodySkinned.visible = carvingStage == 1;
        this.bodySkeleton.visible = carvingStage >= 2;
        boolean chicken = "minecraft:chicken".equals(mobTypeId);
        this.wings.visible = chicken && carvingStage == 0;
        this.head.visible = carvingStage <= 1;
        this.beakComb.visible = chicken;
        this.ears.visible = !chicken;

        VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(texture));
        this.root.render(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY);
    }
}
