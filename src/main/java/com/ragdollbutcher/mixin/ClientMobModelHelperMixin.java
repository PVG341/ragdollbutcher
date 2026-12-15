package com.ragdollbutcher.mixin;

import com.ragdollbutcher.config.RagdollButcherConfig;
import com.ragdollbutcher.data.ButcherProfileManager;
import com.ragdollbutcher.registry.ModTags;
import com.raiiiden.ragdollified.MobModelHelper;
import com.raiiiden.ragdollified.client.ClientMobModelHelper;
import com.raiiiden.ragdollified.client.GenericRigExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Enables Ragdollified's model-measured {@link MobModelHelper.ModelType#GENERIC} physics ragdolls
 * for compatible modded mobs (such as Naturalist wildlife) when {@code enableGenericModdedRagdolls}
 * is enabled, even if {@code enableGenericMobRagdolls} is turned off in Ragdollified's own config.
 */
@Mixin(value = ClientMobModelHelper.class, remap = false)
public final class ClientMobModelHelperMixin {
    private ClientMobModelHelperMixin() {}

    @Inject(method = "getActualModelType", at = @At("RETURN"), cancellable = true, remap = false)
    private static void ragdollbutcher$enableGenericModdedRagdolls(
            LivingEntity entity,
            CallbackInfoReturnable<MobModelHelper.ModelType> cir) {
        if (cir.getReturnValue() != MobModelHelper.ModelType.UNSUPPORTED
                || entity == null
                || entity instanceof Player) {
            return;
        }
        if (!RagdollButcherConfig.COMMON_SPEC.isLoaded()
                || !RagdollButcherConfig.ENABLE_GENERIC_MODDED_RAGDOLLS.get()) {
            return;
        }
        if (entity.getType().is(ModTags.EntityTypes.CORPSE_DENYLIST)
                || ButcherProfileManager.INSTANCE.isScriptDisabled(entity.getType())) {
            return;
        }
        ResourceLocation entityId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        if ("minecraft".equals(entityId.getNamespace())) {
            return;
        }
        if (GenericRigExtractor.canExtract(entity)) {
            cir.setReturnValue(MobModelHelper.ModelType.GENERIC);
        }
    }
}
