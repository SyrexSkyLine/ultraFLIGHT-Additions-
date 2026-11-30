package dev.uf.plus.mixin;

import dev.uf.plus.IrisSpaceUniform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Iris' artificial horizon is only useful around a flat world. */
@Mixin(targets = "net.irisshaders.iris.pathways.HorizonRenderer", remap = false)
public class IrisHorizonMixin {
    @Inject(method = "renderHorizon", at = @At("HEAD"), cancellable = true, require = 0)
    private void ufplus$hideSpaceHorizon(CallbackInfo ci) {
        if (IrisSpaceUniform.shadersActive() && IrisSpaceUniform.space() != 0) ci.cancel();
    }
}
