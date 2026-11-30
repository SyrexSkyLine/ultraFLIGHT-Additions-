package dev.uf.plus.mixin;

import dev.uf.plus.IrisSpaceUniform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Iris uses this matrix both to render and sample the shadow map. */
@Mixin(targets = "net.irisshaders.iris.shadows.ShadowMatrices", remap = false)
public class IrisShadowMatrixMixin {
    @Inject(method = "createBaselineModelViewMatrix", at = @At("HEAD"), cancellable = true, require = 0)
    private static void ufplus$starShadow(@Coerce Object stack, float angle, float rotation,
                                          float unused1, float unused2, CallbackInfo ci) {
        if (IrisSpaceUniform.orientShadow(stack)) ci.cancel();
    }
}
