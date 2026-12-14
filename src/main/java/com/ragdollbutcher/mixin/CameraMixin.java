package com.ragdollbutcher.mixin;

import com.ragdollbutcher.compat.cinematic.CinematicGroundCarvingController;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    protected abstract void setPosition(Vec3 pos);

    @Shadow
    protected abstract void setRotation(float yRot, float xRot, float roll);

    @Inject(method = "setup", at = @At("TAIL"))
    private void ragdollbutcher$applyCarvingCamera(BlockGetter level,
                                                   Entity entity,
                                                   boolean detached,
                                                   boolean thirdPersonReverse,
                                                   float partialTick,
                                                   CallbackInfo ci) {
        Camera self = (Camera) (Object) this;
        CinematicGroundCarvingController.CameraPose pose =
                CinematicGroundCarvingController.computeCameraPose(
                        self.getPosition(),
                        self.getYRot(),
                        self.getXRot(),
                        partialTick
                );
        if (pose != null) {
            this.setRotation(pose.yaw(), pose.pitch(), 0.0f);
            this.setPosition(pose.pos());
        }
    }
}
