package dev.uf.plus.mixin;

import dev.uf.plus.IrisSpaceUniform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Iris is optional, so the target and its arguments are not linked at compile time. */
@Mixin(targets = "net.irisshaders.iris.uniforms.CommonUniforms", remap = false)
public class IrisUniformMixin {
    // Composite programs (including deferred3 and composite5) only call
    // addDynamicUniforms; generalCommonUniforms populates the custom-uniform
    // input table and does not register these values on those GPU programs.
    @Inject(method = "addDynamicUniforms", at = @At("HEAD"), require = 0)
    private static void ufplus$spaceUniform(@Coerce Object holder, @Coerce Object fogMode, CallbackInfo ci) {
        IrisSpaceUniform.register(holder);
    }
}
