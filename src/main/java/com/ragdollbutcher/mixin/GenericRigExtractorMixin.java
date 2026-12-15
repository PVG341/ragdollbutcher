package com.ragdollbutcher.mixin;

import com.ragdollbutcher.client.GenericModelVisibilityHelper;
import com.raiiiden.ragdollified.client.GenericRigExtractor;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Ensures conditional {@code ModelPart.visible} flags are reset via default {@code setupAnim}
 * before {@link GenericRigExtractor} measures a modded entity's skeleton.
 */
@Mixin(value = GenericRigExtractor.class, remap = false)
public final class GenericRigExtractorMixin {
    private GenericRigExtractorMixin() {}

    @Inject(method = "measure", at = @At("HEAD"), remap = false)
    private static void ragdollbutcher$applyDefaultVisibilityBeforeMeasure(
            LivingEntity entity,
            CallbackInfoReturnable<GenericRigExtractor.Rig> cir) {
        GenericModelVisibilityHelper.prepareForRigMeasurement(entity);
    }

    @Inject(method = "measure", at = @At("RETURN"), remap = false)
    private static void ragdollbutcher$restoreSkippedPartsAfterMeasure(
            LivingEntity entity,
            CallbackInfoReturnable<GenericRigExtractor.Rig> cir) {
        GenericModelVisibilityHelper.restoreAfterRigMeasurement(entity, cir.getReturnValue());
    }
}
