package com.ragdollbutcher.mixin;

import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;
import java.util.Map;

/**
 * Exposes {@link ModelPart}'s local cubes and child map so own-cube bounding boxes and cloned
 * skeleton trees can be inspected without mutating Ragdollified's static caches.
 */
@Mixin(ModelPart.class)
public interface ModelPartAccessor {
    @Accessor("cubes")
    List<ModelPart.Cube> ragdollbutcher$getCubes();

    @Accessor("children")
    Map<String, ModelPart> ragdollbutcher$getChildren();
}
