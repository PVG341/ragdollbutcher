package com.ragdollbutcher.client.render.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ragdollbutcher.RagdollButcher;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.DyeColor;

import java.util.Map;

/**
 * Custom upside-down slaughterhouse carcass model for vanilla quadrupeds (cow, mooshroom, pig, sheep, goat, hoglin),
 * featuring hind-leg hook suspension and 3 visual carving stages (intact -> skinned/ribbed -> bone skeleton).
 */
public final class QuadrupedCarcassModel {
    public static final ModelLayerLocation LAYER_LOCATION =
            new ModelLayerLocation(RagdollButcher.id("quadruped_carcass"), "main");

    private static final ResourceLocation SHEEP_WOOL_TEXTURE =
            RagdollButcher.id("textures/entity/carcass/sheep_wool_overlay.png");

    private static final Map<String, ResourceLocation> TEXTURES = Map.of(
            "minecraft:cow", RagdollButcher.id("textures/entity/carcass/cow_carcass.png"),
            "minecraft:mooshroom", RagdollButcher.id("textures/entity/carcass/mooshroom_carcass.png"),
            "minecraft:pig", RagdollButcher.id("textures/entity/carcass/pig_carcass.png"),
            "minecraft:sheep", RagdollButcher.id("textures/entity/carcass/sheep_carcass.png"),
            "minecraft:goat", RagdollButcher.id("textures/entity/carcass/goat_carcass.png"),
            "minecraft:hoglin", RagdollButcher.id("textures/entity/carcass/hoglin_carcass.png")
    );

    private final ModelPart root;
    private final ModelPart ropeTie;
    private final ModelPart hindLegsIntact;
    private final ModelPart hindLegsCarved;
    private final ModelPart bodyIntact;
    private final ModelPart woolCoat;
    private final ModelPart bodySkinned;
    private final ModelPart bodySkeleton;
    private final ModelPart frontLegsIntact;
    private final ModelPart frontLegsCarved;
    private final ModelPart head;
    private final ModelPart snout;
    private final ModelPart horns;
    private final ModelPart goatHorns;
    private final ModelPart tusks;

    public QuadrupedCarcassModel(ModelPart root) {
        this.root = root;
        this.ropeTie = root.getChild("rope_tie");
        this.hindLegsIntact = root.getChild("hind_legs_intact");
        this.hindLegsCarved = root.getChild("hind_legs_carved");
        this.bodyIntact = root.getChild("body_intact");
        this.woolCoat = root.getChild("wool_coat");
        this.bodySkinned = root.getChild("body_skinned");
        this.bodySkeleton = root.getChild("body_skeleton");
        this.frontLegsIntact = root.getChild("front_legs_intact");
        this.frontLegsCarved = root.getChild("front_legs_carved");
        this.head = root.getChild("head");
        this.snout = this.head.getChild("snout");
        this.horns = this.head.getChild("horns");
        this.goatHorns = this.head.getChild("goat_horns");
        this.tusks = this.head.getChild("tusks");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        root.addOrReplaceChild("rope_tie",
                CubeListBuilder.create().texOffs(24, 0).addBox(-3.5f, 1.0f, -1.5f, 7, 2, 3),
                PartPose.ZERO);

        PartDefinition hindIntact = root.addOrReplaceChild("hind_legs_intact", CubeListBuilder.create(), PartPose.ZERO);
        hindIntact.addOrReplaceChild("left_hind",
                CubeListBuilder.create().texOffs(0, 0).addBox(-1.5f, -0.5f, -1.5f, 3, 6, 3),
                PartPose.offsetAndRotation(-2.3f, 0.5f, 0.0f, 0.0f, 0.0f, -0.14f));
        hindIntact.addOrReplaceChild("right_hind",
                CubeListBuilder.create().texOffs(0, 0).mirror().addBox(-1.5f, -0.5f, -1.5f, 3, 6, 3),
                PartPose.offsetAndRotation(2.3f, 0.5f, 0.0f, 0.0f, 0.0f, 0.14f));

        PartDefinition hindCarved = root.addOrReplaceChild("hind_legs_carved", CubeListBuilder.create(), PartPose.ZERO);
        hindCarved.addOrReplaceChild("left_hind_c",
                CubeListBuilder.create().texOffs(12, 0).addBox(-1.5f, -0.5f, -1.5f, 3, 6, 3),
                PartPose.offsetAndRotation(-2.1f, 0.5f, 0.0f, 0.0f, 0.0f, -0.14f));
        hindCarved.addOrReplaceChild("right_hind_c",
                CubeListBuilder.create().texOffs(12, 0).mirror().addBox(-1.5f, -0.5f, -1.5f, 3, 6, 3),
                PartPose.offsetAndRotation(2.1f, 0.5f, 0.0f, 0.0f, 0.0f, 0.14f));

        root.addOrReplaceChild("body_intact",
                CubeListBuilder.create().texOffs(0, 16).addBox(-5.0f, 4.5f, -4.0f, 10, 12, 8),
                PartPose.ZERO);

        root.addOrReplaceChild("wool_coat",
                CubeListBuilder.create().texOffs(0, 16).addBox(-5.0f, 4.5f, -4.0f, 10, 12, 8, new CubeDeformation(0.65f)),
                PartPose.ZERO);

        root.addOrReplaceChild("body_skinned",
                CubeListBuilder.create().texOffs(0, 36).addBox(-4.5f, 4.5f, -3.5f, 9, 12, 7),
                PartPose.ZERO);

        root.addOrReplaceChild("body_skeleton",
                CubeListBuilder.create().texOffs(32, 36).addBox(-3.0f, 4.5f, -2.5f, 6, 12, 5),
                PartPose.ZERO);

        PartDefinition frontIntact = root.addOrReplaceChild("front_legs_intact", CubeListBuilder.create(), PartPose.ZERO);
        frontIntact.addOrReplaceChild("left_front",
                CubeListBuilder.create().texOffs(0, 0).addBox(-1.5f, 0.0f, -1.5f, 3, 6, 3),
                PartPose.offsetAndRotation(-3.1f, 12.6f, -2.4f, -0.24f, 0.0f, 0.06f));
        frontIntact.addOrReplaceChild("right_front",
                CubeListBuilder.create().texOffs(0, 0).mirror().addBox(-1.5f, 0.0f, -1.5f, 3, 6, 3),
                PartPose.offsetAndRotation(3.1f, 12.6f, -2.4f, -0.24f, 0.0f, -0.06f));

        PartDefinition frontCarved = root.addOrReplaceChild("front_legs_carved", CubeListBuilder.create(), PartPose.ZERO);
        frontCarved.addOrReplaceChild("left_front_c",
                CubeListBuilder.create().texOffs(12, 0).addBox(-1.5f, 0.0f, -1.5f, 3, 6, 3),
                PartPose.offsetAndRotation(-2.9f, 12.6f, -2.2f, -0.24f, 0.0f, 0.06f));
        frontCarved.addOrReplaceChild("right_front_c",
                CubeListBuilder.create().texOffs(12, 0).mirror().addBox(-1.5f, 0.0f, -1.5f, 3, 6, 3),
                PartPose.offsetAndRotation(2.9f, 12.6f, -2.2f, -0.24f, 0.0f, -0.06f));

        PartDefinition head = root.addOrReplaceChild("head",
                CubeListBuilder.create().texOffs(38, 16).addBox(-3.0f, 0.0f, -3.0f, 6, 6, 6),
                PartPose.offsetAndRotation(0.0f, 15.8f, -0.8f, 0.22f, 0.0f, 0.0f));

        head.addOrReplaceChild("snout",
                CubeListBuilder.create().texOffs(24, 6).addBox(-2.0f, 2.2f, -4.5f, 4, 3, 2),
                PartPose.ZERO);

        PartDefinition horns = head.addOrReplaceChild("horns", CubeListBuilder.create(), PartPose.ZERO);
        horns.addOrReplaceChild("left_horn",
                CubeListBuilder.create().texOffs(46, 0).addBox(-4.0f, 4.0f, -1.5f, 1, 3, 1),
                PartPose.ZERO);
        horns.addOrReplaceChild("right_horn",
                CubeListBuilder.create().texOffs(46, 0).addBox(3.0f, 4.0f, -1.5f, 1, 3, 1),
                PartPose.ZERO);

        PartDefinition goatHorns = head.addOrReplaceChild("goat_horns", CubeListBuilder.create(), PartPose.ZERO);
        goatHorns.addOrReplaceChild("left_ghorn",
                CubeListBuilder.create().texOffs(50, 0).addBox(-2.3f, 4.5f, -0.5f, 1, 4, 1),
                PartPose.ZERO);
        goatHorns.addOrReplaceChild("right_ghorn",
                CubeListBuilder.create().texOffs(50, 0).addBox(1.3f, 4.5f, -0.5f, 1, 4, 1),
                PartPose.ZERO);

        PartDefinition tusks = head.addOrReplaceChild("tusks", CubeListBuilder.create(), PartPose.ZERO);
        tusks.addOrReplaceChild("left_tusk",
                CubeListBuilder.create().texOffs(54, 0).addBox(-2.9f, 3.0f, -4.2f, 1, 3, 1),
                PartPose.ZERO);
        tusks.addOrReplaceChild("right_tusk",
                CubeListBuilder.create().texOffs(54, 0).addBox(1.9f, 3.0f, -4.2f, 1, 3, 1),
                PartPose.ZERO);

        return LayerDefinition.create(mesh, 64, 64);
    }

    public static boolean supports(String mobTypeId) {
        return TEXTURES.containsKey(mobTypeId);
    }

    public static float getHookScale(String mobTypeId, boolean baby) {
        float base = switch (mobTypeId) {
            case "minecraft:cow", "minecraft:mooshroom" -> 0.98f;
            case "minecraft:hoglin" -> 1.04f;
            case "minecraft:sheep" -> 0.92f;
            default -> 0.86f;
        };
        return baby ? base * 0.56f : base;
    }

    public void renderCarcass(PoseStack poseStack,
                              MultiBufferSource bufferSource,
                              int packedLight,
                              String mobTypeId,
                              CompoundTag appearance,
                              int carvingStage,
                              boolean showRopeTie) {
        ResourceLocation texture = TEXTURES.get(mobTypeId);
        if (texture == null) {
            return;
        }

        configureVisibility(mobTypeId, carvingStage, showRopeTie);
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(texture));
        this.root.render(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY);

        if ("minecraft:sheep".equals(mobTypeId) && carvingStage == 0 && !appearance.getBoolean("Sheared")) {
            int colorId = appearance.contains("Color") ? (appearance.getByte("Color") & 0xFF) : 0;
            DyeColor dye = DyeColor.byId(colorId);
            int argb = Sheep.getColor(dye);
            VertexConsumer woolConsumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(SHEEP_WOOL_TEXTURE));
            this.woolCoat.visible = true;
            this.woolCoat.render(poseStack, woolConsumer, packedLight, OverlayTexture.NO_OVERLAY, argb);
            this.woolCoat.visible = false;
        }
    }

    private void configureVisibility(String mobTypeId, int stage, boolean showRopeTie) {
        this.ropeTie.visible = showRopeTie;
        this.hindLegsIntact.visible = stage == 0;
        this.hindLegsCarved.visible = stage >= 1;
        this.bodyIntact.visible = stage == 0;
        this.woolCoat.visible = false;
        this.bodySkinned.visible = stage == 1;
        this.bodySkeleton.visible = stage >= 2;
        this.frontLegsIntact.visible = stage == 0;
        this.frontLegsCarved.visible = stage == 1;
        this.head.visible = stage <= 1;

        boolean hasSnout = "minecraft:pig".equals(mobTypeId) || "minecraft:hoglin".equals(mobTypeId);
        boolean hasHorns = "minecraft:cow".equals(mobTypeId) || "minecraft:mooshroom".equals(mobTypeId);
        boolean hasGoatHorns = "minecraft:goat".equals(mobTypeId);
        boolean hasTusks = "minecraft:hoglin".equals(mobTypeId);

        this.snout.visible = hasSnout;
        this.horns.visible = hasHorns;
        this.goatHorns.visible = hasGoatHorns;
        this.tusks.visible = hasTusks;
    }
}
