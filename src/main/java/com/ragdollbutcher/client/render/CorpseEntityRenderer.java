package com.ragdollbutcher.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.client.RagdollifiedClientBridge;
import com.ragdollbutcher.client.render.model.QuadrupedCarcassModel;
import com.ragdollbutcher.client.render.model.SmallCarcassModel;
import com.ragdollbutcher.compat.astikorcarts.AstikorCartCompat;
import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.entity.CorpseState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Renders static posed corpses on Modular Butcher Tables & Meat Hooks (0% physics CPU),
 * plus Tow Rope tethers when actively towing large corpses across terrain.
 */
public class CorpseEntityRenderer extends EntityRenderer<CorpseEntity> {
    private record CachedDummy(String mobTypeId, boolean hasAppearance, LivingEntity dummy) {}

    private static final Map<Integer, CachedDummy> DUMMY_CACHE = new HashMap<>();

    private final QuadrupedCarcassModel quadrupedModel;
    private final SmallCarcassModel smallModel;

    public CorpseEntityRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.quadrupedModel = new QuadrupedCarcassModel(context.bakeLayer(QuadrupedCarcassModel.LAYER_LOCATION));
        this.smallModel = new SmallCarcassModel(context.bakeLayer(SmallCarcassModel.LAYER_LOCATION));
    }

    public static void evict(int corpseId) {
        DUMMY_CACHE.remove(corpseId);
    }

    public static void clearCache() {
        DUMMY_CACHE.clear();
    }

    @Override
    public ResourceLocation getTextureLocation(CorpseEntity entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }

    @Override
    public void render(CorpseEntity corpse,
                       float entityYaw,
                       float partialTick,
                       PoseStack poseStack,
                       MultiBufferSource bufferSource,
                       int packedLight) {
        CorpseState state = corpse.getCorpseState();
        boolean staticGroundFallback = RagdollifiedClientBridge.usesStaticGroundFallback(corpse.getId());
        if (state == CorpseState.DRAGGING && corpse.isTowRoped()) {
            renderTowRopeTether(corpse, partialTick, poseStack, bufferSource);
            if (!staticGroundFallback) {
                return;
            }
        }
        if (state.usesPhysicsRagdoll() && !staticGroundFallback) {
            return;
        }
        if (!state.usesPhysicsRagdoll()
                && state != CorpseState.TABLE
                && state != CorpseState.HOOK
                && state != CorpseState.CART) {
            return;
        }

        LivingEntity dummy = CarcassRenderHelper.hasCustomModel(corpse.getMobTypeId())
                ? null
                : getOrCreateDummy(corpse);
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();

        poseStack.pushPose();
        try {
            if (state == CorpseState.CART) {
                float cartYaw = Mth.lerp(partialTick, corpse.yRotO, corpse.getYRot());
                Entity cart = corpse.getCartEntityId() >= 0
                        ? corpse.level().getEntity(corpse.getCartEntityId())
                        : null;
                if (cart != null) {
                    cartYaw = Mth.lerp(partialTick, cart.yRotO, cart.getYRot());
                    double cx = Mth.lerp(partialTick, cart.xo, cart.getX());
                    double cy = Mth.lerp(partialTick, cart.yo, cart.getY());
                    double cz = Mth.lerp(partialTick, cart.zo, cart.getZ());
                    double ex = Mth.lerp(partialTick, corpse.xo, corpse.getX());
                    double ey = Mth.lerp(partialTick, corpse.yo, corpse.getY());
                    double ez = Mth.lerp(partialTick, corpse.zo, corpse.getZ());
                    Vec3 offset = AstikorCartCompat.computeCartSlotOffset(
                            corpse.getCartSlot(), corpse.getSizeTier(), cartYaw);
                    poseStack.translate((cx + offset.x) - ex, (cy + offset.y) - ey, (cz + offset.z) - ez);
                }
                poseStack.mulPose(Axis.YP.rotationDegrees(-cartYaw));
                CarcassRenderHelper.renderOnCart(
                        corpse, dummy, dispatcher, quadrupedModel, smallModel, poseStack, bufferSource, packedLight);
            } else if (state == CorpseState.HOOK) {
                float sway = Mth.sin((corpse.tickCount + partialTick) * 0.045f) * 1.4f;
                poseStack.translate(0.0, corpse.getBbHeight(), 0.0);
                poseStack.mulPose(Axis.YP.rotationDegrees(-corpse.getStationYaw()));
                poseStack.mulPose(Axis.ZP.rotationDegrees(sway));
                CarcassRenderHelper.renderOnHook(
                        corpse, dummy, dispatcher, quadrupedModel, smallModel, poseStack, bufferSource, packedLight);
            } else if (state.usesPhysicsRagdoll()) {
                float groundYaw = Mth.lerp(partialTick, corpse.yRotO, corpse.getYRot());
                poseStack.mulPose(Axis.YP.rotationDegrees(-groundYaw));
                CarcassRenderHelper.renderOnGround(
                        corpse, dummy, dispatcher, quadrupedModel, smallModel, poseStack, bufferSource, packedLight);
            } else {
                poseStack.mulPose(Axis.YP.rotationDegrees(-corpse.getStationYaw()));
                CarcassRenderHelper.renderOnTable(
                        corpse, dummy, dispatcher, quadrupedModel, smallModel, poseStack, bufferSource, packedLight);
            }
        } finally {
            poseStack.popPose();
        }
    }

    private static void renderTowRopeTether(CorpseEntity corpse,
                                            float partialTick,
                                            PoseStack poseStack,
                                            MultiBufferSource bufferSource) {
        Player holder = corpse.getHolderUuid()
                .map(uuid -> corpse.level().getPlayerByUUID(uuid))
                .orElse(null);
        if (holder == null) {
            return;
        }

        Vec3 corpseAnchor = new Vec3(
                Mth.lerp(partialTick, corpse.xo, corpse.getX()),
                Mth.lerp(partialTick, corpse.yo, corpse.getY()) + corpse.getBbHeight() * 0.45,
                Mth.lerp(partialTick, corpse.zo, corpse.getZ())
        );
        Vec3 handPos = holder.getRopeHoldPosition(partialTick);

        float dx = (float) (handPos.x - corpseAnchor.x);
        float dy = (float) (handPos.y - corpseAnchor.y);
        float dz = (float) (handPos.z - corpseAnchor.z);

        BlockPos startBp = BlockPos.containing(corpseAnchor);
        BlockPos endBp = BlockPos.containing(handPos);
        int startBlockLight = corpse.level().getBrightness(LightLayer.BLOCK, startBp);
        int endBlockLight = corpse.level().getBrightness(LightLayer.BLOCK, endBp);
        int startSkyLight = corpse.level().getBrightness(LightLayer.SKY, startBp);
        int endSkyLight = corpse.level().getBrightness(LightLayer.SKY, endBp);

        VertexConsumer consumer = bufferSource.getBuffer(RenderType.leash());
        poseStack.pushPose();
        poseStack.translate(0.0, corpse.getBbHeight() * 0.45, 0.0);
        Matrix4f matrix = poseStack.last().pose();

        float distInv = Mth.invSqrt(dx * dx + dz * dz + 1.0E-4f);
        float sideX = dz * distInv * 0.03f;
        float sideZ = -dx * distInv * 0.03f;

        for (int step = 0; step <= 16; step++) {
            addRopeSegment(consumer, matrix, dx, dy, dz,
                    startBlockLight, endBlockLight, startSkyLight, endSkyLight,
                    0.035f, 0.035f, sideX, sideZ, step, false);
        }
        for (int step = 16; step >= 0; step--) {
            addRopeSegment(consumer, matrix, dx, dy, dz,
                    startBlockLight, endBlockLight, startSkyLight, endSkyLight,
                    0.035f, 0.0f, sideX, sideZ, step, true);
        }
        poseStack.popPose();
    }

    private static void addRopeSegment(VertexConsumer consumer,
                                       Matrix4f matrix,
                                       float dx, float dy, float dz,
                                       int startBlockLight, int endBlockLight,
                                       int startSkyLight, int endSkyLight,
                                       float thickness, float yThickness,
                                       float sideX, float sideZ,
                                       int index, boolean reverse) {
        float t = index / 16.0f;
        int blockLight = (int) Mth.lerp(t, startBlockLight, endBlockLight);
        int skyLight = (int) Mth.lerp(t, startSkyLight, endSkyLight);
        int packedLight = LightTexture.pack(blockLight, skyLight);
        float shade = index % 2 == (reverse ? 1 : 0) ? 0.82f : 1.0f;
        float r = 0.56f * shade;
        float g = 0.41f * shade;
        float b = 0.25f * shade;

        float sag = -Mth.sin(t * Mth.PI) * 0.22f;
        float px = dx * t;
        float py = dy * t + sag;
        float pz = dz * t;

        consumer.addVertex(matrix, px - sideX, py + yThickness, pz + sideZ)
                .setColor(r, g, b, 1.0f)
                .setLight(packedLight);
        consumer.addVertex(matrix, px + sideX, py + thickness - yThickness, pz - sideZ)
                .setColor(r, g, b, 1.0f)
                .setLight(packedLight);
    }

    @Nullable
    public static LivingEntity getOrCreateDummy(CorpseEntity corpse) {
        String mobTypeId = corpse.getMobTypeId();
        CompoundTag appearance = corpse.getAppearanceTag();
        boolean hasAppearance = !appearance.isEmpty();
        CachedDummy existing = DUMMY_CACHE.get(corpse.getId());
        if (existing != null
                && existing.mobTypeId().equals(mobTypeId)
                && (existing.hasAppearance() || !hasAppearance)) {
            return existing.dummy();
        }

        ResourceLocation mobKey = ResourceLocation.tryParse(mobTypeId);
        if (mobKey == null) {
            return null;
        }
        Optional<EntityType<?>> typeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(mobKey);
        if (typeOpt.isEmpty()) {
            return null;
        }
        Entity created = typeOpt.get().create(corpse.level());
        if (!(created instanceof LivingEntity dummy)) {
            return null;
        }

        if (hasAppearance) {
            try {
                dummy.load(appearance.copy());
            } catch (Exception ex) {
                RagdollButcher.LOGGER.warn("Failed to load appearance for static dummy {}: {}",
                        mobTypeId, ex.getMessage());
            }
        }
        dummy.setHealth(dummy.getMaxHealth());
        dummy.hurtTime = 0;
        dummy.deathTime = 0;

        DUMMY_CACHE.put(corpse.getId(), new CachedDummy(mobTypeId, hasAppearance, dummy));
        return dummy;
    }
}
