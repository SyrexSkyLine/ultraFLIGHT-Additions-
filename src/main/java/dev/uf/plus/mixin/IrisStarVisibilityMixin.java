package dev.uf.plus.mixin;

import dev.uf.plus.IrisSpaceUniform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Iris sky colours may otherwise hide the star field even while in space. */
@Mixin(targets = "dev.spacemakers.ultraflight.client.SkyStars", remap = false)
public class IrisStarVisibilityMixin {
    @Inject(method = "visibility", at = @At("HEAD"), cancellable = true, require = 0)
    private static void ufplus$spaceVisibility(@Coerce Object sky, CallbackInfoReturnable<Double> ci) {
        if (IrisSpaceUniform.shadersActive() && IrisSpaceUniform.space() != 0) ci.setReturnValue(1.0);
    }
}
