package com.ragdollbutcher.compat.cinematic;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.ragdollbutcher.client.render.model.QuadrupedCarcassModel;
import com.ragdollbutcher.client.render.model.SmallCarcassModel;
import com.ragdollbutcher.entity.CorpseEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * Shared world-space visual primitives (glowing dashed cut marks, 3D aligned knife, and player-skin arms)
 * used across Modular Butcher Table, Meat Hook, and Ground Corpse cinematic carving scenes.
 */
public final class CinematicCarvingRenderer {
    private static final ResourceLocation WHITE_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");

    @Nullable
    private static ModelPart wideArmsRoot;
    @Nullable
    private static ModelPart slimArmsRoot;

    private CinematicCarvingRenderer() {}

    public static double computeTableTopOffset(CorpseEntity corpse) {
        String mobType = corpse.getMobTypeId();
        boolean baby = corpse.isBabyCorpse();
        if (QuadrupedCarcassModel.supports(mobType)) {
            float scale = QuadrupedCarcassModel.getHookScale(mobType, baby);
            float woolExtra = "minecraft:sheep".equals(mobType)
                    && corpse.getCarvingStage() == 0
                    && !corpse.getAppearanceTag().getBoolean("Sheared")
                    ? 0.65f * scale
                    : 0.0f;
            return Mth.clamp((8.32f * scale + woolExtra + 0.85f) / 16.0f, 0.28f, 1.0f);
        }
        if (SmallCarcassModel.supports(mobType)) {
            float scale = SmallCarcassModel.getHookScale(baby);
            return Mth.clamp((5.22f * scale + 0.75f) / 16.0f, 0.20f, 0.65f);
        }
        int span = Math.max(1, corpse.getTableSpan());
        float mobWidth = Math.max(0.5f, corpse.getMobWidth());
        float fitScale = Math.min(1.0f, (span * 0.92f) / Math.max(1.0f, mobWidth));
        float halfWidth = (mobWidth * fitScale) * 0.5f;
        float topBlocks = Math.min(0.45f, halfWidth * 0.65f) + 0.04f + halfWidth + 0.06f;
        return Mth.clamp(topBlocks, 0.30f, 1.75f);
    }

    public static double computeGroundTopOffset(CorpseEntity corpse) {
        float mobWidth = Math.max(0.5f, corpse.getMobWidth());
        float mobHeight = Math.max(0.5f, corpse.getMobHeight());
        float minDim = Math.min(mobWidth, mobHeight);
        float avgDim = (mobWidth + mobHeight) * 0.5f;
        return Mth.clamp(Math.max(minDim * 0.44f, avgDim * 0.28f) + 0.07f, 0.26f, 1.25f);
    }

    public static double computeHookHalfThickness(CorpseEntity corpse) {
        String mobType = corpse.getMobTypeId();
        boolean baby = corpse.isBabyCorpse();
        if (QuadrupedCarcassModel.supports(mobType)) {
            float scale = QuadrupedCarcassModel.getHookScale(mobType, baby);
            return Mth.clamp((4.6f * scale) / 16.0f, 0.16f, 0.42f);
        }
        if (SmallCarcassModel.supports(mobType)) {
            float scale = SmallCarcassModel.getHookScale(baby);
            return Mth.clamp((2.8f * scale) / 16.0f, 0.12f, 0.30f);
        }
        float minDim = Math.min(Math.max(0.4f, corpse.getMobWidth()), Math.max(0.4f, corpse.getMobHeight()));
        return Mth.clamp(minDim * 0.42f, 0.16f, 0.55f);
    }

    public static void renderDashedCutLine(PoseStack poseStack,
                                           MultiBufferSource buffers,
                                           Vec3 cameraPos,
                                           Vec3 centerWorld,
                                           Vec3 lineDir,
                                           Vec3 surfaceNormal,
                                           float halfLen,
                                           float dashLen,
                                           float gapLen,
                                           float halfWidth,
                                           int argb) {
        Vec3 n = safeNormalize(surfaceNormal, new Vec3(0.0, 1.0, 0.0));
        Vec3 tangentProj = lineDir.subtract(n.scale(lineDir.dot(n)));
        Vec3 t = safeNormalize(tangentProj, new Vec3(1.0, 0.0, 0.0));
        Vec3 b = safeNormalize(t.cross(n), new Vec3(0.0, 0.0, 1.0));

        float a = ((argb >>> 24) & 0xFF) / 255.0f;
        float r = ((argb >>> 16) & 0xFF) / 255.0f;
        float g = ((argb >>> 8) & 0xFF) / 255.0f;
        float bl = (argb & 0xFF) / 255.0f;
        if (a <= 0.01f) {
            return;
        }

        Vec3 relCenter = centerWorld.subtract(cameraPos);
        Vec3 borderBase = relCenter.add(n.scale(0.005));
        Vec3 brightBase = relCenter.add(n.scale(0.011));
        float borderHalfWidth = halfWidth + 0.007f;
        float ba = ((0xB8 / 255.0f) * a);
        float br = 0x16 / 255.0f;
        float bg = 0x10 / 255.0f;
        float bb = 0x0C / 255.0f;
        VertexConsumer consumer = buffers.getBuffer(RenderType.entityTranslucent(WHITE_TEXTURE));
        poseStack.pushPose();
        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        float nx = (float) n.x;
        float ny = (float) n.y;
        float nz = (float) n.z;

        float cursor = -halfLen;
        while (cursor < halfLen) {
            float segEnd = Math.min(halfLen, cursor + dashLen);
            if (segEnd - cursor > 0.008f) {
                emitDoubleSidedDash(consumer, mat, pose, borderBase, t, b, cursor, segEnd,
                        borderHalfWidth, br, bg, bb, ba, nx, ny, nz);
                emitDoubleSidedDash(consumer, mat, pose, brightBase, t, b, cursor, segEnd,
                        halfWidth, r, g, bl, a, nx, ny, nz);
            }
            cursor = segEnd + gapLen;
        }
        poseStack.popPose();
    }

    private static void emitDoubleSidedDash(VertexConsumer consumer,
                                            Matrix4f mat,
                                            PoseStack.Pose pose,
                                            Vec3 base,
                                            Vec3 t,
                                            Vec3 b,
                                            float cursor,
                                            float segEnd,
                                            float halfWidth,
                                            float r,
                                            float g,
                                            float bl,
                                            float a,
                                            float nx,
                                            float ny,
                                            float nz) {
        Vec3 p0 = base.add(t.scale(cursor)).add(b.scale(-halfWidth));
        Vec3 p1 = base.add(t.scale(segEnd)).add(b.scale(-halfWidth));
        Vec3 p2 = base.add(t.scale(segEnd)).add(b.scale(halfWidth));
        Vec3 p3 = base.add(t.scale(cursor)).add(b.scale(halfWidth));

        // Front & back winding so dashes never cull under steep angles
        emitQuad(consumer, mat, pose, p0, p1, p2, p3, r, g, bl, a, nx, ny, nz);
        emitQuad(consumer, mat, pose, p3, p2, p1, p0, r, g, bl, a, -nx, -ny, -nz);
    }

    private static void emitQuad(VertexConsumer consumer,
                                 Matrix4f mat,
                                 PoseStack.Pose pose,
                                 Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3,
                                 float r, float g, float b, float a,
                                 float nx, float ny, float nz) {
        consumer.addVertex(mat, (float) p0.x, (float) p0.y, (float) p0.z)
                .setColor(r, g, b, a).setUv(0.0f, 0.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, nx, ny, nz);
        consumer.addVertex(mat, (float) p1.x, (float) p1.y, (float) p1.z)
                .setColor(r, g, b, a).setUv(1.0f, 0.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, nx, ny, nz);
        consumer.addVertex(mat, (float) p2.x, (float) p2.y, (float) p2.z)
                .setColor(r, g, b, a).setUv(1.0f, 1.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, nx, ny, nz);
        consumer.addVertex(mat, (float) p3.x, (float) p3.y, (float) p3.z)
                .setColor(r, g, b, a).setUv(0.0f, 1.0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, nx, ny, nz);
    }

    public static void renderHeldKnife(PoseStack poseStack,
                                       MultiBufferSource buffers,
                                       Vec3 cameraPos,
                                       ItemStack knife,
                                       Vec3 handWorldPos,
                                       Vec3 cutDir,
                                       Vec3 surfaceNormal,
                                       float scale,
                                       float chopDipDeg,
                                       int packedLight) {
        if (knife.isEmpty()) {
            return;
        }
        Vec3 ay = safeNormalize(surfaceNormal, new Vec3(0.0, 1.0, 0.0));
        Vec3 ax = safeNormalize(cutDir.subtract(ay.scale(cutDir.dot(ay))), new Vec3(1.0, 0.0, 0.0));
        Vec3 az = safeNormalize(ax.cross(ay), new Vec3(0.0, 0.0, 1.0));
        ax = safeNormalize(ay.cross(az), ax);

        Quaternionf basisRot = new Matrix3f()
                .setColumn(0, (float) ax.x, (float) ax.y, (float) ax.z)
                .setColumn(1, (float) ay.x, (float) ay.y, (float) ay.z)
                .setColumn(2, (float) az.x, (float) az.y, (float) az.z)
                .getNormalizedRotation(new Quaternionf());

        Minecraft mc = Minecraft.getInstance();
        poseStack.pushPose();
        Vec3 rel = handWorldPos.subtract(cameraPos);
        poseStack.translate(rel.x, rel.y, rel.z);
        poseStack.mulPose(basisRot);
        poseStack.mulPose(Axis.XP.rotationDegrees(6.0f));
        poseStack.mulPose(Axis.ZP.rotationDegrees(-135.0f - chopDipDeg));
        poseStack.scale(scale, scale, scale);
        mc.getItemRenderer().renderStatic(
                knife,
                ItemDisplayContext.FIXED,
                packedLight,
                OverlayTexture.NO_OVERLAY,
                poseStack,
                buffers,
                mc.level,
                0
        );
        poseStack.popPose();
    }

    public static void renderFirstPersonArms(PoseStack poseStack,
                                             MultiBufferSource buffers,
                                             Vec3 cameraPos,
                                             LocalPlayer player,
                                             Vec3 rightHandWorld,
                                             Vec3 leftHandWorld,
                                             Vec3 bodyForward,
                                             int packedLight) {
        ensureArmModels();
        PlayerSkin skin = player.getSkin();
        boolean slim = skin.model() == PlayerSkin.Model.SLIM;
        ModelPart root = slim ? slimArmsRoot : wideArmsRoot;
        if (root == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Vec3 fwd = safeNormalize(new Vec3(bodyForward.x, 0.0, bodyForward.z), new Vec3(0.0, 0.0, 1.0));
        Vec3 up = new Vec3(0.0, 1.0, 0.0);
        Vec3 rightVec = safeNormalize(fwd.cross(up), new Vec3(1.0, 0.0, 0.0));

        Vec3 shoulderBase = cameraPos.add(fwd.scale(-0.34)).add(0.0, -0.44, 0.0);
        Vec3 rightShoulder = shoulderBase.add(rightVec.scale(0.34));
        Vec3 leftShoulder = shoulderBase.add(rightVec.scale(-0.34));

        VertexConsumer consumer = buffers.getBuffer(RenderType.entityTranslucent(skin.texture()));
        renderSingleArm(
                poseStack, consumer, cameraPos,
                rightShoulder, rightHandWorld, rightVec.scale(-1.0),
                root.getChild("right_arm"), root.getChild("right_sleeve"),
                mc.options.isModelPartEnabled(PlayerModelPart.RIGHT_SLEEVE),
                packedLight
        );
        renderSingleArm(
                poseStack, consumer, cameraPos,
                leftShoulder, leftHandWorld, rightVec,
                root.getChild("left_arm"), root.getChild("left_sleeve"),
                mc.options.isModelPartEnabled(PlayerModelPart.LEFT_SLEEVE),
                packedLight
        );
    }

    private static void renderSingleArm(PoseStack poseStack,
                                        VertexConsumer consumer,
                                        Vec3 cameraPos,
                                        Vec3 shoulderWorld,
                                        Vec3 handWorld,
                                        Vec3 outwardRef,
                                        ModelPart basePart,
                                        ModelPart sleevePart,
                                        boolean showSleeve,
                                        int packedLight) {
        Vec3 span = handWorld.subtract(shoulderWorld);
        double length = span.length();
        if (length < 0.05) {
            return;
        }
        Vec3 dir = span.scale(1.0 / length);
        Vec3 side = dir.cross(new Vec3(0.0, 1.0, 0.0));
        if (side.lengthSqr() < 1.0e-5) {
            side = outwardRef;
        }
        side = safeNormalize(side, new Vec3(1.0, 0.0, 0.0));
        Vec3 normal = safeNormalize(side.cross(dir), new Vec3(0.0, 1.0, 0.0));

        Quaternionf rot = new Matrix3f()
                .setColumn(0, (float) side.x, (float) side.y, (float) side.z)
                .setColumn(1, (float) dir.x, (float) dir.y, (float) dir.z)
                .setColumn(2, (float) normal.x, (float) normal.y, (float) normal.z)
                .getNormalizedRotation(new Quaternionf());

        float lengthScale = Mth.clamp((float) (length / 0.75), 0.65f, 1.35f);
        Vec3 relShoulder = shoulderWorld.subtract(cameraPos);

        poseStack.pushPose();
        poseStack.translate(relShoulder.x, relShoulder.y, relShoulder.z);
        poseStack.mulPose(rot);
        poseStack.scale(0.54f, lengthScale, 0.54f);
        basePart.render(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY);
        if (showSleeve) {
            sleevePart.render(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY);
        }
        poseStack.popPose();
    }

    private static void ensureArmModels() {
        if (wideArmsRoot == null) {
            wideArmsRoot = createArmsLayer(false).bakeRoot();
        }
        if (slimArmsRoot == null) {
            slimArmsRoot = createArmsLayer(true).bakeRoot();
        }
    }

    private static LayerDefinition createArmsLayer(boolean slim) {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        int width = slim ? 3 : 4;
        float halfW = width * 0.5f;

        root.addOrReplaceChild("right_arm",
                CubeListBuilder.create().texOffs(40, 16)
                        .addBox(-halfW, 0.0f, -2.0f, width, 12.0f, 4.0f),
                PartPose.ZERO);
        root.addOrReplaceChild("right_sleeve",
                CubeListBuilder.create().texOffs(40, 32)
                        .addBox(-halfW, 0.0f, -2.0f, width, 12.0f, 4.0f, new CubeDeformation(0.25f)),
                PartPose.ZERO);

        root.addOrReplaceChild("left_arm",
                CubeListBuilder.create().texOffs(32, 48)
                        .addBox(-halfW, 0.0f, -2.0f, width, 12.0f, 4.0f),
                PartPose.ZERO);
        root.addOrReplaceChild("left_sleeve",
                CubeListBuilder.create().texOffs(48, 48)
                        .addBox(-halfW, 0.0f, -2.0f, width, 12.0f, 4.0f, new CubeDeformation(0.25f)),
                PartPose.ZERO);

        return LayerDefinition.create(mesh, 64, 64);
    }

    public static Vec3 canonicalizeRightHandCutDir(Vec3 rawDir, Vec3 viewerForward, Vec3 viewerRight) {
        Vec3 normRaw = safeNormalize(rawDir, viewerForward);
        Vec3 gripForward = safeNormalize(
                viewerForward.scale(0.60).add(viewerRight.scale(-0.80)),
                viewerForward
        );
        return normRaw.dot(gripForward) < 0.0 ? normRaw.scale(-1.0) : normRaw;
    }

    public static Vec3 computeRightGripWrist(Vec3 knifeCenter, Vec3 cutDir, Vec3 surfaceNormal, Vec3 viewerRight) {
        Vec3 normCut = safeNormalize(cutDir, viewerRight);
        Vec3 normSurface = safeNormalize(surfaceNormal, new Vec3(0.0, 1.0, 0.0));
        return knifeCenter
                .add(normCut.scale(-0.11))
                .add(viewerRight.scale(0.03))
                .add(normSurface.scale(0.035));
    }

    public static Vec3 safeNormalize(Vec3 v, Vec3 fallback) {
        double lenSq = v.lengthSqr();
        if (lenSq < 1.0e-8) {
            return fallback;
        }
        return v.scale(1.0 / Math.sqrt(lenSq));
    }

    public static Vector3f toVec3f(Vec3 v) {
        return new Vector3f((float) v.x, (float) v.y, (float) v.z);
    }
}
