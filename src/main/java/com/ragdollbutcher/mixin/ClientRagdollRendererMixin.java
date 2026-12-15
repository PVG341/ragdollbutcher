package com.ragdollbutcher.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ragdollbutcher.client.GenericModelVisibilityHelper;
import com.raiiiden.ragdollified.RagdollTransform;
import com.raiiiden.ragdollified.client.ClientRagdoll;
import com.raiiiden.ragdollified.client.ClientRagdollRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies each corpse's own {@code setupAnim} visibility state before Ragdollified renders a
 * {@code GENERIC} ragdoll, preventing phantom optional parts from nearby living mobs.
 */
@Mixin(value = ClientRagdollRenderer.class, remap = false)
public final class ClientRagdollRendererMixin {
    private ClientRagdollRendererMixin() {}

    @Inject(method = "renderGeneric", at = @At("HEAD"), remap = false)
    private static void ragdollbutcher$applyCorpseVisibilityBeforeGenericRender(
            ClientRagdoll ragdoll,
            PoseStack ps,
            VertexConsumer vc,
            int light,
            RagdollTransform torso,
            CallbackInfo ci) {
        GenericModelVisibilityHelper.prepareForGenericRender(ragdoll);
    }
}
