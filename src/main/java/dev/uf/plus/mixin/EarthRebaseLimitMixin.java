package dev.uf.plus.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Bypasses ultraFLIGHT's space-window recenter teleport-back (4096 / 8192 block wrap)
 * so free flight outside a ship can travel unrestricted.
 */
@Mixin(targets = "dev.spacemakers.ultraflight.earth.EarthRebaseController", remap = false)
public class EarthRebaseLimitMixin {
    @Inject(method = "recenterShift", at = @At("HEAD"), cancellable = true)
    private static void ufplus$noHorizontalRecenter(double d, CallbackInfoReturnable<Double> cir) {
        cir.setReturnValue(0.0);
    }

    @ModifyConstant(method = "tickSpace", constant = @Constant(doubleValue = 4096.0))
    private static double ufplus$noVerticalRecenter(double original) {
        return Double.POSITIVE_INFINITY;
    }
}
